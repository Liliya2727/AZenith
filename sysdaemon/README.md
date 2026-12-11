# AZenith System Monitor Documentation (`sysdaemon`)

Complete service documentation for `sysdaemon`, the app-monitor and FPS
supervisor daemon of AZenith for Magisk/KernelSU modules on Android.

This document describes the **Cargo (Rust) service binary** under
`sysdaemon/` — its pure-Binder observation architecture, native VDEX/DEX
transaction-code resolver, FPS/frametime publisher, runtime files, and
self-tests.

> Companion project notes: this repo also ships `archdaemon` (the core
> performance daemon that consumes `app_status`, `background_apps`,
> `current_fps`, and `current_frametime`), `thermalcore` (thermal
> telemetry), `binprofiles` (`sys.azenith-profilesettings`), `archconfig`
> (shared JSON config crate), and the `manager` app (Manager UI, AZenith
> Space, and Sidepanel). Those are referenced where relevant but are not
> part of this crate.

---

## 1. Overview

`sysdaemon` is a single, self-contained daemon binary
(`/data/adb/modules/AZenith/system/bin/sys.azenith-appmonitoring`)
launched by the module's `service.sh`. It runs as root, daemonizes,
resolves Android framework Binder transaction codes natively from
`boot-framework.vdex` / `framework.jar` (zero JVM / `app_process`),
registers an `IProcessObserver` with ActivityManager, polls
`IPowerManager` / `INotificationManager` / `IBatteryPropertiesRegistrar`
/ `IDisplayManager` over Binder, reads task recents and focused root task
info, and atomically publishes `app_status`, `background_apps`, and
`rr_modes.json` (plus app mirrors under `/data/data/zx.azenith/API/`).
An idle daemon does not touch the disk.

It is **observation only**: it applies no CPU governors, kills no
background apps, and changes no refresh rates. `archdaemon` and the
manager app consume the published files to make decisions.

It also supervises the FPS client for the focused task. All sources
publish `<fps> <epoch_ms>` to `<cfg>/API/current_fps` (and mirror to
`/data/data/zx.azenith/API/current_fps`), plus cumulative per-frame
intervals to `<cfg>/API/current_frametime` for `archdaemon`'s FPS
Recorder (`low1` / `low01` / `jank`).

| Capability | Detail |
|---|---|
| **Transaction resolver** | Native `mmap` VDEX/DEX/ZIP parser (`src/dex.rs`, no `app_process`/APK) |
| **Focus tracking** | `IProcessObserver` + 1 s `getFocusedRootTaskInfo` (`getFocusedStackInfo` on API < 31) |
| **Recents** | `IActivityTaskManager.getTasks` / `IActivityManager.getRecentTasks` every 2 s |
| **FPS sources** | `uprobe` (64-bit) → `surfaceflinger` → `windowmanager` (pure Binder, no `app_process`) |
| **Logcat tag** | `daemon` (mirrored from `sysmon.log`) |
| **Target** | `aarch64-linux-android`, `armv7-linux-androideabi` (Android 10+) |
| **Root required** | Yes (`getuid() == 0`), single instance via `java.lock` |

---

## 2. Project layout (Cargo crate)

```
sysdaemon/
├── Cargo.toml              # crate manifest: azenith-appmonitoring 1.0.0, edition 2024
├── Cargo.lock
├── LICENSE                 # GNU GPL v3.0
├── README.md
├── assets/
│   ├── fps_probe.bpf.c     # eBPF uprobe source (arm64 Surface::queueBuffer ringbuf)
│   └── fps_probe.bpf.o     # prebuilt object embedded via include_bytes_aligned!
└── src/
    ├── main.rs             # root check, self-tests, daemonize, startup, recents/signal threads
    ├── dex.rs              # native mmap VDEX/DEX/CDEX & framework.jar ZIP field resolver
    ├── codes.rs            # transaction-code registry + FNV-1a hashed cache
    ├── ndk.rs              # libbinder_ndk.so dlopen wrapper + AIBinder_dump pipe reader
    ├── observer.rs         # IProcessObserver -> mpsc channel -> worker + AMS death recipient
    ├── procs.rs            # /proc process table scanner (pid, pkg, uid, oom_score_adj, main)
    ├── focused.rs          # 1 s focused root-task poll + taskId extractor + --focused test
    ├── recent.rs           # UTF-16 parcel scanner for getTasks / getRecentTasks
    ├── state.rs            # Mutex<St> state, 2 s main-death grace, atomic publish + app mirror
    ├── status.rs           # Power/Zen/Battery/Display polling + startup rr_modes.json dump
    ├── pkg.rs / label.rs   # UID -> package, APK AXML + resources.arsc label parser (libz.so)
    ├── fps.rs              # FPS supervisor, frametime histogram, uprobe/sf/wm sources
    ├── inotify.rs          # parent-dir inotify watcher for gameinfo / always-on gate
    ├── lock.rs             # java.lock POSIX fcntl record lock (shared with archdaemon)
    └── log.rs              # sysmon.log (128 KB, keep 2) + logcat mirror + panic hook
```

### Module map

| Crate module | Responsibility |
|---|---|
| `main` | Root check, CLI self-tests, stdio redirect, `daemon(0, 1)`, `API/current_modes` seed, thread orchestration |
| `dex` | Zero-JVM read-only `mmap` parser for `/system/framework/boot-framework.vdex` (DEX/CDEX) and `framework.jar` (Stored DEX) |
| `codes` | Resolves 18 base + 2 conditional `TRANSACTION_*` codes via `dex::resolve_queries`; caches under `debug/codes.<sdk>.<inc>` |
| `ndk` | `dlopen`/`dlsym` for 24 API-29-safe `libbinder_ndk.so` symbols, `parcel_words()` (10 MB cap), `dump_service()` (`AIBinder_dump`) |
| `observer` | `IProcessObserver` callbacks → `mpsc` channel → worker thread; `AIBinder_DeathRecipient` exits(1) if AMS dies |
| `procs` | `/proc` process table scan (`pid`, `pkg`, `uid`, `oom_score_adj`, `main`), `:suffix` stripping |
| `focused` | 1 s `getFocusedRootTaskInfo` / `getFocusedStackInfo` correction poll + `focused_task_id()` for `windowmanager` FPS |
| `recent` | SDK-aware `getTasks` (API 29–30 / 31–33 / 34+) and `getRecentTasks` fallback parcel scanner (max 30 tasks) |
| `state` | Central `Mutex<St>` (focus, recents, `main_pids`, 2 s `MAIN_DEATH_GRACE`, 15 min `PROC_TTL`), atomic writes + `/data/data/zx.azenith/API/` mirror |
| `status` | 500 ms Power/Zen/Battery poll, `IDisplayManagerCallback` + 5 s `getDisplayInfo` Hz scan, startup `SurfaceFlinger` dump → `rr_modes.json` |
| `pkg` / `label` | `IPackageManager.getNameForUid` (cache 512), `getApplicationLabel` (SDK < 36) with direct APK `AndroidManifest.xml` + `resources.arsc` fallback (cache 128) |
| `fps` | Event-driven gate, source supervisor, 5001-bucket 100 µs frametime accumulator, `uprobe` / `surfaceflinger` / `windowmanager` |
| `inotify` | Parent-directory `inotify` watcher (`poll` + 30 s resync, 1 s fallback poll on error, auto re-arm) |
| `lock` | POSIX `fcntl(F_SETLK/F_GETLK)` lock on `java.lock` (20 × 100 ms retries) |
| `log` | `flock`-serialized `sysmon.log` (128 KB, keep 2), logcat `daemon` mirror, panic hook, `--clearlogs` |

---

## 3. Build

### 3.1 Prerequisites

* Rust stable toolchain with targets `aarch64-linux-android` and
  `armv7-linux-androideabi`.
* `cargo-ndk` and the Android NDK.
* No external APK or `clang` is required at build time: `assets/fps_probe.bpf.o`
  is prebuilt and committed, and transaction codes are resolved natively
  by `src/dex.rs`.

### 3.2 Version injection

`Cargo.toml`'s checked-in `version = "1.0.0"` is a placeholder rewritten
at CI build time by `.github/scripts/verify.sh` to match `./version`.

### 3.3 Compile

```sh
cargo ndk -t arm64-v8a -t armeabi-v7a build --release
```

Release profile (`Cargo.toml`):

```toml
[profile.release]
opt-level = 'z'
lto = true
codegen-units = 1
panic = 'abort'
strip = true
```

Output: `target/<triple>/release/azenith-appmonitoring` — packaged by
`.github/scripts/compile_zip.sh` as
`/data/adb/modules/AZenith/system/bin/sys.azenith-appmonitoring`.

### 3.4 Dependencies

`archconfig` (`../archconfig`), `libc`, `signal-hook`, and — on 64-bit
only (`#[cfg(target_pointer_width = "64")]`) — `aya = "0.13"` for eBPF
uprobes. Dynamically opens `libbinder_ndk.so` and `libz.so` at runtime.
No async runtime and no shell forks on the observation path.

---

## 4. Startup sequence (`src/main.rs`)

1. Root check — exits if `getuid() != 0`.
2. Self-tests (`--clearlogs`, `--label`, `--recents`, `--focused`) run in
   the foreground and exit before daemonizing.
3. `redirect_stdio()` + pre-fork `lock::held_by_other()` check.
4. `libc::daemon(0, 1)` — background daemonization.
5. `lock::acquire()` — takes exclusive POSIX lock on `java.lock`.
6. `log::init()` + `log::install_panic_hook()`.
7. `fps::start()` — starts the two `inotify` gate watchers and the FPS
   supervisor thread.
8. `state::capture_previous()` (preserves last focus/Hz across restarts)
   and `ensure_current_modes()` (seeds `API/current_modes` from
   `archconfig::load().auto_mode` if missing/empty).
9. `codes::load()` — resolves transaction codes natively via `src/dex.rs`
   (or loads valid FNV-1a-verified cache).
10. Binds `activity` (AMS) and `package` (`IPackageManager`) via
    `libbinder_ndk`, links AMS death recipient.
11. Starts `observer::start()` (worker thread), recents / `cleanup_stale`
    / `pending_close` 2 s poller thread, registers `IProcessObserver`,
    spawns `SIGTERM`/`SIGINT` thread, calls
    `ABinderProcess_startThreadPool()`.
12. `status::init_status()` (dumps `rr_modes.json`, registers
    `IDisplayManagerCallback`, starts 500 ms status poller),
    `state::seed()` (`/proc` initial scan), `focused::start()` (1 s poll).
13. `ABinderProcess_joinThreadPool()` — blocks for the lifetime of the
    daemon.

---

## 5. Observation sources & published files

| Source | Binder service / mechanism | Output |
|---|---|---|
| Process lifecycle | `IProcessObserver` (`onForegroundActivitiesChanged`, `onProcessStarted`, `onProcessDied`, `onForegroundServicesChanged`) | Focus + process table |
| Screen on/off | `IPowerManager.isInteractive()` (500 ms poll + `IDisplayManagerCallback`) | `screen_awake` |
| Battery saver | `IPowerManager.isPowerSaveMode()` (500 ms poll) | `battery_saver` |
| Zen mode | `INotificationManager.getZenMode()` (500 ms poll) | `zen_mode` (`0`–`3`) |
| Battery | `IBatteryPropertiesRegistrar.getProperty()` (500 ms poll) | `battery_level`, `is_charging` |
| Refresh rate & modes | `IDisplayManager.getDisplayInfo()` (5 s + display events) + startup `AIBinder_dump("SurfaceFlinger")` | `refresh_rate`, `rr_modes.json` |
| Recents | `IActivityTaskManager.getTasks()` / `IActivityManager.getRecentTasks()` (2 s poll) | `background_apps` |
| Focused task | `IActivityTaskManager.getFocusedRootTaskInfo()` (`getFocusedStackInfo` on API < 31, 1 s poll) | Focus correction + `taskId` |
| `/proc` | Direct scan | Process table, `oom_score_adj`, initial seed |

### 5.1 `app_status`

```
focused_app <pkg> <pid> <uid>
screen_awake <0|1>
battery_saver <0|1>
zen_mode <0|1|2|3>
battery_level <0..100|-1>
is_charging <0|1>
app_name <label>
refresh_rate <Hz>
```

Published atomically to `<cfg>/app_status` and mirrored to
`/data/data/zx.azenith/API/app_status` only when content changes.

### 5.2 `background_apps`

```
<pkg> <pid> <uid>
...
```

One line per recently used user app, focused first. For unfocused apps,
only the **main** process (without `:suffix`) is published; a 2 s
`MAIN_DEATH_GRACE` keeps the last known PID briefly during renderer
restarts before dropping the entry. Focused-only recents replies on
Android 16 / OEM ROMs preserve previously tracked apps whose main PID is
still alive rather than wiping the list.

### 5.3 `rr_modes.json`

Dumped once at startup via `AIBinder_dump("SurfaceFlinger")` to
`<cfg>/rr_modes.json` and mirrored to
`/data/data/zx.azenith/API/rr_modes.json`.

---

## 6. Native transaction-code resolver (`src/dex.rs`, `src/codes.rs`)

Binder transaction numbers vary across Android releases and OEM ROMs.
`sysdaemon` resolves them **entirely in native Rust** with zero JVM or
`app_process` spawns:

1. Reads `ro.build.version.sdk` and `ro.build.version.incremental` via
   bionic `__system_property_get`.
2. Checks `<cfg>/debug/codes.<sdk>.<incremental>` against the FNV-1a
   64-bit hash of the query table (18 base + 2 conditional queries:
   `getApplicationLabel` on SDK < 36, `getFocusedStackInfo` on SDK < 31).
3. On cache miss, `dex::resolve_queries()` read-only `mmap`s
   `/system/framework/boot-framework.vdex` (scanning embedded DEX/CDEX)
   and falls back to `/system/framework/framework.jar` (scanning Stored
   `.dex` entries in the ZIP central directory), reading `static final
   int TRANSACTION_*` values directly from `class_defs` → `class_data_off`
   → `static_values_off`.
4. Persists the resolved table to `<cfg>/debug/codes.<sdk>.<incremental>`.

---

## 7. FPS supervisor & frametime publisher (`src/fps.rs`)

### 7.1 Gate & source selection

The supervisor keeps one FPS source active while the inotify-backed
`GATE` is open: `API/gameinfo` names an active game (`!= NULL 0 0`), or
`debug/fps_counter_alwayson == "true"` (case-insensitive). While closed,
both `current_fps` and `current_frametime` hold `NO_ACTIVE_GAME`.

Source pin (`debug/explicit_fps_mthd`, re-read every 5 s):

| Flag | Behaviour |
|---|---|
| missing / empty | Automatic: `uprobe` (64-bit) → `surfaceflinger` → `windowmanager` → cycles |
| `use_uprobe` / `use_ebpf` | Uprobe only (64-bit builds) |
| `use_sf` | SurfaceFlinger only |
| `use_windmanager` | WindowManager only |

`CLIENT_STARTUP_TIMEOUT = 15 s`, `RETRY_DELAY = 5 s`,
`PUBLISH_INTERVAL = 800 ms`, and a monotonic publish-gap warning triggers
if a publish stalls past `1500 ms` (30 s cooldown).

### 7.2 Sources

| Source | Mechanism | Frametime |
|---|---|---|
| `uprobe` (64-bit) | `aya` eBPF uprobe (`assets/fps_probe.bpf.o`) on `libgui.so` `Surface::queueBuffer` symbols across up to 8 PIDs of the focused app (supports both 64-bit and 32-bit mapped `libgui.so` + dynamic symbol scan); normalizes `Surface*`/`ANativeWindow*` pointers and collapses `< 1 ms` duplicates | 100 µs intervals from the busiest surface per 800 ms window |
| `surfaceflinger` | Pure-Binder `AIBinder_dump("SurfaceFlinger", ...)` every 800 ms (`--timestats -enable` / `--timestats -dump` for FPS) | Tries `--list` + `--latency [layer]` (`SfLatReducer`) first, falling back to `presentToPresent` histogram diff (`SfHistDiffer`, 1 ms bins) |
| `windowmanager` | Pure-Binder `IWindowManager.registerTaskFpsCallback(taskId, ITaskFpsCallback)` using `focused::focused_task_id()` (stale > 5 s → `0`) | **None** — publishes `none 0 0 -` every 800 ms |

### 7.3 Contracts

* `API/current_fps` (mirrored to `/data/data/zx.azenith/API/current_fps`):
  `"<fps> <epoch_ms>"` (frozen format).
* `API/current_frametime` (rewritten atomically every ~800 ms):

```
<epoch_ms> <gen> <source> <frames> <sum_us> <hist>
```

| Field | Meaning |
|---|---|
| `epoch_ms` | Wall-clock ms at publish time (stale > 3 s = dead source) |
| `gen` | Monotonic per daemon lifetime (seeded from `epoch_ms`); bumps on source start/switch/failure/gate reopen |
| `source` | `uprobe` \| `sf` \| `none` |
| `frames` / `sum_us` | Cumulative intervals / microseconds within this `gen` |
| `hist` | Sparse cumulative histogram `idx:count,…` ascending (`-` when empty); 100 µs buckets, idx `5000` = ≥ 500 ms overflow |

---

## 8. Runtime paths

Config base: `/data/adb/.config/AZenith` (`<cfg>`).
App mirror base: `/data/data/zx.azenith/API` (`<app>`).

| Path | Purpose |
|---|---|
| `<cfg>/app_status` (+ `<app>/app_status`) | Focused app + system state |
| `<cfg>/background_apps` | Recent user apps + live main PIDs |
| `<cfg>/rr_modes.json` (+ `<app>/rr_modes.json`) | Supported display refresh-rate modes |
| `<cfg>/java.lock` | Exclusive POSIX instance lock (shared with `archdaemon`) |
| `<cfg>/sysmon.log` (+ `.1`, `.2`) | Daemon log + panic traces (128 KB, keep 2) |
| `<cfg>/debug/codes.<sdk>.<inc>` | FNV-1a-verified native transaction-code cache |
| `<cfg>/debug/fps_counter_alwayson` | `"true"` keeps FPS gate open without a game |
| `<cfg>/debug/explicit_fps_mthd` | Optional FPS source pin |
| `<cfg>/API/current_fps` (+ `<app>/current_fps`) | `"<fps> <epoch_ms>"` |
| `<cfg>/API/current_frametime` | Cumulative frametime histogram line |
| `<cfg>/API/gameinfo` | Active game written by `archdaemon` (FPS gate input) |
| `<cfg>/API/current_modes` (+ `<app>/current_modes`) | Auto/manual mode seeded from `config.json` (`auto_mode`) |

---

## 9. System properties & environment variables

All system properties are read via bionic `__system_property_get` (never
by shelling out to `getprop`):

| Name | Kind | Used for |
|---|---|---|
| `ro.build.version.sdk`, `ro.build.version.incremental` | System prop | Cache key & SDK-branch selection (`codes.rs`) |
| `persist.sys.locale`, `ro.product.locale` | System prop | Preferred locale for APK label resolution (`label.rs`) |
| `LIBBINDING_LOG` | Env var | Log level (`debug` / `info` / `warn` / `error`) |
| `AZ_DEBUG_RECENTS` | Env var | Prints `getTasks` parcel debug info to stderr (`recent.rs`) |

---

## 10. Logging

* File: `<cfg>/sysmon.log` (128 KB rotated, keep 2 generations,
  `flock`-serialized).
* Tag: `daemon` (mirrored to logcat: `adb logcat -s daemon`).
* Panic hook records panic location/message to `sysmon.log` before exit.

---

## 11. Self-tests (CLI)

| Flag | What it does |
|---|---|
| `--label <pkg>` | Prints resolved APK label + elapsed ms |
| `--recents` | Resolves codes, scans `/proc`, prints task-manager recents list |
| `--focused` | Prints focused root task `<pkg> <pid> <uid>` |
| `--clearlogs` | Removes `sysmon.log` generations |

---

## 12. Related documents & license

* Licensed under the **GNU General Public License v3.0** — see `LICENSE`.

| Document | Purpose |
|---|---|
| `../README.md` | Project overview & installation |
| `../archdaemon/README.md` | Core daemon (`sys.azenith-service`) |
| `../thermalcore/README.md` | Thermal telemetry collector (`sys.azenith-rianixiathermalcore`) |
| `../DAEMONWORKFLOWS.md` | Cross-daemon interaction & IPC flows |
| `../.github/workflows/build.yml` | CI build (Cargo NDK for all Rust binaries) |
| `../.github/scripts/verify.sh` | Build-time version injection |
| `../.github/scripts/compile_zip.sh` | Module zip packaging |
