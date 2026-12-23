use std::sync::{ atomic::{ AtomicBool }, Arc };
use crate::thermalcore_bin::monitor::ThermalMonitor;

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

    let term_flag = Arc::new(AtomicBool::new(false));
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
