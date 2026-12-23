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

use std::sync::{ atomic::{ AtomicBool, Ordering }, Arc };
use std::time::Duration;
use crate::thermalcore_bin::monitor::ThermalMonitor;

const ARCHDAEMON_LOCK_PATH: &str = "/data/adb/.config/AZenith/.lock";

fn archdaemon_lock_held() -> bool {
    let Ok(c_path) = std::ffi::CString::new(ARCHDAEMON_LOCK_PATH) else { return false };
    let fd = unsafe { libc::open(c_path.as_ptr(), libc::O_RDONLY | libc::O_CLOEXEC) };
    if fd < 0 {
        return false;
    }
    let held = unsafe {
        let mut fl = std::mem::zeroed::<libc::flock>();
        fl.l_type = libc::F_WRLCK as i16;
        fl.l_whence = libc::SEEK_SET as i16;
        fl.l_start = 0;
        fl.l_len = 0;
        libc::fcntl(fd, libc::F_GETLK, &mut fl as *mut libc::flock) != -1
            && fl.l_type != libc::F_UNLCK as i16
    };
    unsafe { libc::close(fd) };
    held
}

fn spawn_archdaemon_watcher(term_flag: Arc<AtomicBool>) {
    let _ = std::thread::Builder::new()
        .name("az-thermal-parent".into())
        .spawn(move || {
            while archdaemon_lock_held() {
                std::thread::sleep(Duration::from_millis(250));
            }
            term_flag.store(true, Ordering::SeqCst);
        });
}

pub(crate) fn run(args: Vec<String>) -> i32 {
    {
        if args.len() > 1 && args[1] == "--simulate" {
            if args.len() < 3 {
                eprintln!("Usage: {} --simulate <trace_file.json>", args[0]);
                return 1;
            }
            match crate::thermalcore_bin::simulator::ThermalSimulator::new(&args[2]) {
                Ok(mut sim) => {
                    sim.run_simulation();
                    return 0;
                }
                Err(e) => {
                    eprintln!("Failed to initialize simulator: {}", e);
                    return 1;
                }
            }
        }
        if args.len() > 1 && args[1] == "--replay" {
            if args.len() < 3 {
                eprintln!("Usage: {} --replay <thermal-decisions.jsonl>", args[0]);
                return 1;
            }
            return crate::thermalcore_bin::offline::run(&args[2]);
        }
        if args.len() > 1 && args[1] == "--train-bandit" {
            if args.len() < 4 {
                eprintln!(
                    "Usage: {} --train-bandit <thermal-decisions.jsonl> <output-bandit.dat>",
                    args[0]
                );
                return 1;
            }
            return crate::thermalcore_bin::offline::train_bandit(&args[2], &args[3]);
        }
    }

    if !archdaemon_lock_held() {
        eprintln!("archdaemon is not running; refusing to start thermalcore");
        return 1;
    }

    let term_flag = Arc::new(AtomicBool::new(false));
    spawn_archdaemon_watcher(Arc::clone(&term_flag));
    if
        let Err(e) = signal_hook::flag::register(
            signal_hook::consts::SIGTERM,
            Arc::clone(&term_flag)
        )
    {
        eprintln!("Failed to register SIGTERM: {}", e);
    }
    if
        let Err(e) = signal_hook::flag::register(
            signal_hook::consts::SIGINT,
            Arc::clone(&term_flag)
        )
    {
        eprintln!("Failed to register SIGINT: {}", e);
    }

    let mut monitor = ThermalMonitor::new();

    if let Err(e) = monitor.run(term_flag) {
        monitor.logger.error(&format!("Fatal runtime error: {}", e));
        monitor.logger.info("Saving data on fatal error...");

        if let Err(save_e) = monitor.learning_data.save() {
            monitor.logger.error(
                &format!("Failed to save learning data on error exit: {}", save_e)
            );
        }
        return 1;
    }

    monitor.logger.info("Rynx Thermal Core shutting down.");

    // monitor.user_pattern_tracker.finalize_session();

    if let Err(save_e) = monitor.learning_data.save() {
        monitor.logger.error(&format!("Failed to save data on clean exit: {}", save_e));
    }
    monitor.logger.info("Save complete. Exiting.");
    0
}
