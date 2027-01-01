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

//! First-install game list generation.
//!
//! Embeds `azenith_gamelist.dex` directly inside `archdaemon` (same
//! pattern as screenrec), extracts it to `/data/local/tmp/azenith_gamelist/`,
//! runs it under `app_process` to dump every installed package whose
//! application category is GAME, and writes `gamelist/azenithApplist.json`
//! with the default per-game settings.
//!
//! Gated: generation only happens when the applist does not exist yet
//! (first install). An existing applist — including any per-game tweaks
//! the user made in the manager app — is always left untouched. The
//! extracted dex folder under `/data/local/tmp` is removed again as
//! soon as the dump finishes, so no runtime artifacts are left behind.

use std::collections::BTreeSet;
use std::fs;
use std::os::unix::fs::PermissionsExt;
use std::path::Path;
use std::process::{Command, Stdio};

const RUNTIME_DIR: &str = "/data/local/tmp/azenith_gamelist";
const RUNTIME_DEX: &str = "/data/local/tmp/azenith_gamelist/azenith_gamelist.dex";

#[cfg(target_pointer_width = "64")]
const APP_PROCESS_BIN: &str = "/system/bin/app_process64";
#[cfg(target_pointer_width = "32")]
const APP_PROCESS_BIN: &str = "/system/bin/app_process32";

const GAME_DEX_BYTES: &[u8] = include_bytes!("../gamelist/out/azenith_gamelist.dex");

/// Upper bound for one `GameListMain` run. The helper normally finishes in
/// well under a second; this only guards against a lingering JVM.
const DUMP_TIMEOUT: std::time::Duration = std::time::Duration::from_secs(15);

/// Default per-game entry written for every discovered game package.
/// Mirrors the retired prebuilt `azenithApplist.json` template.
fn default_game_entry() -> serde_json::Value {
    serde_json::json!({
        "perf_lite_mode": "default",
        "dnd_on_gaming": "default",
        "app_priority": "default",
        "game_preload": "default",
        "refresh_rate": "default",
        "renderer": "default",
        "resolution_downscale": "default",
        "resolution_fps": "60",
        "bypass_charging": "default"
    })
}

fn ensure_dex() -> std::io::Result<()> {
    fs::create_dir_all(RUNTIME_DIR)?;
    let _ = fs::set_permissions(RUNTIME_DIR, fs::Permissions::from_mode(0o755));
    let needs_write = fs::read(RUNTIME_DEX)
        .map(|existing| existing.as_slice() != GAME_DEX_BYTES)
        .unwrap_or(true);
    if needs_write {
        let tmp = format!("{RUNTIME_DEX}.tmp");
        fs::write(&tmp, GAME_DEX_BYTES)?;
        fs::rename(&tmp, RUNTIME_DEX)?;
    }
    let _ = fs::set_permissions(RUNTIME_DEX, fs::Permissions::from_mode(0o444));
    Ok(())
}

fn is_valid_package(s: &str) -> bool {
    !s.is_empty()
        && s.len() <= 255
        && s.bytes()
            .all(|b| b.is_ascii_alphanumeric() || b == b'.' || b == b'_')
}

/// Run the embedded dex under app_process and collect the game packages
/// it prints (one per line). Err on any failure so no partial applist
/// is written and a later run can retry.
fn dump_game_packages() -> Result<BTreeSet<String>, String> {
    let result = dump_game_packages_inner();
    // One-shot dump: never leave the extracted dex behind in /data/local/tmp.
    let _ = fs::remove_dir_all(RUNTIME_DIR);
    result
}

fn dump_game_packages_inner() -> Result<BTreeSet<String>, String> {
    ensure_dex().map_err(|e| format!("extract gamelist dex: {e}"))?;

    let mut cmd = Command::new(APP_PROCESS_BIN);
    for (k, v) in crate::screenrec::load_android_runtime_env() {
        cmd.env(k, v);
    }
    let mut child = cmd
        .arg("/system/bin")
        .arg("zx.azenith.gamelist.GameListMain")
        .env("CLASSPATH", RUNTIME_DEX)
        .stdin(Stdio::null())
        .stdout(Stdio::piped())
        .stderr(Stdio::piped())
        .spawn()
        .map_err(|e| format!("spawn app_process failed: {e}"))?;

    // Drain both pipes on helper threads so the child can never block on a
    // full pipe while we poll it against the deadline.
    fn drain<R: std::io::Read + Send + 'static>(
        pipe: Option<R>,
    ) -> std::thread::JoinHandle<Vec<u8>> {
        std::thread::spawn(move || {
            let mut buf = Vec::new();
            if let Some(mut p) = pipe {
                let _ = p.read_to_end(&mut buf);
            }
            buf
        })
    }
    let out_handle = drain(child.stdout.take());
    let err_handle = drain(child.stderr.take());

    let deadline = std::time::Instant::now() + DUMP_TIMEOUT;
    let mut timed_out = false;
    let status = loop {
        match child.try_wait() {
            Ok(Some(st)) => break Some(st),
            Ok(None) => {
                if std::time::Instant::now() >= deadline {
                    timed_out = true;
                    let _ = child.kill();
                    let _ = child.wait();
                    break None;
                }
                std::thread::sleep(std::time::Duration::from_millis(100));
            }
            Err(e) => {
                let _ = child.kill();
                let _ = child.wait();
                return Err(format!("wait for app_process failed: {e}"));
            }
        }
    };

    let stdout = out_handle.join().unwrap_or_default();
    let stderr = err_handle.join().unwrap_or_default();
    let packages: BTreeSet<String> = String::from_utf8_lossy(&stdout)
        .lines()
        .map(str::trim)
        .filter(|s| is_valid_package(s))
        .map(str::to_string)
        .collect();

    if timed_out {
        // The helper prints the whole list before its JVM lingers on
        // non-daemon framework threads, so a non-empty result is still valid.
        if packages.is_empty() {
            return Err(format!(
                "game dump timed out after {}s with no output",
                DUMP_TIMEOUT.as_secs()
            ));
        }
        crate::log_warn!(
            "gamelist",
            "game dump helper did not exit in time, killed it (games={})",
            packages.len()
        );
        return Ok(packages);
    }

    match status {
        Some(st) if st.success() => Ok(packages),
        Some(st) => Err(format!(
            "game dump failed exit={:?} stderr={}",
            st.code(),
            String::from_utf8_lossy(&stderr).trim()
        )),
        None => Err("game dump ended without a status".to_string()),
    }
}

/// Generate `gamelist/azenithApplist.json` from the installed
/// game-category apps. Returns `Ok(Some(count))` when a new applist was
/// written, `Ok(None)` when one already existed and was left untouched.
pub fn generate_game_list() -> Result<Option<usize>, String> {
    let target = crate::core::GAMELIST;
    if Path::new(target).exists() {
        return Ok(None);
    }

    let games = dump_game_packages()?;

    let mut map = serde_json::Map::new();
    for pkg in &games {
        map.insert(pkg.clone(), default_game_entry());
    }
    let content = serde_json::to_string_pretty(&serde_json::Value::Object(map))
        .map_err(|e| format!("serialize applist: {e}"))?;

    if let Some(parent) = Path::new(target).parent() {
        fs::create_dir_all(parent).map_err(|e| format!("create gamelist dir: {e}"))?;
    }
    let tmp = format!("{target}.tmp");
    fs::write(&tmp, format!("{content}\n")).map_err(|e| format!("write applist: {e}"))?;
    let _ = fs::set_permissions(&tmp, fs::Permissions::from_mode(0o644));
    fs::rename(&tmp, target).map_err(|e| {
        let _ = fs::remove_file(&tmp);
        format!("rename applist into place: {e}")
    })?;

    Ok(Some(games.len()))
}

/// Fill an empty/fresh applist with the installed games without ever
/// blocking daemon startup: the scan runs on a background thread and retries
/// a few times in case PackageManager is not ready yet.
pub fn start_background_population() {
    let _ = std::thread::Builder::new()
        .name("az-gamelist-init".into())
        .spawn(|| {
            for attempt in 1..=3u32 {
                match dump_game_packages() {
                    Ok(games) => {
                        let matched: Vec<&String> = games.iter().collect();
                        insert_games_into_applist(&matched);
                        crate::log_info!(
                            "gamelist",
                            "background gamelist scan done games={}",
                            games.len()
                        );
                        return;
                    }
                    Err(e) => {
                        crate::log_warn!(
                            "gamelist",
                            "background gamelist scan failed attempt={attempt}/3: {e}"
                        );
                        std::thread::sleep(std::time::Duration::from_secs(10));
                    }
                }
            }
        });
}

const PACKAGES_LIST_DIR: &str = "/data/system";
const PACKAGES_LIST_PATH: &str = "/data/system/packages.list";

fn read_installed_packages_set() -> BTreeSet<String> {
    let mut set = BTreeSet::new();
    let Ok(raw) = fs::read_to_string(PACKAGES_LIST_PATH) else {
        return set;
    };
    for line in raw.lines() {
        if let Some(pkg) = line.split_whitespace().next() {
            if is_valid_package(pkg) {
                set.insert(pkg.to_string());
            }
        }
    }
    set
}

fn append_new_games_to_applist(new_pkgs: &[String]) {
    if new_pkgs.is_empty() {
        return;
    }
    let games = match dump_game_packages() {
        Ok(g) => g,
        Err(e) => {
            crate::log_warn!("gamelist", "auto-add game dump failed: {e}");
            return;
        }
    };

    let matched: Vec<&String> = new_pkgs.iter().filter(|p| games.contains(*p)).collect();
    insert_games_into_applist(&matched);
}

/// Merge `matched` into `azenithApplist.json`, keeping every existing entry
/// (and the user's per-game tweaks) untouched.
fn insert_games_into_applist(matched: &[&String]) {
    if matched.is_empty() {
        return;
    }

    let target = crate::core::GAMELIST;
    let mut root_map = fs::read_to_string(target)
        .ok()
        .and_then(|s| serde_json::from_str::<serde_json::Value>(&s).ok())
        .and_then(|v| match v {
            serde_json::Value::Object(m) => Some(m),
            _ => None,
        })
        .unwrap_or_default();

    let mut added = Vec::new();
    for pkg in matched {
        if !root_map.contains_key(pkg.as_str()) {
            root_map.insert((*pkg).clone(), default_game_entry());
            added.push(pkg.as_str());
        }
    }
    if added.is_empty() {
        return;
    }

    let Ok(encoded) = serde_json::to_string_pretty(&serde_json::Value::Object(root_map)) else {
        return;
    };
    let payload = format!("{encoded}\n");
    if let Some(parent) = Path::new(target).parent() {
        let _ = fs::create_dir_all(parent);
    }
    if archconfig::write_atomic_in_dir(Path::new(target), payload.as_bytes(), 0o644).is_ok() {
        archconfig::mirror_to_app_api(Path::new(crate::core::GAMELIST_APP), payload.as_bytes());
        for pkg in added {
            crate::log_info!("gamelist", "auto-added newly installed game pkg={pkg}");
        }
    }
}

fn remove_uninstalled_games_from_applist(removed_pkgs: &[String]) {
    if removed_pkgs.is_empty() {
        return;
    }
    let target = crate::core::GAMELIST;
    let Ok(raw) = fs::read_to_string(target) else {
        return;
    };
    let Some(mut root_map) = serde_json::from_str::<serde_json::Value>(&raw)
        .ok()
        .and_then(|v| match v {
            serde_json::Value::Object(m) => Some(m),
            _ => None,
        })
    else {
        return;
    };

    let mut removed = Vec::new();
    for pkg in removed_pkgs {
        if root_map.remove(pkg).is_some() {
            removed.push(pkg.as_str());
        }
    }
    if removed.is_empty() {
        return;
    }

    let Ok(encoded) = serde_json::to_string_pretty(&serde_json::Value::Object(root_map)) else {
        return;
    };
    let payload = format!("{encoded}\n");
    if archconfig::write_atomic_in_dir(Path::new(target), payload.as_bytes(), 0o644).is_ok() {
        archconfig::mirror_to_app_api(Path::new(crate::core::GAMELIST_APP), payload.as_bytes());
        for pkg in removed {
            crate::log_info!("gamelist", "auto-removed uninstalled game pkg={pkg}");
        }
    }
}

/// Starts a background `inotify` watcher on `/data/system/packages.list`
/// (zero CPU while idle) that detects newly installed games via
/// `azenith_gamelist.dex` and removes uninstalled games from
/// `azenithApplist.json`.
pub fn start_package_install_watcher() {
    use std::ffi::CString;
    use std::os::raw::c_void;
    use std::sync::atomic::{AtomicBool, Ordering};
    use std::time::Duration;

    static STARTED: AtomicBool = AtomicBool::new(false);
    if STARTED.swap(true, Ordering::SeqCst) {
        return;
    }

    let _ = std::thread::Builder::new()
        .name("az-pkg-watch".into())
        .spawn(|| {
            let mut known = read_installed_packages_set();
            let fd = unsafe {
                crate::android_ffi::inotify_init1(crate::android_ffi::IN_CLOEXEC as i32)
            };
            if fd < 0 {
                crate::log_warn!("gamelist", "inotify_init1 failed for package watcher");
                return;
            }
            let Ok(c_dir) = CString::new(PACKAGES_LIST_DIR) else {
                unsafe { libc::close(fd) };
                return;
            };
            let mask = crate::android_ffi::IN_MOVED_TO | crate::android_ffi::IN_CLOSE_WRITE;
            let wd = unsafe { crate::android_ffi::inotify_add_watch(fd, c_dir.as_ptr(), mask) };
            if wd < 0 {
                crate::log_warn!("gamelist", "inotify_add_watch({PACKAGES_LIST_DIR}) failed");
                unsafe { libc::close(fd) };
                return;
            }
            crate::log_info!(
                "gamelist",
                "package install watcher started (tracked={})",
                known.len()
            );

            let mut buf = [0u8; 4096];
            loop {
                let n = unsafe { libc::read(fd, buf.as_mut_ptr() as *mut c_void, buf.len()) };
                if n <= 0 {
                    std::thread::sleep(Duration::from_millis(250));
                    continue;
                }
                let mut saw_pkg_list = false;
                let mut offset = 0usize;
                let hdr_size = std::mem::size_of::<libc::inotify_event>();
                while offset + hdr_size <= n as usize {
                    let ev = unsafe { &*(buf.as_ptr().add(offset) as *const libc::inotify_event) };
                    let name_len = ev.len as usize;
                    let name_start = offset + hdr_size;
                    let name_end = (name_start + name_len).min(n as usize);
                    if name_len > 0 && name_end > name_start {
                        let name_bytes = &buf[name_start..name_end];
                        let trimmed = name_bytes.split(|&b| b == 0).next().unwrap_or(&[]);
                        if trimmed == b"packages.list" {
                            saw_pkg_list = true;
                        }
                    }
                    offset += hdr_size + name_len;
                }
                if !saw_pkg_list {
                    continue;
                }
                // Brief settle delay so PackageManager finishes committing install metadata.
                std::thread::sleep(Duration::from_millis(800));
                let current = read_installed_packages_set();
                if current.is_empty() {
                    continue;
                }
                let new_pkgs: Vec<String> = current.difference(&known).cloned().collect();
                let removed_pkgs: Vec<String> = known.difference(&current).cloned().collect();
                known = current;
                if !new_pkgs.is_empty() {
                    append_new_games_to_applist(&new_pkgs);
                }
                if !removed_pkgs.is_empty() {
                    remove_uninstalled_games_from_applist(&removed_pkgs);
                }
            }
        });
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn default_entry_matches_prebuilt_template_keys() {
        let entry = default_game_entry();
        let obj = entry.as_object().unwrap();
        assert_eq!(obj.len(), 9);
        for key in [
            "perf_lite_mode",
            "dnd_on_gaming",
            "app_priority",
            "game_preload",
            "refresh_rate",
            "renderer",
            "resolution_downscale",
            "resolution_fps",
            "bypass_charging",
        ] {
            assert!(obj.contains_key(key), "missing key {key}");
        }
        assert_eq!(obj["resolution_fps"], "60");
        assert_eq!(obj["perf_lite_mode"], "default");
    }

    #[test]
    fn package_name_validation() {
        assert!(is_valid_package("com.garena.game.df"));
        assert!(is_valid_package("com.mobile.legends"));
        assert!(!is_valid_package(""));
        assert!(!is_valid_package("com.example.game; rm -rf /"));
        assert!(!is_valid_package("com/example/game"));
        assert!(!is_valid_package("com.example.game\ncom.other"));
    }
}
