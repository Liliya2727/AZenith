//
// Copyright (C) 2026-2027 Zexshia
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
//      http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.
//

pub(crate) mod utils;
mod chipsets;
mod profiles;
pub(crate) mod prefs;
pub(crate) mod utility;

use std::path::Path;
use std::process::Command;
use crate::profiles_bin::profiles::*;
use crate::profiles_bin::utils::*;

pub(crate) fn run(args: Vec<String>) -> i32 {

    if args.len() > 1 {
        match args[1].as_str() {
            "0" | "initialize" => initialize(),
            "1" | "performance_profile" => performance_profile(),
            "2" | "balanced_profile" => balanced_profile(),
            "refresh_perf_lite" => {
                balanced_profile();
                performance_profile();
            }
            "3" | "eco_mode" => eco_mode(),
            "applyfreqbalance" => applyfreqbalance(),
            "applyfreqgame" => applyfreqgame(),
            // Merged from binpreferenced. Same caller verification applies.
            "apply" | "prefs" | "preferenced" => {
                prefs::prefsettings();
                unsafe { libc::sync() };
            }
            // Merged from binutils.
            "setsgov" => if args.len() > 2 { utility::setsgov(&args[2]) },
            "setsIO" => if args.len() > 2 { utility::sets_io(&args[2]) },
            "setsMaliGov" => if args.len() > 2 { utility::sets_mali_gov(&args[2]) },
            "setthermalcore" => if args.len() > 2 { utility::setthermalcore(&args[2]) },
            "checkmalipath" => utility::check_mali_path(),
            "FSTrim" => utility::fstrim(),
            "enableDND" => utility::enable_dnd(),
            "disableDND" => utility::disable_dnd(),
            "setrefreshrates" => if args.len() > 2 { utility::setrefreshrates(&args[2]) },
            "restartservice" => utility::restartservice(),
            "setrender" => if args.len() > 2 { utility::setrender(&args[2]) },
            _ => {
                if Path::new(&args[1]).exists() || args[1].contains('.') {
                    let _ = Command::new(&args[1])
                        .args(&args[2..])
                        .status();
                }
            }
        }
    }
    0
}

/// Run a profiles dispatch in a fresh child process of this binary
/// (`--profiles-run <cmd>`, handled in `main`). Profile application stays
/// process-isolated exactly as when it was a separate binary: a panic or
/// hang in profile code cannot take the daemon down with it.
pub(crate) fn run_detached(args: &[&str]) {
    if let Ok(exe) = std::env::current_exe() {
        let _ = Command::new(exe).arg("--profiles-run").args(args).status();
    }
}
