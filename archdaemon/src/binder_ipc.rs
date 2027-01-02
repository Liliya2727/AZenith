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
pub const PROTOCOL_VERSION: i32 = 6;
const APP_DATA_DIR: &str = "/data/data/zx.azenith";
const MODULE_DIR: &str = "/data/adb/modules/AZenith";
const UPDATE_APK_PATH: &str = "/data/adb/modules/AZenith/AZenith.apk";
const UPDATE_PENDING_PATH: &str = "/data/adb/modules/AZenith/update";
const REBOOT_FLAG_PATH: &str = "/data/adb/modules/AZenith/reboot";
const MEDIA_LISTENER_COMPONENT: &str =
    "zx.azenith/zx.azenith.ui.sidepanel.ZXSidePanelMediaListenerService";

const DAEMON_DESCRIPTOR: &str = "zx.azenith.ipc.IAZenithDaemon";
const SYS_CALLBACK_DESCRIPTOR: &str = "zx.azenith.ipc.IAZenithSysCallback";
const LINE_CB_ON_LINE: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION;
const LINE_CB_ON_DONE: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 1;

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
const TX_SET_BRIGHTNESS: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 22;
const TX_SET_AUTO_BRIGHTNESS: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 23;
const TX_SET_VOLUME: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 24;
const TX_SET_DND: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 25;
const TX_SET_WIFI_ENABLED: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 26;
const TX_GET_WIFI_STATE_JSON: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 27;
const TX_TRIGGER_WIFI_SCAN: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 28;
const TX_CONNECT_WIFI: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 29;
const TX_SET_BLUETOOTH_ENABLED: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 30;
const TX_TAKE_SCREENSHOT: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 31;
const TX_SET_COLOR_SCHEME: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 32;
const TX_CLEAR_BACKGROUND_APPS: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 33;
const TX_PRELAUNCH_GAME: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 34;
const TX_SET_STATUS_BAR_DISABLED: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 35;
const TX_START_MACRO_RECORD: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 36;
const TX_STOP_MACRO_RECORD: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 37;
const TX_START_MACRO_PLAY: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 38;
const TX_STOP_MACRO_PLAY: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 39;
const TX_IS_MACRO_RUNNING: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 40;
const TX_DELETE_MACRO_FILE: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 41;
const TX_GET_TWEAK_CAPABILITIES_JSON: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 42;
const TX_SET_GOVERNOR: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 43;
const TX_SET_IO_SCHEDULER: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 44;
const TX_SET_MALI_GOVERNOR: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 45;
const TX_SET_RENDERER: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 46;
const TX_SET_THERMAL_CORE: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 47;
const TX_SET_PROFILE_NOTIFICATIONS: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 48;
const TX_GET_THERMAL_LIVE_SNAPSHOT: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 49;
const TX_REPLAY_THERMAL_LOG: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 50;
const TX_EXPORT_THERMAL_LOG: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 51;
const TX_RESET_THERMAL_STATE: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 52;
const TX_LIST_FPS_SESSIONS_JSON: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 53;
const TX_READ_FPS_SESSION_FILE: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 54;
const TX_DELETE_FPS_SESSION: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 55;
const TX_INSTALL_UPDATE_APK: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 56;
const TX_COLLECT_LOGS: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 57;
const TX_GET_WALLPAPER_SIGNATURE: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 58;
const TX_COPY_WALLPAPER_TO_CACHE: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 59;
const TX_RUN_BYPASS_RESTORE: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 60;
const TX_LIST_BYPASS_PATHS: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 61;
const TX_RUN_BYPASS_CHECK: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 62;
const TX_READ_SYSFS_FILE: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 63;
const TX_REGISTER_FLOATING_DISPLAY_BINDER: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 64;
const TX_GET_FLOATING_DISPLAY_BINDER: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 65;
const TX_STOP_FLOATING_DISPLAY: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 66;
const TX_RERUN_DAEMON: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 67;
const TX_UNINSTALL_MODULE: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 68;
const TX_GET_BLUETOOTH_MANAGER_DUMP: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 69;
const TX_SET_GESTURE_LOCK: TransactionCode = rsbinder::FIRST_CALL_TRANSACTION + 70;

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

struct MacroProcState {
    child: Option<std::process::Child>,
    stop_path: Option<String>,
    out_path: Option<String>,
    status_path: Option<String>,
}

struct FloatingDisplayState {
    binder: Option<SIBinder>,
    child: Option<std::process::Child>,
}

struct IpcHub {
    snapshot: Mutex<DaemonSnapshot>,
    sys_cache: Mutex<SysTelemetryCache>,
    clients: Mutex<Vec<ClientEntry>>,
    tx: SyncSender<DispatchEvent>,
    cached_app_uid: AtomicU32,
    macro_record: Mutex<MacroProcState>,
    macro_play: Mutex<MacroProcState>,
    floating: Mutex<FloatingDisplayState>,
    floating_ready: Condvar,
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
            TX_SET_BRIGHTNESS => {
                let fraction: f32 = reader.read()?;
                let ok = crate::cli::set_display_brightness(fraction);
                reply.write(&Status::ok())?;
                reply.write_i32(if ok { 1 } else { 0 })?;
                Ok(())
            }
            TX_SET_AUTO_BRIGHTNESS => {
                let enabled = reader.read_i32()? != 0;
                let ok = handle_rpc_set_auto_brightness(enabled);
                reply.write(&Status::ok())?;
                reply.write_i32(if ok { 1 } else { 0 })?;
                Ok(())
            }
            TX_SET_VOLUME => {
                let stream = reader.read_i32()?;
                let index = reader.read_i32()?;
                let ok = handle_rpc_set_volume(stream, index);
                reply.write(&Status::ok())?;
                reply.write_i32(if ok { 1 } else { 0 })?;
                Ok(())
            }
            TX_SET_DND => {
                let mode: String = reader.read()?;
                let ok = handle_rpc_set_dnd(&mode);
                reply.write(&Status::ok())?;
                reply.write_i32(if ok { 1 } else { 0 })?;
                Ok(())
            }
            TX_SET_WIFI_ENABLED => {
                let enabled = reader.read_i32()? != 0;
                let ok = handle_rpc_set_wifi_enabled(enabled);
                reply.write(&Status::ok())?;
                reply.write_i32(if ok { 1 } else { 0 })?;
                Ok(())
            }
            TX_GET_WIFI_STATE_JSON => {
                let raw = handle_rpc_get_wifi_state_json();
                reply.write(&Status::ok())?;
                reply.write(raw.as_str())?;
                Ok(())
            }
            TX_TRIGGER_WIFI_SCAN => {
                let ok = crate::shell::run_tool("cmd", &["wifi", "start-scan"]);
                reply.write(&Status::ok())?;
                reply.write_i32(if ok { 1 } else { 0 })?;
                Ok(())
            }
            TX_CONNECT_WIFI => {
                let ssid: String = reader.read()?;
                let is_secured = reader.read_i32()? != 0;
                let network_id = reader.read_i32()?;
                let ok = handle_rpc_connect_wifi(&ssid, is_secured, network_id);
                reply.write(&Status::ok())?;
                reply.write_i32(if ok { 1 } else { 0 })?;
                Ok(())
            }
            TX_SET_BLUETOOTH_ENABLED => {
                let enabled = reader.read_i32()? != 0;
                let ok = handle_rpc_set_bluetooth_enabled(enabled);
                reply.write(&Status::ok())?;
                reply.write_i32(if ok { 1 } else { 0 })?;
                Ok(())
            }
            TX_TAKE_SCREENSHOT => {
                let out_path: String = reader.read()?;
                let ok = handle_rpc_take_screenshot(&out_path);
                reply.write(&Status::ok())?;
                reply.write_i32(if ok { 1 } else { 0 })?;
                Ok(())
            }
            TX_SET_COLOR_SCHEME => {
                let enabled = reader.read_i32()? != 0;
                let r: f32 = reader.read()?;
                let g: f32 = reader.read()?;
                let b: f32 = reader.read()?;
                let sat: f32 = reader.read()?;
                let ok = handle_rpc_set_color_scheme(enabled, r, g, b, sat);
                reply.write(&Status::ok())?;
                reply.write_i32(if ok { 1 } else { 0 })?;
                Ok(())
            }
            TX_CLEAR_BACKGROUND_APPS => {
                let ok = handle_rpc_clear_background_apps();
                reply.write(&Status::ok())?;
                reply.write_i32(if ok { 1 } else { 0 })?;
                Ok(())
            }
            TX_PRELAUNCH_GAME => {
                let pkg: String = reader.read()?;
                let ok = handle_rpc_prelaunch_game(&pkg);
                reply.write(&Status::ok())?;
                reply.write_i32(if ok { 1 } else { 0 })?;
                Ok(())
            }
            TX_SET_STATUS_BAR_DISABLED => {
                let disabled = reader.read_i32()? != 0;
                let auto_restore_ms = reader.read_i32()?;
                let ok = handle_rpc_set_status_bar_disabled(disabled, auto_restore_ms);
                reply.write(&Status::ok())?;
                reply.write_i32(if ok { 1 } else { 0 })?;
                Ok(())
            }
            TX_START_MACRO_RECORD => {
                let out_path: String = reader.read()?;
                let status_path: String = reader.read()?;
                let stop_path: String = reader.read()?;
                let ok = handle_rpc_start_macro_record(hub, &out_path, &status_path, &stop_path);
                reply.write(&Status::ok())?;
                reply.write_i32(if ok { 1 } else { 0 })?;
                Ok(())
            }
            TX_STOP_MACRO_RECORD => {
                let cancel = reader.read_i32()? != 0;
                let ok = handle_rpc_stop_macro_record(hub, cancel);
                reply.write(&Status::ok())?;
                reply.write_i32(if ok { 1 } else { 0 })?;
                Ok(())
            }
            TX_START_MACRO_PLAY => {
                let file_path: String = reader.read()?;
                let speed: f32 = reader.read()?;
                let loop_mode = reader.read_i32()? != 0;
                let stop_path: String = reader.read()?;
                let ok = handle_rpc_start_macro_play(hub, &file_path, speed, loop_mode, &stop_path);
                reply.write(&Status::ok())?;
                reply.write_i32(if ok { 1 } else { 0 })?;
                Ok(())
            }
            TX_STOP_MACRO_PLAY => {
                let ok = handle_rpc_stop_macro_play(hub);
                reply.write(&Status::ok())?;
                reply.write_i32(if ok { 1 } else { 0 })?;
                Ok(())
            }
            TX_IS_MACRO_RUNNING => {
                let is_record = reader.read_i32()? != 0;
                let running = handle_rpc_is_macro_running(hub, is_record);
                reply.write(&Status::ok())?;
                reply.write_i32(if running { 1 } else { 0 })?;
                Ok(())
            }
            TX_DELETE_MACRO_FILE => {
                let path: String = reader.read()?;
                let ok = handle_rpc_delete_macro_file(&path);
                reply.write(&Status::ok())?;
                reply.write_i32(if ok { 1 } else { 0 })?;
                Ok(())
            }
            TX_GET_TWEAK_CAPABILITIES_JSON => {
                let raw = handle_rpc_get_tweak_capabilities_json();
                reply.write(&Status::ok())?;
                reply.write(raw.as_str())?;
                Ok(())
            }
            TX_SET_GOVERNOR => {
                let gov: String = reader.read()?;
                let ok = handle_rpc_run_self(&["--set-governor", gov.trim()]);
                reply.write(&Status::ok())?;
                reply.write_i32(if ok { 1 } else { 0 })?;
                Ok(())
            }
            TX_SET_IO_SCHEDULER => {
                let sched: String = reader.read()?;
                let ok = handle_rpc_run_self(&["--set-io-scheduler", sched.trim()]);
                reply.write(&Status::ok())?;
                reply.write_i32(if ok { 1 } else { 0 })?;
                Ok(())
            }
            TX_SET_MALI_GOVERNOR => {
                let gov: String = reader.read()?;
                let ok = handle_rpc_run_self(&["--set-mali-governor", gov.trim()]);
                reply.write(&Status::ok())?;
                reply.write_i32(if ok { 1 } else { 0 })?;
                Ok(())
            }
            TX_SET_RENDERER => {
                let renderer: String = reader.read()?;
                let ok = handle_rpc_run_self(&["--set-render", renderer.trim()]);
                reply.write(&Status::ok())?;
                reply.write_i32(if ok { 1 } else { 0 })?;
                Ok(())
            }
            TX_SET_THERMAL_CORE => {
                let enabled = reader.read_i32()? != 0;
                let ok = handle_rpc_run_self(&["--set-thermalcore", if enabled { "1" } else { "0" }]);
                reply.write(&Status::ok())?;
                reply.write_i32(if ok { 1 } else { 0 })?;
                Ok(())
            }
            TX_SET_PROFILE_NOTIFICATIONS => {
                let enabled = reader.read_i32()? != 0;
                let flag = if enabled { "-sn" } else { "-hn" };
                let ok = handle_rpc_run_self(&[flag]);
                reply.write(&Status::ok())?;
                reply.write_i32(if ok { 1 } else { 0 })?;
                Ok(())
            }
            TX_GET_THERMAL_LIVE_SNAPSHOT => {
                let max_lines = reader.read_i32()?.clamp(1, 200) as usize;
                let raw = handle_rpc_get_thermal_live_snapshot(max_lines);
                reply.write(&Status::ok())?;
                reply.write(raw.as_str())?;
                Ok(())
            }
            TX_REPLAY_THERMAL_LOG => {
                let raw = handle_rpc_replay_thermal_log();
                reply.write(&Status::ok())?;
                reply.write(raw.as_str())?;
                Ok(())
            }
            TX_EXPORT_THERMAL_LOG => {
                let dest: String = reader.read()?;
                let ok = handle_rpc_export_thermal_log(&dest);
                reply.write(&Status::ok())?;
                reply.write_i32(if ok { 1 } else { 0 })?;
                Ok(())
            }
            TX_RESET_THERMAL_STATE => {
                let target = reader.read_i32()?;
                let restart = reader.read_i32()? != 0;
                let ok = handle_rpc_reset_thermal_state(target, restart);
                reply.write(&Status::ok())?;
                reply.write_i32(if ok { 1 } else { 0 })?;
                Ok(())
            }
            TX_LIST_FPS_SESSIONS_JSON => {
                let raw = handle_rpc_list_fps_sessions_json();
                reply.write(&Status::ok())?;
                reply.write(raw.as_str())?;
                Ok(())
            }
            TX_READ_FPS_SESSION_FILE => {
                let file_base: String = reader.read()?;
                let is_csv = reader.read_i32()? != 0;
                let raw = handle_rpc_read_fps_session_file(&file_base, is_csv);
                reply.write(&Status::ok())?;
                reply.write(raw.as_str())?;
                Ok(())
            }
            TX_DELETE_FPS_SESSION => {
                let file_base: String = reader.read()?;
                let ok = handle_rpc_delete_fps_session(&file_base);
                reply.write(&Status::ok())?;
                reply.write_i32(if ok { 1 } else { 0 })?;
                Ok(())
            }
            TX_INSTALL_UPDATE_APK => {
                let msg = handle_rpc_install_update_apk();
                reply.write(&Status::ok())?;
                reply.write(msg.as_str())?;
                Ok(())
            }
            TX_COLLECT_LOGS => {
                let target_path: String = reader.read()?;
                let device_name: String = reader.read()?;
                let chipset_name: String = reader.read()?;
                let app_version: String = reader.read()?;
                let save_to_downloads = reader.read_i32()? != 0;
                let caller_uid = rsbinder::get_calling_uid();
                let ok = handle_rpc_collect_logs(
                    &target_path,
                    &device_name,
                    &chipset_name,
                    &app_version,
                    save_to_downloads,
                    caller_uid,
                );
                reply.write(&Status::ok())?;
                reply.write_i32(if ok { 1 } else { 0 })?;
                Ok(())
            }
            TX_GET_WALLPAPER_SIGNATURE => {
                let candidates: String = reader.read()?;
                let sig = handle_rpc_get_wallpaper_signature(&candidates);
                reply.write(&Status::ok())?;
                reply.write(sig.as_str())?;
                Ok(())
            }
            TX_COPY_WALLPAPER_TO_CACHE => {
                let src: String = reader.read()?;
                let dest: String = reader.read()?;
                let ok = handle_rpc_copy_wallpaper_to_cache(&src, &dest);
                reply.write(&Status::ok())?;
                reply.write_i32(if ok { 1 } else { 0 })?;
                Ok(())
            }
            TX_RUN_BYPASS_RESTORE => {
                let out = handle_rpc_capture_self(&["-rp"]);
                reply.write(&Status::ok())?;
                reply.write(out.as_str())?;
                Ok(())
            }
            TX_LIST_BYPASS_PATHS => {
                let out = handle_rpc_capture_self(&["-bpl"]);
                reply.write(&Status::ok())?;
                reply.write(out.as_str())?;
                Ok(())
            }
            TX_RUN_BYPASS_CHECK => {
                let flag_arg: String = reader.read()?;
                let node_arg: String = reader.read()?;
                let cb: SIBinder = reader.read()?;
                let ok = handle_rpc_run_bypass_check(&flag_arg, &node_arg, cb);
                reply.write(&Status::ok())?;
                reply.write_i32(if ok { 1 } else { 0 })?;
                Ok(())
            }
            TX_READ_SYSFS_FILE => {
                let path: String = reader.read()?;
                let content = handle_rpc_read_sysfs_file(&path);
                reply.write(&Status::ok())?;
                reply.write(content.as_str())?;
                Ok(())
            }
            TX_REGISTER_FLOATING_DISPLAY_BINDER => {
                if rsbinder::get_calling_uid() != 0 {
                    return Err(StatusCode::PermissionDenied);
                }
                let binder: SIBinder = reader.read()?;
                handle_rpc_register_floating_display(hub, binder);
                reply.write(&Status::ok())?;
                reply.write_i32(1)?;
                Ok(())
            }
            TX_GET_FLOATING_DISPLAY_BINDER => {
                let binder = handle_rpc_get_floating_display(hub);
                reply.write(&Status::ok())?;
                reply.write(&binder)?;
                Ok(())
            }
            TX_STOP_FLOATING_DISPLAY => {
                handle_rpc_stop_floating_display(hub);
                reply.write(&Status::ok())?;
                reply.write_i32(1)?;
                Ok(())
            }
            TX_RERUN_DAEMON => {
                let ok = handle_rpc_rerun_daemon();
                reply.write(&Status::ok())?;
                reply.write_i32(if ok { 1 } else { 0 })?;
                Ok(())
            }
            TX_UNINSTALL_MODULE => {
                let ok = handle_rpc_uninstall_module();
                reply.write(&Status::ok())?;
                reply.write_i32(if ok { 1 } else { 0 })?;
                Ok(())
            }
            TX_GET_BLUETOOTH_MANAGER_DUMP => {
                let dump = crate::shell::capture_tool("dumpsys", &["bluetooth_manager"])
                    .unwrap_or_default();
                reply.write(&Status::ok())?;
                reply.write(dump.as_str())?;
                Ok(())
            }
            TX_SET_GESTURE_LOCK => {
                let enabled = reader.read_i32()? != 0;
                let ok = crate::profile::set_gesture_lock_setting(enabled);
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
    let root_manager = if std::path::Path::new("/data/adb/ksu").exists() {
        "KernelSU"
    } else if std::path::Path::new("/data/adb/magisk").exists() {
        "Magisk"
    } else if std::path::Path::new("/data/adb/ap").exists() {
        "APatch"
    } else {
        "Superuser"
    };
    let full_mode = fs::read_to_string("/data/adb/.config/AZenith/debug/FullMode")
        .map(|s| {
            let t = s.trim();
            !t.is_empty() && t != "0"
        })
        .unwrap_or(false);

    serde_json::json!({
        "pid": std::process::id(),
        "moduleInstalled": module_installed,
        "moduleVersion": module_version,
        "moduleVersionCode": module_version_code,
        "selinuxEnforcing": selinux_enforcing,
        "updateApkAvailable": update_apk_available,
        "moduleUpdatePendingReboot": module_update_pending,
        "rootManager": root_manager,
        "fullMode": full_mode,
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
                    let _ = crate::shell::run_tool("/system/bin/input", &["keyevent", "26"]);
                    if !crate::shell::run_tool("svc", &["power", "reboot", "recovery"]) {
                        let _ = crate::shell::run_tool("reboot", &["recovery"]);
                    }
                }
                2 => {
                    if !crate::shell::run_tool("svc", &["power", "reboot", "bootloader"]) {
                        let _ = crate::shell::run_tool("reboot", &["bootloader"]);
                    }
                }
                3 => {
                    let _ = crate::shell::run_tool("killall", &["system_server"]);
                }
                4 => {
                    if !crate::shell::run_tool("svc", &["power", "reboot", "edl"]) {
                        let _ = crate::shell::run_tool("reboot", &["edl"]);
                    }
                }
                5 => {
                    if !crate::shell::run_tool("svc", &["power", "reboot", "fastboot"]) {
                        let _ = crate::shell::run_tool("reboot", &["fastboot"]);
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

fn handle_rpc_set_auto_brightness(enabled: bool) -> bool {
    let val = if enabled { "1" } else { "0" };
    crate::shell::run_tool(
        "settings",
        &["put", "--user", "current", "system", "screen_brightness_mode", val],
    )
}

fn handle_rpc_set_volume(stream: i32, index: i32) -> bool {
    if !(0..=15).contains(&stream) || !(0..=200).contains(&index) {
        return false;
    }
    let s = stream.to_string();
    let i = index.to_string();
    if crate::shell::run_tool("cmd", &["media_session", "volume", "--stream", &s, "--set", &i]) {
        return true;
    }
    crate::shell::run_tool("media", &["volume", "--stream", &s, "--set", &i])
}

fn handle_rpc_set_dnd(mode: &str) -> bool {
    let clean = match mode.trim() {
        "priority" => "priority",
        "off" => "off",
        "alarms" => "alarms",
        "none" => "none",
        _ => return false,
    };
    let ok = crate::rbinder::shell_command("notification", &["set_dnd", clean])
        || crate::shell::run_tool("cmd", &["notification", "set_dnd", clean]);
    if ok {
        crate::profile::note_session_dnd_toggle(clean != "off");
    }
    ok
}

fn handle_rpc_set_wifi_enabled(enabled: bool) -> bool {
    let arg = if enabled { "enable" } else { "disable" };
    crate::shell::run_tool("svc", &["wifi", arg])
}

fn handle_rpc_get_wifi_state_json() -> String {
    let networks = crate::shell::capture_tool("cmd", &["wifi", "list-networks"]).unwrap_or_default();
    let status = crate::shell::capture_tool("cmd", &["wifi", "status"]).unwrap_or_default();
    let scan = crate::shell::capture_tool("cmd", &["wifi", "list-scan-results"]).unwrap_or_default();
    let wpa_scan = if scan.lines().count() <= 1 {
        crate::shell::capture_tool("wpa_cli", &["-i", "wlan0", "scan_results"]).unwrap_or_default()
    } else {
        String::new()
    };
    serde_json::json!({
        "networks": networks,
        "status": status,
        "scan": scan,
        "wpaScan": wpa_scan,
    })
    .to_string()
}

fn extract_xml_string_tag(block: &str, name: &str) -> Option<String> {
    let needle = format!("name=\"{name}\">");
    let start = block.find(&needle)? + needle.len();
    let end = block[start..].find("</string>")?;
    let raw = block[start..start + end].trim();
    let unquoted = raw.trim_matches('"');
    let unescaped = unquoted
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&apos;", "'");
    Some(unescaped)
}

fn read_saved_wifi_cred(target_ssid: &str) -> Option<(String, Option<String>)> {
    const PATHS: &[&str] = &[
        "/data/misc/apexdata/com.android.wifi/WifiConfigStore.xml",
        "/data/misc/wifi/WifiConfigStore.xml",
    ];
    for path in PATHS {
        let Ok(xml) = fs::read_to_string(path) else {
            continue;
        };
        for chunk in xml.split("<WifiConfiguration>").skip(1) {
            let block = chunk.split("</WifiConfiguration>").next().unwrap_or("");
            let Some(ssid) = extract_xml_string_tag(block, "SSID") else {
                continue;
            };
            if ssid != target_ssid {
                continue;
            }
            let psk = extract_xml_string_tag(block, "PreSharedKey").filter(|s| !s.is_empty());
            let cfg_key = extract_xml_string_tag(block, "ConfigKey")
                .unwrap_or_default()
                .to_ascii_uppercase();
            let security = if cfg_key.ends_with("SAE") {
                "wpa3"
            } else if cfg_key.ends_with("OWE") {
                "owe"
            } else if cfg_key.ends_with("NONE") {
                "open"
            } else {
                "wpa2"
            };
            return Some((security.to_string(), psk));
        }
    }
    None
}

fn handle_rpc_connect_wifi(ssid: &str, is_secured: bool, network_id: i32) -> bool {
    let target = ssid.trim();
    if target.is_empty() || target.contains('\0') {
        return false;
    }
    let target_owned = target.to_string();
    let _ = thread::Builder::new()
        .name("az-wifi-conn".into())
        .spawn(move || {
            if let Some((sec, psk)) = read_saved_wifi_cred(&target_owned) {
                if sec == "open" || sec == "owe" {
                    let _ = crate::shell::run_tool("cmd", &["wifi", "connect-network", &target_owned, &sec]);
                    return;
                }
                if let Some(pass) = psk {
                    let _ = crate::shell::run_tool(
                        "cmd",
                        &["wifi", "connect-network", &target_owned, &sec, &pass],
                    );
                    return;
                }
            }
            if !is_secured {
                let _ = crate::shell::run_tool("cmd", &["wifi", "connect-network", &target_owned, "open"]);
            } else if network_id >= 0 {
                let id_str = network_id.to_string();
                let _ = crate::shell::run_tool("wpa_cli", &["-i", "wlan0", "enable_network", &id_str]);
                let _ = crate::shell::run_tool("wpa_cli", &["-i", "wlan0", "select_network", &id_str]);
            }
        });
    true
}

fn handle_rpc_set_bluetooth_enabled(enabled: bool) -> bool {
    let arg = if enabled { "enable" } else { "disable" };
    crate::shell::run_tool("svc", &["bluetooth", arg])
}

fn handle_rpc_take_screenshot(out_path: &str) -> bool {
    let p = out_path.trim();
    if p.contains("..") || p.contains('\0') || !p.starts_with("/sdcard/Pictures/Screenshots/") {
        return false;
    }
    if let Some(parent) = std::path::Path::new(p).parent() {
        let _ = fs::create_dir_all(parent);
    }
    if crate::shell::run_tool("screencap", &["-p", p]) {
        return true;
    }
    crate::shell::run_tool("input", &["keyevent", "120"])
}

fn handle_rpc_set_color_scheme(enabled: bool, r: f32, g: f32, b: f32, sat: f32) -> bool {
    let sat_clamped = sat.clamp(0.0, 2.0);
    let sat_str = format!("{sat_clamped:.3}");
    let ok_matrix = if !enabled {
        crate::shell::run_tool("service", &["call", "SurfaceFlinger", "1015", "i32", "0"])
    } else {
        let rs = format!("{:.4}", r.clamp(0.0, 2.0));
        let gs = format!("{:.4}", g.clamp(0.0, 2.0));
        let bs = format!("{:.4}", b.clamp(0.0, 2.0));
        crate::shell::run_tool(
            "service",
            &[
                "call", "SurfaceFlinger", "1015", "i32", "1",
                "f", &rs, "f", "0", "f", "0", "f", "0",
                "f", "0", "f", &gs, "f", "0", "f", "0",
                "f", "0", "f", "0", "f", &bs, "f", "0",
                "f", "0", "f", "0", "f", "0", "f", "1",
            ],
        )
    };
    let ok_sat = crate::shell::run_tool(
        "service",
        &["call", "SurfaceFlinger", "1022", "f", &sat_str],
    );
    ok_matrix && ok_sat
}

fn handle_rpc_clear_background_apps() -> bool {
    crate::profiles_bin::utils::apps::clear_background_apps();
    true
}

fn handle_rpc_prelaunch_game(pkg: &str) -> bool {
    let p = pkg.trim();
    if p.is_empty() || p.contains('/') || p.contains('\0') {
        return false;
    }
    crate::cli::handle_prelaunch(3, &["sys.azenith-service", "--prelaunch", p]) == 0
}

fn handle_rpc_set_status_bar_disabled(disabled: bool, auto_restore_ms: i32) -> bool {
    if !disabled {
        return crate::shell::run_tool("cmd", &["statusbar", "send-disable-flag", "none"]);
    }
    let ok = crate::shell::run_tool(
        "cmd",
        &[
            "statusbar",
            "send-disable-flag",
            "notification-icons",
            "system-icons",
            "clock",
            "notification-alerts",
        ],
    );
    if ok && auto_restore_ms > 0 {
        let clamped_ms = (auto_restore_ms as u64).min(15_000);
        let _ = thread::Builder::new()
            .name("az-sb-restore".into())
            .spawn(move || {
                thread::sleep(Duration::from_millis(clamped_ms));
                let _ = crate::shell::run_tool("cmd", &["statusbar", "send-disable-flag", "none"]);
            });
    }
    ok
}

fn is_allowed_macro_path(path: &str) -> bool {
    let p = path.trim();
    if p.is_empty() || p.contains("..") || p.contains('\0') {
        return false;
    }
    p.starts_with("/data/data/zx.azenith/") || p.starts_with("/data/user/0/zx.azenith/")
}

fn reap_macro_child(state: &mut MacroProcState) -> bool {
    if let Some(child) = state.child.as_mut() {
        match child.try_wait() {
            Ok(Some(_)) => {
                state.child = None;
                if let Some(ref out_p) = state.out_path {
                    let _ = fs::set_permissions(out_p, fs::Permissions::from_mode(0o644));
                }
                if let Some(ref st_p) = state.status_path {
                    let _ = fs::set_permissions(st_p, fs::Permissions::from_mode(0o644));
                }
                false
            }
            Ok(None) => true,
            Err(_) => {
                state.child = None;
                false
            }
        }
    } else {
        false
    }
}

fn handle_rpc_start_macro_record(
    hub: &IpcHub,
    out_path: &str,
    status_path: &str,
    stop_path: &str,
) -> bool {
    if !is_allowed_macro_path(out_path)
        || !is_allowed_macro_path(status_path)
        || !is_allowed_macro_path(stop_path)
    {
        return false;
    }
    let _ = fs::remove_file(out_path);
    let _ = fs::remove_file(status_path);
    let _ = fs::remove_file(stop_path);
    let exe = std::env::current_exe()
        .unwrap_or_else(|_| std::path::PathBuf::from("/data/adb/modules/AZenith/system/bin/sys.azenith-service"));
    let mut guard = hub.macro_record.lock().unwrap_or_else(|e| e.into_inner());
    if let Some(mut prev) = guard.child.take() {
        let _ = prev.kill();
        let _ = prev.wait();
    }
    match std::process::Command::new(exe)
        .args(["--touchrec", "record", out_path, status_path, stop_path])
        .stdin(std::process::Stdio::null())
        .stdout(std::process::Stdio::null())
        .stderr(std::process::Stdio::null())
        .spawn()
    {
        Ok(child) => {
            guard.child = Some(child);
            guard.out_path = Some(out_path.to_string());
            guard.status_path = Some(status_path.to_string());
            guard.stop_path = Some(stop_path.to_string());
            true
        }
        Err(e) => {
            log_warn!("binder_ipc", "startMacroRecord spawn failed: {e}");
            false
        }
    }
}

fn handle_rpc_stop_macro_record(hub: &IpcHub, cancel: bool) -> bool {
    let mut guard = hub.macro_record.lock().unwrap_or_else(|e| e.into_inner());
    if let Some(ref stop_p) = guard.stop_path {
        let _ = fs::write(stop_p, b"1");
    }
    if cancel {
        if let Some(mut child) = guard.child.take() {
            let _ = child.kill();
            let _ = child.wait();
        }
        if let Some(p) = guard.stop_path.take() {
            let _ = fs::remove_file(p);
        }
        if let Some(p) = guard.status_path.take() {
            let _ = fs::remove_file(p);
        }
        if let Some(p) = guard.out_path.take() {
            let _ = fs::remove_file(p);
        }
    }
    true
}

fn handle_rpc_start_macro_play(
    hub: &IpcHub,
    file_path: &str,
    speed: f32,
    loop_mode: bool,
    stop_path: &str,
) -> bool {
    if !is_allowed_macro_path(file_path) || !is_allowed_macro_path(stop_path) {
        return false;
    }
    let _ = fs::remove_file(stop_path);
    let exe = std::env::current_exe()
        .unwrap_or_else(|_| std::path::PathBuf::from("/data/adb/modules/AZenith/system/bin/sys.azenith-service"));
    let speed_str = format!("{:.2}", speed.clamp(0.25, 4.0));
    let loop_arg = if loop_mode { "0" } else { "1" };
    let mut guard = hub.macro_play.lock().unwrap_or_else(|e| e.into_inner());
    if let Some(mut prev) = guard.child.take() {
        let _ = prev.kill();
        let _ = prev.wait();
    }
    match std::process::Command::new(exe)
        .args(["--touchrec", "play", file_path, &speed_str, loop_arg, stop_path])
        .stdin(std::process::Stdio::null())
        .stdout(std::process::Stdio::null())
        .stderr(std::process::Stdio::null())
        .spawn()
    {
        Ok(child) => {
            guard.child = Some(child);
            guard.stop_path = Some(stop_path.to_string());
            guard.out_path = None;
            guard.status_path = None;
            true
        }
        Err(e) => {
            log_warn!("binder_ipc", "startMacroPlay spawn failed: {e}");
            false
        }
    }
}

fn handle_rpc_stop_macro_play(hub: &IpcHub) -> bool {
    let mut guard = hub.macro_play.lock().unwrap_or_else(|e| e.into_inner());
    if let Some(ref stop_p) = guard.stop_path {
        let _ = fs::write(stop_p, b"1");
    }
    if let Some(mut child) = guard.child.take() {
        let stop_p = guard.stop_path.take();
        // Give --touchrec play up to 350ms to emit clean MT slot + BTN_TOUCH=0 release.
        let _ = thread::Builder::new()
            .name("az-macro-stop".into())
            .spawn(move || {
                for _ in 0..14 {
                    if let Ok(Some(_)) = child.try_wait() {
                        break;
                    }
                    thread::sleep(Duration::from_millis(25));
                }
                let _ = child.kill();
                let _ = child.wait();
                if let Some(p) = stop_p {
                    let _ = fs::remove_file(p);
                }
            });
    } else if let Some(p) = guard.stop_path.take() {
        let _ = fs::remove_file(p);
    }
    true
}

fn handle_rpc_is_macro_running(hub: &IpcHub, is_record: bool) -> bool {
    let mut guard = if is_record {
        hub.macro_record.lock().unwrap_or_else(|e| e.into_inner())
    } else {
        hub.macro_play.lock().unwrap_or_else(|e| e.into_inner())
    };
    reap_macro_child(&mut guard)
}

fn handle_rpc_delete_macro_file(path: &str) -> bool {
    if !is_allowed_macro_path(path) {
        return false;
    }
    match fs::remove_file(path) {
        Ok(()) => true,
        Err(e) if e.kind() == std::io::ErrorKind::NotFound => true,
        Err(_) => false,
    }
}

const THERMAL_DECISION_LOG_PATH: &str = "/data/adb/.config/AZenith/debug/thermal-decisions.jsonl";
const THERMAL_LEARNING_DAT_PATH: &str = "/data/adb/.config/AZenith/debug/learning.dat";
const THERMAL_BANDIT_DAT_PATH: &str = "/data/adb/.config/AZenith/debug/bandit.dat";
const FRAMERATEDATA_DIR: &str = "/data/adb/.config/AZenith/frameratedata";

fn self_exe_path() -> std::path::PathBuf {
    std::env::current_exe().unwrap_or_else(|_| {
        std::path::PathBuf::from("/data/adb/modules/AZenith/system/bin/sys.azenith-service")
    })
}

fn handle_rpc_run_self(args: &[&str]) -> bool {
    if args.iter().any(|a| a.is_empty() || a.contains('\0')) {
        return false;
    }
    std::process::Command::new(self_exe_path())
        .args(args)
        .stdin(std::process::Stdio::null())
        .stdout(std::process::Stdio::null())
        .stderr(std::process::Stdio::null())
        .status()
        .map(|s| s.success())
        .unwrap_or(false)
}

fn handle_rpc_get_tweak_capabilities_json() -> String {
    let cpu_govs: Vec<String> = fs::read_to_string(
        "/sys/devices/system/cpu/cpu0/cpufreq/scaling_available_governors",
    )
    .map(|s| s.split_whitespace().map(|w| w.to_string()).collect())
    .unwrap_or_default();

    let mut io_scheds: Vec<String> = Vec::new();
    for blk in ["sda", "mmcblk0", "nvme0n1", "vda", "dm-0"] {
        let p = format!("/sys/block/{blk}/queue/scheduler");
        if let Ok(raw) = fs::read_to_string(&p) {
            io_scheds = raw
                .split_whitespace()
                .map(|w| w.trim_matches(|c| c == '[' || c == ']').to_string())
                .filter(|w| !w.is_empty())
                .collect();
            if !io_scheds.is_empty() {
                break;
            }
        }
    }

    let has_mali = std::process::Command::new(self_exe_path())
        .arg("--check-mali-path")
        .stdin(std::process::Stdio::null())
        .output()
        .map(|o| String::from_utf8_lossy(&o.stdout).trim() == "true")
        .unwrap_or(false);
    let mut mali_govs: Vec<String> = Vec::new();
    if has_mali {
        if let Ok(entries) = fs::read_dir("/sys/class/devfreq") {
            for entry in entries.flatten() {
                let name = entry.file_name().to_string_lossy().to_lowercase();
                if name.ends_with(".mali") {
                    let p = entry.path().join("available_governors");
                    if let Ok(raw) = fs::read_to_string(p) {
                        mali_govs = raw
                            .split_whitespace()
                            .filter(|w| !w.to_ascii_lowercase().starts_with("apu"))
                            .map(|w| w.to_string())
                            .collect();
                        break;
                    }
                }
            }
        }
    }

    serde_json::json!({
        "cpuGovernors": cpu_govs,
        "ioSchedulers": io_scheds,
        "hasMaliGpu": has_mali,
        "maliGovernors": mali_govs,
    })
    .to_string()
}

fn find_thermal_run_pid() -> String {
    let Ok(entries) = fs::read_dir("/proc") else {
        return String::new();
    };
    for entry in entries.flatten() {
        let name = entry.file_name();
        let pid_str = name.to_string_lossy();
        if !pid_str.bytes().all(|b| b.is_ascii_digit()) {
            continue;
        }
        let cmd_path = entry.path().join("cmdline");
        if let Ok(bytes) = fs::read(cmd_path) {
            let cmd = String::from_utf8_lossy(&bytes).replace('\0', " ");
            if (cmd.contains("az-thermalcore") || cmd.contains("sys.azenith-service"))
                && cmd.contains(" --thermal-run")
            {
                return pid_str.to_string();
            }
        }
    }
    String::new()
}

fn handle_rpc_get_thermal_live_snapshot(max_lines: usize) -> String {
    let pid = find_thermal_run_pid();
    let mut out = format!("PID:{pid}\n");
    if let Ok(raw) = fs::read_to_string(THERMAL_DECISION_LOG_PATH) {
        let lines: Vec<&str> = raw.lines().collect();
        let start = lines.len().saturating_sub(max_lines);
        for line in &lines[start..] {
            out.push_str(line);
            out.push('\n');
        }
    }
    out
}

fn handle_rpc_replay_thermal_log() -> String {
    let output = std::process::Command::new(self_exe_path())
        .args(["--thermal-replay", THERMAL_DECISION_LOG_PATH])
        .stdin(std::process::Stdio::null())
        .output();
    match output {
        Ok(o) => {
            let mut s = String::from_utf8_lossy(&o.stdout).to_string();
            let err = String::from_utf8_lossy(&o.stderr);
            if !err.trim().is_empty() {
                if !s.is_empty() && !s.ends_with('\n') {
                    s.push('\n');
                }
                s.push_str(&err);
            }
            s
        }
        Err(_) => String::new(),
    }
}

fn handle_rpc_export_thermal_log(dest_path: &str) -> bool {
    let p = dest_path.trim();
    if p.contains("..")
        || p.contains('\0')
        || !(p.starts_with("/data/data/zx.azenith/cache/")
            || p.starts_with("/data/user/0/zx.azenith/cache/"))
    {
        return false;
    }
    let Ok(bytes) = fs::read(THERMAL_DECISION_LOG_PATH) else {
        return false;
    };
    if fs::write(p, &bytes).is_err() {
        return false;
    }
    let _ = fs::set_permissions(p, fs::Permissions::from_mode(0o644));
    true
}

fn handle_rpc_reset_thermal_state(target: i32, restart_if_running: bool) -> bool {
    let path = match target {
        0 => THERMAL_LEARNING_DAT_PATH,
        1 => THERMAL_BANDIT_DAT_PATH,
        _ => return false,
    };
    if restart_if_running {
        let _ = handle_rpc_run_self(&["--set-thermalcore", "0"]);
    }
    let _ = fs::remove_file(path);
    if restart_if_running {
        let _ = handle_rpc_run_self(&["--set-thermalcore", "1"]);
    }
    true
}

fn is_safe_fps_base(base: &str) -> bool {
    !base.is_empty()
        && !base.contains('/')
        && !base.contains('\\')
        && !base.contains("..")
        && !base.contains('\0')
}

fn handle_rpc_list_fps_sessions_json() -> String {
    let mut bases: Vec<String> = Vec::new();
    if let Ok(entries) = fs::read_dir(FRAMERATEDATA_DIR) {
        for entry in entries.flatten() {
            if let Ok(ft) = entry.file_type() {
                if !ft.is_file() {
                    continue;
                }
            }
            let name = entry.file_name().to_string_lossy().to_string();
            if let Some(base) = name.strip_suffix(".json") {
                if is_safe_fps_base(base) {
                    bases.push(base.to_string());
                }
            }
        }
    }
    serde_json::to_string(&bases).unwrap_or_else(|_| "[]".to_string())
}

fn handle_rpc_read_fps_session_file(file_base: &str, is_csv: bool) -> String {
    if !is_safe_fps_base(file_base) {
        return String::new();
    }
    let ext = if is_csv { "csv" } else { "json" };
    let path = format!("{FRAMERATEDATA_DIR}/{file_base}.{ext}");
    fs::read_to_string(path).unwrap_or_default()
}

fn handle_rpc_delete_fps_session(file_base: &str) -> bool {
    if !is_safe_fps_base(file_base) {
        return false;
    }
    let json_ok = fs::remove_file(format!("{FRAMERATEDATA_DIR}/{file_base}.json")).is_ok();
    let csv_path = format!("{FRAMERATEDATA_DIR}/{file_base}.csv");
    let csv_ok = if std::path::Path::new(&csv_path).exists() {
        fs::remove_file(csv_path).is_ok()
    } else {
        true
    };
    json_ok || csv_ok
}

fn handle_rpc_install_update_apk() -> String {
    const TMP_APK: &str = "/data/local/tmp/AZenith_tmp.apk";
    if !std::path::Path::new(UPDATE_APK_PATH).exists() {
        return "Update APK not found".to_string();
    }
    if let Err(e) = fs::copy(UPDATE_APK_PATH, TMP_APK) {
        return format!("Copy failed: {e}");
    }
    let _ = fs::set_permissions(TMP_APK, fs::Permissions::from_mode(0o644));
    thread::sleep(Duration::from_secs(2));
    let res = crate::shell::capture_tool_both("pm", &["install", "-r", TMP_APK]);
    let _ = fs::remove_file(TMP_APK);
    if res.exit_code == 0 {
        "OK".to_string()
    } else {
        let combined = res.output.trim().to_string();
        if combined.is_empty() {
            "Install failed".to_string()
        } else {
            combined
        }
    }
}

fn is_allowed_cache_path(path: &str) -> bool {
    let p = path.trim();
    if p.is_empty() || p.contains("..") || p.contains('\0') {
        return false;
    }
    p.starts_with("/data/data/zx.azenith/cache/")
        || p.starts_with("/data/user/0/zx.azenith/cache/")
}

fn is_allowed_wallpaper_src(path: &str) -> bool {
    let p = path.trim();
    if p.is_empty() || p.contains("..") || p.contains('\0') {
        return false;
    }
    p.starts_with("/data/system/users/") || p.starts_with("/data/user/") || p.starts_with("/data/data/")
}

static LOG_COLLECT_LOCK: Mutex<()> = Mutex::new(());

fn handle_rpc_collect_logs(
    target_path: &str,
    device_name: &str,
    chipset_name: &str,
    app_version: &str,
    save_to_downloads: bool,
    caller_uid: u32,
) -> bool {
    let _guard = LOG_COLLECT_LOCK.lock().unwrap_or_else(|e| e.into_inner());
    let target = target_path.trim();
    if target.is_empty() || target.contains("..") || target.contains('\0') {
        return false;
    }
    let allowed = if save_to_downloads {
        target.starts_with("/storage/emulated/0/Download/AZenith_Logs_")
            && target.ends_with(".tar.gz")
    } else {
        is_allowed_cache_path(target) && target.ends_with(".tar.gz")
    };
    if !allowed {
        return false;
    }

    let tmp_root = std::path::Path::new("/data/local/tmp/az_logs_tmp");
    let _ = fs::remove_dir_all(tmp_root);
    let _ = fs::create_dir_all(tmp_root.join("AZenithConfig"));
    let _ = fs::create_dir_all(tmp_root.join("log"));

    let _ = crate::shell::systemv("cp -r /data/adb/.config/AZenith/* /data/local/tmp/az_logs_tmp/AZenithConfig/ 2>/dev/null");
    let _ = crate::shell::systemv("cp -r /sys/fs/pstore /data/local/tmp/az_logs_tmp/ 2>/dev/null");

    let prop_raw = fs::read_to_string(crate::core::MODULE_PROP).unwrap_or_default();
    let module_ver = prop_raw
        .lines()
        .find_map(|l| l.strip_prefix("version=").map(|v| v.trim().to_string()))
        .filter(|s| !s.is_empty())
        .unwrap_or_else(|| "Unknown".to_string());
    let kernel_info = crate::shell::capture_tool("uname", &["-r", "-m"])
        .unwrap_or_default()
        .trim()
        .to_string();
    let android_ver = crate::sysprop::get_or_default("ro.build.version.release", "Unknown");
    let api_level = crate::sysprop::get_or_default("ro.build.version.sdk", "Unknown");
    let fingerprint = crate::sysprop::get_or_default("ro.build.fingerprint", "Unknown");
    let selinux = crate::shell::capture_tool("getenforce", &[])
        .unwrap_or_default()
        .trim()
        .to_string();

    let mut info = format!(
        "################################################################\n\
                       AZenith Diagnostics                      \n\
################################################################\n\n\
  [Device Information]\n\
    Device Name   : {device_name}\n\
    Chipset       : {chipset_name}\n\
    Android Ver   : {android_ver} (API {api_level})\n\
    Kernel        : {kernel_info}\n\
    SELinux Status: {selinux}\n\
    Fingerprint   : {fingerprint}\n\n\
  [AZenith]\n\
    App Version   : {app_version}\n\
    Module Version: {module_ver}\n\n\
################################################################\n\n"
    );
    if let Ok(svc_log) = fs::read_to_string(crate::core::LOG_FILE) {
        info.push_str("--- START OF AZENITH SERVICE ---\n");
        info.push_str(&svc_log);
    }
    let _ = fs::write(tmp_root.join("log/AZenith.log"), info.as_bytes());

    let _ = crate::shell::systemv(
        "cat /data/adb/ksu/log/logcat.log > /data/local/tmp/az_logs_tmp/log/logcat.log 2>/dev/null; \
         cat /data/adb/ap/log/logcat.log >> /data/local/tmp/az_logs_tmp/log/logcat.log 2>/dev/null; \
         cat /data/adb/ksu/log/logcat.old.log > /data/local/tmp/az_logs_tmp/log/logcat.old.log 2>/dev/null; \
         cat /data/adb/ap/log/logcat.old.log >> /data/local/tmp/az_logs_tmp/log/logcat.old.log 2>/dev/null; \
         cat /data/adb/ksu/log/dmesg.log > /data/local/tmp/az_logs_tmp/log/dmesg.log 2>/dev/null; \
         cat /data/adb/ap/log/dmesg.log >> /data/local/tmp/az_logs_tmp/log/dmesg.log 2>/dev/null; \
         cat /data/adb/ksu/log/dmesg.old.log > /data/local/tmp/az_logs_tmp/log/dmesg.old.log 2>/dev/null; \
         cat /data/adb/ap/log/dmesg.old.log >> /data/local/tmp/az_logs_tmp/log/dmesg.old.log 2>/dev/null; \
         cat /cache/magisk.log > /data/local/tmp/az_logs_tmp/log/magisk.log 2>/dev/null; \
         cat /data/adb/magisk.log >> /data/local/tmp/az_logs_tmp/log/magisk.log 2>/dev/null; \
         cat /data/adb/apatch/log/* >> /data/local/tmp/az_logs_tmp/log/apatch.log 2>/dev/null",
    );

    let tmp_tar = "/data/local/tmp/az_logs_export.tar.gz";
    let _ = fs::remove_file(tmp_tar);
    let tar_ok = crate::shell::run_tool("tar", &["-czf", tmp_tar, "-C", "/data/local/tmp/az_logs_tmp", "."]);
    let mut final_ok = false;
    if tar_ok {
        if let Some(parent) = std::path::Path::new(target).parent() {
            let _ = fs::create_dir_all(parent);
        }
        if fs::copy(tmp_tar, target).is_ok() {
            if save_to_downloads {
                let _ = fs::set_permissions(target, fs::Permissions::from_mode(0o666));
            } else {
                let uid_str = format!("{caller_uid}:{caller_uid}");
                let _ = crate::shell::run_tool("chown", &[&uid_str, target]);
                let _ = fs::set_permissions(target, fs::Permissions::from_mode(0o600));
                let _ = crate::shell::run_tool("restorecon", &[target]);
            }
            final_ok = fs::metadata(target).map(|m| m.len() > 0).unwrap_or(false);
        }
    }
    let _ = fs::remove_dir_all(tmp_root);
    let _ = fs::remove_file(tmp_tar);
    final_ok
}

fn handle_rpc_get_wallpaper_signature(candidates_newline: &str) -> String {
    for raw in candidates_newline.lines() {
        let p = raw.trim();
        if !is_allowed_wallpaper_src(p) {
            continue;
        }
        if let Ok(meta) = fs::metadata(p) {
            if meta.is_file() {
                let mtime_ms = meta
                    .modified()
                    .ok()
                    .and_then(|t| t.duration_since(std::time::UNIX_EPOCH).ok())
                    .map(|d| d.as_millis())
                    .unwrap_or(0);
                return format!("{p}:{}:{mtime_ms}", meta.len());
            }
        }
    }
    String::new()
}

fn handle_rpc_copy_wallpaper_to_cache(src: &str, dest: &str) -> bool {
    if !is_allowed_wallpaper_src(src) || !is_allowed_cache_path(dest) {
        return false;
    }
    if fs::copy(src, dest).is_err() {
        return false;
    }
    let _ = fs::set_permissions(dest, fs::Permissions::from_mode(0o644));
    true
}

fn handle_rpc_capture_self(args: &[&str]) -> String {
    std::process::Command::new(self_exe_path())
        .args(args)
        .stdin(std::process::Stdio::null())
        .output()
        .map(|o| {
            let mut s = String::from_utf8_lossy(&o.stdout).to_string();
            let err = String::from_utf8_lossy(&o.stderr);
            if !err.trim().is_empty() {
                if !s.is_empty() && !s.ends_with('\n') {
                    s.push('\n');
                }
                s.push_str(&err);
            }
            s
        })
        .unwrap_or_default()
}

fn send_line_cb(cb: &SIBinder, code: TransactionCode, fill: impl FnOnce(&mut Parcel)) {
    let Some(proxy) = cb.as_proxy() else {
        return;
    };
    let Ok(mut data) = proxy.prepare_transact(true) else {
        return;
    };
    fill(&mut data);
    let _ = proxy.submit_transact(code, &data, FLAG_ONEWAY);
}

fn handle_rpc_run_bypass_check(flag_arg: &str, node_arg: &str, cb: SIBinder) -> bool {
    let flag = match flag_arg.trim() {
        "-cbc" => "-cbc",
        "-tb" => "-tb",
        _ => return false,
    };
    let node_owned = node_arg.trim().to_string();
    if flag == "-tb" && (node_owned.is_empty() || node_owned.contains('\0')) {
        return false;
    }
    let _ = thread::Builder::new()
        .name("az-bypass-chk".into())
        .spawn(move || {
            use std::io::{BufRead, BufReader};
            let mut cmd = std::process::Command::new(self_exe_path());
            cmd.arg(flag);
            if flag == "-tb" {
                cmd.arg(&node_owned);
            }
            cmd.stdin(std::process::Stdio::null())
                .stdout(std::process::Stdio::piped())
                .stderr(std::process::Stdio::piped());
            let Ok(mut child) = cmd.spawn() else {
                send_line_cb(&cb, LINE_CB_ON_DONE, |p| {
                    let _ = p.write_i32(-1);
                });
                return;
            };
            let stderr_handle = child.stderr.take().map(|err| {
                let cb_err = cb.clone();
                thread::spawn(move || {
                    for line in BufReader::new(err).lines().map_while(Result::ok) {
                        send_line_cb(&cb_err, LINE_CB_ON_LINE, |p| {
                            let _ = p.write(line.as_str());
                        });
                    }
                })
            });
            if let Some(stdout) = child.stdout.take() {
                for line in BufReader::new(stdout).lines().map_while(Result::ok) {
                    send_line_cb(&cb, LINE_CB_ON_LINE, |p| {
                        let _ = p.write(line.as_str());
                    });
                }
            }
            if let Some(h) = stderr_handle {
                let _ = h.join();
            }
            let code = child.wait().ok().and_then(|s| s.code()).unwrap_or(-1);
            send_line_cb(&cb, LINE_CB_ON_DONE, |p| {
                let _ = p.write_i32(code);
            });
        });
    true
}

fn handle_rpc_read_sysfs_file(path: &str) -> String {
    let p = path.trim();
    if p.contains("..")
        || p.contains('\0')
        || !(p.starts_with("/sys/") || p.starts_with("/proc/"))
    {
        return String::new();
    }
    let Ok(bytes) = fs::read(p) else {
        return String::new();
    };
    let capped = if bytes.len() > 65536 {
        &bytes[..65536]
    } else {
        &bytes[..]
    };
    String::from_utf8_lossy(capped).to_string()
}

fn resolve_manager_apk_path() -> Option<String> {
    let out = crate::shell::capture_tool("pm", &["path", "zx.azenith"])?;
    for line in out.lines() {
        if let Some(p) = line.trim().strip_prefix("package:") {
            let trimmed = p.trim();
            if trimmed.ends_with(".apk") && std::path::Path::new(trimmed).exists() {
                return Some(trimmed.to_string());
            }
        }
    }
    None
}

fn handle_rpc_register_floating_display(hub: &IpcHub, binder: SIBinder) {
    let mut state = hub.floating.lock().unwrap_or_else(|e| e.into_inner());
    state.binder = Some(binder);
    hub.floating_ready.notify_all();
    log_info!("binder_ipc", "floating display helper binder registered");
}

fn handle_rpc_get_floating_display(hub: &IpcHub) -> Option<SIBinder> {
    let mut state = hub.floating.lock().unwrap_or_else(|e| e.into_inner());
    // Reap exited child if any.
    if let Some(child) = state.child.as_mut() {
        if let Ok(Some(_)) = child.try_wait() {
            state.child = None;
            state.binder = None;
        }
    }
    if let Some(ref b) = state.binder {
        if b.ping_binder().is_ok() {
            return Some(b.clone());
        }
        state.binder = None;
    }

    let apk_path = resolve_manager_apk_path()?;
    if let Some(mut prev) = state.child.take() {
        let _ = prev.kill();
        let _ = prev.wait();
    }
    let spawn_res = std::process::Command::new("/system/bin/app_process")
        .args([
            "/system/bin",
            "zx.azenith.ui.gamespace.ZXFloatingDisplayMain",
        ])
        .env("CLASSPATH", &apk_path)
        .stdin(std::process::Stdio::null())
        .stdout(std::process::Stdio::null())
        .stderr(std::process::Stdio::null())
        .spawn();
    match spawn_res {
        Ok(child) => {
            state.child = Some(child);
        }
        Err(e) => {
            log_warn!("binder_ipc", "failed to spawn ZXFloatingDisplayMain: {e}");
            return None;
        }
    }

    let deadline = std::time::Instant::now() + Duration::from_millis(4000);
    while state.binder.is_none() {
        let now = std::time::Instant::now();
        if now >= deadline {
            break;
        }
        let (guard, timeout) = hub
            .floating_ready
            .wait_timeout(state, deadline - now)
            .unwrap_or_else(|e| e.into_inner());
        state = guard;
        if timeout.timed_out() {
            break;
        }
    }
    state.binder.clone()
}

fn handle_rpc_stop_floating_display(hub: &IpcHub) {
    let mut state = hub.floating.lock().unwrap_or_else(|e| e.into_inner());
    state.binder = None;
    if let Some(mut child) = state.child.take() {
        let _ = child.kill();
        let _ = child.wait();
    }
}

fn handle_rpc_rerun_daemon() -> bool {
    let _ = thread::Builder::new()
        .name("az-rerun".into())
        .spawn(|| {
            thread::sleep(Duration::from_millis(120));
            let _ = handle_rpc_run_self(&["--rerun"]);
        });
    true
}

fn handle_rpc_uninstall_module() -> bool {
    const UNINSTALL_SH: &str = "/data/adb/modules/AZenith/uninstall.sh";
    if !std::path::Path::new(UNINSTALL_SH).exists() {
        return false;
    }
    let _ = thread::Builder::new()
        .name("az-uninstall".into())
        .spawn(|| {
            let _ = crate::shell::run_tool("sh", &[UNINSTALL_SH]);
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
        macro_record: Mutex::new(MacroProcState {
            child: None,
            stop_path: None,
            out_path: None,
            status_path: None,
        }),
        macro_play: Mutex::new(MacroProcState {
            child: None,
            stop_path: None,
            out_path: None,
            status_path: None,
        }),
        floating: Mutex::new(FloatingDisplayState {
            binder: None,
            child: None,
        }),
        floating_ready: Condvar::new(),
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
