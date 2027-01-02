# AZenith System Monitor Documentation (`sysdaemon`)

Complete service documentation for `sysdaemon`, the app-monitor and FPS
supervisor daemon of AZenith for Magisk/KernelSU modules on Android.

This document describes the **Cargo (Rust) service binary** under
`sysdaemon/` — its pure-Binder observation architecture, native VDEX/DEX
transaction-code resolver, FPS/frametime publisher, runtime files, and
self-tests.

> Companion project notes: this repo also ships `archdaemon` (the core
> performance daemon that consumes `API/system_status`,
> `current_fps`, and `current_frametime`; game-session ownership stays
> here), `thermalcore_bin` submodule inside archdaemon (formerly the
> standalone `thermalcore` crate), `profiles_bin` submodule inside
> archdaemon (formerly `binprofiles`), `archconfig` (shared JSON config
> crate), and the `manager` app (Manager UI, AZenith Space, and
> Sidepanel). Those are referenced where relevant but are not part of
> this crate.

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
info, exposes live telemetry over the `azenith.sysdaemon` Binder service
(`zx.azenith.ipc.IAZenithSysDaemon`), and atomically publishes
`API/system_status` (focused app first line + system state),
`API/gameinfo` (the single active game session pid, see §5.4),
`rr_modes.json`, `API/current_fps`, and `API/current_frametime`.
Transient state (`system_status`, `rr_modes.json`, `current_fps`,
`current_frametime`) is served over Binder rather than mirrored to
`/data/data/zx.azenith/API/`, except `API/gameinfo` which is mirrored to
`/data/data/zx.azenith/API/gameinfo` when the directory exists so legacy/app
readers stay in sync. `background_apps` is no longer published:
nothing consumes it since the session moved here.
An idle daemon does not touch the disk.

It is primarily **observation only**: it applies no CPU governors and kills
no background apps. The narrow control actions it performs are: (1) exposing
`TX_SET_REFRESH_RATE` on `azenith.sysdaemon` (SurfaceFlinger transaction
`1035`, matching mode ID from `rr_modes.json` with ±2 Hz fallback) for
low-latency refresh-rate switches, and (2) protecting `zx.azenith`'s
`/proc/<pid>/oom_score_adj` against LMKD during active game sessions and
broadcasting a cooldown-guarded sidepanel respawn (`2 s` delay, `10 s`
cooldown, max 5/session, without `FLAG_INCLUDE_STOPPED_PACKAGES`) if the
sidepanel binder client dies mid-game. `archdaemon` and the manager app
consume the published files or Binder callbacks to make all other decisions.

It also supervises the FPS client for the focused task. All sources
publish `<fps> <epoch_ms>` to `<cfg>/API/current_fps`, plus cumulative
per-frame intervals to `<cfg>/API/current_frametime` for `archdaemon`'s
FPS Recorder (`low1` / `low01` / `jank`).

| Capability | Detail |
|---|---|
| **Transaction resolver** | Native `mmap` VDEX/DEX/ZIP parser (`src/dex.rs`, no `app_process`/APK) |
| **Focus tracking** | `IProcessObserver` + 1 s `getFocusedRootTaskInfo` (`getFocusedStackInfo` on API < 31) |
| **Recents** | `IActivityTaskManager.getTasks` / `IActivityManager.getRecentTasks` every 2 s |
| **FPS sources** | `binder` (64-bit eBPF) → `tracefs` fallback → `uprobe` (64-bit) → `surfaceflinger` → `windowmanager` (pure Binder, no `app_process`) |
| **Binder service** | `azenith.sysdaemon` (`zx.azenith.ipc.IAZenithSysDaemon`) with one-way `IAZenithSysCallback` stream + `TX_SET_REFRESH_RATE` (SF `1035`) |
| **Logcat tag** | `daemon` (mirrored from `sysmon.log`) |
| **Target** | `aarch64-linux-android`, `armv7-linux-androideabi` (Android 10+) |
| **Root required** | Yes (`getuid() == 0`), single instance via `binder_companion.lock` |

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
│   ├── fps_probe.bpf.o     # prebuilt object embedded via include_bytes_aligned!
│   ├── fps_binder.bpf.c    # eBPF binder tracepoint source (per-frame SF transactions)
│   └── fps_binder.bpf.o    # prebuilt object embedded via include_bytes_aligned!
└── src/
    ├── main.rs             # root check, self-tests, daemonize, startup, recents/signal threads
    ├── dex.rs              # native mmap VDEX/DEX/CDEX & framework.jar ZIP field resolver
    ├── codes.rs            # transaction-code registry + FNV-1a hashed cache
    ├── rbinder.rs          # rsbinder transport wrapper (service cache, transact, dump_service)
    ├── binder_ipc.rs       # azenith.sysdaemon rsbinder service + one-way callback dispatcher
    ├── observer.rs         # IProcessObserver -> mpsc channel -> worker + AMS death recipient
    ├── procs.rs            # /proc process table scanner (pid, pkg, uid, oom_score_adj, main)
    ├── focused.rs          # 1 s focused root-task poll + taskId extractor + --focused test
    ├── recent.rs           # UTF-16 parcel scanner for getTasks / getRecentTasks
    ├── state.rs            # Mutex<St> state, 2 s main-death grace, atomic publish (no app mirror)
    ├── status.rs           # Power/Zen/Battery/Display polling + startup rr_modes.json dump
    ├── pkg.rs              # UID -> package via IPackageManager.getNameForUid (cache 512)
    ├── fps.rs              # FPS supervisor, frametime histogram, binder/tracefs/uprobe/sf/wm sources
    ├── inotify.rs          # parent-dir inotify watcher for gameinfo / always-on gate
    ├── lock.rs             # binder_companion.lock POSIX fcntl record lock (shared with archdaemon)
    └── log.rs              # sysmon.log (128 KB, keep 2) + logcat mirror + panic hook
```

### Module map

| Crate module | Responsibility |
|---|---|
| `main` | Root check, CLI self-tests, stdio redirect, `daemon(0, 1)`, `API/current_modes` seed, thread orchestration, `binder_ipc::start()` |
| `dex` | Zero-JVM read-only `mmap` parser for `/system/framework/boot-framework.vdex` (DEX/CDEX/DEX 041, ART VDEX paths) and `framework.jar` (Stored & Deflate DEX) |
| `codes` | Resolves 18 base + 2 conditional `TRANSACTION_*` codes via `dex::resolve_queries`; caches under `debug/codes.<sdk>.<inc>` |
| `rbinder` | Pure-Rust `rsbinder` transport (prefers `/dev/binder` over binderfs): process state + thread pool, service lookup cache, `transact()` (exception-header consuming), `parcel_words()` (10 MiB cap), `dump_service()` via temp file. No `libbinder_ndk` link |
| `binder_ipc` | Publishes `azenith.sysdaemon` (`IAZenithSysDaemon`: protocol version, register/unregister callback, `setWantFpsStream`, `setRefreshRate`) with root/`zx.azenith` UID auth; pushes one-way `IAZenithSysCallback` snapshot/gameInfo/fps/systemStatus/rrModes events via non-blocking dispatcher; triggers cooldown-guarded mid-game sidepanel respawn if an app client dies; retries service registration 10 × 2 s |
| `observer` | `IProcessObserver` callbacks → `mpsc` channel → worker thread; on AMS death retries reconnect/re-register every 1 s for up to 60 s |
| `procs` | `/proc` process table scan (`pid`, `pkg`, `uid`, `oom_score_adj`, `main`), `:suffix` stripping, `zx.azenith` `oom_score_adj` LMKD protection during active game sessions, and sidepanel respawn broadcast |
| `focused` | 1 s `getFocusedRootTaskInfo` / `getFocusedStackInfo` correction poll + `focused_task_id()` for `windowmanager` FPS |
| `recent` | SDK-aware `getTasks` (API 29–30 / 31–33 / 34+) and `getRecentTasks` fallback parcel scanner (max 30 tasks) |
| `state` | Central `Mutex<St>` (focus, recents, `main_pids`, 2 s `MAIN_DEATH_GRACE`, 15 min `PROC_TTL`, single-pid game session + `gameinfo` writer), atomic writes (no app mirror) |
| `status` | 500 ms Power/Zen/Battery poll (pre-35 battery reply layout + sysfs fallback), `IDisplayManagerCallback` + 5 s `getDisplayInfo` Hz scan, startup SurfaceFlinger dump via rsbinder → `rr_modes.json` (DisplayInfo-parcel fallback on API ≤ 30) |
| `pkg` | `IPackageManager.getNameForUid` (cache 512); labels are resolved by `archdaemon` (`label.rs`), not here |
| `fps` | Event-driven gate (`always_on \|\| (game && sidepanel)`), source supervisor, 5001-bucket 100 µs frametime accumulator, per-package `noUprobe` rules, `binder` / `tracefs` / `uprobe` / `surfaceflinger` / `windowmanager` sources |
| `inotify` | Parent-directory `inotify` watcher (`poll` + 30 s resync, 1 s fallback poll on error, auto re-arm) |
| `lock` | POSIX `fcntl(F_SETLK/F_GETLK)` lock on `binder_companion.lock` (20 × 100 ms retries) |
| `log` | `flock`-serialized `sysmon.log` (128 KB, keep 2), logcat `daemon` mirror, panic hook, `--clearlogs` |

---

## 3. Build

### 3.1 Prerequisites

* Rust stable toolchain with targets `aarch64-linux-android` and
  `armv7-linux-androideabi`.
* `cargo-ndk` and the Android NDK.
* No external APK or `clang` is required at build time: `assets/fps_probe.bpf.o`
  and `assets/fps_binder.bpf.o` are prebuilt and committed, and transaction
  codes are resolved natively by `src/dex.rs`.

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

`archconfig` (`../archconfig`), `libc`, `aztracefs` (tracefs backend),
`serde_json`, `signal-hook`, `rsbinder` (pure-Rust Binder transport; no
`libbinder_ndk` link), and — on 64-bit only
(`#[cfg(target_pointer_width = "64")]`) — `aya = "0.13"` for the eBPF
sources. Pure Rust, no C build phase. No shell forks anywhere in the daemon.

---

## 4. Startup sequence (`src/main.rs`)

1. Root check — exits if `getuid() != 0`.
2. Self-tests (`--clearlogs`, `--recents`, `--focused`) run in the
   foreground and exit before daemonizing.
3. `redirect_stdio()` + pre-fork `lock::held_by_other()` check.
4. `libc::daemon(0, 1)` — background daemonization.
5. `lock::acquire()` — takes exclusive POSIX lock on `binder_companion.lock`.
6. `log::init()` + `log::install_panic_hook()`.
7. `rbinder::init()` — starts the `rsbinder` thread pool; then
   `fps::start()` — starts the three `inotify` gate watchers
   (`API/gameinfo`, `debug/fps_counter_alwayson`, manager sidepanel
   preference) and the FPS supervisor thread.
8. `state::capture_previous()` (preserves last focus/Hz across restarts)
   and `ensure_current_modes()` (seeds `API/current_modes` from
   `archconfig::load().auto_mode` if missing/empty).
9. `codes::load()` — resolves transaction codes natively via `src/dex.rs`
   (or loads valid FNV-1a-verified cache); on failure continues with
   `Codes::empty()` instead of exiting.
10. Looks up `activity` (AMS), links the death recipient (reconnect loop
    up to 60 s if `system_server` restarts), calls `observer::start()`
    (worker thread), spawns the 2 s recents/`cleanup_stale`/`pending_close`
    thread, registers `IProcessObserver`, and spawns the `SIGTERM`/`SIGINT`
    thread.
11. `status::init_status()` (registers `IDisplayManagerCallback`, starts
    500 ms status poller, dumps `rr_modes.json`), `state::seed()` (`/proc`
    initial scan; latches the game session if seeded focus is a gamelist
    package and writes `gameinfo`/`system_status`), `binder_ipc::start()`
    (publishes `azenith.sysdaemon` and starts the callback dispatcher),
    `focused::start()` (1 s poll).
12. Monitors `archdaemon`'s `API/.lock` (`fcntl` lock) and exits cleanly
    when `archdaemon` releases its lock; otherwise joins the `rsbinder`
    thread pool for the lifetime of the daemon.

---

## 5. Observation sources & published files

| Source | Binder service / mechanism | Output |
|---|---|---|
| Process lifecycle | `IProcessObserver` (`onForegroundActivitiesChanged`, `onProcessStarted`, `onProcessDied`, `onForegroundServicesChanged`) | Focus + process table |
| Screen on/off | `IPowerManager.isInteractive()` (500 ms poll + `IDisplayManagerCallback`) | `screen_awake` |
| Battery saver | `IPowerManager.isPowerSaveMode()` (500 ms poll) | `battery_saver` |
| Zen mode | `INotificationManager.getZenMode()` (500 ms poll) | `zen_mode` (`0`–`3`) |
| Battery | `IBatteryPropertiesRegistrar.getProperty()` (500 ms poll; pre-35 reply layout + sentinel handled, sysfs `power_supply` fallback) | `battery_level`, `is_charging` |
| Refresh rate & modes | `IDisplayManager.getDisplayInfo()` (5 s + display events) + startup SurfaceFlinger dump via `rsbinder::dump_service` | `refresh_rate`, `rr_modes.json` |
| Recents | `IActivityTaskManager.getTasks()` / `IActivityManager.getRecentTasks()` (2 s poll) | Internal recent list only — no longer published to a file |
| Focused task | `IActivityTaskManager.getFocusedRootTaskInfo()` (`getFocusedStackInfo` on API < 31, 1 s poll) | Focus correction + `taskId` |
| `/proc` | Direct scan | Process table, `oom_score_adj`, initial seed |

### 5.1 `system_status`

```
focused_app <pkg> <pid> <uid>
screen_awake <0|1>
battery_saver <0|1>
zen_mode <0|1|2|3>
battery_level <0..100|-1>
is_charging <0|1>
app_name <pkg>
refresh_rate <Hz>
```

Published atomically to `<cfg>/API/system_status` only when content
changes. `app_name` carries the focused package name; `archdaemon`
resolves the human-readable APK label. No app-side mirror is written.
The `focused_app` line stays first: the manager sidepanel, sysdaemon's
own FPS target resolution, and archdaemon's cache all parse it (every
parser searches by prefix, so line order is not load-bearing — only
content is).

### 5.2 Background apps (internal only)

`background_apps` used to be published here (one main PID per recent
package) for `archdaemon`'s pid tracking. Since the game session moved
into `sysdaemon` (§5.4) nothing consumes that file, so it is no longer
written; the recent/main-pid bookkeeping stays internal (focused-task
correction and parcel parsing still use the process table). A stale
pre-rename `background_apps` and `app_status` at `<cfg>/` are deleted
once at seed.

### 5.3 `rr_modes.json`

Dumped once at startup via `rbinder::dump_service("SurfaceFlinger")` to
`<cfg>/rr_modes.json` (no app mirror; delivered to clients over
`azenith.sysdaemon` callbacks), filtered to modes matching the active
display resolution so multi-resolution panels do not expose mismatched
mode IDs. On API ≤ 30 the framework
SF dump enumerates no modes (only `activeConfig` + vendor HWC debug
info); rates are then recovered from the `DisplayInfo` parcel's
`supportedModes` (whitelist scan, gated on containing the active rate),
so the manager's picker still gets the real list.

### 5.4 `gameinfo` session (single active pid)

`sysdaemon` owns the active game session, modelled on Encore's
single-`active_game_pid` design:

- **Latch**: when a package listed in `gamelist/azenithApplist.json`
  comes to the foreground (including newly spawned games detected via
  focused root task info), its pid becomes the session pid and is
  written to `API/gameinfo` (`<pkg> <pid> <uid>` + `Time:` line; also
  mirrored to `/data/data/zx.azenith/API/gameinfo` when present and
  delivered over Binder). While a session is active, `sysdaemon` lowers
  `zx.azenith`'s `oom_score_adj` against LMKD and restores it on session
  end.
- **Background focus loss & helper exits are ignored**: transient focus
  hiccups (`:UnityKillsMe`/wrapper transitions) and helper/sibling process
  exits do not end the active game session, and session failover avoids
  latching onto cached background wrappers.
- **End**: the session clears (`NULL 0 0`) exactly when that pid dies
  (`onProcessDied`), when another game takes foreground, or — only
  with `drop_foreground=true` in `config.json` — after 30 s out of the
  foreground (checked on the 1 s focused-task poll). With the pref
  off the session is held until the pid dies, which is what clearing
  the task from recents achieves in practice.

`archdaemon` only consumes `gameinfo`; it no longer derives sessions
from `system_status` focus or `background_apps` snapshots.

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
   `/system/framework/boot-framework.vdex` (and ART VDEX paths, scanning
   embedded DEX/CDEX/DEX 041 containers) and falls back to
   `/system/framework/framework.jar` (scanning both Stored and Deflate
   `.dex` entries in the ZIP central directory), reading `static final
   int TRANSACTION_*` values directly from `class_defs` → `class_data_off`
   → `static_values_off`.
4. Persists the resolved table to `<cfg>/debug/codes.<sdk>.<incremental>`.

---

## 7. FPS supervisor & frametime publisher (`src/fps.rs`)

### 7.1 Gate & source selection

The supervisor keeps one FPS source active while the inotify-backed
`GATE` is open: `always_on || (game && sidepanel)`, where `game` means
`API/gameinfo` names an active session (written by this daemon, §5.4),
`debug/fps_counter_alwayson == "true"` (case-insensitive) forces the
gate open without a game, and `sidepanel` mirrors the manager's
`gamespace_sidepanel_enabled` preference (a missing prefs file means
off). While closed, both `current_fps` and `current_frametime` hold
`NO_ACTIVE_GAME`.

Source pin (`debug/explicit_fps_mthd`, re-read every 5 s):

| Flag | Behaviour |
|---|---|
| missing / empty | Automatic: 64-bit `binder` → `tracefs` → `uprobe` → `surfaceflinger` → `windowmanager`; 32-bit `tracefs` → `surfaceflinger` → `windowmanager`. The uprobe step is skipped for `noUprobe`-ruled packages; the last healthy source is remembered across ordinary restarts, an unhealthy one hands over via `next_auto()` |
| `use_binder` | Binder tracepoint (eBPF on 64-bit, tracefs fallback; tracefs only on 32-bit) |
| `use_tracefs` | Binder tracepoint through tracefs only (works on 32-bit) |
| `use_uprobe` | Uprobe only (64-bit builds); packages on the `noUprobe` rule (builtin Delta Force + `debug/fps_rules`) are substituted with SurfaceFlinger instead |
| `use_sf` | SurfaceFlinger only |
| `use_windmanager` | WindowManager only |

Unknown values and removed aliases (`use_tracepoint`, `use_ebpf`) fall back
to automatic mode.

`CLIENT_STARTUP_TIMEOUT = 15 s`, `RETRY_DELAY = 5 s`,
`PUBLISH_INTERVAL = 800 ms`. A source that never publishes within the
startup timeout returns unhealthy and the supervisor falls back (auto
mode) or retries the same source (pinned mode).

### 7.2 Sources

| Source | Mechanism | Frametime |
|---|---|---|
| `binder` (64-bit) | `aya` classic tracepoint on `binder_transaction` (`assets/fps_binder.bpf.o`); kernel map filters sender pid ∈ focused package's pids + receiver = SurfaceFlinger, userspace second filter on transaction code `8` (code `3` tracks producer/vsync rate and doubles under the quick-settings shade). Streams are keyed by `tid` so helper threads do not reset the active render stream. Nothing is attached to the game process. Retargeting holds the game target while transient focus (shade/launcher) leaves it. Sync failure or 15 s without a frame → unhealthy, falls back to tracefs | 100 µs intervals per sender `tid` stream (`StreamTracker`) |
| `tracefs` | `aztracefs` classic tracepoint reader on `binder_transaction` using the same kernel-side filter semantics as `binder`, without loading an eBPF program; works on 32-bit builds and as fallback for `binder` | 100 µs intervals per sender stream |
| `uprobe` (64-bit) | `aya` eBPF uprobe (`assets/fps_probe.bpf.o`) on `libgui.so` `Surface::queueBuffer` symbols across up to 8 PIDs of the focused app (supports both 64-bit and 32-bit mapped `libgui.so` + dynamic symbol scan); normalizes `Surface*`/`ANativeWindow*` pointers and collapses `< 1 ms` duplicates. Falls back automatically when the active stream goes silent (same as `binder`) | 100 µs intervals from the busiest surface per 800 ms window |
| `surfaceflinger` | Pure-Binder `rbinder::dump_service("SurfaceFlinger", …)` every 800 ms (`--timestats -enable` / `--timestats -dump` for FPS), no shell | Tries `--list` + `--latency [layer]` (`SfLatReducer`) first, falling back to `presentToPresent` histogram diff (`SfHistDiffer`, 1 ms bins) |
| `windowmanager` | Pure-Binder `IWindowManager.registerTaskFpsCallback(taskId, ITaskFpsCallback)` using `focused::focused_task_id()` (stale > 5 s → `0`) | **None** — publishes `none 0 0 -` every 800 ms |

### 7.3 Contracts

* `API/current_fps`: `"<fps> <epoch_ms>"` (frozen format; no app mirror).
* `API/current_frametime` (rewritten atomically every ~800 ms):

```
<epoch_ms> <gen> <source> <frames> <sum_us> <hist>
```

| Field | Meaning |
|---|---|
| `epoch_ms` | Wall-clock ms at publish time (stale > 3 s = dead source) |
| `gen` | Monotonic per daemon lifetime (seeded from `epoch_ms`); bumps on source start/switch/failure/gate reopen |
| `source` | `binder` \| `tracefs` \| `uprobe` \| `sf` \| `none` |
| `frames` / `sum_us` | Cumulative intervals / microseconds within this `gen` |
| `hist` | Sparse cumulative histogram `idx:count,…` ascending (`-` when empty); 100 µs buckets, idx `5000` = ≥ 500 ms overflow |

---

## 8. Runtime paths

Config base: `/data/adb/.config/AZenith` (`<cfg>`).
Transient state is served over `azenith.sysdaemon` Binder or the root files
below; only `API/gameinfo` is mirrored to `/data/data/zx.azenith/API/gameinfo`
when present.

| Path | Purpose |
|---|---|
| `<cfg>/API/system_status` | Focused app (first line) + system state |
| `<cfg>/rr_modes.json` | Supported display refresh-rate modes |
| `<cfg>/binder_companion.lock` | Exclusive POSIX instance lock (shared with `archdaemon`) |
| `<cfg>/API/.lock` | `archdaemon` `fcntl` lock probed for liveness (triggers clean exit when released) |
| `<cfg>/sysmon.log` (+ `.1`, `.2`) | Daemon log + panic traces (128 KB, keep 2) |
| `<cfg>/debug/codes.<sdk>.<inc>` | FNV-1a-verified native transaction-code cache |
| `<cfg>/debug/fps_counter_alwayson` | `"true"` keeps FPS gate open without a game |
| `<cfg>/debug/explicit_fps_mthd` | Optional FPS source pin (`use_binder`, `use_tracefs`, `use_uprobe`, `use_sf`, `use_windmanager`) |
| `<cfg>/debug/fps_rules` | Per-package FPS rules (`noUprobe`), written by archdaemon `--add-rules` |
| `<cfg>/API/current_fps` | `"<fps> <epoch_ms>"` |
| `<cfg>/API/current_frametime` | Cumulative frametime histogram line |
| `<cfg>/API/gameinfo` | Active game session written by `sysdaemon` (FPS gate input, archdaemon trigger) |
| `<cfg>/API/current_modes` | Auto/manual mode seeded from `config.json` (`auto_mode`) |

---

## 9. System properties & environment variables

All system properties are read via bionic `__system_property_get` (never
by shelling out to `getprop`):

| Name | Kind | Used for |
|---|---|---|
| `ro.build.version.sdk`, `ro.build.version.incremental` | System prop | Cache key & SDK-branch selection (`codes.rs`) |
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
| `../archdaemon/README.md` (`thermalcore_bin`) | Thermal control loop multicall (`sys.azenith-rianixiathermalcore`) |
| `../DAEMONWORKFLOWS.md` | Cross-daemon interaction & IPC flows |
| `../.github/workflows/build.yml` | CI build (Cargo NDK for all Rust binaries) |
| `../.github/scripts/verify.sh` | Build-time version injection |
| `../.github/scripts/compile_zip.sh` | Module zip packaging |
