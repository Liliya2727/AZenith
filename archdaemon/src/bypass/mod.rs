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

//! Bypass charging logic.
//! Bypass charging logic.

mod battery;
mod control;
mod diagnose;
mod dynamic;
mod guard;
mod io;
mod nodes;
mod nodetest;
mod pending;

pub use self::battery::{
    current_unit_label, is_discharging, is_plugged, read_battery_status,
    read_current_ma, read_current_ma_checked, read_input_current_ma, read_ma,
};
pub use self::control::{disable_bypass, enable_bypass};
pub use self::diagnose::{check_bypass_compatibility, print_bypass_path_list, test_bypass_node_by_name};
pub use self::dynamic::{BYPASS_CMD_PATH, handle_dynamic_bypass, set_session_bypass_override};
pub use self::guard::BypassGuard;
pub use self::io::echo_to_file;
pub use self::nodes::BYPASS_LIST;
pub use self::nodetest::{test_node, test_preflight, NodeTestOutcome, NodeVerdict};
pub use self::pending::{replay_pending_restore, restore_pending, PENDING_RESTORE_FILE};
