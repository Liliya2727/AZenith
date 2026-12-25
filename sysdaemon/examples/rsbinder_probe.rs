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

//! Spike: prove the rsbinder kernel transport + service-manager protocol
//! works on a real Android device, standalone (no libbinder_ndk is loaded
//! by this binary). Run as root: `rsbinder_probe`.

use rsbinder::{hub, ProcessState};

fn main() {
    ProcessState::init_default().expect("ProcessState::init_default");
    ProcessState::start_thread_pool();

    let mut found = 0;
    for name in [
        "window",
        "activity",
        "activity_task",
        "power",
        "notification",
        "display",
        "SurfaceFlinger",
    ] {
        match hub::check_service(name) {
            Some(_) => {
                found += 1;
                println!("service {name}: OK");
            }
            None => println!("service {name}: NOT FOUND"),
        }
    }

    let services = hub::list_services(0);
    println!("list_services(0): {} entries", services.len());
    let services_all = hub::list_services(-1);
    println!("list_services(-1): {} entries", services_all.len());
    let services = if services_all.is_empty() { services } else { services_all };
    for name in ["window", "activity", "SurfaceFlinger"] {
        println!("list contains {name}: {}", services.iter().any(|s| s == name));
    }

    println!("probe done: {found}/7 services found");
}
