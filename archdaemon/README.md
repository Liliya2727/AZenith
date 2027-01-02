# AZenith Service Documentation (`archdaemon`)

Complete service documentation for `archdaemon`, the Core Daemon of
AZenith for Magisk/KernelSU modules on Android.

This document describes the **Cargo (Rust) crate** under `archdaemon/` —
its binaries (`azenith-service` and standalone `preload`), build setup,
module integration, JSON configuration, runtime files, profile engine,
Standby Charge controller, in-process preloader, and FPS telemetry
recorder.

> Companion project notes: this repo also ships `sysdaemon` (app monitor
> + pure-Binder/eBPF FPS supervisor and game-session owner), `thermalcore_bin`
> (thermal control loop submodule inside `azenith-service`, formerly the
> standalone `thermalcore` crate), `profiles_bin` (profile & utility
> submodule inside `azenith-service`, formerly `binprofiles`),
> `archconfig` (shared JSON config crate), and the `manager` app (Manager
> UI, AZenith Space, and Sidepanel). Those are referenced where relevant
> but are not part of this crate.

---

## 1. Overview

`archdaemon` builds the main daemon binary
(`/data/adb/modules/AZenith/system/bin/sys.azenith-service`) launched by
the module's `service.sh`. It runs as root, daemonizes, observes the
foreground application and system state through the files published by
`sysdaemon`, and orchestrates performance profiles, per-app overrides,
Standby Charge, in-process game preloading, notifications, and FPS
telemetry recording for packages listed in
`gamelist/azenithApplist.json`.

Actual CPU/GPU/I/O sysfs profile writes and utility commands are
handled by the in-binary `profiles_bin` submodule. The thermal control
loop likewise lives in-binary as `thermalcore_bin`, reached by multicall
name (`sys.azenith-rianixiathermalcore`, `thermal-collector`) or spawned
detached via `--thermal-run`. Game-session ownership (which pid is the
active game) sits in `sysdaemon`; this daemon only consumes the
resulting `API/gameinfo` session. The `azenith-service` binary also embeds
the `vmtouch`-compatible `preload` engine both as a `preload` subcommand
and as a multicall shim (`sys.azenith-preloadbin` / `preloadbin` / `vmtouch`).

Both daemons expose pure-Rust rsbinder services: `archdaemon` serves
`azenith.daemon` (`zx.azenith.ipc.IAZenithDaemon`) and subscribes to
`sysdaemon`'s `azenith.sysdaemon` telemetry stream; see §5.1.

Persistent configuration lives in `/data/adb/.config/AZenith/config.json`
(managed via the shared `archconfig` crate and mirrored to
`/data/data/zx.azenith/API/config.json`). Live runtime state uses
non-persistent `sys.azenith.*` properties (`state`, `service`,
`litemode`). Thermalcore configuration is hardcoded in
`src/thermalcore_bin/constants.rs` (no `persist.sys.rynx.*` props).

| Capability | Detail |
|---|---|
| **Binaries** | `azenith-service` (`sys.azenith-service`) + standalone `preload` |
| **Profile modes** | `0` common/init, `1` performance, `2` balanced, `3` eco |
| **Config store** | `/data/adb/.config/AZenith/config.json` (`archconfig`, schema v1) |
| **Binder IPC** | `azenith.daemon` (`zx.azenith.ipc.IAZenithDaemon`) service + one-way subscription to `azenith.sysdaemon` telemetry |
| **Logcat tag** | `AZenith` / `AZenith_Profiles` |
| **Target** | `aarch64-linux-android`, `armv7-linux-androideabi` (Android 10+) |
| **Root required** | Yes (`getuid() == 0`) for daemon/CLI; rootless for `preload` |
| **Build tool** | `cargo ndk` (Rust edition 2024) |

---

## 2. Project layout (Cargo crate)

```
archdaemon/
├── Cargo.toml              # crate manifest: azenith-service 1.0.0, edition 2024
├── Cargo.lock
├── README.md
└── src/
    ├── main.rs             # CLI entry point, preload multicall shim, daemon dispatch
    ├── preload_bin.rs      # standalone `preload` binary entry point (host/Termux)
    ├── version.rs          # FULL_VERSION constant (CI-injected)
    ├── core.rs             # path constants, DaemonContext, enums, shared state
    ├── daemon.rs           # main_daemon() startup, binder_companion_lock_watcher, poll() loop
    ├── startup.rs          # integrity checks, companion wait, props->JSON migration
    ├── ipc.rs              # raw libc inotify watchers + debounced event handling
    ├── binder_ipc.rs       # azenith.daemon rsbinder service + sysdaemon subscriber
    ├── monitor.rs          # system_status parser, lock-free gamelist cache + applist mirror
    ├── profile.rs          # profile dispatch, manual mode, prelaunch, per-app overrides
    ├── bypass/             # Standby Charge (78 nodes, dynamic target/floor, -cbc/-tb)
    ├── cli.rs              # CLI handlers (--config-get/set, --prelaunch, --profile, ...)
    ├── config/             # rendering, refresh_rate, resolution (A12-A16), daemon state
    ├── preload/            # 11-module native vmtouch v1.4.1 engine + GamePreload
    ├── profiles_bin/       # profile application + utility commands (exec-self --profiles-run)
    ├── thermalcore_bin/    # thermal control loop + collector/simulator (multicall, --thermal-run)
    ├── recorder/           # FPS telemetry recorder (sampler, frametime, writer, retention)
    ├── gamelist.rs         # embedded app_process dex game-list scanner
    ├── screenrec.rs        # embedded screen-recorder launcher (API/screenrec_cmd)
    ├── touchrec.rs         # evdev/uinput touch recorder & player (--touchrec)
    ├── label.rs            # APK AndroidManifest/resources.arsc label resolver
    ├── rbinder.rs / codes.rs / dex.rs  # native Binder helpers + VDEX/DEX transaction codes
    └── …                   # android_ffi, fileops, io, log, module, proc, shell, sysprop, util
```

### Module map

| Crate module | Responsibility |
|---|---|
| `main` / `preload_bin` | Entry points, multicall `vmtouch`/`preloadbin` shim, rootless `preload` subcommand, CLI dispatch |
| `core` | Path/limit constants, `DaemonContext`, `ProfileMode`, `LogLevel`, `GameConfig`, `OnceLock` caches |
| `daemon` | `main_daemon()`, `binder_companion_lock_watcher` thread, deadline-driven `nix::poll` main loop, companion-death/signal shutdown (recorder finalize, screenrec stop, module.prop restore) |
| `startup` | `verify_system_integrity`, `wait_for_binder_companion`, `load_initial_config_files`, `validateprop` (`migrate_props_to_json_once`) |
| `ipc` | Raw `libc` inotify watchers on config/gamelist/module dirs and the seven `API/` files (`current_profile`, `current_modes`, `system_status`, `gameinfo`, `record_cmd`, `screenrec_cmd`, `bypass_cmd`); 100 ms/250 ms debounced reloads |
| `binder_ipc` | Exposes `azenith.daemon` (`IAZenithDaemon`, protocol v6, 71 RPCs) powering the rootless/zero-libsu Manager: profile/config/applist CRUD, system controls (brightness/volume/DND/Wi-Fi/BT/screenshot/color/status bar/gesture lock), native RAM cleaner, macros, tweaks, ThermalCore & FPS session ops, APK update, log collector, wallpaper copy, streaming bypass check, sysfs read, `ZXFloatingDisplayMain` helper lifecycle, daemon rerun/uninstall, plus 6 one-way callbacks; subscribes to `azenith.sysdaemon` with death-recipient reconnect; root/`zx.azenith` UID auth |
| `monitor` | `system_status` parsing, `get_visible_package`, lock-free `azenithApplist.json` reload + applist mirror |
| `profile` | `run_profiler` (exec-self `--profiles-run` into `profiles_bin`), Auto/Manual mode, Prelaunch, per-app overrides & restore |
| `config::rendering` | Smart renderer override (`debug.hwui.renderer`, `profiles_bin` utility `setrender`) |
| `config::refresh_rate` | Dynamic refresh rate read (`API/system_status`) and apply (`profiles_bin` utility `setrefreshrates`) |
| `config::resolution` | Android 12–16 `cmd game` / `device_config` resolution & FPS downscale, pre-apply snapshot, post-apply verify & restore |
| `config::state` | `daemon_state` persistence/restore (renderer, refresh rate, DND, cur_mode, standby target) |
| `bypass` | 78-node `BYPASS_LIST`, dynamic Standby Charge (20% floor, 2% hysteresis), write-ahead `pending_restore`, `-cbc`/`-tb` diagnostics |
| `preload` | 11-module native `vmtouch` v1.4.1 implementation (`cli`, `walker`, `fileops`, `stats`, `filters`, `dedup`, `pages`, `range`, `size`, `report`, `GamePreload`) |
| `recorder` | 1 Hz zero-fork telemetry sampler, `current_frametime` delta/histogram (`low1`/`low01`/`jank`), CSV + JSON v3 writer, retention |
| `screenrec` | Embedded `libazenith_screenrec_*.so` + dex extracted to `/data/local/tmp/azenith_screenrec/`, spawned via `app_process`, driven by `API/screenrec_cmd`, writes `API/screenrec_state`, media-scans output via `/system/bin/content` |
| `touchrec` | Evdev touchscreen recorder and uinput player (`--touchrec record\|play`) |
| `gamelist` | Embedded read-only (`0444`) `app_process` dex scanner (`--generate-game-list`, 15 s bounded timeout, auto-regenerated on boot if missing) plus `packages.list` inotify watcher to auto-add newly installed games and auto-remove uninstalled ones |
| `label` | Direct APK label resolver (`AndroidManifest.xml` + `resources.arsc`) for notifications/sidepanel |
| `cli` | Handlers for `--config-get`, `--config-set`, `--prelaunch`, `--profile`, `--log`, `--verboselog`, `--clearlogs`, `--rerun`, `--setup-access`, `--set-brightness`, `--add-rules`, etc. |
| `module` | `is_kanged`, `check_module_version` (`version::FULL_VERSION`), `runthermalcore`, module description updates |
| `log` | File (`AZenith.log`, `AZenithVerbose.log`, `AZenithPR.log`, 512 KB keep 2) + logcat (`AZenith`/`AZenith_Profiles`) |
| `sysprop` / `android_ffi` | Bionic `__system_property_get/set/foreach` + `dlsym` `__system_property_read_callback`, `liblog`, syscalls |
| `profiles_bin` | CPU/GPU/I/O/chipset profile application and zx utility flags (exec-self `--profiles-run` isolation) |
| `thermalcore_bin` | Thermal control loop + dataset collector + simulator; multicall names and `--thermal-run` child spawn, `/proc` argv pid scan |
| `io` / `fileops` / `proc` / `shell` / `util` | Atomic/locked file I/O, `setpriority`/`ioprio_set`, direct-exec tool helpers (`run_tool`/`capture_tool*`/`am_broadcast` binder-first via `rbinder::shell_command`; `systemv` retained only for the `service.sh` utility restart), signals, notifications |

---

## 3. Build

### 3.1 Prerequisites

* Rust stable toolchain with targets `aarch64-linux-android` and
  `armv7-linux-androideabi`.
* `cargo-ndk` (`cargo install cargo-ndk`) and the Android NDK.

### 3.2 Version injection

Version strings are injected at CI build time by `.github/scripts/verify.sh`.
Checked-in defaults are placeholders:

```rust
// src/version.rs
pub const FULL_VERSION: &str = "1.0.0";
```

* `FULL_VERSION` → `"<semver> (<count>-<hash>-<type>)"` matching
  `module.prop`'s `version=` line for `check_module_version()`.
* `Cargo.toml` `version` → semver from `./version`.

### 3.3 Compile

```sh
cargo ndk -t arm64-v8a -t armeabi-v7a build --release
```

Release profile (`Cargo.toml`):

```toml
[profile.release]
opt-level = "z"
lto = true
codegen-units = 1
panic = "abort"
strip = true
```

Outputs:
* `target/<triple>/release/azenith-service` — packaged as
  `/data/adb/modules/AZenith/system/bin/sys.azenith-service`.
* `target/<triple>/release/preload` — standalone host/Termux-buildable
  `vmtouch`-compatible CLI binary (uses only `std + libc`).

### 3.4 Dependencies

`archconfig` (workspace path `../archconfig`), `libc`, `nix` (`poll`,
`fs`, `time`), `glob`, `serde_json`, `serde`, `inotify`, `postcard`,
`signal-hook`, and `rsbinder` (archdaemon-side `azenith.daemon` service,
subscription to `azenith.sysdaemon`, and binder-first calls: notification
DND, package grants, AppOps, deviceidle whitelist, AMS force-stop,
`am broadcast`; codes resolved by the in-binary VDEX resolver in
`codes.rs`/`dex.rs` copied from sysdaemon, with the weak
`process_vm_readv` fallback in `main.rs` for pre-API-23 bionic stubs).
Pure Rust, zero C build phase.

---

## 4. Module integration

1. Install `azenith-service` to
   `/data/adb/modules/AZenith/system/bin/sys.azenith-service` (`chmod 755`).
2. `service.sh` launches `sys.azenith-service --run` as root; the daemon
   backgrounds itself via `libc::daemon(0, 0)`.
3. At startup, `check_module_version()` compares `version::FULL_VERSION`
   against `module.prop`'s `version=` line. On mismatch it logs fatal,
   notifies the user, sets `sys.azenith.state=stopped`, and exits `1`.

---

## 5. Startup sequence (`src/main.rs` + `src/daemon.rs`)

When launched with `-r` / `--run`:

1. `verify_system_integrity()` — single-instance `fcntl` lock on `API/.lock`,
   `dumpsys` tamper check, `GAMELIST` check, `is_kanged()`,
   `check_module_version()`.
2. `libc::daemon(0, 0)` + reacquire `API/.lock` (POSIX `fcntl` locks are not
   inherited across fork) + `SIGINT`/`SIGTERM` handlers (`EXIT_SIGNAL`).
3. `probe_game_capability()` (Android 12–16 `cmd game` support).
4. `init_daemon_context()`, `bypass::replay_pending_restore()`,
   `restore_daemon_state()`, `Recorder::recover()` (rebuilds
   incomplete JSON summaries from leftover CSVs and resets
   `record_state` to `idle`), and `screenrec::recover()`.
5. `wait_for_binder_companion()` — waits for `sysdaemon`'s
   `binder_companion.lock` (max 120 s) and spawns the
   `binder_companion_lock_watcher` thread (wakes `poll()` via pipe if
   `sysdaemon` exits).
6. `read_system_status` + `reload_gamelist_cache` (primes game cache and
   mirrors `azenithApplist.json` to app API).
7. Sets `sys.azenith.state=running`.
8. `validateprop()` (`migrate_props_to_json_once()`) and
   `load_initial_config_files()`.
9. `setup_inotify_watchers()`, `binder_ipc::start()` (publishes
   `azenith.daemon` and subscribes to `azenith.sysdaemon`), `checkstate()`,
   `is_kanged()`, `check_module_version()`, `runthermalcore()`,
   `run_profiler(0)` (initial phase), `update_module_description()`, and
   removes `/dev/.azenithSingleInstance`. (`gameinfo` is written by
   sysdaemon, not here.)
10. Enters the main `nix::poll` loop on
    `[inotify_fd, binder_companion_lock_pipe_read]` with dynamic
    deadline timeout (immediate if `need_loop`, remaining 10 s
    screen-off grace, `recorder.ms_until_next_tick()` ≤ 1000 ms while
    recording, capped at 5000 ms idle). Each tick runs `screenrec::tick()`;
    companion death, clean module update/remove, or `SIGINT`/`SIGTERM`
    finalizes the recorder, stops an active screen recording, and restores
    `module.prop` as needed before exiting. Game-session expiry is not a
    local timer: sysdaemon clears `gameinfo` (pid death, or its 30 s
    `drop_foreground` timeout) and the resulting `system_status` event
    drives the checkup that drops the profile.

### 5.1 Binder IPC (`src/binder_ipc.rs`)

- **Service**: publishes `azenith.daemon` (`zx.azenith.ipc.IAZenithDaemon`,
  **protocol v6**, **71 transactions** `TX_0..TX_70`) on the default Binder
  context (`/dev/binder` preferred over binderfs) to support the rootless /
  zero-`libsu` Manager app:
  - *Core & state*: `getProtocolVersion`, `registerCallback`,
    `unregisterCallback`, `setProfile` (posts profile notifications and syncs
    `lite_mode` on manual Performance), `setAutoMode`, `sendRecordCmd`,
    `sendScreenRecCmd`, `reloadConfig`, `reloadApplist`, `setSessionBypass`,
    `getDaemonInfoJson` (includes `rootManager` & `fullMode`),
    `ensureManagerPermissions`.
  - *Config / Applist / Props*: `readConfigJson`, `setConfigValue`,
    `setConfigManyJson`, `readApplistJson`, `writeApplistJson`,
    `upsertApplistEntry`, `setProp` (allowlisted to `persist.sys.azenith*` /
    `sys.azenith*`), `getPendingRebootKeys`, `setPendingRebootKeys`, `reboot`.
  - *System & Sidepanel controls*: `setBrightness`, `setAutoBrightness`,
    `setVolume`, `setDnd` (via Binder shell command), `setWifiEnabled`,
    `getWifiStateJson`, `triggerWifiScan`, `connectWifi`,
    `setBluetoothEnabled`, `getBluetoothManagerDump`, `takeScreenshot`,
    `setColorScheme`, `clearBackgroundApps` (in-process 3-stage cleaner),
    `prelaunchGame`, `setStatusBarDisabled`, `setGestureLock` (global
    gesture-lock setting with auto-reset on game exit).
  - *Touch Macros & Floating Display*: `startMacroRecord`, `stopMacroRecord`,
    `startMacroPlay`, `stopMacroPlay`, `isMacroRunning`, `deleteMacroFile`,
    `registerFloatingDisplayBinder`, `getFloatingDisplayBinder` (spawns
    `ZXFloatingDisplayMain`), `stopFloatingDisplay`.
  - *Tweaks, ThermalCore, FPS & Maintenance*: `getTweakCapabilitiesJson`,
    `setGovernor`, `setIoScheduler`, `setMaliGovernor`, `setRenderer`,
    `setThermalCore`, `setProfileNotifications`, `getThermalLiveSnapshot`,
    `replayThermalLog`, `exportThermalLog`, `resetThermalState`,
    `listFpsSessionsJson`, `readFpsSessionFile`, `deleteFpsSession`,
    `installUpdateApk`, `collectLogs`, `getWallpaperSignature`,
    `copyWallpaperToCache`, `runBypassRestore`, `listBypassPaths`,
    `runBypassCheck` (streams lines over one-way callback), `readSysfsFile`,
    `rerunDaemon`, `uninstallModule`.
- **Broadcasts (`src/shell.rs`)**: `am_broadcast` sends
  `FLAG_RECEIVER_FOREGROUND` (`0x01000000`) without
  `FLAG_INCLUDE_STOPPED_PACKAGES` (`0x20`), so force-stopping `zx.azenith`
  is respected instead of waking `ZenithReceiver`.
- **Callbacks**: pushes one-way `IAZenithCallback` events (`snapshot`,
  `profileChanged`, `autoModeChanged`, `recordStateChanged`,
  `screenrecStateChanged`, `bypassStateChanged`) via a dedicated non-blocking
  dispatcher thread.
- **Native DEX/Binder resolver (`src/dex.rs`, `src/rbinder.rs`)**: supports
  DEX 041 containers, Deflate-compressed JARs, and ART VDEX paths, and
  prefers `/dev/binder` over binderfs.
- **Auth**: every transaction checks `calling_uid` is root or the
  `zx.azenith` app UID.
- **Sysdaemon subscription**: connects to `azenith.sysdaemon`, registers a
  one-way `IAZenithSysCallback` (`wantFpsStream=false`), and mirrors
  snapshot/gameinfo/system_status/rr_modes events into the local cache.
  A death recipient triggers automatic reconnect with backoff if
  `sysdaemon` restarts.

---

## 6. CLI (`src/main.rs`, `src/cli.rs`, `src/preload/cli.rs`)

Usage: `sys.azenith-service [options]`

### Rootless / multicall commands

| Invocation | Effect |
|---|---|
| `preload [OPTIONS] <PATHS...>` | Run built-in `vmtouch` v1.4.1 page-cache tool (`Subcommand` mode) |
| `sys.azenith-preloadbin` / `preloadbin` / `vmtouch` | Multicall `argv[0]` shim (`StrictCompat` mode) |

Supported `preload` options: `-t` (touch), `-e` (evict), `-l` (mlock),
`-L` (mlockall), `-d` (daemon), `-w` (wait), `-P <pidfile>`, `-m <size>`,
`-p <range>`, `-f` (follow symlinks), `-F` (single fs), `-h` (count
hardlinks), `-i <pat>` (ignore), `-I <pat>` (include), `-b <file>`
(batch), `-0` (NUL delimiter), `-o kv` (key-value output), `-v`, `-q`,
`--help`/`-?`.

### Root required (daemon not required)

| Flag | Effect |
|---|---|
| `-h`, `--help` | Print usage |
| `-r`, `--run` | Start the daemon |
| `-V`, `--version` | Print `version::FULL_VERSION` |
| `-c`, `--clearlogs` | Delete `debug/AZenith*.*` and `sysmon.*`, clear notifications |
| `-hn`, `--hidenotifications` / `-sn`, `--shownotifications` | Hide or re-post current profile notification |
| `-bpl`, `--bypasspathlist` | Print all 78 Standby Charge nodes and existence status |
| `-rp`, `--restorepending` | Replay `bypasschgconfig/pending_restore` |
| `-rr`, `--rerun` | Daemonize and run `restartservice` in-process (no sub-binary) |
| `-sa`, `--setup-access` | Mirror config/applist, remove stale transient app API mirrors, `chmod` telemetry nodes, grant app permissions/whitelist, repair root-owned `shared_prefs` owner |
| `-actv`, `--appactivity` | Launch `zx.azenith/.MainActivity` |
| `--config-get <KEY>` | Read a key from `config.json` (migrates legacy props first if needed) |
| `--config-set <KEY> <VAL>` | Atomically update a key in `config.json` |
| `--generate-game-list` | Generate `gamelist/azenithApplist.json` from installed game-category apps via the embedded dump dex (first install only; skipped when an applist already exists) |
| `-aR`, `--add-rules <PKG> <RULE>` | Add a per-package FPS rule to `debug/fps_rules` (currently `noUprobe`) |
| `-sb`, `--set-brightness <0.01..1.0>` | Set display brightness now via `cmd display set-brightness` |
| `-tr`, `--touchrec <record\|play> ...` | Evdev touch recording / uinput playback (`play` accepts speed `0.25–4.0` and loop count) |
| `--set-governor` / `--set-performance-governor <GOV>`, `--set-io-scheduler <SCHED>`, `--set-mali-governor <GOV>` | Apply CPU governor / I/O scheduler / Mali governor immediately |
| `--set-thermalcore <0\|1>`, `--check-mali-path` | Start/stop thermalcore daemon, or print whether the Mali devfreq path exists |
| `--fstrim`, `--enable-dnd`, `--disable-dnd`, `--set-refresh-rates <HZ>`, `--set-render <TYPE>`, `--prefs` | Trim filesystems, toggle DND, apply refresh rate / renderer / preference tweaks now |
| `--thermal-simulate <FILE>`, `--thermal-replay <FILE>`, `--thermal-train-bandit <FILE> <OUT>`, `--thermal-collect` | Run thermal simulator on a trace, replay a decision JSONL offline, build a bandit prior from replay windows, or run the observe-only dataset collector |

### Root + running daemon required

| Flag | Effect |
|---|---|
| `-p`, `--profile <1\|2\|3>` | Apply performance / balanced / eco manually (blocked in Auto mode; `0` rejected) |
| `-pl`, `--prelaunch <PKG>` | Pre-apply profile/renderer/resolution before game launch (waits ≤ 2500 ms for daemon ack) |
| `-l`, `--log <TAG> <LVL> <MSG...>` | Write external log (level 0–4, tag `AZenith_Profiles`) |
| `-vl`, `--verboselog <TAG> <LVL> <MSG...>` | Write verbose log to `AZenithVerbose.log` |
| `-cbc`, `--checkbypasschg` | Full Standby Charge diagnostic scan |
| `-tb`, `--testbypass [--path=]<NODE>` | Single-node 10 s Standby Charge test |

---

## 7. Runtime paths (`src/core.rs`)

Config base: `/data/adb/.config/AZenith` (`<cfg>`).
App mirror base: `/data/data/zx.azenith/API` (`<app>`). Only `config.json`
and `gamelist/azenithApplist.json` are mirrored there; transient IPC state
is served over `azenith.daemon`/`azenith.sysdaemon` Binder instead, and
stale legacy mirrors are deleted by `--setup-access` (`cli.rs:565-577`).

| Path | Purpose |
|---|---|
| `<cfg>/config.json`, `<cfg>/.config.lock` | Persistent JSON config + lock (mirrored to `<app>/config.json`) |
| `<cfg>/API/.lock` | Single-instance `fcntl` lock file (also probed by `sysdaemon` & `thermalcore` for liveness) |
| `<cfg>/API/current_profile` | Active profile mode (`0`–`3`) |
| `<cfg>/API/gameinfo` | Active game session `<pkg> <pid> <uid>` or `NULL 0 0`, written by `sysdaemon` |
| `<cfg>/API/current_modes` | Auto (`1`) / Manual (`0`) mode |
| `<cfg>/API/record_cmd`, `<cfg>/API/record_state` | FPS recorder command input & state output |
| `<cfg>/API/screenrec_cmd`, `<cfg>/API/screenrec_state`, `screenrec.log` | Screen recorder command input, state output, child log |
| `<cfg>/API/bypass_cmd` | Session standby-charge override trigger watched via inotify |
| `<cfg>/API/current_fps`, `<cfg>/API/current_frametime` | FPS & frametime streams published by `sysdaemon` |
| `<cfg>/API/system_status` | Focus/system state published by `sysdaemon` (`background_apps` is no longer published or read) |
| `<cfg>/gamelist/azenithApplist.json` | Per-game config JSON (mirrored to `<app>/azenithApplist.json`) |
| `<cfg>/daemon_state` | Saved renderer, refresh rate, DND, mode, and standby target |
| `<cfg>/prelaunch` | Atomic prelaunch trigger file (unlinked by daemon as ack) |
| `<cfg>/binder_companion.lock` | Companion `sysdaemon` POSIX instance lock (legacy `java.lock` removed at sysdaemon seed) |
| `<cfg>/bypasschgconfig/pending_restore`, `last_check` | Write-ahead test restore guard & last `-cbc` scan verdicts |
| `<cfg>/frameratedata/<pkg>_<yyyyMMdd_HHmmss>.{csv,json}` | Recorded telemetry sessions |
| `<cfg>/debug/AZenith.log`, `AZenithVerbose.log`, `<cfg>/preload/AZenithPR.log` | Logs (512 KB, keep 2) |
| `/data/adb/modules/AZenith/{module.prop,update,remove}` | Module metadata & update/uninstall triggers |
| `/dev/.azenithSingleInstance` | Boot sentinel removed once daemon startup finishes |

Inotify watches `<cfg>/`, `<cfg>/gamelist/`, and `/data/adb/modules/AZenith/`
as directories (plus `/data/system/packages.list` in `gamelist.rs` for
auto-add/remove), along with individual file watches on `API/current_profile`,
`API/current_modes`, `API/system_status`, `API/gameinfo`,
`API/record_cmd`, `API/screenrec_cmd`, and `API/bypass_cmd` (deliberately
avoiding an `API/` directory watch so ~800 ms `current_fps` updates do not
wake the daemon).

---

## 8. Configuration & system properties

### 8.1 `config.json` (`archconfig`, 44 keys)

* **System**: `version`, `soc_type`, `debug_mode`, `disable_tweak`
* **Daemon**: `auto_mode`, `drop_foreground`, `profile_notifications`, `show_toast`, `force_sidepanel`
* **CPU**: `cpu_limit`, `freq_offset`
* **Governors / I/O / Mali** (12 keys): `{default,custom_default,custom_powersave,custom_performance}_{cpu_gov,io,mali_gov}`
* **Display / GPU**: `renderer`, `scheme_config`, `sfl`, `mali_sched`
* **Features**: `app_preload`, `preload_budget`, `clear_bg`, `app_priority`, `dnd`, `fstrim`, `thermalcore` (enabled by default on fresh configs)
* **Preferences**: `schedtunes`, `walttunes`, `justintime`, `disable_trace`, `kill_logd`, `disable_thermal`, `use_fpsgo`, `fpsged`
* **Standby Charge**: `standby_chg` (alias `bypass_chg`), `standby_path` (alias `bypass_path`, default `"NEED_SETUP"`)
* **Per-game (`azenithApplist.json`)**: `perf_lite_mode`, `dnd_on_gaming`, `app_priority`, `game_preload`, `refresh_rate`, `renderer`, `resolution_downscale`, `resolution_fps`, `bypass_charging`

### 8.2 Runtime system properties

| Property | Meaning |
|---|---|
| `sys.azenith.state` | `running` / `stopped` |
| `sys.azenith.service` | Daemon PID or empty |
| `sys.azenith.litemode` | `0` / `1` (read by `profiles_bin`) |
| `debug.hwui.renderer`, `ro.build.version.sdk` | Read-only system queries |

Thermalcore configuration (data path, sensor path, actuator auto-detect,
debug logging) is hardcoded in `src/thermalcore_bin/constants.rs`.
Legacy `persist.sys.rynx.*` properties are no longer read; the
cleanup/uninstall scripts remove them when present.

### 8.2.1 Thermalcore decision log & simulator

* **Decision log**: `<DEFAULT_DATA_PATH>/thermal-decisions.jsonl`
  (`/data/adb/.config/AZenith/debug/thermal-decisions.jsonl`). One JSONL
  line per controller tick, flushed per line; when the active file reaches
  `DECISION_LOG_MAX_BYTES` (4 MiB) it rotates to `thermal-decisions.jsonl.1`
  (active + one backup). Fields: `t_mono_ms`, `t_wall_s`,
  `raw_temp_deg10`, `filtered_temp_deg10`, `soc_temp_deg10`,
  `control_temp_deg10`, `base_target_temp_deg10`,
  `adaptive_target_offset_deg10`, `target_temp_deg10`,
  `adaptive_gain_scale`, `adaptive_level`, `effectiveness_score`, `mode`,
  `screen_on`, `cpu_load`, `load_variance`, `is_charging`,
  `current_now_abs`, `temp_gradient_deg10`, `pid_output`, `predict_bias`,
  `predict_bias_weight`, `predictor_confidence`, `predictor_trust`,
  `predictor_samples`, `predictor_forecast_deg10` (null until the model is
  ready), `bandit_arm`,
  `bandit_context`, `bandit_active`, `bandit_shielded`, `bandit_arm_pulls`,
  `bandit_arm_mean_reward`, `blended_intensity`, `actuator_mode`,
  `azenith_profile`.
  Temperatures are deci-degrees C (360 = 36.0°C); timestamps are monotonic
  milliseconds and epoch seconds. Logging failures disable only the logger
  and never block control. ThermalCore runs alongside the stock vendor
  thermal HAL (it no longer stops vendor thermal services), guards against
  bogus SoC zones and CPU isolation cdevs, uses a separate SoC thermal scale
  with a critical broad-CPU guard, immediately releases broad CPU cooling
  devices once pressure clears (and releases all cooling actuators on exit),
  and ties its lifecycle to the `archdaemon` lock.
* **Predictor & persistence**: direct-horizon (45 s) physics-inspired
  Huber-SGD model predicts the 45 s temperature delta directly from
  averaged recent features over `PREDICT_FORECAST_AVG_SAMPLES` samples (CPU
  load, `(T_ref - T)/100` RC cooling term, charging, `|current|/10`, applied
  mitigation intensity — no free drift bias term). Each forecast is queued
  in `pending_forecasts`; when it matures 45 s later, both the online trust
  gate (vs persistence) and strided Huber-SGD updates
  (`PREDICT_TRAIN_STRIDE_SECS` = 15 s, L2 weight decay, bounded physical
  weights) run on the true 45 s delta. Raw SoC thermal zone readings are
  slew-clamped (`SOC_TEMP_MAX_STEP_DEG10`) and EWMA-smoothed before blending
  into `control_temp`, and charging/screen state prefers `API/system_status`
  with `battery/status` and backlight sysfs fallbacks. Predictive bias
  requires confidence at least `PREDICT_MIN_BIAS_CONFIDENCE` (0.60) and
  positive online `forecast_trust` (beats persistence). Its snapshot
  (`schema_version = 2`, `weights`, `bias`, `samples_trained`, `mae_ema`) is
  stored in `learning.dat` and restored on boot; older v1 snapshots and
  corrupt profiles cleanly fall back to a fresh model.
* **Adaptive policy**: the deterministic PID remains the baseline. A bounded
  feedback layer uses mitigation outcomes (thermal gain vs CPU-load loss,
  measured on `control_temp`) to adjust three knobs with hysteresis and a
  minimum dwell: a target offset of at most ±2°C inside
  `[TARGET_TEMP_IDLE, TARGET_TEMP_CRITICAL]` (disabled in Idle/Critical), a
  discrete PID gain scale clamped to `ADAPTIVE_GAIN_MIN..MAX`, and the
  predictor bias weight clamped to `ADAPTIVE_BIAS_MIN..MAX`. Mode changes
  between Boost/Sustained also require `MODE_DWELL_TICKS`; Critical and
  screen-off Idle transitions are immediate. Missing/non-finite effectiveness
  data leaves the layer neutral.
* **Residual bandit**: a discretized-context UCB1 bandit selects one of three
  residual arms (`Conservative`, `Neutral`, `Assertive`) that only nudge the
  adaptive knobs by small bounded deltas. It starts with a neutral warmup
  (`BANDIT_MIN_OUTCOMES` reward windows) before exploring. Reward combines
  target overshoot safety, throttle perf cost and intensity oscillation over
  `BANDIT_REWARD_WINDOW_TICKS`. At `TARGET_TEMP_CRITICAL` (or an implausible
  reading) the safety shield forces `Conservative`, cancels the pending
  attribution window and disables exploration. State is persisted separately
  in `<DEFAULT_DATA_PATH>/bandit.dat` with a schema version; corrupt or
  unsupported state falls back to a fresh, neutral policy.
* **Simulator** (`--thermal-simulate FILE`): input is a JSON array of
  trace entries `{ "timestamp": <seconds>, "temperature": <deci-°C>,
  "cpu_load": <0..1> }` plus optional `load_variance`, `is_charging`,
  `current_now_abs`, `screen_on` (default `true`). Each entry replays the
  full pipeline — EWMA filter, target/mode selection, PID, predictive
  model observe/bias, mitigation effectiveness tracker and event history —
  then logs a summary (`samples`, max filtered temp, time over
  sustained/critical targets, mean/max intensity, intensity changes,
  effectiveness samples, plus one-step `pred_mae`/`persistence_mae` and
  45 s `forecast45_mae`/`persistence45_mae` in deci-°C, adaptive
  `adaptive_level_changes`, `adaptive_target_changes`,
  `mean_bias_weight`, and bandit `bandit_updates`, `bandit_mean_reward`,
  `bandit_arms`, `bandit_active_ticks`, `bandit_shielded_ticks`). Legacy
  traces with only the three required fields remain valid.
* **Offline decision replay** (`--thermal-replay FILE`): read-only evaluator
  for `thermal-decisions.jsonl`. It splits logs into contiguous monotonic
  sessions across reboots (preventing cross-reboot duration resets, forecast
  pairs, or bandit windows), accepts both pre-bandit and current
  schemas, skips malformed/incomplete lines, reports session count,
  duration, control/target ranges, mode/adaptive-level distribution, time
  over sustained/critical targets, oscillation count, and residual-bandit
  arm/window reward means. It also evaluates the logged 45 s forecast
  against the nearest actual future control temperature within the same
  session and compares it with the persistence baseline. It never writes
  `bandit.dat` and never changes the live policy.
* **Offline bandit prior** (`--thermal-train-bandit FILE OUT`): rebuilds
  contiguous bandit reward windows from the decision log, aggregates them per
  `(context, arm)`, and atomically writes a versioned `bandit.dat` to the
  explicit `OUT` path. It requires at least twice `BANDIT_MIN_OUTCOMES` valid
  windows and refuses to write when the prior is too small. It never touches
  the live `bandit.dat` unless that exact path is passed by the user.

### 8.3 Legacy property migration (`validateprop` in `src/startup.rs`)

At startup, `validateprop()` calls `migrate_props_to_json_once()`:

1. If `config.json` does not exist yet, walks bionic properties via
   `__system_property_foreach` (2-arg callback) + `dlsym`-resolved
   `__system_property_read_callback`, migrates legacy `persist.sys.azenith*`
   / `persist.sys.azenithconf.*` props and legacy files into `config.json`,
   and copies runtime state into `sys.azenith.{state,service,litemode}`.
2. Deletes all legacy `persist.sys.azenith*` and `persist.sys.rianixia.*`
   properties via `resetprop -p --delete`.

---

## 9. Profile engine, prelaunch & preload (`src/profile.rs`, `src/preload/`)

### 9.1 Profile delegation

`run_profiler(mode)` writes `API/current_profile` and delegates actual
CPU/GPU/I/O/chipset sysfs tuning to the in-binary
`profiles_bin` submodule (exec-self `--profiles-run <0|1|2|3>`). `archdaemon`
itself owns game detection, per-app overrides (lite mode, DND — via Binder
shell command and restored on game switch/exit, global gesture lock with
auto-reset on game exit, refresh rate — skipped on single-mode displays,
renderer — without overwriting global `config.json` and skipping redundant
restarts for live game PIDs, Android 12–16 `cmd game` resolution/FPS
downscale, PID `nice -20` + RT I/O priority, sidepanel broadcast), native
3-stage background RAM cleaning (`apps.rs`: invisible task force-stop
protecting `zx.azenith`/IME/launchers → `am kill-all` →
`/proc/sys/vm/compact_memory`), and state restoration (unlocking balanced
boosts, MediaTek `gpufreqv2`/Cobra/FPSGO/GED tuning, and restoring boot-time
MediaTek stock `thrm_temp_th` and DVFSRC governor).

### 9.2 Auto vs Manual mode

* **Auto mode** (`auto_mode = true` / `current_modes = 1`):
  * Active game in foreground & screen on → **Performance (`1`)**
  * Battery saver on → **Eco (`3`)**
  * Everything else → **Balanced (`2`)**
  * Screen-off grace: **10 s**. Session expiry is owned by sysdaemon:
    with `drop_foreground = true` the session (and `gameinfo`) clears
    after **30 s** out of the foreground; with it `false` the session
    is held until the session pid dies (in practice: user clears the
    game from recents). Either way this daemon drops to Balanced on
    the resulting `gameinfo`/`system_status` checkup. PID retries:
    **5 × 200 ms**.
* **Manual mode** (`auto_mode = false` / `current_modes = 0`):
  * Applies Balanced once after init, then never auto-switches profiles
    except screen-off protection: if Performance (`1`) is active when the
    screen turns off for **10 s**, drops to Balanced (`2`) and restores
    Performance (`1`) when the screen turns back on (Balanced/Eco stay
    untouched).
  * Still tracks games, applies/restores per-app overrides, triggers
    Standby Charge & Sidepanel, and supports manual `-p <1|2|3>` switches.
* **Prelaunch** (`-pl <pkg>`): pre-applies renderer, resolution, profile,
  and overrides before `am start` with a **12 s** grace window so the
  game is not force-stopped or restarted mid-launch.
* **`freq_offset` transitions**: runs
  `profiles_bin` applyfreqbalance (exec-self) only when
  `(freq_offset, screen_state, cur_mode)` changes in Balanced/Eco.

### 9.3 In-process game preloading (`src/preload/`)

When `app_preload` (or per-game `game_preload`) is enabled, entering
Performance spawns a background thread that sleeps 5 s, resolves the
APK path via `cmd package path`, targets `<apk_dir>/lib/arm64` (falling
back to the APK), caps bytes by `preload_budget` (default `500M`), and
warms the page cache using SIGBUS-safe 64 KiB `pread`
(`TouchStrategy::Pread`).

---

## 10. FPS Recorder (`src/recorder/`)

Trigger via `API/record_cmd` (`start`/`stop`, 500 ms debounce); writes
`API/record_state` (`idle` / `recording <file>`) without posting system
notifications.
Auto-stops on `GameClosed`, `PkgChanged`, or `DaemonStop`.

* **Files**: `frameratedata/<pkg>_<yyyyMMdd_HHmmss>.{csv,json}`.
* **Sampling**: zero-fork 1 Hz sysfs/proc sampler (flushed + fsynced
  every 5 rows).
* **CSV columns (16, fixed order)**:
  `t,fps,refresh_hz,ft_avg,ft_max,cpu_temp,bat_temp,gpu_freq,gpu_load,cpu_freq_l,cpu_freq_m,cpu_freq_b,cpu_load,ma,mv,bat_lvl`.
* **Frametime & histogram**: reads per-second deltas from
  `API/current_frametime` (stale > 3 s → `-1`; overflow bucket 5000 =
  ≥ 500 ms). Merges the 5001-bucket session histogram for `fps.low1`
  (≥ 100 frames), `fps.low01` (≥ 1000 frames), and `jank`
  (`> 2 × 1000 / refresh_hz`).
* **JSON summary (schema v3)**: streaming `SampleAccum` (`fps_active`,
  `temp.cpu_max`, battery `bat_start`/`bat_end`/`bat_delta`/`bat_min`/`bat_max`).
* **Retention & recovery**: sessions < 30 s are discarded; startup
  `recover()` rebuilds incomplete JSON from leftover CSVs; retention caps
  storage at **30 sessions / 20 MB** and cleans orphan `.json`/`.tmp`.

### 10.1 Screen recorder & touch recorder (`src/screenrec.rs`, `src/touchrec.rs`)

* **Screen recorder**: embedded `libazenith_screenrec_arm{64,32}.so` +
  `azenith_screenrec.dex` are extracted lazily to
  `/data/local/tmp/azenith_screenrec/` and launched via embedded
  `app_process64`/`app_process32`. `API/screenrec_cmd` accepts
  `start <width> <height> <bitrate> <fps> [audio_mode] <outPath>` and
  `stop` (250 ms debounce); state is written to `API/screenrec_state`
  (`idle`, `recording <pid> <start_ms> <path>`, `saved …`, `error …`),
  child output to `API/screenrec.log`, and finished files are sent to
  MediaStore via `/system/bin/content … scan_file`. Muxer writes are
  decoupled onto a dedicated thread with video-PTS-aligned audio timestamps
  and hardened audio shutdown handling. Mirror display uses
  `DisplayManager.createVirtualDisplay` on Android 14+ and falls back to
  `SurfaceControl.createDisplay` (retrying non-secure when `secure=true`
  returns `null` on Android ≤ 13); internal `AudioPolicy` loopback gates
  `USAGE_VOICE_COMMUNICATION` + `voiceCommunicationCaptureAllowed(true)` to
  Android 14+ (with automatic retry without it), and `createShellContext()`
  gates `AttributionSource` to API 31+ for Android 10–11 compatibility.
  `recover()` cleans up stale sessions; `shutdown()` stops on daemon exit.
* **Touch recorder**: `--touchrec record <out.json> [status] [stop_flag]`
  reads the touchscreen evdev device and trims the trailing stop tap;
  `--touchrec play <json> [speed] [loops] [stop_flag]` replays via a
  uinput virtual touchscreen with MT slot remapping, `EVIOCGMTSLOTS` stuck-slot
  healing, and hardened timing (speed clamped to 0.25–4.0, loop 0 = until
  signal/flag).

---

## 11. Standby Charge (`src/bypass/`)

78 nodes (`BYPASS_LIST`) across common / MediaTek / Oplus / QCOM /
Transsion battery/charger sysfs paths.

* **Dynamic Standby (`handle_dynamic_bypass`)**: active whenever a
  tracked AZenith app is running (`gamestart.is_some()`) and the screen
  is effectively on (respecting the 10 s screen-off grace), independent
  of the active performance profile (respects temporary session overrides,
  per-app `bypass_charging` overrides, and falls back to global
  `standby_chg`). Locks
  `target_level = max(battery, 20)` at
  session start (`STANDBY_CHARGE_FLOOR_PCT = 20`,
  `STANDBY_CHARGE_HYSTERESIS_PCT = 2`), pauses charging when
  `battery >= target` and `read_ma() > 50`, and resumes when
  `battery < 20`, `battery <= target - 2`, unplugged, or session ends.
* **Write-ahead safety guard**: before any `-cbc`/`-tb` test toggles a
  node ON, `bypasschgconfig/pending_restore` records `(name, path, off,
  orig, pid)` where `off` stores the safe pre-test `orig` value when
  readable and distinct from `on_val` (falling back to table `off_val`).
  `BypassGuard` + `SIGINT`/`SIGTERM`/`SIGHUP` handlers restore it on
  return/panic/signal and verify read-back so a node left latched at
  `on_val` keeps the pending record and fails restore; startup /
  `--restorepending` replay any leftover record.
* **Diagnostics (`-cbc` / `-tb`)**: requires plugged charger and
  baseline ≥ 100 mA. A node passes when current stays < 50 mA for 3
  consecutive 500 ms samples after a 2 s settle window without
  discharging, and recovers ≥ `max(100, baseline / 4)` within 5 s.
  `-cbc` skips known latching/reboot-risk Samsung nodes (`SAM_STORE_MODE`,
  `BATT_TEST_MODE`, `BATT_SLATE_MODE`, logged as `skipped_unsafe_auto_scan`
  and still testable manually via `--testbypass <name>`), halts immediately
  on `RestoreFailed` / `NoRecovery` (`aborted_restore_failed`), ranks
  passing nodes by `(steady%, restore%)`, writes verdicts to
  `bypasschgconfig/last_check`, and never mutates `config.json`.

---

## 12. Logging

* Tag: `AZenith` (and `AZenith_Profiles` for external profile logs).
* Files: `debug/AZenith.log`, `debug/AZenithVerbose.log`,
  `preload/AZenithPR.log` (512 KB rotation, keep 2).
* Levels: `debug` / `info` / `warn` / `error` / `fatal` via `log_*!`
  macros; `debug_mode` cached from `archconfig` (5 s TTL).

---

## 13. Credits & license

* Developed by @Zexshia and @rianixia (Telegram).
* Credits: @Kombat, @Kaminarich, @Rem01Gaming.
* Based on the legacy Encore Tweaks Daemon / AZenith C daemon.
* Licensed under the **Apache License, Version 2.0** — see headers in `src/`.

---

## 14. Related documents in this repo

| Document | Purpose |
|---|---|
| `../README.md` | Project overview & installation |
| `../sysdaemon/README.md` | App monitor + FPS supervisor (`sys.azenith-appmonitoring`) |
| `../DAEMONWORKFLOWS.md` | Cross-daemon interaction & IPC flows |
| `../.github/workflows/build.yml` | CI build (Cargo NDK for all Rust binaries) |
| `../.github/scripts/verify.sh` | Build-time version injection |
| `../.github/scripts/compile_zip.sh` | Module zip packaging |
