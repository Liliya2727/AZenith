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
// ---------------- package manager helpers: uid -> package ----------------
use std::collections::HashMap;
use std::sync::{LazyLock, Mutex};

use crate::codes::codes;
use crate::rbinder;

static UID_CACHE: LazyLock<Mutex<HashMap<i32, String>>> =
    LazyLock::new(|| Mutex::new(HashMap::new()));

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
