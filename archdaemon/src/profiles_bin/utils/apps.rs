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

//! Background application handling and safe in-game memory reclamation.

use crate::profiles_bin::utils::logging::{log_debug, log_info};
use std::collections::HashSet;
use std::path::Path;
use std::process::Command;

const PROTECTED_EXACT: &[&str] = &[
    "zx.azenith",
    "android",
    "system",
    "com.android.systemui",
    "com.android.settings",
    "com.android.phone",
    "com.android.telecom",
    "com.android.server.telecom",
    "com.android.shell",
    "com.google.android.gms",
    "com.google.android.gsf",
    "com.android.vending",
];

const PROTECTED_PREFIXES: &[&str] = &[
    "com.android.providers.",
    "com.android.inputmethod.",
    "com.google.android.inputmethod.",
    "com.android.launcher",
    "com.miui.home",
    "com.oppo.launcher",
    "com.oplus.launcher",
    "com.sec.android.app.launcher",
    "com.oneplus.launcher",
    "com.transsion.hilauncher",
    "com.transsion.XOSLauncher",
];

fn is_protected_package(pkg: &str, protected_dynamic: &HashSet<String>) -> bool {
    if protected_dynamic.contains(pkg) {
        return true;
    }
    if PROTECTED_EXACT.iter().any(|&ex| pkg == ex) {
        return true;
    }
    PROTECTED_PREFIXES.iter().any(|&pfx| pkg.starts_with(pfx))
}

fn resolve_active_ime_pkg() -> Option<String> {
    let raw = crate::shell::capture_tool("settings", &["get", "secure", "default_input_method"])?;
    let pkg = raw.trim().split('/').next()?.trim();
    if pkg.is_empty() || pkg == "null" {
        None
    } else {
        Some(pkg.to_string())
    }
}

/// Multi-stage background RAM cleaner safe to invoke during active gameplay:
/// 1. Force-stop invisible non-protected WindowManager tasks via direct Binder.
/// 2. Reclaim cached/empty background processes via `am kill-all`.
/// 3. Trigger kernel memory compaction (`/proc/sys/vm/compact_memory`) without
///    dropping page caches (`drop_caches=3` would evict game assets/shaders).
pub fn clear_background_apps() {
    let mut protected_pkgs = HashSet::new();
    let mut invisible_pkgs = HashSet::new();

    if let Some(ime_pkg) = resolve_active_ime_pkg() {
        protected_pkgs.insert(ime_pkg);
    }

    // Stage 1: Force-stop invisible background tasks via binder dump + Q_AM_FORCESTOP.
    let mut stopped: usize = 0;
    if let Some(stdout) = crate::rbinder::dump_service("window", &["displays"])
        .or_else(|| crate::shell::capture_tool("dumpsys", &["window", "displays"]))
    {
        for line in stdout.lines() {
            if line.contains("Task{") {
                if let Some(a_idx) = line.find("A=") {
                    let part = &line[a_idx..];
                    if let Some(colon_idx) = part.find(':') {
                        if let Some(space_idx) = part.find(' ') {
                            if colon_idx < space_idx {
                                let pkg = &part[colon_idx + 1..space_idx];
                                if line.contains("visible=true")
                                    || line.contains("type=home")
                                    || line.contains("type=recents")
                                {
                                    protected_pkgs.insert(pkg.to_string());
                                } else if line.contains("visible=false") {
                                    invisible_pkgs.insert(pkg.to_string());
                                }
                            }
                        }
                    }
                }
            }
        }

        let am_svc = crate::rbinder::service("activity");
        let fs_code = crate::codes::code(crate::codes::Q_AM_FORCESTOP);
        let user_id = crate::util::current_user_id();

        for pkg in invisible_pkgs {
            if is_protected_package(&pkg, &protected_pkgs) {
                continue;
            }

            let mut done = false;
            if fs_code != 0 {
                if let Some(svc) = &am_svc {
                    done = crate::rbinder::transact("activity", svc, fs_code, |parcel| {
                        let _ = parcel.write(pkg.as_str());
                        let _ = parcel.write_i32(user_id);
                    })
                    .is_some();
                }
            }
            if !done {
                let _ = Command::new("am").args(["force-stop", &pkg]).status();
            }

            stopped += 1;
            log_debug("apps", &format!("stopped app pkg={}", pkg));
        }
    }

    // Stage 2: Reclaim remaining cached/empty background processes.
    let _ = crate::shell::run_tool("am", &["kill-all"]);

    // Stage 3: Defragment physical pages without evicting active game page cache.
    if Path::new("/proc/sys/vm/compact_memory").exists() {
        let _ = std::fs::write("/proc/sys/vm/compact_memory", "1");
    }

    log_info("apps", &format!("cleared background apps stopped={stopped}"));
}
