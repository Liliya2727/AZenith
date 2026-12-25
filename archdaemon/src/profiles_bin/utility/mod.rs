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

//! Utility commands merged from `binutils` (`sys.azenith-utilityconf`).

use crate::profiles_bin::utils::logging::{log_debug, log_error, log_info, log_warn};
use crate::profiles_bin::utils::{cfg, chmod, getprop, resetprop, setprop, systemv};
use glob::glob;
use std::fs;
use std::path::Path;
use std::thread;
use std::time::Duration;

pub fn setsgov(gov: &str) {
    match glob("/sys/devices/system/cpu/cpu*/cpufreq/scaling_governor") {
        Ok(paths) => {
            let mut applied = false;
            for path in paths.flatten() {
                if let Some(p_str) = path.to_str() {
                    chmod(p_str, 0o644);
                    if let Err(e) = fs::write(p_str, gov) {
                        log_error("cpu", &format!("governor write failed path={} err={}", p_str, e));
                    } else {
                        applied = true;
                    }
                    chmod(p_str, 0o444);
                }
            }
            if applied {
                log_info("cpu", &format!("governor applied gov={}", gov));
            } else {
                log_warn("cpu", &format!("governor not applied gov={} reason=no_paths", gov));
            }
        }
        Err(e) => log_error("cpu", &format!("governor glob failed err={}", e)),
    }
}

pub fn sets_io(scheduler: &str) {
    let mut applied = false;
    for block in &["sda", "sdb", "sdc", "mmcblk0", "mmcblk1"] {
        let path = format!("/sys/block/{}/queue/scheduler", block);
        if Path::new(&path).exists() {
            chmod(&path, 0o644);
            if let Err(e) = fs::write(&path, scheduler) {
                log_error("io", &format!("scheduler write failed path={} err={}", path, e));
            } else {
                applied = true;
            }
            chmod(&path, 0o444);
        }
    }
    if applied {
        log_info("io", &format!("scheduler applied sched={}", scheduler));
    } else {
        log_warn("io", &format!("scheduler not applied sched={} reason=no_paths", scheduler));
    }
}

pub fn sets_mali_gov(gov: &str) {
    match glob("/sys/class/devfreq/*.mali/governor") {
        Ok(paths) => {
            let mut applied = false;
            for path in paths.flatten() {
                if let Some(p_str) = path.to_str() {
                    chmod(p_str, 0o644);
                    if let Err(e) = fs::write(p_str, gov) {
                        log_error("gpu", &format!("mali governor write failed path={} err={}", p_str, e));
                    } else {
                        applied = true;
                    }
                    chmod(p_str, 0o444);
                }
            }
            if applied {
                log_info("gpu", &format!("mali governor applied gov={}", gov));
            } else {
                log_warn("gpu", "mali governor not applied reason=no_paths");
            }
        }
        Err(e) => log_error("gpu", &format!("mali governor glob failed err={}", e)),
    }
}

pub fn setthermalcore(state: &str) {
    if state == "1" {
        if !crate::thermalcore_bin::loop_pids().is_empty() {
            log_info("thermal", "already running");
            return;
        }
        crate::profiles_bin::prefs::disable_vendor_thermal_safe();
        match crate::thermalcore_bin::spawn_loop() {
            Some(pid) => {
                thread::sleep(Duration::from_secs(1));
                if crate::thermalcore_bin::loop_pids().contains(&pid) {
                    log_info("thermal", &format!("started pid={pid}"));
                } else {
                    log_warn("thermal", "started but pid not found");
                }
            }
            None => log_error("thermal", "spawn failed"),
        }
    } else {
        let pids = crate::thermalcore_bin::loop_pids();
        if !pids.is_empty() {
            // SIGTERM first so the loop can save its learning data; SIGKILL
            // only what is still alive after the grace period.
            for pid in &pids {
                unsafe {
                    libc::kill(*pid, libc::SIGTERM);
                }
            }
            let mut alive: Vec<i32> = pids.clone();
            for _ in 0..50 {
                thread::sleep(Duration::from_millis(100));
                alive.retain(|pid| std::path::Path::new(&format!("/proc/{pid}")).exists());
                if alive.is_empty() {
                    break;
                }
            }
            for pid in &alive {
                unsafe {
                    libc::kill(*pid, libc::SIGKILL);
                }
            }
        }
        crate::profiles_bin::prefs::restore_vendor_thermal();
        log_info("thermal", "stopped");
    }
}

pub fn fstrim() {
    if cfg().fstrim {
        log_debug("fstrim", "trying native framework");

        let mut ok = crate::shell::run_tool("vdc", &["fstrim", "dotrim"]);

        if !ok {
            log_debug("fstrim", "native failed, retrying via sm");
            ok = crate::shell::run_tool("sm", &["fstrim"]);
        }

        if ok {
            log_info("fstrim", "trimmed unused blocks");
        } else {
            log_error("fstrim", "all trim commands failed");
        }
    }
}

fn set_dnd(filter: i32) -> bool {
    // INTERRUPTION_FILTER_ALL = 1, INTERRUPTION_FILTER_PRIORITY = 2
    // (android.app.NotificationManager). Binder first, `cmd` fallback.
    let code = crate::codes::code(crate::codes::Q_NOTIF_SET_DND);
    if code != 0 {
        if let Some(svc) = crate::rbinder::service("notification") {
            if crate::rbinder::transact("notification", &svc, code, |p| {
                let _ = p.write_i32(filter);
            })
            .is_some()
            {
                return true;
            }
        }
    }
    let arg = if filter == 2 { "priority" } else { "off" };
    crate::shell::run_tool("cmd", &["notification", "set_dnd", arg])
}

pub fn enable_dnd() {
    if set_dnd(2) {
        log_info("dnd", "enabled");
    } else {
        log_error("dnd", "enable failed");
    }
}

pub fn disable_dnd() {
    if set_dnd(1) {
        log_info("dnd", "disabled");
    } else {
        log_error("dnd", "disable failed");
    }
}

pub fn setrefreshrates(rate: &str) {
    let target_fps = rate.parse::<i32>().unwrap_or(60);

    let rate_arg = target_fps.to_string();
    let ok = crate::shell::am_broadcast(
        "zx.azenith.SET_FPS",
        "zx.azenith/.RefreshRateReceiver",
        &["--ei", "fps", &rate_arg],
    );

    if ok {
        log_info("refresh", &format!("applied fps={}", target_fps));
    } else {
        log_warn("refresh", "receiver did not report success");
    }
}

/// Pids of the running service daemon (`sys.azenith-service --run`),
/// excluding this process. Matched on argv exactly, unlike `pkill -f`
/// patterns, so a short-lived CLI invocation of this same binary can
/// restart the daemon without matching (and killing) itself.
/// Pids (excluding this process) with an argv entry whose basename is
/// `token` — the native stand-in for `pkill -9 -f <token>`, minus the
/// false positive of `pkill -f` matching a shell whose command line
/// merely mentions the name.
fn pids_containing(token: &str) -> Vec<i32> {
    let me = std::process::id() as i32;
    let mut out = Vec::new();
    let Ok(entries) = std::fs::read_dir("/proc") else { return out };
    for entry in entries.flatten() {
        let Ok(pid) = entry.file_name().to_string_lossy().parse::<i32>() else {
            continue;
        };
        if pid == me {
            continue;
        }
        let Ok(cmd) = std::fs::read(entry.path().join("cmdline")) else {
            continue;
        };
        let hit = cmd.split(|b| *b == 0).any(|part| {
            let base = part.rsplit(|b| *b == b'/').next().unwrap_or(part);
            base == token.as_bytes()
        });
        if hit {
            out.push(pid);
        }
    }
    out
}

fn daemon_pids() -> Vec<i32> {
    let me = std::process::id() as i32;
    let mut out = Vec::new();
    let Ok(entries) = std::fs::read_dir("/proc") else { return out };
    for entry in entries.flatten() {
        let Ok(pid) = entry.file_name().to_string_lossy().parse::<i32>() else {
            continue;
        };
        if pid == me {
            continue;
        }
        let Ok(cmd) = std::fs::read(entry.path().join("cmdline")) else {
            continue;
        };
        let parts: Vec<&[u8]> = cmd.split(|b| *b == 0).filter(|p| !p.is_empty()).collect();
        if parts.len() >= 2 {
            let argv0 = String::from_utf8_lossy(parts[0]);
            let base = argv0.rsplit('/').next().unwrap_or("");
            if matches!(base, "sys.azenith-service" | "zx")
                && matches!(parts[1], b"--run" | b"-r")
            {
                out.push(pid);
            }
        }
    }
    out
}

pub fn restartservice() {
    let mut targets: Vec<i32> = Vec::new();
    targets.extend(crate::thermalcore_bin::loop_pids());
    targets.extend(daemon_pids());
    targets.extend(pids_containing("sys.azenith-appmonitoring"));
    targets.sort_unstable();
    targets.dedup();

    // Ask daemons to exit cleanly first (lets archdaemon finalize active
    // recordings and release locks gracefully), then SIGKILL stragglers.
    for &pid in &targets {
        unsafe {
            libc::kill(pid, libc::SIGTERM);
        }
    }
    for _ in 0..40 {
        if targets.iter().all(|pid| !Path::new(&format!("/proc/{pid}")).exists()) {
            break;
        }
        std::thread::sleep(std::time::Duration::from_millis(50));
    }
    for &pid in &targets {
        if Path::new(&format!("/proc/{pid}")).exists() {
            unsafe {
                libc::kill(pid, libc::SIGKILL);
            }
        }
    }

    setprop("sys.azenith.state", "stopped");

    if systemv("AZENITH_KEEP_LOGS=1 sh /data/adb/modules/AZenith/service.sh &") != 0 {
        log_error("daemon", "service restart failed");
    } else {
        log_info("daemon", "services restarted");
    }
}

/// Resolves a renderer selection into valid AOSP properties:
/// `(debug.hwui.renderer, debug.renderengine.backend, ro.hwui.use_vulkan)`.
///
/// `debug.hwui.renderer` only recognizes `"skiavk"` and `"skiagl"` on Android 10+;
/// `"skiavkthreaded"` and `"skiaglthreaded"` are SurfaceFlinger RenderEngine
/// backends introduced in Android 12 (API 31). Legacy saved values (`opengl`,
/// `openglthreaded`, `gles`, `vulkan`) are mapped to their valid equivalents.
pub(crate) fn resolve_renderer_props(
    renderer: &str,
    sdk: u32,
) -> Option<(&'static str, &'static str, &'static str)> {
    let key = renderer.trim().to_ascii_lowercase();
    if key.is_empty() || key == "default" {
        return None;
    }

    let is_android_12_plus = sdk >= 31;
    match key.as_str() {
        "skiavk" | "vulkan" => Some((
            "skiavk",
            if is_android_12_plus { "skiavk" } else { "vulkan" },
            "true",
        )),
        "skiavkthreaded" => Some((
            "skiavk",
            if is_android_12_plus {
                "skiavkthreaded"
            } else {
                "vulkan"
            },
            "true",
        )),
        "skiagl" | "gles" | "opengl" | "openglthreaded" => Some((
            "skiagl",
            if is_android_12_plus { "skiagl" } else { "gles" },
            "false",
        )),
        "skiaglthreaded" => Some((
            "skiagl",
            if is_android_12_plus {
                "skiaglthreaded"
            } else {
                "gles"
            },
            "false",
        )),
        other => {
            if other.contains("vk") || other.contains("vulkan") {
                Some((
                    "skiavk",
                    if is_android_12_plus { "skiavk" } else { "vulkan" },
                    "true",
                ))
            } else if other.contains("gl") || other.contains("gles") {
                Some((
                    "skiagl",
                    if is_android_12_plus { "skiagl" } else { "gles" },
                    "false",
                ))
            } else {
                None
            }
        }
    }
}

pub fn setrender(renderer: &str) {
    let sdk = getprop("ro.build.version.sdk")
        .trim()
        .parse::<u32>()
        .unwrap_or(31);

    let Some((hwui_renderer, re_backend, use_vulkan)) = resolve_renderer_props(renderer, sdk)
    else {
        setprop("debug.hwui.renderer", "");
        setprop("debug.renderengine.backend", "");
        setprop("debug.hwui.render_thread", "");
        setprop("debug.skia.threaded_mode", "");
        resetprop("ro.hwui.use_vulkan", "");

        log_info("renderer", "resetting renderers to default");
        return;
    };

    setprop("debug.hwui.renderer", hwui_renderer);
    setprop("debug.renderengine.backend", re_backend);
    resetprop("ro.hwui.use_vulkan", use_vulkan);

    log_info(
        "renderer",
        &format!(
            "renderer applied requested={} hwui={} renderengine={} sdk={}",
            renderer, hwui_renderer, re_backend, sdk
        ),
    );
}

#[cfg(test)]
mod tests {
    use super::resolve_renderer_props;

    #[test]
    fn default_and_empty_reset_renderer() {
        assert_eq!(resolve_renderer_props("default", 34), None);
        assert_eq!(resolve_renderer_props("", 30), None);
    }

    #[test]
    fn android_12_plus_maps_hwui_and_threaded_renderengine() {
        assert_eq!(
            resolve_renderer_props("skiavk", 34),
            Some(("skiavk", "skiavk", "true"))
        );
        assert_eq!(
            resolve_renderer_props("skiavkthreaded", 34),
            Some(("skiavk", "skiavkthreaded", "true"))
        );
        assert_eq!(
            resolve_renderer_props("skiagl", 31),
            Some(("skiagl", "skiagl", "false"))
        );
        assert_eq!(
            resolve_renderer_props("skiaglthreaded", 31),
            Some(("skiagl", "skiaglthreaded", "false"))
        );
    }

    #[test]
    fn android_10_11_uses_legacy_renderengine_backends() {
        assert_eq!(
            resolve_renderer_props("skiavk", 30),
            Some(("skiavk", "vulkan", "true"))
        );
        assert_eq!(
            resolve_renderer_props("skiavkthreaded", 29),
            Some(("skiavk", "vulkan", "true"))
        );
        assert_eq!(
            resolve_renderer_props("skiagl", 30),
            Some(("skiagl", "gles", "false"))
        );
        assert_eq!(
            resolve_renderer_props("skiaglthreaded", 29),
            Some(("skiagl", "gles", "false"))
        );
    }

    #[test]
    fn legacy_opengl_and_vulkan_values_map_to_valid_skia_hwui() {
        assert_eq!(
            resolve_renderer_props("opengl", 34),
            Some(("skiagl", "skiagl", "false"))
        );
        assert_eq!(
            resolve_renderer_props("openglthreaded", 30),
            Some(("skiagl", "gles", "false"))
        );
        assert_eq!(
            resolve_renderer_props("vulkan", 34),
            Some(("skiavk", "skiavk", "true"))
        );
    }
}

pub fn check_mali_path() {
    let mut found = false;
    if let Ok(paths) = glob("/sys/class/devfreq/*.mali") {
        if paths.flatten().next().is_some() {
            found = true;
        }
    }

    if found {
        println!("true");
        std::process::exit(0);
    } else {
        println!("false");
        std::process::exit(1);
    }
}
