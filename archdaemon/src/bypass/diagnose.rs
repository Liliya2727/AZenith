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


use crate::core::BypassNode;
use crate::fileops;
use crate::{log_info, log_warn};

use super::*;
use super::io::access;
use super::nodetest::{node_quality, wait_for_settled_baseline};
use super::pending::replay_pending_at;

// ---------------------------------------------------------------------------
// check_bypass_compatibility
// ---------------------------------------------------------------------------

/// Save the last scan to disk so its result can still be inspected after the
/// console is gone or the app was closed.
pub(super) fn write_check_report(lines: &[String], result: &str) -> String {
    let path = format!("{}/last_check", crate::core::BYPASSCHG_CONFIG);
    let stamp = std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|d| d.as_secs())
        .unwrap_or(0);
    let mut text = format!("unix_time={stamp}\nresult={result}\n");
    for line in lines {
        text.push_str(line);
        text.push('\n');
    }
    fileops::write_string_best_effort(&path, &text);
    path
}

pub fn check_bypass_compatibility() -> i32 {
    println!("\u{1b}[36m[Standby Charge Compatibility Check]\u{1b}[0m Initializing...");

    replay_pending_restore();

    std::thread::sleep(std::time::Duration::from_secs(5));

    let baseline_ma = match test_preflight() {
        Ok(ma) => ma,
        Err(reason) => {
            println!("\u{1b}[33m[!] WARNING:\u{1b}[0m {reason}");
            log_warn!("bypass", "compatibility check aborted reason={}", reason);
            return -1;
        }
    };
    println!(
        "\u{1b}[90m[i] Baseline battery current: {} mA (driver unit {})\u{1b}[0m",
        baseline_ma,
        current_unit_label()
    );

    let total_nodes = BYPASS_LIST.len();

    let mut report: Vec<String> = Vec::new();
    let mut available: Vec<&BypassNode> = Vec::new();

    for node in &BYPASS_LIST {
        if access(node.path) != 0 {
            println!(
                "\u{1b}[90m[-] Node {:<25}: Not Found, skipping...\u{1b}[0m",
                node.name
            );
            report.push(format!(
                "{:<28} path={} verdict=path_not_found",
                node.name, node.path
            ));
        } else if super::nodes::is_auto_scan_unsafe(node.name) {
            println!(
                "\u{1b}[33m[!] Node {:<25}: Skipped in auto-scan (known latch/reboot risk; use --testbypass {} to test manually)\u{1b}[0m",
                node.name, node.name
            );
            report.push(format!(
                "{:<28} path={} verdict=skipped_unsafe_auto_scan",
                node.name, node.path
            ));
        } else {
            available.push(node);
        }
    }

    let skipped_count = total_nodes - available.len();
    let available_count = available.len();

    println!(
        "\u{1b}[90m[i] {} of {} nodes exist on this device, testing every one of them\u{1b}[0m",
        available_count, total_nodes
    );

    // Every available node is tested, not just the first one that works: the
    // ranking below needs a measured comparison, and the per-node verdicts are
    // what the diagnosis report is for.
    let mut working: Vec<(&BypassNode, NodeTestOutcome)> = Vec::new();

    for (index, node) in available.iter().enumerate() {
        println!(
            "\n\u{1b}[1;32m[+]\u{1b}[0m Testing Node ({}/{}): \u{1b}[1;37m{}\u{1b}[0m",
            index + 1,
            available_count,
            node.name
        );

        // A node that was just restored leaves the charger renegotiating, so
        // give the charge current time to come back and settle before judging.
        if index > 0 {
            let settled = wait_for_settled_baseline();
            println!(
                "\u{1b}[90m[i] Baseline before this node: {} mA\u{1b}[0m",
                if settled < 0 { "?".to_string() } else { settled.to_string() }
            );
        }

        let outcome = test_node(node, true);
        let (steady, restored_pct) = node_quality(&outcome);
        report.push(format!(
            "{:<28} path={} baseline={} median={} input={} samples={} steady={}% restore={}% verdict={}",
            node.name,
            node.path,
            outcome.baseline_ma,
            outcome.battery_ma,
            outcome.input_ma.map(|v| v.to_string()).unwrap_or_else(|| "-".to_string()),
            outcome.samples,
            steady,
            restored_pct,
            outcome.verdict.describe()
        ));

        if outcome.verdict == NodeVerdict::Aborted {
            println!("\n\u{1b}[33m[!] ABORTED\u{1b}[0m {}: {}", node.name, outcome.verdict.describe());
            log_warn!("bypass", "compatibility check aborted node={} reason=signal", node.name);
            let report_path = write_check_report(&report, "aborted");
            println!("\u{1b}[33m[INFO]\u{1b}[0m Result saved to {}", report_path);
            return -1;
        }

        if matches!(
            outcome.verdict,
            NodeVerdict::RestoreFailed { .. } | NodeVerdict::NoRecovery { .. }
        ) {
            println!(
                "\n\u{1b}[1;31m[!] HALTED\u{1b}[0m {}: {}",
                node.name,
                outcome.verdict.describe()
            );
            println!(
                "\u{1b}[33m[INFO]\u{1b}[0m Stopping scan so remaining nodes are not written while charging is unrecovered. Reboot if charging does not resume."
            );
            log_warn!(
                "bypass",
                "compatibility check halted node={} verdict={:?}",
                node.name,
                outcome.verdict
            );
            let report_path = write_check_report(&report, "aborted_restore_failed");
            println!("\u{1b}[33m[INFO]\u{1b}[0m Result saved to {}", report_path);
            return -1;
        }

        if outcome.verdict == NodeVerdict::Pass {
            println!(
                "\n\u{1b}[1;32m[SUCCESS]\u{1b}[0m {} stops charging: {} mA (baseline {} mA)",
                node.name, outcome.battery_ma, outcome.baseline_ma
            );
            log_info!(
                "bypass",
                "node accepted name={} baseline_ma={} battery_ma={} input_ma={:?} samples={}",
                node.name, outcome.baseline_ma, outcome.battery_ma, outcome.input_ma, outcome.samples
            );
            working.push((node, outcome));
        } else {
            println!("\n\u{1b}[31m[FAILED]\u{1b}[0m {}: {}", node.name, outcome.verdict.describe());
            log_warn!(
                "bypass",
                "node rejected name={} verdict={:?} baseline_ma={} battery_ma={} input_ma={:?} samples={}",
                node.name, outcome.verdict, outcome.baseline_ma, outcome.battery_ma, outcome.input_ma, outcome.samples
            );
        }

        println!("------------------------------------------");
        std::thread::sleep(std::time::Duration::from_millis(300));
    }

    if !working.is_empty() {
        // Best first: steadiest zero-current window, then the cleanest restore.
        // `sort_by` is stable, so identical scores keep the list order and the
        // choice stays deterministic across runs.
        working.sort_by(|a, b| node_quality(&b.1).cmp(&node_quality(&a.1)));

        println!(
            "\n\u{1b}[1;37m[RESULTS]\u{1b}[0m {} of {} node(s) on this device can stop charging, best first:",
            working.len(),
            available_count
        );
        for (rank, (node, outcome)) in working.iter().enumerate() {
            let (steady, restored_pct) = node_quality(outcome);
            println!(
                "  {}. \u{1b}[32m{:<24}\u{1b}[0m steady {:>3}% | restore {:>3}% | {:>5} mA",
                rank + 1,
                node.name,
                steady,
                restored_pct,
                outcome.battery_ma
            );
        }

        let (chosen, chosen_outcome) = &working[0];
        let (steady, restored_pct) = node_quality(chosen_outcome);
        println!(
            "\n\u{1b}[1;32m[SUCCESS]\u{1b}[0m Found working node: \u{1b}[1m{}\u{1b}[0m",
            chosen.name
        );
        println!(
            "\u{1b}[32m[INFO]\u{1b}[0m Best of {} working node(s): steady {}%, restore {}%.",
            working.len(),
            steady,
            restored_pct
        );
        println!(
            "\u{1b}[32m[INFO]\u{1b}[0m Process finished. {} tested, {} skipped.",
            available_count, skipped_count
        );
        println!(
            "\u{1b}[33m[INFO]\u{1b}[0m Configuration left unchanged; apply the node above to use it."
        );

        log_info!(
            "bypass",
            "compatible node found name={} working={} tested={} skipped={} steady={} restore={}",
            chosen.name, working.len(), available_count, skipped_count, steady, restored_pct
        );

        let report_path = write_check_report(&report, "compatible_node_found");
        println!("\u{1b}[32m[INFO]\u{1b}[0m Result saved to {}", report_path);

        return 0;
    }

    println!("\n\u{1b}[1;31m[-]\u{1b}[0m Final Result: No compatible standby charge node found.");
    println!("\u{1b}[33m[INFO]\u{1b}[0m Summary: {} Scanned, {} Tested, {} Skipped.\u{1b}[0m", total_nodes, available_count, skipped_count);

    // A scan is a diagnostic, not a decision: leave the stored configuration
    // alone so the result stays visible and the path remains available for a
    // later restore.
    if let Err(reason) = replay_pending_at(PENDING_RESTORE_FILE) {
        println!("\u{1b}[1;31m[!]\u{1b}[0m {}", reason);
        log_warn!(
            "bypass",
            "compatibility check failed but restore is unresolved reason={} configuration_kept=1",
            reason
        );
    }

    let current_path = archconfig::load().standby_path;
    if current_path.is_empty() || current_path == "UNSUPPORTED" {
        println!("\u{1b}[33m[INFO]\u{1b}[0m Configuration left unchanged (no bypass path configured).");
    } else {
        println!(
            "\u{1b}[33m[INFO]\u{1b}[0m Configuration left unchanged (bypasspath={}).",
            current_path
        );
    }

    let report_path = write_check_report(&report, "no_compatible_node");
    println!("\u{1b}[33m[INFO]\u{1b}[0m Result saved to {}", report_path);
    1
}

// ---------------------------------------------------------------------------
// test_bypass_node_by_name
// ---------------------------------------------------------------------------
pub fn test_bypass_node_by_name(name: &str) -> i32 {
    if name.is_empty() {
        eprintln!("\u{1b}[31m[ERROR]\u{1b}[0m No bypass node name provided.");
        return 1;
    }

    for node in &BYPASS_LIST {
        if node.name == name {
            replay_pending_restore();
            return test_single_node(node);
        }
    }

    eprintln!("\u{1b}[31m[ERROR]\u{1b}[0m Bypass node not found: {name}");
    println!("\u{1b}[33m[INFO]\u{1b}[0m Use --bypasspathlist to see available nodes.");
    2
}

pub(super) fn test_single_node(node: &BypassNode) -> i32 {
    println!("\n\u{1b}[36m[Standby Charge Test - Single Node]\u{1b}[0m Initializing...");

    std::thread::sleep(std::time::Duration::from_secs(2));

    let baseline_ma = match test_preflight() {
        Ok(ma) => ma,
        Err(reason) => {
            println!("\u{1b}[33m[!] WARNING:\u{1b}[0m {reason}");
            log_warn!("bypass", "single node test aborted reason={}", reason);
            return -1;
        }
    };

    if access(node.path) != 0 {
        println!("\u{1b}[31m[ERROR]\u{1b}[0m Node path not found: {}", node.path);
        return 2;
    }

    println!("\n\u{1b}[1;32m[+]\u{1b}[0m Testing Node: \u{1b}[1;37m{}\u{1b}[0m", node.name);
    println!("    Path: {}", node.path);
    println!(
        "\u{1b}[90m[i] Baseline battery current: {} mA (driver unit {})\u{1b}[0m",
        baseline_ma,
        current_unit_label()
    );

    let outcome = test_node(node, true);

    if outcome.verdict == NodeVerdict::Pass {
        let (steady, restored_pct) = node_quality(&outcome);
        println!(
            "\n\u{1b}[1;32m[SUCCESS]\u{1b}[0m Node is compatible: \u{1b}[1m{}\u{1b}[0m ({} mA, baseline {} mA, steady {}%, restore {}%)",
            node.name, outcome.battery_ma, outcome.baseline_ma, steady, restored_pct
        );
        log_info!(
            "bypass",
            "single node test success name={} baseline_ma={} battery_ma={} input_ma={:?} samples={}",
            node.name, outcome.baseline_ma, outcome.battery_ma, outcome.input_ma, outcome.samples
        );
        return 0;
    }

    if outcome.verdict == NodeVerdict::Aborted {
        println!("\n\u{1b}[33m[!] ABORTED\u{1b}[0m {}", outcome.verdict.describe());
        log_warn!("bypass", "single node test aborted name={} reason=signal", node.name);
        return -1;
    }

    println!("\n\u{1b}[31m[FAILED]\u{1b}[0m {}: {}", node.name, outcome.verdict.describe());
    log_warn!(
        "bypass",
        "single node test failed name={} verdict={:?} baseline_ma={} battery_ma={} input_ma={:?} samples={}",
        node.name, outcome.verdict, outcome.baseline_ma, outcome.battery_ma, outcome.input_ma, outcome.samples
    );
    1
}

// ---------------------------------------------------------------------------
// print_bypass_path_list
// ---------------------------------------------------------------------------
pub fn print_bypass_path_list() {
    println!("\n\u{1b}[36m[AZenith Available Standby Charge Path List]\u{1b}[0m");
    println!("---------------------------------------------------------------------------------------");
    println!(" {:<30} | {:<10} | {}", "NODE NAME", "STATUS", "SYSFS/PROC PATH");
    println!("---------------------------------------------------------------------------------------");

    let mut found_count = 0;

    for node in &BYPASS_LIST {
        if access(node.path) == 0 {
            println!(" \u{1b}[1;32m{:<30}\u{1b}[0m | \u{1b}[32m[FOUND]\u{1b}[0m    | {}", node.name, node.path);
            found_count += 1;
        } else {
            println!(" \u{1b}[90m{:<30} | [NOT FOUND] | {}\u{1b}[0m", node.name, node.path);
        }
    }

    println!("---------------------------------------------------------------------------------------");
    println!("\u{1b}[36m[SUMMARY]\u{1b}[0m Total Nodes: {} | Available on this device: \u{1b}[1;32m{}\u{1b}[0m\n", BYPASS_LIST.len(), found_count);
}

