//! Background application handling.

use crate::profiles_bin::utils::logging::{log_debug, log_info};
use std::collections::HashSet;
use std::process::Command;

/// Force-stop every package that is not visible in any window.
pub fn clear_background_apps() {
    // `dumpsys window displays` via binder dump (same text), with the
    // dumpsys binary as fallback when the binder service is unavailable.
    let stdout = match crate::rbinder::dump_service("window", &["displays"])
        .or_else(|| crate::shell::capture_tool("dumpsys", &["window", "displays"]))
    {
        Some(s) => s,
        None => return,
    };

    let mut visible_pkgs = HashSet::new();
    let mut invisible_pkgs = HashSet::new();

    // Read the output line by line (same as grep "Task{")
    for line in stdout.lines() {
        if line.contains("Task{") {
            // Replicates the sed logic: 's/.*A=[0-9]*:\([^ ]*\).*/\1/p'
            if let Some(a_idx) = line.find("A=") {
                let part = &line[a_idx..];
                if let Some(colon_idx) = part.find(':') {
                    if let Some(space_idx) = part.find(' ') {
                        if colon_idx < space_idx {
                            let pkg = &part[colon_idx + 1..space_idx];

                            if line.contains("visible=true") {
                                visible_pkgs.insert(pkg.to_string());
                            } else if line.contains("visible=false") {
                                invisible_pkgs.insert(pkg.to_string());
                            }
                        }
                    }
                }
            }
        }
    }

    let exclude = ["com.android.systemui", "com.android.settings", "android", "system"];

    let am_svc = crate::rbinder::service("activity");
    let fs_code = crate::codes::code(crate::codes::Q_AM_FORCESTOP);
    let user_id = crate::util::current_user_id();

    for pkg in invisible_pkgs {
        if visible_pkgs.contains(&pkg) {
            continue;
        }

        let is_excluded = exclude.iter().any(|&ex| pkg.contains(ex));

        if !is_excluded {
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
                let _ = Command::new("am")
                    .args(["force-stop", &pkg])
                    .status();
            }

            log_debug("apps", &format!("stopped app pkg={}", pkg));
        }
    }

    log_info("apps", "cleared background apps");
}
