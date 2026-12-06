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

use crate::utils::logging::{log_debug, log_error, log_info, log_warn};
use crate::utils::{MY_PATH, cfg, chmod, getprop, resetprop, setprop, systemv};
use glob::glob;
use std::fs;
use std::path::Path;
use std::process::Command;
use std::thread;
use std::time::Duration;

fn execute_command(command: &str) -> Option<String> {
    match Command::new("/system/bin/sh")
        .arg("-c")
        .arg(command)
        .env("PATH", MY_PATH)
        .output()
    {
        Ok(output) if output.status.success() => {
            Some(String::from_utf8_lossy(&output.stdout).trim().to_string())
        }
        Ok(output) => {
            log_warn("shell", &format!("command failed command={} status={}", command, output.status));
            None
        }
        Err(e) => {
            log_error("shell", &format!("execute_command failed command={} err={}", command, e));
            None
        }
    }
}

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
        if systemv("sys.azenith-rianixiathermalcore &") != 0 {
            log_error("thermal", "spawn failed");
            return;
        }
        thread::sleep(Duration::from_secs(1));

        if let Some(pid) = execute_command("pgrep -f sys.azenith-rianixiathermalcore") {
            if !pid.is_empty() {
                log_info("thermal", &format!("started pid={}", pid));
            } else {
                log_warn("thermal", "started but pid not found");
            }
        } else {
            log_error("thermal", "pgrep failed");
        }
    } else if systemv("pkill -9 -f sys.azenith-rianixiathermalcore") != 0 {
        log_error("thermal", "stop failed");
    } else {
        log_info("thermal", "stopped");
    }
}

pub fn fstrim() {
    if cfg().fstrim {
        log_debug("fstrim", "trying native framework");

        let mut status = systemv("vdc fstrim dotrim");

        if status != 0 {
            log_debug("fstrim", "native failed, retrying via sm");
            status = systemv("sm fstrim");
        }

        if status == 0 {
            log_info("fstrim", "trimmed unused blocks");
        } else {
            log_error("fstrim", &format!("all trim commands failed status={}", status));
        }
    }
}

pub fn enable_dnd() {
    if systemv("cmd notification set_dnd priority") == 0 {
        log_info("dnd", "enabled");
    } else {
        log_error("dnd", "enable failed");
    }
}

pub fn disable_dnd() {
    if systemv("cmd notification set_dnd off") == 0 {
        log_info("dnd", "disabled");
    } else {
        log_error("dnd", "disable failed");
    }
}

pub fn setrefreshrates(rate: &str) {
    let target_fps = rate.parse::<i32>().unwrap_or(60);

    let status = systemv(&format!(
        "am broadcast -a zx.azenith.SET_FPS -n zx.azenith/.RefreshRateReceiver --ei fps {}",
        target_fps
    ));

    if status == 0 {
        log_info("refresh", &format!("applied fps={}", target_fps));
    } else {
        log_warn("refresh", "receiver did not report success");
    }
}

pub fn restartservice() {
    let _ = systemv("pkill -9 -f sys.azenith-rianixiathermalcore");
    let _ = systemv("pkill -9 -f sys.azenith-service");
    let _ = systemv("pkill -9 -f sys.azenith-appmonitoring");
    let _ = systemv("pkill -9 -f sys.azenith-fpsclient");

    setprop("sys.azenith.state", "stopped");

    if systemv("sh /data/adb/modules/AZenith/service.sh &") != 0 {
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
fn resolve_renderer_props(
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
