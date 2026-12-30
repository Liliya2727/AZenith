// Copyright (C) 2026 Zexshia
//
// This program is free software: you can redistribute it and/or modify
// it under the terms of the GNU General Public License as published by
// the Free Software Foundation, version 3.
//
// This program is distributed in the hope that it will be useful,
// but WITHOUT ANY WARRANTY; without even the implied warranty of
// MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
// GNU General Public License for more details.
//
// You should have received a copy of the GNU General Public License
// along with this program.  If not, see <https://www.gnu.org/licenses/>.
//

//! `sysdaemon` Binder service (`azenith.sysdaemon` / `zx.azenith.ipc.IAZenithSysDaemon`).
//!
//! Owns live telemetry & monitoring state:
//!   - `gameInfo` (`pkg`, `pid`, `uid`)
//!   - `fps` (`fps`, `timestampMs`, gated by per-client `wantFpsStream`)
//!   - `systemStatusRaw`
//!   - `rrModesJson`
//!
//! Enforces strict `calling_uid` authorization (root uid 0 or `zx.azenith` uid)
//! on every transaction and pushes updates to registered `oneway IAZenithSysCallback`
//! clients (both Manager app and `archdaemon`) over a non-blocking dispatcher thread.

use std::fs;
use std::os::unix::fs::MetadataExt;
use std::sync::atomic::{AtomicBool, AtomicU32, Ordering};
use std::sync::mpsc::{self, SyncSender};
use std::sync::{Arc, Mutex, OnceLock};
use std::thread;
use std::time::{Duration, Instant};

use rsbinder::{
    Binder, DeathRecipient, FLAG_ONEWAY, Interface, Parcel, Remotable, SIBinder, Status,
    StatusCode, TransactionCode, WIBinder,
};

use crate::log::{debug, info, warn};

pub(crate) const SERVICE_NAME: &str = "azenith.sysdaemon";
pub(crate) const PROTOCOL_VERSION: i32 = 1;
const SYS_DESCRIPTOR: &str = "zx.azenith.ipc.IAZenithSysDaemon";
const APP_DATA_DIR: &str = "/data/data/zx.azenith";
const RR_MODES_PATH: &str = "/data/adb/.config/AZenith/rr_modes.json";
const CURRENT_RR_PATH: &str = "/data/adb/.config/AZenith/current_rr.txt";
const SF_TX_SET_ACTIVE_CONFIG: TransactionCode = 1035;

// IAZenithSysDaemon transaction codes.
const TX_GET_PROTOCOL_VERSION: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION;
const TX_REGISTER_CALLBACK: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 1;
const TX_UNREGISTER_CALLBACK: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 2;
const TX_SET_WANT_FPS_STREAM: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 3;
const TX_SET_REFRESH_RATE: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 4;

// IAZenithSysCallback oneway transaction codes.
const CB_ON_SNAPSHOT: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION;
const CB_ON_GAME_INFO_CHANGED: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 1;
const CB_ON_FPS_UPDATED: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 2;
const CB_ON_SYSTEM_STATUS_CHANGED: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 3;
const CB_ON_RR_MODES_CHANGED: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 4;

#[derive(Clone, Debug)]
struct SysSnapshot {
    game_pkg: String,
    game_pid: i32,
    game_uid: i32,
    fps: i32,
    fps_ts_ms: i64,
    system_status_raw: String,
    rr_modes_json: String,
}

impl Default for SysSnapshot {
    fn default() -> Self {
        Self {
            game_pkg: String::new(),
            game_pid: 0,
            game_uid: 0,
            fps: 0,
            fps_ts_ms: 0,
            system_status_raw: String::new(),
            rr_modes_json: "[]".to_string(),
        }
    }
}

enum DispatchEvent {
    SnapshotTo { target: SIBinder, snap: SysSnapshot },
    GameInfo { pkg: String, pid: i32, uid: i32 },
    Fps { fps: i32, ts_ms: i64 },
    SystemStatus(String),
    RrModes(String),
}

struct ClientEntry {
    binder: SIBinder,
    uid: u32,
    want_fps: bool,
    _death: Arc<CallbackDeathRecipient>,
}

struct RespawnGuard {
    count: u32,
    last_attempt: Option<Instant>,
    pending: bool,
}

const RESPAWN_DELAY: Duration = Duration::from_secs(2);
const RESPAWN_COOLDOWN: Duration = Duration::from_secs(10);
const MAX_RESPAWNS_PER_SESSION: u32 = 5;

static RESPAWN_GUARD: Mutex<RespawnGuard> = Mutex::new(RespawnGuard {
    count: 0,
    last_attempt: None,
    pending: false,
});

pub(crate) fn on_game_session_started() {
    let mut guard = RESPAWN_GUARD.lock().unwrap_or_else(|e| e.into_inner());
    guard.count = 0;
    guard.last_attempt = None;
    guard.pending = false;
}

fn schedule_sidepanel_respawn_if_needed() {
    if crate::state::active_session_pkg().is_none() || !crate::fps::is_sidepanel_enabled() {
        return;
    }
    {
        let mut guard = RESPAWN_GUARD.lock().unwrap_or_else(|e| e.into_inner());
        if guard.pending || guard.count >= MAX_RESPAWNS_PER_SESSION {
            return;
        }
        if let Some(last) = guard.last_attempt {
            if last.elapsed() < RESPAWN_COOLDOWN {
                return;
            }
        }
        guard.pending = true;
    }

    thread::spawn(|| {
        thread::sleep(RESPAWN_DELAY);
        let Some(hub) = HUB.get() else {
            RESPAWN_GUARD.lock().unwrap_or_else(|e| e.into_inner()).pending = false;
            return;
        };
        let app_connected = {
            let clients = hub.clients.lock().unwrap_or_else(|e| e.into_inner());
            clients.iter().any(|c| c.uid != 0)
        };
        let pkg = crate::state::active_session_pkg();
        let enabled = crate::fps::is_sidepanel_enabled();

        let should_broadcast = {
            let mut guard = RESPAWN_GUARD.lock().unwrap_or_else(|e| e.into_inner());
            guard.pending = false;
            if app_connected || !enabled || pkg.is_none() || guard.count >= MAX_RESPAWNS_PER_SESSION {
                false
            } else {
                guard.count += 1;
                guard.last_attempt = Some(Instant::now());
                true
            }
        };

        if should_broadcast {
            if let Some(pkg) = pkg {
                info!("sidepanel client died mid-game ({pkg}), broadcasting respawn");
                crate::procs::broadcast_show_sidepanel(&pkg);
            }
        }
    });
}

struct CallbackDeathRecipient;

impl DeathRecipient for CallbackDeathRecipient {
    fn binder_died(&self, who: &WIBinder) {
        let mut app_client_died = false;
        if let Some(hub) = HUB.get() {
            let mut clients = hub.clients.lock().unwrap_or_else(|e| e.into_inner());
            let before = clients.len();
            clients.retain(|c| {
                let dead = *who == c.binder;
                if dead && c.uid != 0 {
                    app_client_died = true;
                }
                !dead
            });
            if clients.len() != before {
                info!(
                    "sysdaemon binder client died, evicted (remaining={})",
                    clients.len()
                );
            }
        }
        if app_client_died {
            schedule_sidepanel_respawn_if_needed();
        }
    }
}

struct SysIpcHub {
    snapshot: Mutex<SysSnapshot>,
    clients: Mutex<Vec<ClientEntry>>,
    tx: SyncSender<DispatchEvent>,
    cached_app_uid: AtomicU32,
    _service_binder: Mutex<Option<SIBinder>>,
}

static HUB: OnceLock<SysIpcHub> = OnceLock::new();
static STARTED: AtomicBool = AtomicBool::new(false);

fn stat_app_uid() -> u32 {
    fs::metadata(APP_DATA_DIR).map(|m| m.uid()).unwrap_or(0)
}

fn check_caller_authorized(hub: &SysIpcHub) -> bool {
    let calling_uid = rsbinder::get_calling_uid();
    if calling_uid == 0 {
        return true;
    }
    let cached = hub.cached_app_uid.load(Ordering::Relaxed);
    if cached != 0 && calling_uid == cached {
        return true;
    }
    let fresh = stat_app_uid();
    if fresh != 0 {
        hub.cached_app_uid.store(fresh, Ordering::Relaxed);
    }
    fresh != 0 && calling_uid == fresh
}

fn seed_snapshot_from_disk() -> SysSnapshot {
    let mut snap = SysSnapshot::default();
    if let Ok(raw) = fs::read_to_string(crate::STATUS_FILE) {
        snap.system_status_raw = raw;
    }
    if let Ok(raw) = fs::read_to_string(RR_MODES_PATH) {
        let trimmed = raw.trim();
        if !trimmed.is_empty() {
            snap.rr_modes_json = trimmed.to_string();
        }
    }
    if let Ok(raw) = fs::read_to_string("/data/adb/.config/AZenith/API/gameinfo") {
        if let Some(first) = raw.lines().next() {
            let mut it = first.split_whitespace();
            if let Some(pkg) = it.next() {
                if !pkg.is_empty() && pkg != "NULL" {
                    snap.game_pkg = pkg.to_string();
                    snap.game_pid = it.next().and_then(|v| v.parse().ok()).unwrap_or(0);
                    snap.game_uid = it.next().and_then(|v| v.parse().ok()).unwrap_or(0);
                }
            }
        }
    }
    snap
}

struct SysDaemonStub;

impl Remotable for SysDaemonStub {
    fn descriptor() -> &'static str {
        SYS_DESCRIPTOR
    }

    fn on_transact(
        &self,
        code: TransactionCode,
        reader: &mut Parcel,
        reply: &mut Parcel,
    ) -> rsbinder::Result<()> {
        let Some(hub) = HUB.get() else {
            return Err(StatusCode::InvalidOperation);
        };

        // Enforce caller UID check on EVERY method before dispatching.
        if !check_caller_authorized(hub) {
            let uid = rsbinder::get_calling_uid();
            warn!("sysdaemon binder rejected unauthorized uid={uid} code={code}");
            return Err(StatusCode::PermissionDenied);
        }

        match code {
            TX_GET_PROTOCOL_VERSION => {
                reply.write(&Status::ok())?;
                reply.write_i32(PROTOCOL_VERSION)?;
                Ok(())
            }
            TX_REGISTER_CALLBACK => {
                let cb: SIBinder = reader.read()?;
                let want_fps = reader.read_i32()? != 0;
                let calling_uid = rsbinder::get_calling_uid();
                register_client(hub, cb, calling_uid, want_fps);
                reply.write(&Status::ok())?;
                Ok(())
            }
            TX_UNREGISTER_CALLBACK => {
                let cb: SIBinder = reader.read()?;
                unregister_client(hub, &cb);
                reply.write(&Status::ok())?;
                Ok(())
            }
            TX_SET_WANT_FPS_STREAM => {
                let cb: SIBinder = reader.read()?;
                let want_fps = reader.read_i32()? != 0;
                set_client_want_fps(hub, &cb, want_fps);
                reply.write(&Status::ok())?;
                Ok(())
            }
            TX_SET_REFRESH_RATE => {
                let fps = reader.read_i32()?;
                let ok = set_refresh_rate_via_sf(hub, fps);
                reply.write(&Status::ok())?;
                reply.write_i32(if ok { 1 } else { 0 })?;
                Ok(())
            }
            _ => Err(StatusCode::UnknownTransaction),
        }
    }

    fn on_dump(&self, _writer: &mut dyn std::io::Write, _args: &[String]) -> rsbinder::Result<()> {
        Ok(())
    }
}

fn register_client(hub: &SysIpcHub, cb: SIBinder, uid: u32, want_fps: bool) {
    let recipient = Arc::new(CallbackDeathRecipient);
    let _ = cb.link_to_death_arc(&recipient);

    let snap = {
        let mut clients = hub.clients.lock().unwrap_or_else(|e| e.into_inner());
        if let Some(existing) = clients.iter_mut().find(|c| c.binder == cb) {
            existing.want_fps = want_fps;
        } else {
            clients.push(ClientEntry {
                binder: cb.clone(),
                uid,
                want_fps,
                _death: recipient,
            });
            info!(
                "sysdaemon binder client registered (want_fps={want_fps}, total={})",
                clients.len()
            );
        }
        hub.snapshot.lock().unwrap_or_else(|e| e.into_inner()).clone()
    };

    if uid != 0 && crate::state::active_session_pkg().is_some() && crate::fps::is_sidepanel_enabled() {
        crate::procs::protect_sidepanel_oom(true);
    }

    let _ = hub.tx.try_send(DispatchEvent::SnapshotTo { target: cb, snap });
}

fn unregister_client(hub: &SysIpcHub, cb: &SIBinder) {
    let mut clients = hub.clients.lock().unwrap_or_else(|e| e.into_inner());
    let before = clients.len();
    clients.retain(|c| c.binder != *cb);
    if clients.len() != before {
        info!(
            "sysdaemon binder client unregistered (remaining={})",
            clients.len()
        );
    }
}

fn set_client_want_fps(hub: &SysIpcHub, cb: &SIBinder, want_fps: bool) {
    let mut clients = hub.clients.lock().unwrap_or_else(|e| e.into_inner());
    if let Some(entry) = clients.iter_mut().find(|c| c.binder == *cb) {
        entry.want_fps = want_fps;
        debug!("sysdaemon binder client updated want_fps={want_fps}");
    }
}

/// Extract SurfaceFlinger mode ID for `target_fps` from `rr_modes.json`
/// (`[{"id":0,"hz":120},...]`). Prefers exact match, falls back to ±2 Hz.
fn find_rr_mode_id(json: &str, target_fps: i32) -> Option<i32> {
    fn parse_field(obj: &str, key: &str) -> Option<i32> {
        let idx = obj.find(key)?;
        let rest = obj[idx + key.len()..].trim_start();
        let digits: String = rest
            .chars()
            .take_while(|c| c.is_ascii_digit() || *c == '-')
            .collect();
        digits.parse::<i32>().ok()
    }

    let mut fallback: Option<(i32, i32)> = None;
    for chunk in json.split('{').skip(1) {
        let Some(id) = parse_field(chunk, "\"id\":") else {
            continue;
        };
        let Some(hz) = parse_field(chunk, "\"hz\":") else {
            continue;
        };
        if hz == target_fps {
            return Some(id);
        }
        let diff = (hz - target_fps).abs();
        if diff <= 2 && fallback.map_or(true, |(_, best)| diff < best) {
            fallback = Some((id, diff));
        }
    }
    fallback.map(|(id, _)| id)
}

fn set_refresh_rate_via_sf(hub: &SysIpcHub, fps: i32) -> bool {
    if fps <= 0 {
        return false;
    }
    let mode_id = {
        let snap_json = hub
            .snapshot
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .rr_modes_json
            .clone();
        find_rr_mode_id(&snap_json, fps)
    }
    .or_else(|| {
        fs::read_to_string(RR_MODES_PATH)
            .ok()
            .and_then(|raw| find_rr_mode_id(&raw, fps))
    });

    let Some(target_id) = mode_id else {
        warn!("set_refresh_rate: mode ID not found for {fps}Hz");
        return false;
    };

    let Some(sf) = crate::rbinder::service("SurfaceFlinger") else {
        warn!("set_refresh_rate: SurfaceFlinger binder unavailable");
        return false;
    };

    let ok = crate::rbinder::transact("SurfaceFlinger", &sf, SF_TX_SET_ACTIVE_CONFIG, |p| {
        let _ = p.write_i32(target_id);
    })
    .is_some();

    if ok {
        let _ = fs::write(CURRENT_RR_PATH, format!("{target_id}\n"));
        info!("set_refresh_rate: applied {fps}Hz via direct binder (SF id={target_id})");
    } else {
        warn!("set_refresh_rate: SurfaceFlinger 1035 failed for {fps}Hz (SF id={target_id})");
    }
    ok
}

fn send_oneway(binder: &SIBinder, code: TransactionCode, fill: impl FnOnce(&mut Parcel)) -> bool {
    let Some(proxy) = binder.as_proxy() else {
        return false;
    };
    let Ok(mut data) = proxy.prepare_transact(true) else {
        return false;
    };
    fill(&mut data);
    proxy.submit_transact(code, &data, FLAG_ONEWAY).is_ok()
}

fn dispatch_to_clients(
    hub: &SysIpcHub,
    fps_only: bool,
    code: TransactionCode,
    fill: impl Fn(&mut Parcel),
) {
    let targets: Vec<SIBinder> = {
        let clients = hub.clients.lock().unwrap_or_else(|e| e.into_inner());
        clients
            .iter()
            .filter(|c| !fps_only || c.want_fps)
            .map(|c| c.binder.clone())
            .collect()
    };
    if targets.is_empty() {
        return;
    }
    let mut dead: Vec<SIBinder> = Vec::new();
    for target in targets {
        if !send_oneway(&target, code, |p| fill(p)) {
            dead.push(target);
        }
    }
    if !dead.is_empty() {
        let mut clients = hub.clients.lock().unwrap_or_else(|e| e.into_inner());
        clients.retain(|c| !dead.iter().any(|d| *d == c.binder));
    }
}

fn run_dispatcher(rx: mpsc::Receiver<DispatchEvent>) {
    while let Ok(ev) = rx.recv() {
        let Some(hub) = HUB.get() else { continue };
        match ev {
            DispatchEvent::SnapshotTo { target, snap } => {
                let ok = send_oneway(&target, CB_ON_SNAPSHOT, |p| {
                    let _ = p.write_i32(PROTOCOL_VERSION);
                    let _ = p.write(snap.game_pkg.as_str());
                    let _ = p.write_i32(snap.game_pid);
                    let _ = p.write_i32(snap.game_uid);
                    let _ = p.write_i32(snap.fps);
                    let _ = p.write_i64(snap.fps_ts_ms);
                    let _ = p.write(snap.system_status_raw.as_str());
                    let _ = p.write(snap.rr_modes_json.as_str());
                });
                if !ok {
                    unregister_client(hub, &target);
                }
            }
            DispatchEvent::GameInfo { pkg, pid, uid } => {
                dispatch_to_clients(hub, false, CB_ON_GAME_INFO_CHANGED, |p| {
                    let _ = p.write(pkg.as_str());
                    let _ = p.write_i32(pid);
                    let _ = p.write_i32(uid);
                });
            }
            DispatchEvent::Fps { fps, ts_ms } => {
                dispatch_to_clients(hub, true, CB_ON_FPS_UPDATED, |p| {
                    let _ = p.write_i32(fps);
                    let _ = p.write_i64(ts_ms);
                });
            }
            DispatchEvent::SystemStatus(raw) => {
                dispatch_to_clients(hub, false, CB_ON_SYSTEM_STATUS_CHANGED, |p| {
                    let _ = p.write(raw.as_str());
                });
            }
            DispatchEvent::RrModes(json) => {
                dispatch_to_clients(hub, false, CB_ON_RR_MODES_CHANGED, |p| {
                    let _ = p.write(json.as_str());
                });
            }
        }
    }
}

/// Start the `azenith.sysdaemon` Binder service and dispatcher thread.
pub(crate) fn start() {
    if STARTED.swap(true, Ordering::SeqCst) {
        return;
    }

    let (tx, rx) = mpsc::sync_channel::<DispatchEvent>(64);
    let hub = SysIpcHub {
        snapshot: Mutex::new(seed_snapshot_from_disk()),
        clients: Mutex::new(Vec::new()),
        tx,
        cached_app_uid: AtomicU32::new(stat_app_uid()),
        _service_binder: Mutex::new(None),
    };
    let _ = HUB.set(hub);

    thread::Builder::new()
        .name("az-sys-ipc".into())
        .spawn(move || run_dispatcher(rx))
        .ok();

    thread::Builder::new()
        .name("az-sys-reg".into())
        .spawn(|| {
            if !crate::rbinder::init() {
                warn!("sysdaemon binder_ipc: rbinder init failed");
                return;
            }
            let stub = Binder::new(SysDaemonStub);
            let sibinder = Interface::as_binder(&stub);
            if let Some(hub) = HUB.get() {
                *hub._service_binder.lock().unwrap_or_else(|e| e.into_inner()) =
                    Some(sibinder.clone());
            }
            for attempt in 1..=10 {
                match rsbinder::hub::add_service(SERVICE_NAME, sibinder.clone()) {
                    Ok(()) => {
                        info!("registered ServiceManager entry '{SERVICE_NAME}'");
                        return;
                    }
                    Err(e) => {
                        warn!("add_service('{SERVICE_NAME}') attempt {attempt}/10 failed: {e}");
                        thread::sleep(Duration::from_secs(2));
                    }
                }
            }
            warn!("giving up registering '{SERVICE_NAME}' after 10 attempts");
        })
        .ok();
}

pub(crate) fn notify_game_info(session: &Option<(String, i32, i32)>) {
    let Some(hub) = HUB.get() else { return };
    let (pkg, pid, uid) = match session {
        Some((p, pid, uid)) => (p.clone(), *pid, *uid),
        None => (String::new(), 0, 0),
    };
    {
        let mut s = hub.snapshot.lock().unwrap_or_else(|e| e.into_inner());
        if s.game_pkg == pkg && s.game_pid == pid && s.game_uid == uid {
            return;
        }
        s.game_pkg = pkg.clone();
        s.game_pid = pid;
        s.game_uid = uid;
    }
    let _ = hub.tx.try_send(DispatchEvent::GameInfo { pkg, pid, uid });
}

pub(crate) fn notify_fps(fps: i32, ts_ms: i64) {
    let Some(hub) = HUB.get() else { return };
    {
        let mut s = hub.snapshot.lock().unwrap_or_else(|e| e.into_inner());
        s.fps = fps;
        s.fps_ts_ms = ts_ms;
    }
    let _ = hub.tx.try_send(DispatchEvent::Fps { fps, ts_ms });
}

pub(crate) fn notify_system_status(raw: &str) {
    let Some(hub) = HUB.get() else { return };
    {
        let mut s = hub.snapshot.lock().unwrap_or_else(|e| e.into_inner());
        if s.system_status_raw == raw {
            return;
        }
        s.system_status_raw = raw.to_string();
    }
    let _ = hub.tx.try_send(DispatchEvent::SystemStatus(raw.to_string()));
}

pub(crate) fn notify_rr_modes(json: &str) {
    let Some(hub) = HUB.get() else { return };
    let trimmed = json.trim();
    {
        let mut s = hub.snapshot.lock().unwrap_or_else(|e| e.into_inner());
        if s.rr_modes_json == trimmed {
            return;
        }
        s.rr_modes_json = trimmed.to_string();
    }
    let _ = hub.tx.try_send(DispatchEvent::RrModes(trimmed.to_string()));
}
