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

use std::collections::VecDeque;
use nix::time::{ clock_gettime, ClockId };
use std::fs;
use std::path::PathBuf;

use super::constants::*; // Import constants

// ============================================================================
// MONOTONIC TIME UTILITIES
// ============================================================================

pub fn get_monotonic_time() -> u64 {
    clock_gettime(ClockId::CLOCK_MONOTONIC)
        .map(|ts| ts.tv_sec() as u64)
        .unwrap_or(0)
}

// ============================================================================
// UTILITY FUNCTIONS
// ============================================================================

pub fn get_wall_time() -> u64 {
    use std::time::{ SystemTime, UNIX_EPOCH };
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| (d.as_millis() / 1000) as u64)
        .unwrap_or(0)
}

pub fn get_data_path() -> PathBuf {
    let path = PathBuf::from(DEFAULT_DATA_PATH);

    if let Err(e) = fs::create_dir_all(&path) {
        eprintln!("Failed to create data dir {:?}: {}. Falling back.", path, e);
        let fallback_path = PathBuf::from("/data/local/tmp/rynx_thermal_data");
        if fs::create_dir_all(&fallback_path).is_ok() {
            return fallback_path;
        }
        return path;
    }

    // One-time brand migration: if the new dir has no learning.dat yet, copy
    // one over from a legacy rianixia dir so history isn't lost on upgrade.
    let new_dat = path.join(LEARNING_DATA_FILENAME);
    if !new_dat.exists() {
        for legacy in LEGACY_DATA_PATHS {
            let legacy_dat = PathBuf::from(legacy).join(LEARNING_DATA_FILENAME);
            if legacy_dat.exists() {
                match fs::copy(&legacy_dat, &new_dat) {
                    Ok(_) => {
                        eprintln!("Migrated learning data from {}", legacy);
                        break;
                    }
                    Err(e) => {
                        eprintln!("Failed to migrate learning data from {}: {}", legacy, e);
                    }
                }
            }
        }
    }

    path
}

pub fn get_thermal_path() -> String {
    BATTERY_TEMP_PATH.to_string()
}

// ============================================================================
// TEMPERATURE FILTER
// ============================================================================

pub struct TemperatureFilter {
    pub values: VecDeque<i32>,
    pub window_size: usize,
}

impl TemperatureFilter {
    pub fn new(window_size: usize) -> Self {
        TemperatureFilter {
            values: VecDeque::with_capacity(window_size),
            window_size,
        }
    }

    pub fn add(&mut self, temp: i32) {
        if self.values.len() >= self.window_size {
            self.values.pop_front();
        }
        self.values.push_back(temp);
    }

    pub fn get_ewma(&self, alpha: f32) -> i32 {
        if self.values.is_empty() {
            return 0;
        }
        let mut ewma = self.values.front().copied().unwrap() as f32;
        for &val in self.values.iter().skip(1) {
            ewma += alpha * ((val as f32) - ewma);
        }
        ewma as i32
    }
}
