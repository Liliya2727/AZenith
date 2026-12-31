// Copyright (C) 2026-2027 Zexshia
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
// http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.

//! `archdaemon` Binder service (`azenith.daemon` / `zx.azenith.ipc.IAZenithDaemon`)
//! plus one-way inter-daemon subscription to `sysdaemon` (`azenith.sysdaemon`).
//!
//! Single-owner state published by `azenith.daemon`:
//!   - `profileMode`
//!   - `autoMode`
//!   - `recordState`
//!   - `screenRecState`
//!
//! Control RPCs handled by `azenith.daemon`:
//!   - `setProfile`, `setAutoMode`, `sendRecordCmd`, `sendScreenRecCmd`,
//!     `reloadConfig`, `reloadApplist`
//!
//! Security & lifecycle:
//!   - `rsbinder::get_calling_uid()` checked on EVERY method before dispatch.
//!   - `oneway` `IAZenithCallback` pushed via dedicated non-blocking dispatcher.
//!   - `DeathRecipient` on every registered client callback.
//!   - One-way subscription to `azenith.sysdaemon` (no synchronous reverse calls,
//!     eliminating cross-daemon deadlock risk) with `DeathRecipient` reconnect.

use std::fs;
use std::os::unix::fs::{MetadataExt, PermissionsExt};
use std::sync::atomic::{AtomicBool, AtomicU32, Ordering};
use std::sync::mpsc::{self, SyncSender};
use std::sync::{Arc, Condvar, Mutex, OnceLock};
use std::thread;
use std::time::Duration;

use rsbinder::{
    Binder, DeathRecipient, FLAG_ONEWAY, Interface, Parcel, Remotable, SIBinder, Status,
    StatusCode, TransactionCode, WIBinder,
};

use crate::core::{DAEMON_MODES, PROFILE_MODE};
use crate::recorder::{RECORD_CMD_PATH, RECORD_STATE_PATH};
use crate::screenrec::{SCREENREC_CMD_PATH, SCREENREC_STATE_PATH};
use crate::util::notify;
use crate::{log_debug, log_info, log_warn};

pub const SERVICE_NAME: &str = "azenith.daemon";
pub const SYS_SERVICE_NAME: &str = "azenith.sysdaemon";
pub const PROTOCOL_VERSION: i32 = 2;
const APP_DATA_DIR: &str = "/data/data/zx.azenith";
const MODULE_DIR: &str = "/data/adb/modules/AZenith";
const UPDATE_APK_PATH: &str = "/data/adb/modules/AZenith/AZenith.apk";
const UPDATE_PENDING_PATH: &str = "/data/adb/modules/AZenith/update";
const REBOOT_FLAG_PATH: &str = "/data/adb/modules/AZenith/reboot";
const MEDIA_LISTENER_COMPONENT: &str =
    "zx.azenith/zx.azenith.ui.sidepanel.ZXSidePanelMediaListenerService";

const DAEMON_DESCRIPTOR: &str = "zx.azenith.ipc.IAZenithDaemon";
const SYS_CALLBACK_DESCRIPTOR: &str = "zx.azenith.ipc.IAZenithSysCallback";

// IAZenithDaemon transaction codes (must match AZenithIpcClient.kt).
const TX_GET_PROTOCOL_VERSION: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION;
const TX_REGISTER_CALLBACK: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 1;
const TX_UNREGISTER_CALLBACK: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 2;
const TX_SET_PROFILE: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 3;
const TX_SET_AUTO_MODE: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 4;
const TX_SEND_RECORD_CMD: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 5;
const TX_SEND_SCREENREC_CMD: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 6;
const TX_RELOAD_CONFIG: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 7;
const TX_RELOAD_APPLIST: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 8;
const TX_SET_SESSION_BYPASS: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 9;
const TX_GET_DAEMON_INFO_JSON: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 10;
const TX_ENSURE_MANAGER_PERMISSIONS: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 11;
const TX_READ_CONFIG_JSON: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 12;
const TX_SET_CONFIG_VALUE: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 13;
const TX_SET_CONFIG_MANY_JSON: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 14;
const TX_READ_APPLIST_JSON: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 15;
const TX_WRITE_APPLIST_JSON: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 16;
const TX_UPSERT_APPLIST_ENTRY: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 17;
const TX_SET_PROP: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 18;
const TX_GET_PENDING_REBOOT_KEYS: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 19;
const TX_SET_PENDING_REBOOT_KEYS: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 20;
const TX_REBOOT: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 21;

// IAZenithCallback oneway transaction codes (must match AZenithIpcClient.kt).
const CB_ON_SNAPSHOT: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION;
const CB_ON_PROFILE_CHANGED: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 1;
const CB_ON_AUTO_MODE_CHANGED: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 2;
const CB_ON_RECORD_STATE_CHANGED: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 3;
const CB_ON_SCREENREC_STATE_CHANGED: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 4;
const CB_ON_BYPASS_STATE_CHANGED: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 5;

// IAZenithSysDaemon client transaction codes (for archdaemon -> sysdaemon subscribe).
const SYS_TX_REGISTER_CALLBACK: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 1;

// IAZenithSysCallback oneway transaction codes (received from sysdaemon).
const SYS_CB_ON_SNAPSHOT: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION;
const SYS_CB_ON_GAME_INFO_CHANGED: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 1;
const SYS_CB_ON_FPS_UPDATED: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 2;
const SYS_CB_ON_SYSTEM_STATUS_CHANGED: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 3;
const SYS_CB_ON_RR_MODES_CHANGED: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 4;

#[derive(Clone, Debug)]
struct DaemonSnapshot {
    profile_mode: i32,
    auto_mode: i32,
    record_state: String,
    screenrec_state: String,
    bypass_enabled: bool,
}

impl Default for DaemonSnapshot {
    fn default() -> Self {
        Self {
            profile_mode: 2,
            auto_mode: 1,
            record_state: "idle".to_string(),
            screenrec_state: "idle".to_string(),
            bypass_enabled: false,
        }
    }
}

/// Latest telemetry pushed one-way from `sysdaemon` to `archdaemon`.
#[allow(dead_code)]
#[derive(Clone, Debug, Default)]
pub struct SysTelemetryCache {
    pub game_pkg: String,
    pub game_pid: i32,
    pub game_uid: i32,
    pub system_status_raw: String,
    pub rr_modes_json: String,
}

enum DispatchEvent {
    SnapshotTo { target: SIBinder, snap: DaemonSnapshot },
    Profile(i32),
    AutoMode(i32),
    RecordState(String),
    ScreenRecState(String),
    BypassState(bool),
}

struct ClientEntry {
    binder: SIBinder,
    _death: Arc<CallbackDeathRecipient>,
}

struct CallbackDeathRecipient;

impl DeathRecipient for CallbackDeathRecipient {
    fn binder_died(&self, who: &WIBinder) {
        if let Some(hub) = HUB.get() {
            let mut clients = hub.clients.lock().unwrap_or_else(|e| e.into_inner());
            let before = clients.len();
            clients.retain(|c| *who != c.binder);
            if clients.len() != before {
                log_info!(
                    "binder_ipc",
                    "client binder died, evicted (remaining={})",
                    clients.len()
                );
            }
        }
    }
}

struct IpcHub {
    snapshot: Mutex<DaemonSnapshot>,
    sys_cache: Mutex<SysTelemetryCache>,
    clients: Mutex<Vec<ClientEntry>>,
    tx: SyncSender<DispatchEvent>,
    cached_app_uid: AtomicU32,
    _service_binder: Mutex<Option<SIBinder>>,
    _sys_cb_binder: Mutex<Option<SIBinder>>,
}

static HUB: OnceLock<IpcHub> = OnceLock::new();
static STARTED: AtomicBool = AtomicBool::new(false);
static SYS_RECONNECT: OnceLock<(Mutex<bool>, Condvar)> = OnceLock::new();

fn stat_app_uid() -> u32 {
    fs::metadata(APP_DATA_DIR).map(|m| m.uid()).unwrap_or(0)
}

fn check_caller_authorized(hub: &IpcHub) -> bool {
    let calling_uid = rsbinder::get_calling_uid();
    if calling_uid == 0 {
        return true;
    }
    let cached = hub.cached_app_uid.load(Ordering::Relaxed);
    if cached != 0 && calling_uid == cached {
        return true;
    }
    // Re-stat in case the manager APK was installed/reinstalled after boot.
    let fresh = stat_app_uid();
    if fresh != 0 {
        hub.cached_app_uid.store(fresh, Ordering::Relaxed);
    }
    fresh != 0 && calling_uid == fresh
}

fn read_trimmed(path: &str) -> String {
    fs::read_to_string(path)
        .map(|s| s.trim().to_string())
        .unwrap_or_default()
}

fn seed_snapshot_from_disk() -> DaemonSnapshot {
    let mut snap = DaemonSnapshot::default();
    if let Ok(v) = read_trimmed(PROFILE_MODE).parse::<i32>() {
        snap.profile_mode = v;
    }
    if let Ok(v) = read_trimmed(DAEMON_MODES).parse::<i32>() {
        snap.auto_mode = v;
    }
    let rec = read_trimmed(RECORD_STATE_PATH);
    if !rec.is_empty() {
        snap.record_state = rec;
    }
    let srec = read_trimmed(SCREENREC_STATE_PATH);
    if !srec.is_empty() {
        snap.screenrec_state = srec;
    }
    snap
}

struct DaemonStub;

impl Remotable for DaemonStub {
    fn descriptor() -> &'static str {
        DAEMON_DESCRIPTOR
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

        // Enforce caller UID check on EVERY transaction before dispatching.
        if !check_caller_authorized(hub) {
            let uid = rsbinder::get_calling_uid();
            log_warn!("binder_ipc", "rejected unauthorized uid={uid} code={code}");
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
                register_client(hub, cb);
                reply.write(&Status::ok())?;
                Ok(())
            }
            TX_UNREGISTER_CALLBACK => {
                let cb: SIBinder = reader.read()?;
                unregister_client(hub, &cb);
                reply.write(&Status::ok())?;
                Ok(())
            }
            TX_SET_PROFILE => {
                let mode = reader.read_i32()?;
                let ok = handle_rpc_set_profile(mode);
                reply.write(&Status::ok())?;
                reply.write_i32(if ok { 1 } else { 0 })?;
                Ok(())
            }
            TX_SET_AUTO_MODE => {
                let mode = reader.read_i32()?;
                let ok = handle_rpc_set_auto_mode(mode);
                reply.write(&Status::ok())?;
                reply.write_i32(if ok { 1 } else { 0 })?;
                Ok(())
            }
            TX_SEND_RECORD_CMD => {
                let cmd: String = reader.read()?;
                let ok = handle_rpc_write_cmd(RECORD_CMD_PATH, &cmd);
                reply.write(&Status::ok())?;
                reply.write_i32(if ok { 1 } else { 0 })?;
                Ok(())
            }
            TX_SEND_SCREENREC_CMD => {
                let cmd: String = reader.read()?;
                let ok = handle_rpc_write_cmd(SCREENREC_CMD_PATH, &cmd);
                reply.write(&Status::ok())?;
                reply.write_i32(if ok { 1 } else { 0 })?;
                Ok(())
            }
            TX_RELOAD_CONFIG => {
                let ok = touch_trigger_file(archconfig::CONFIG_PATH);
                reply.write(&Status::ok())?;
                reply.write_i32(if ok { 1 } else { 0 })?;
                Ok(())
            }
            TX_RELOAD_APPLIST => {
                let ok = touch_trigger_file(crate::core::GAMELIST);
                reply.write(&Status::ok())?;
                reply.write_i32(if ok { 1 } else { 0 })?;
                Ok(())
            }
            TX_SET_SESSION_BYPASS => {
                let mode = reader.read_i32()?;
                let cmd = match mode {
                    1 => "1",
                    0 => "0",
                    _ => "clear",
                };
                let ok = handle_rpc_write_cmd(crate::bypass::BYPASS_CMD_PATH, cmd);
                reply.write(&Status::ok())?;
                reply.write_i32(if ok { 1 } else { 0 })?;
                Ok(())
            }
            TX_GET_DAEMON_INFO_JSON => {
                let info = handle_rpc_get_daemon_info_json();
                reply.write(&Status::ok())?;
                reply.write(info.as_str())?;
                Ok(())
            }
            TX_ENSURE_MANAGER_PERMISSIONS => {
                let ok = handle_rpc_ensure_manager_permissions();
                reply.write(&Status::ok())?;
                reply.write_i32(if ok { 1 } else { 0 })?;
                Ok(())
            }
            TX_READ_CONFIG_JSON => {
                let raw = handle_rpc_read_config_json();
                reply.write(&Status::ok())?;
                reply.write(raw.as_str())?;
                Ok(())
            }
            TX_SET_CONFIG_VALUE => {
                let key: String = reader.read()?;
                let val: String = reader.read()?;
                let ok = handle_rpc_set_config_value(&key, &val);
                reply.write(&Status::ok())?;
                reply.write_i32(if ok { 1 } else { 0 })?;
                Ok(())
            }
            TX_SET_CONFIG_MANY_JSON => {
                let updates_json: String = reader.read()?;
                let ok = handle_rpc_set_config_many_json(&updates_json);
                reply.write(&Status::ok())?;
                reply.write_i32(if ok { 1 } else { 0 })?;
                Ok(())
            }
            TX_READ_APPLIST_JSON => {
                let raw = handle_rpc_read_applist_json();
                reply.write(&Status::ok())?;
                reply.write(raw.as_str())?;
                Ok(())
            }
            TX_WRITE_APPLIST_JSON => {
                let json: String = reader.read()?;
                let ok = handle_rpc_write_applist_json(&json);
                reply.write(&Status::ok())?;
                reply.write_i32(if ok { 1 } else { 0 })?;
                Ok(())
            }
            TX_UPSERT_APPLIST_ENTRY => {
                let pkg: String = reader.read()?;
                let entry_json: String = reader.read()?;
                let ok = handle_rpc_upsert_applist_entry(&pkg, &entry_json);
                reply.write(&Status::ok())?;
                reply.write_i32(if ok { 1 } else { 0 })?;
                Ok(())
            }
            TX_SET_PROP => {
                let key: String = reader.read()?;
                let val: String = reader.read()?;
                let ok = handle_rpc_set_prop(&key, &val);
                reply.write(&Status::ok())?;
                reply.write_i32(if ok { 1 } else { 0 })?;
                Ok(())
            }
            TX_GET_PENDING_REBOOT_KEYS => {
                let raw = handle_rpc_get_pending_reboot_keys();
                reply.write(&Status::ok())?;
                reply.write(raw.as_str())?;
                Ok(())
            }
            TX_SET_PENDING_REBOOT_KEYS => {
                let keys: String = reader.read()?;
                let ok = handle_rpc_set_pending_reboot_keys(&keys);
                reply.write(&Status::ok())?;
                reply.write_i32(if ok { 1 } else { 0 })?;
                Ok(())
            }
            TX_REBOOT => {
                let mode = reader.read_i32()?;
                let ok = handle_rpc_reboot(mode);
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

/// One-way callback stub registered by `archdaemon` with `azenith.sysdaemon`.
struct SysSubscriberCallbackStub;

impl Remotable for SysSubscriberCallbackStub {
    fn descriptor() -> &'static str {
        SYS_CALLBACK_DESCRIPTOR
    }

    fn on_transact(
        &self,
        code: TransactionCode,
        reader: &mut Parcel,
        _reply: &mut Parcel,
    ) -> rsbinder::Result<()> {
        // Only root (sysdaemon) may invoke our internal subscriber callback.
        if rsbinder::get_calling_uid() != 0 {
            return Err(StatusCode::PermissionDenied);
        }
        let Some(hub) = HUB.get() else {
            return Ok(());
        };
        match code {
            SYS_CB_ON_SNAPSHOT => {
                let _proto = reader.read_i32().unwrap_or(0);
                let pkg: String = reader.read().unwrap_or_default();
                let pid = reader.read_i32().unwrap_or(0);
                let uid = reader.read_i32().unwrap_or(0);
                let _fps = reader.read_i32().unwrap_or(0);
                let _ts = reader.read_i64().unwrap_or(0);
                let status: String = reader.read().unwrap_or_default();
                let rr: String = reader.read().unwrap_or_default();
                let mut cache = hub.sys_cache.lock().unwrap_or_else(|e| e.into_inner());
                cache.game_pkg = pkg;
                cache.game_pid = pid;
                cache.game_uid = uid;
                cache.system_status_raw = status;
                cache.rr_modes_json = rr;
                log_debug!("binder_ipc", "received oneway snapshot from {SYS_SERVICE_NAME}");
                Ok(())
            }
            SYS_CB_ON_GAME_INFO_CHANGED => {
                let pkg: String = reader.read().unwrap_or_default();
                let pid = reader.read_i32().unwrap_or(0);
                let uid = reader.read_i32().unwrap_or(0);
                let mut cache = hub.sys_cache.lock().unwrap_or_else(|e| e.into_inner());
                cache.game_pkg = pkg;
                cache.game_pid = pid;
                cache.game_uid = uid;
                Ok(())
            }
            SYS_CB_ON_FPS_UPDATED => Ok(()),
            SYS_CB_ON_SYSTEM_STATUS_CHANGED => {
                let status: String = reader.read().unwrap_or_default();
                let mut cache = hub.sys_cache.lock().unwrap_or_else(|e| e.into_inner());
                cache.system_status_raw = status;
                Ok(())
            }
            SYS_CB_ON_RR_MODES_CHANGED => {
                let rr: String = reader.read().unwrap_or_default();
                let mut cache = hub.sys_cache.lock().unwrap_or_else(|e| e.into_inner());
                cache.rr_modes_json = rr;
                Ok(())
            }
            _ => Err(StatusCode::UnknownTransaction),
        }
    }

    fn on_dump(&self, _writer: &mut dyn std::io::Write, _args: &[String]) -> rsbinder::Result<()> {
        Ok(())
    }
}

struct SysDaemonDeathRecipient;

impl DeathRecipient for SysDaemonDeathRecipient {
    fn binder_died(&self, _who: &WIBinder) {
        log_warn!("binder_ipc", "{SYS_SERVICE_NAME} died; triggering reconnect");
        if let Some((lock, cvar)) = SYS_RECONNECT.get() {
            let mut needs = lock.lock().unwrap_or_else(|e| e.into_inner());
            *needs = true;
            cvar.notify_all();
        }
    }
}

fn run_sysdaemon_subscriber() {
    let gate = SYS_RECONNECT.get_or_init(|| (Mutex::new(true), Condvar::new()));
    let cb_stub = Binder::new(SysSubscriberCallbackStub);
    let cb_binder = Interface::as_binder(&cb_stub);
    if let Some(hub) = HUB.get() {
        *hub._sys_cb_binder.lock().unwrap_or_else(|e| e.into_inner()) = Some(cb_binder.clone());
    }

    let death = Arc::new(SysDaemonDeathRecipient);
    let mut backoff_ms = 500u64;

    loop {
        {
            let mut needs = gate.0.lock().unwrap_or_else(|e| e.into_inner());
            while !*needs {
                needs = gate.1.wait(needs).unwrap_or_else(|e| e.into_inner());
            }
        }

        let subscribed = if let Some(sys_binder) = rsbinder::hub::check_service(SYS_SERVICE_NAME) {
            let _ = sys_binder.link_to_death_arc(&death);
            if let Some(proxy) = sys_binder.as_proxy() {
                if let Ok(mut data) = proxy.prepare_transact(true) {
                    let _ = data.write(&cb_binder);
                    let _ = data.write_i32(0); // wantFpsStream = false
                    match proxy.submit_transact(SYS_TX_REGISTER_CALLBACK, &data, 0) {
                        Ok(Some(mut reply)) => reply.read_i32().ok() == Some(0),
                        _ => false,
                    }
                } else {
                    false
                }
            } else {
                false
            }
        } else {
            false
        };

        if subscribed {
            log_info!("binder_ipc", "subscribed oneway to {SYS_SERVICE_NAME}");
            backoff_ms = 500;
            let mut needs = gate.0.lock().unwrap_or_else(|e| e.into_inner());
            *needs = false;
        } else {
            thread::sleep(Duration::from_millis(backoff_ms));
            backoff_ms = (backoff_ms * 2).min(5_000);
        }
    }
}

fn register_client(hub: &IpcHub, cb: SIBinder) {
    let recipient = Arc::new(CallbackDeathRecipient);
    let _ = cb.link_to_death_arc(&recipient);

    let snap = {
        let mut clients = hub.clients.lock().unwrap_or_else(|e| e.into_inner());
        if !clients.iter().any(|c| c.binder == cb) {
            clients.push(ClientEntry {
                binder: cb.clone(),
                _death: recipient,
            });
            log_info!("binder_ipc", "client registered (total={})", clients.len());
        }
        hub.snapshot.lock().unwrap_or_else(|e| e.into_inner()).clone()
    };

    let _ = hub.tx.try_send(DispatchEvent::SnapshotTo { target: cb, snap });
}

fn unregister_client(hub: &IpcHub, cb: &SIBinder) {
    let mut clients = hub.clients.lock().unwrap_or_else(|e| e.into_inner());
    let before = clients.len();
    clients.retain(|c| c.binder != *cb);
    if clients.len() != before {
        log_info!(
            "binder_ipc",
            "client unregistered (remaining={})",
            clients.len()
        );
    }
}

fn handle_rpc_set_profile(mode: i32) -> bool {
    if !(0..=3).contains(&mode) {
        return false;
    }
    if mode == 1 {
        let mut lite_override: Option<bool> = None;
        if let Ok(content) = crate::fileops::read_string_result(crate::core::GAME_INFO) {
            if let Some((pkg, _, _)) = crate::profile::parse_gameinfo(&content) {
                let mut opts = crate::core::GameConfig::default();
                if crate::profile::load_game_config_for_pkg(&pkg, &mut opts) {
                    let v = opts.field_as_str(&opts.perf_lite_mode);
                    if v.eq_ignore_ascii_case("true") || v == "1" {
                        lite_override = Some(true);
                    } else if v.eq_ignore_ascii_case("false") || v == "0" {
                        lite_override = Some(false);
                    }
                }
            }
        }
        let lite = lite_override.unwrap_or_else(|| archconfig::load().cpu_limit);
        crate::sysprop::set("sys.azenith.litemode", if lite { "1" } else { "0" });
    }
    let line = format!("{mode}\n");
    let _ = crate::io::write2file(PROFILE_MODE, false, false, &line);
    notify_profile_changed(mode);
    let mode_str = mode.to_string();
    crate::profiles_bin::run_detached(&[&mode_str]);
    match mode {
        1 => notify("Performance Profile", "System is now at Powerful state", false, 0, None),
        2 => notify("Balanced Profile", "System is now at Optimal state", false, 0, None),
        3 => notify("ECO Mode", "System is now at Endurance state", false, 0, None),
        _ => {}
    }
    true
}

fn handle_rpc_set_auto_mode(mode: i32) -> bool {
    let normalized = if mode != 0 { 1 } else { 0 };
    let line = format!("{normalized}\n");
    let ok = crate::io::write2file(DAEMON_MODES, false, false, &line) == 0;
    notify_auto_mode_changed(normalized);
    ok
}

fn handle_rpc_write_cmd(path: &str, cmd: &str) -> bool {
    let trimmed = cmd.trim();
    if trimmed.is_empty() {
        return false;
    }
    let payload = format!("{trimmed}\n");
    let tmp = format!("{path}.rpc.tmp");
    if fs::write(&tmp, &payload).is_ok() {
        let _ = fs::set_permissions(&tmp, fs::Permissions::from_mode(0o644));
        if fs::rename(&tmp, path).is_ok() {
            return true;
        }
        let _ = fs::remove_file(&tmp);
    }
    fs::write(path, &payload).is_ok()
}

fn touch_trigger_file(path: &str) -> bool {
    if let Ok(bytes) = fs::read(path) {
        let tmp = format!("{path}.reload.tmp");
        if fs::write(&tmp, &bytes).is_ok() {
            let _ = fs::set_permissions(&tmp, fs::Permissions::from_mode(0o644));
            if fs::rename(&tmp, path).is_ok() {
                return true;
            }
            let _ = fs::remove_file(&tmp);
        }
    }
    false
}

fn handle_rpc_get_daemon_info_json() -> String {
    let module_installed = std::path::Path::new(MODULE_DIR).exists();
    let prop_raw = fs::read_to_string(crate::core::MODULE_PROP).unwrap_or_default();
    let mut module_version = String::new();
    let mut module_version_code: i32 = -1;
    for line in prop_raw.lines() {
        if let Some(v) = line.strip_prefix("version=") {
            module_version = v.trim().to_string();
        } else if let Some(vc) = line.strip_prefix("versionCode=") {
            module_version_code = vc.trim().parse::<i32>().unwrap_or(-1);
        }
    }
    let selinux_enforcing: i32 = match fs::read_to_string("/sys/fs/selinux/enforce") {
        Ok(s) => match s.trim() {
            "1" => 1,
            "0" => 0,
            _ => -1,
        },
        Err(_) => -1,
    };
    let update_apk_available = std::path::Path::new(UPDATE_APK_PATH).exists();
    let module_update_pending = std::path::Path::new(UPDATE_PENDING_PATH).exists();

    serde_json::json!({
        "pid": std::process::id(),
        "moduleInstalled": module_installed,
        "moduleVersion": module_version,
        "moduleVersionCode": module_version_code,
        "selinuxEnforcing": selinux_enforcing,
        "updateApkAvailable": update_apk_available,
        "moduleUpdatePendingReboot": module_update_pending,
    })
    .to_string()
}

fn handle_rpc_ensure_manager_permissions() -> bool {
    // Run asynchronously so the Binder thread never stalls on package/appops commands.
    let _ = thread::Builder::new()
        .name("az-perm-grant".into())
        .spawn(|| {
            let pkg = "zx.azenith";
            let appops_grants: &[(&str, &str)] = &[
                ("SYSTEM_ALERT_WINDOW", "allow"),
                ("GET_USAGE_STATS", "allow"),
                ("RUN_IN_BACKGROUND", "allow"),
                ("android:query_all_packages", "allow"),
                ("query_all_packages", "allow"),
                ("android:get_installed_apps", "allow"),
                ("GET_INSTALLED_APPS", "allow"),
                ("10022", "allow"),
            ];
            for (op, mode) in appops_grants {
                let _ = crate::shell::run_tool("appops", &["set", pkg, op, mode]);
            }
            let pm_grants: &[&str] = &[
                "android.permission.QUERY_ALL_PACKAGES",
                "com.android.permission.GET_INSTALLED_APPS",
                "android.permission.BLUETOOTH_CONNECT",
            ];
            for perm in pm_grants {
                let _ = crate::shell::run_tool("pm", &["grant", pkg, perm]);
            }
            let _ = crate::shell::run_tool(
                "cmd",
                &["notification", "allow_listener", MEDIA_LISTENER_COMPONENT],
            );
        });
    true
}

fn handle_rpc_read_config_json() -> String {
    if !std::path::Path::new(archconfig::CONFIG_PATH).exists() {
        crate::startup::migrate_props_to_json_once();
    }
    if let Ok(raw) = fs::read_to_string(archconfig::CONFIG_PATH) {
        if !raw.trim().is_empty() {
            return raw;
        }
    }
    serde_json::to_string_pretty(&archconfig::load()).unwrap_or_else(|_| "{}".to_string())
}

fn handle_rpc_set_config_value(key: &str, val: &str) -> bool {
    if key.trim().is_empty() {
        return false;
    }
    if !std::path::Path::new(archconfig::CONFIG_PATH).exists() {
        crate::startup::migrate_props_to_json_once();
    }
    let mut set_err: Option<String> = None;
    let res = archconfig::update(|cfg| {
        if let Err(e) = cfg.set_key(key, val) {
            set_err = Some(e);
        }
    });
    if let Some(err) = set_err {
        log_warn!("binder_ipc", "setConfigValue({key}) rejected: {err}");
        return false;
    }
    res.is_ok()
}

fn handle_rpc_set_config_many_json(updates_json: &str) -> bool {
    let Ok(serde_json::Value::Object(map)) = serde_json::from_str::<serde_json::Value>(updates_json)
    else {
        return false;
    };
    if map.is_empty() {
        return true;
    }
    if !std::path::Path::new(archconfig::CONFIG_PATH).exists() {
        crate::startup::migrate_props_to_json_once();
    }
    let mut any_err = false;
    let res = archconfig::update(|cfg| {
        for (k, v) in &map {
            let val_str = match v {
                serde_json::Value::String(s) => s.clone(),
                serde_json::Value::Bool(b) => b.to_string(),
                serde_json::Value::Number(n) => n.to_string(),
                _ => continue,
            };
            if let Err(e) = cfg.set_key(k, &val_str) {
                log_warn!("binder_ipc", "setConfigMany({k}) rejected: {e}");
                any_err = true;
            }
        }
    });
    res.is_ok() && !any_err
}

fn handle_rpc_read_applist_json() -> String {
    fs::read_to_string(crate::core::GAMELIST).unwrap_or_default()
}

fn write_applist_bytes(bytes: &[u8]) -> bool {
    let dest = std::path::Path::new(crate::core::GAMELIST);
    if let Some(parent) = dest.parent() {
        let _ = fs::create_dir_all(parent);
    }
    if archconfig::write_atomic_in_dir(dest, bytes, 0o644).is_err() {
        return false;
    }
    archconfig::mirror_to_app_api(std::path::Path::new(crate::core::GAMELIST_APP), bytes);
    true
}

fn handle_rpc_write_applist_json(json: &str) -> bool {
    let Ok(serde_json::Value::Object(_)) = serde_json::from_str::<serde_json::Value>(json) else {
        return false;
    };
    write_applist_bytes(json.as_bytes())
}

fn handle_rpc_upsert_applist_entry(pkg: &str, entry_json: &str) -> bool {
    let pkg_trimmed = pkg.trim();
    if pkg_trimmed.is_empty() || pkg_trimmed.contains('/') || pkg_trimmed.contains('\0') {
        return false;
    }
    let Ok(entry_val) = serde_json::from_str::<serde_json::Value>(entry_json) else {
        return false;
    };
    if !entry_val.is_object() {
        return false;
    }
    let mut root_map = fs::read_to_string(crate::core::GAMELIST)
        .ok()
        .and_then(|s| serde_json::from_str::<serde_json::Value>(&s).ok())
        .and_then(|v| match v {
            serde_json::Value::Object(m) => Some(m),
            _ => None,
        })
        .unwrap_or_default();
    if root_map.contains_key(pkg_trimmed) {
        return true;
    }
    root_map.insert(pkg_trimmed.to_string(), entry_val);
    let Ok(encoded) = serde_json::to_string_pretty(&serde_json::Value::Object(root_map)) else {
        return false;
    };
    write_applist_bytes(encoded.as_bytes())
}

fn handle_rpc_set_prop(key: &str, val: &str) -> bool {
    let k = key.trim();
    if !(k.starts_with("persist.sys.azenith") || k.starts_with("sys.azenith")) {
        log_warn!("binder_ipc", "setProp rejected non-allowlisted key={k}");
        return false;
    }
    crate::sysprop::set(k, val)
}

fn handle_rpc_get_pending_reboot_keys() -> String {
    fs::read_to_string(REBOOT_FLAG_PATH).unwrap_or_default()
}

fn handle_rpc_set_pending_reboot_keys(keys: &str) -> bool {
    if keys.trim().is_empty() {
        match fs::remove_file(REBOOT_FLAG_PATH) {
            Ok(()) => true,
            Err(e) if e.kind() == std::io::ErrorKind::NotFound => true,
            Err(_) => false,
        }
    } else {
        let payload = if keys.ends_with('\n') {
            keys.to_string()
        } else {
            format!("{keys}\n")
        };
        archconfig::write_atomic_in_dir(
            std::path::Path::new(REBOOT_FLAG_PATH),
            payload.as_bytes(),
            0o644,
        )
        .is_ok()
    }
}

fn handle_rpc_reboot(mode: i32) -> bool {
    let _ = thread::Builder::new()
        .name("az-reboot".into())
        .spawn(move || {
            thread::sleep(Duration::from_millis(120));
            match mode {
                1 => {
                    if !crate::shell::run_tool("svc", &["power", "reboot", "recovery"]) {
                        let _ = crate::shell::run_tool("reboot", &["recovery"]);
                    }
                }
                2 => {
                    if !crate::shell::run_tool("svc", &["power", "reboot", "bootloader"]) {
                        let _ = crate::shell::run_tool("reboot", &["bootloader"]);
                    }
                }
                _ => {
                    if !crate::shell::run_tool("svc", &["power", "reboot"]) {
                        let _ = crate::shell::run_tool("reboot", &[]);
                    }
                }
            }
        });
    true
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

fn dispatch_to_clients(hub: &IpcHub, code: TransactionCode, fill: impl Fn(&mut Parcel)) {
    let targets: Vec<SIBinder> = {
        let clients = hub.clients.lock().unwrap_or_else(|e| e.into_inner());
        clients.iter().map(|c| c.binder.clone()).collect()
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
                    let _ = p.write_i32(snap.profile_mode);
                    let _ = p.write_i32(snap.auto_mode);
                    let _ = p.write(snap.record_state.as_str());
                    let _ = p.write(snap.screenrec_state.as_str());
                });
                if !ok {
                    unregister_client(hub, &target);
                } else {
                    let _ = send_oneway(&target, CB_ON_BYPASS_STATE_CHANGED, |p| {
                        let _ = p.write_i32(if snap.bypass_enabled { 1 } else { 0 });
                    });
                }
            }
            DispatchEvent::Profile(mode) => {
                dispatch_to_clients(hub, CB_ON_PROFILE_CHANGED, |p| {
                    let _ = p.write_i32(mode);
                });
            }
            DispatchEvent::AutoMode(mode) => {
                dispatch_to_clients(hub, CB_ON_AUTO_MODE_CHANGED, |p| {
                    let _ = p.write_i32(mode);
                });
            }
            DispatchEvent::RecordState(state) => {
                dispatch_to_clients(hub, CB_ON_RECORD_STATE_CHANGED, |p| {
                    let _ = p.write(state.as_str());
                });
            }
            DispatchEvent::ScreenRecState(state) => {
                dispatch_to_clients(hub, CB_ON_SCREENREC_STATE_CHANGED, |p| {
                    let _ = p.write(state.as_str());
                });
            }
            DispatchEvent::BypassState(enabled) => {
                dispatch_to_clients(hub, CB_ON_BYPASS_STATE_CHANGED, |p| {
                    let _ = p.write_i32(if enabled { 1 } else { 0 });
                });
            }
        }
    }
}

/// Start the `azenith.daemon` Binder service, `oneway` dispatcher thread, and
/// one-way subscriber to `azenith.sysdaemon`.
pub fn start() {
    if STARTED.swap(true, Ordering::SeqCst) {
        return;
    }

    let (tx, rx) = mpsc::sync_channel::<DispatchEvent>(64);
    let hub = IpcHub {
        snapshot: Mutex::new(seed_snapshot_from_disk()),
        sys_cache: Mutex::new(SysTelemetryCache::default()),
        clients: Mutex::new(Vec::new()),
        tx,
        cached_app_uid: AtomicU32::new(stat_app_uid()),
        _service_binder: Mutex::new(None),
        _sys_cb_binder: Mutex::new(None),
    };
    let _ = HUB.set(hub);

    thread::Builder::new()
        .name("az-ipc-dispatch".into())
        .spawn(move || run_dispatcher(rx))
        .ok();

    thread::Builder::new()
        .name("az-ipc-reg".into())
        .spawn(|| {
            if !crate::rbinder::init() {
                log_warn!("binder_ipc", "rbinder init failed; AIDL service disabled");
                return;
            }
            let stub = Binder::new(DaemonStub);
            let sibinder = Interface::as_binder(&stub);
            if let Some(hub) = HUB.get() {
                *hub._service_binder.lock().unwrap_or_else(|e| e.into_inner()) =
                    Some(sibinder.clone());
            }
            for attempt in 1..=10 {
                match rsbinder::hub::add_service(SERVICE_NAME, sibinder.clone()) {
                    Ok(()) => {
                        log_info!("binder_ipc", "registered ServiceManager entry '{SERVICE_NAME}'");
                        break;
                    }
                    Err(e) => {
                        log_warn!(
                            "binder_ipc",
                            "add_service('{SERVICE_NAME}') attempt {attempt}/10 failed: {e}"
                        );
                        thread::sleep(Duration::from_secs(2));
                    }
                }
            }
            // Start one-way subscription to sysdaemon after rsbinder is initialized.
            run_sysdaemon_subscriber();
        })
        .ok();
}

// ---------------- Public state-change hooks ----------------

pub fn notify_profile_changed(mode: i32) {
    let Some(hub) = HUB.get() else { return };
    {
        let mut s = hub.snapshot.lock().unwrap_or_else(|e| e.into_inner());
        if s.profile_mode == mode {
            return;
        }
        s.profile_mode = mode;
    }
    let _ = hub.tx.try_send(DispatchEvent::Profile(mode));
}

pub fn notify_auto_mode_changed(mode: i32) {
    let Some(hub) = HUB.get() else { return };
    {
        let mut s = hub.snapshot.lock().unwrap_or_else(|e| e.into_inner());
        if s.auto_mode == mode {
            return;
        }
        s.auto_mode = mode;
    }
    let _ = hub.tx.try_send(DispatchEvent::AutoMode(mode));
}

pub fn notify_record_state_changed(state: String) {
    let Some(hub) = HUB.get() else { return };
    {
        let mut s = hub.snapshot.lock().unwrap_or_else(|e| e.into_inner());
        if s.record_state == state {
            return;
        }
        s.record_state = state.clone();
    }
    let _ = hub.tx.try_send(DispatchEvent::RecordState(state));
}

pub fn notify_screenrec_state_changed(state: String) {
    let Some(hub) = HUB.get() else { return };
    {
        let mut s = hub.snapshot.lock().unwrap_or_else(|e| e.into_inner());
        if s.screenrec_state == state {
            return;
        }
        s.screenrec_state = state.clone();
    }
    let _ = hub.tx.try_send(DispatchEvent::ScreenRecState(state));
}

pub fn notify_bypass_state_changed(enabled: bool) {
    let Some(hub) = HUB.get() else { return };
    {
        let mut s = hub.snapshot.lock().unwrap_or_else(|e| e.into_inner());
        if s.bypass_enabled == enabled {
            return;
        }
        s.bypass_enabled = enabled;
    }
    let _ = hub.tx.try_send(DispatchEvent::BypassState(enabled));
}

#[allow(dead_code)]
pub fn sys_telemetry_snapshot() -> SysTelemetryCache {
    HUB.get()
        .map(|h| h.sys_cache.lock().unwrap_or_else(|e| e.into_inner()).clone())
        .unwrap_or_default()
}
