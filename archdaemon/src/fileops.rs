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

//! File operations, centralized wrapper around std::fs with Result-based errors.
//!
//! Provides safe file I/O primitives replacing scattered std::fs calls.

use std::fs;
use std::io::{BufRead, BufReader};

/// Read entire file as UTF-8 string.
pub fn read_string(path: &str) -> Option<String> {
    fs::read_to_string(path).ok()
}

/// Read entire file as UTF-8 string, returning Result.
pub fn read_string_result(path: &str) -> Result<String, std::io::Error> {
    fs::read_to_string(path)
}

/// Read first line of a file (trimmed of newline).
pub fn read_first_line(path: &str) -> Option<String> {
    let file = fs::File::open(path).ok()?;
    BufReader::new(file)
        .lines()
        .next()
        .and_then(|l| l.ok())
        .map(|s| s.trim_end_matches('\n').to_string())
}

/// Read a file as integer (trimmed).
pub fn read_int(path: &str) -> Option<i32> {
    read_string(path).and_then(|s| s.trim().parse::<i32>().ok())
}

/// Write string content to file (truncate if exists).
pub fn write_string(path: &str, content: &str) -> Result<(), std::io::Error> {
    fs::write(path, content)
}

/// Write string content, ignoring errors (best-effort).
pub fn write_string_best_effort(path: &str, content: &str) {
    let _ = fs::write(path, content);
}

/// Remove a file, ignoring errors.
pub fn remove_file_best_effort(path: &str) {
    let _ = fs::remove_file(path);
}

/// Create directory and all parents (best-effort).
pub fn create_dir_all_best_effort(path: &str) {
    let _ = fs::create_dir_all(path);
}

/// Check if file exists.
pub fn exists(path: &str) -> bool {
    fs::metadata(path).is_ok()
}

/// Get file size in bytes.
pub fn size(path: &str) -> Option<u64> {
    fs::metadata(path).ok().map(|m| m.len())
}
