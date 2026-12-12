// Copyright (C) 2026 Zexshia
//
// This program is free software: you can redistribute it and/or modify
// it under the terms of the GNU General Public License as published by
// the Free Software Foundation, version 3.
//
// This program is distributed in the hope that it will be useful,
// but WITHOUT ANY WARRANTY; without even the implied warranty of
// MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
// GNU General Public License for more details.
//
// You should have received a copy of the GNU General Public License
// along with this program.  If not, see <https://www.gnu.org/licenses/>.
//
// ---------------- package manager helpers: uid -> package, package -> label ----------------
use std::collections::HashMap;
use std::sync::{LazyLock, Mutex};

use crate::codes::{codes, codes_opt};
use crate::log::debug;
use crate::rbinder;

static UID_CACHE: LazyLock<Mutex<HashMap<i32, String>>> =
    LazyLock::new(|| Mutex::new(HashMap::new()));
static LABEL_CACHE: LazyLock<Mutex<HashMap<String, String>>> =
    LazyLock::new(|| Mutex::new(HashMap::new()));

/// Keep the label cache small, it only grows with the number of apps the user
/// ever opened.
const MAX_LABEL_CACHE: usize = 128;
/// uid -> package is a small mapping of apps currently seen by the process
/// observer; bound it so a long-running daemon cannot grow it without limit.
const MAX_UID_CACHE: usize = 512;

/// Package name of a uid (IPackageManager.getNameForUid).
pub(crate) fn pkg_of_uid(uid: i32) -> Option<String> {
    if let Some(p) = UID_CACHE.lock().unwrap_or_else(|e| e.into_inner()).get(&uid) {
        return Some(p.clone());
    }
    let binder = rbinder::service("package")?;
    // The cache lock is NOT held during the synchronous call to system_server.
    let mut reply = rbinder::transact("package", &binder, codes().pm_name, |p| {
        let _ = p.write_i32(uid);
    })?;
    let name: String = reply.read().ok()?;
    if name.is_empty() { return None; }
    let mut g = UID_CACHE.lock().unwrap_or_else(|e| e.into_inner());
    if g.len() >= MAX_UID_CACHE { g.clear(); }
    g.insert(uid, name.clone());
    Some(name)
}

/// Human readable label of a package ("MT Manager" for "bin.mt.plus").
///
/// Android 16 removed getApplicationLabel() from the AIDL, so the label is read
/// from the APK resources instead (see [`crate::label`]); the package name is
/// only used when even that fails.
pub(crate) fn label_of(pkg: &str) -> String {
    if pkg.is_empty() || pkg == "none" || pkg == "unknown" { return "Unknown".to_string(); }
    if let Some(l) = LABEL_CACHE.lock().unwrap_or_else(|e| e.into_inner()).get(pkg) {
        return l.clone();
    }
    let label = fetch_label(pkg)
        .or_else(|| crate::label::apk_label(pkg))
        .map(|l| sanitize(&l))
        .unwrap_or_else(|| {
            debug!("no label for {pkg}, using the package name");
            pkg.to_string()
        });
    let mut g = LABEL_CACHE.lock().unwrap_or_else(|e| e.into_inner());
    if g.len() >= MAX_LABEL_CACHE { g.clear(); }
    g.insert(pkg.to_string(), label.clone());
    label
}

/// system_status is line based, so a label must stay on one line.
fn sanitize(s: &str) -> String {
    let s: String = s.chars().map(|c| if c.is_control() { ' ' } else { c }).collect();
    s.split_whitespace().collect::<Vec<_>>().join(" ")
}

/// IPackageManager.getApplicationLabel(packageName, userId).
fn fetch_label(pkg: &str) -> Option<String> {
    let code = codes_opt()?.app_label;
    if code == 0 { return None; } // not available on this ROM
    let binder = rbinder::service("package")?;
    let mut reply = rbinder::transact("package", &binder, code, |p| {
        let _ = p.write(pkg);
        let _ = p.write_i32(0); // user 0 (owner)
    })?;
    // CharSequence reply: int32 kind (0=null, 1=String, 2=SpannedString,
    // 3=CharSequenceParcelable) followed by the value itself.
    let kind = reply.read_i32().ok()?;
    let mut label = String::new();
    if kind == 1 {
        if let Ok(s) = reply.read::<String>() {
            label = s.trim().to_string();
        }
    } else if kind != 0 {
        debug!("getApplicationLabel: unsupported CharSequence kind {kind}");
    }
    (!label.is_empty()).then_some(label)
}
