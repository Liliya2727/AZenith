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
    let _ = fs::set_permissions(RUNTIME_DEX, fs::Permissions::from_mode(0o644));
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
    let output = cmd
        .arg("/system/bin")
        .arg("zx.azenith.gamelist.GameListMain")
        .env("CLASSPATH", RUNTIME_DEX)
        .stdin(Stdio::null())
        .output()
        .map_err(|e| format!("spawn app_process failed: {e}"))?;

    if !output.status.success() {
        return Err(format!(
            "game dump failed exit={:?} stderr={}",
            output.status.code(),
            String::from_utf8_lossy(&output.stderr).trim()
        ));
    }

    Ok(String::from_utf8_lossy(&output.stdout)
        .lines()
        .map(str::trim)
        .filter(|s| is_valid_package(s))
        .map(str::to_string)
        .collect())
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
