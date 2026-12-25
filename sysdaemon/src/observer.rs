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
// ---------------- AMS observer (IProcessObserver) ----------------
//
// The callbacks are oneway calls from system_server, they must return fast:
// they only parse the event and push it into a channel. The worker thread
// updates the state and publishes the files.
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::mpsc::{self, Sender};
use std::sync::{Arc, Mutex, OnceLock};
use std::thread;
use std::time::Duration;

use crate::codes::codes;
use crate::log::{debug, error, info, warn};
use crate::pkg::pkg_of_uid;
use crate::rbinder;
use crate::state;

pub(crate) enum Event {
    /// An activity of the app came to the foreground.
    Foreground { pid: i32, uid: i32 },
    /// A new app process was started.
    Started { pid: i32, uid: i32, pkg: String, main: bool },
    /// An app process died.
    Died { pid: i32, uid: i32 },
}

static TX: OnceLock<Sender<Event>> = OnceLock::new();

fn send(ev: Event) {
    if let Some(tx) = TX.get()
        && tx.send(ev).is_err()
    {
        error!("event channel closed, event dropped");
    }
}

/// Start the worker that processes the observer events.
pub(crate) fn start() {
    let (tx, rx) = mpsc::channel::<Event>();
    if TX.set(tx).is_err() { return; }
    thread::spawn(move || {
        while let Ok(ev) = rx.recv() {
            match ev {
                Event::Foreground { pid, uid } => {
                    if !state::is_app(uid) { continue; }
                    // The package of the foreground process: the process table
                    // knows the package of every pid it has seen, /proc is the
                    // fallback for the pids that were started before the
                    // observer was registered, the uid lookup is the last
                    // resort.
                    let known_pid = state::pkg_of_pid(pid);
                    let pkg = known_pid
                        .clone()
                        .or_else(|| crate::procs::pkg_of(pid))
                        .or_else(|| pkg_of_uid(uid));
                    match pkg {
                        Some(pkg) => {
                            if known_pid.is_none() {
                                let main = crate::procs::is_main_process(pid, &pkg);
                                state::add_proc(pid, &pkg, uid, main);
                            }
                            if state::is_game_pkg(&pkg) {
                                if let Some(false) = crate::focused::confirms_focused(&pkg) {
                                    info!(
                                        "foreground: ignoring transient game [{pkg}] pid={pid} (not focused root task)"
                                    );
                                    continue;
                                }
                            }
                            state::set_focused(&pkg, pid, uid, "foreground");
                        }
                        None => debug!("foreground: pid={pid} uid={uid}: package name not found"),
                    }
                }
                Event::Started { pid, uid, pkg, main } => {
                    if !state::is_app(uid) { continue; }
                    // onProcessStarted usually carries the package name; when it
                    // is null (some processes) the uid lookup is used instead.
                    let pkg = if pkg.is_empty() {
                        match pkg_of_uid(uid) {
                            Some(p) => p,
                            None => continue,
                        }
                    } else {
                        pkg
                    };
                    // Without a usable name the /proc cmdline still tells a main
                    // process from a ":service" one.
                    let main = main || crate::procs::is_main_process(pid, &pkg);
                    debug!("process started: pid={pid} uid={uid} pkg={pkg} main={main}");
                    state::add_proc(pid, &pkg, uid, main);
                }
                Event::Died { pid, uid } => {
                    debug!("onProcessDied: pid={pid} uid={uid}");
                    state::remove_proc(pid, "process died");
                }
            }
        }
        info!("event worker stopped");
    });
}

// ---------------- callbacks from AMS (oneway, must be fast) ----------------

struct ProcessObserverStub;

impl rsbinder::Remotable for ProcessObserverStub {
    fn descriptor() -> &'static str {
        "android.app.IProcessObserver"
    }

    fn on_transact(
        &self,
        code: rsbinder::TransactionCode,
        reader: &mut rsbinder::Parcel,
        _reply: &mut rsbinder::Parcel,
    ) -> rsbinder::Result<()> {
        let c = codes();
        if c.fg_act != 0 && code == c.fg_act {
            let pid = reader.read_i32().unwrap_or(-1);
            let uid = reader.read_i32().unwrap_or(-1);
            let fg = reader.read_bool().unwrap_or(false);
            if fg {
                send(Event::Foreground { pid, uid });
            }
            return Ok(());
        }
        if c.proc_started != 0 && code == c.proc_started {
            // IProcessObserver.onProcessStarted since Android 14 is
            //   (int pid, int processUid, int packageUid, String packageName, String processName)
            // so the third field is an int, not a string. The process name
            // carries the ":service" suffix, so it also tells a main
            // process from an auxiliary one.
            let pid = reader.read_i32().unwrap_or(-1);
            let process_uid = reader.read_i32().unwrap_or(-1);
            let package_uid = reader.read_i32().unwrap_or(-1);
            let _pkg_name: String = reader.read().unwrap_or_default();
            let proc_name: String = reader.read().unwrap_or_default();
            let name = proc_name.trim();
            let pkg = crate::procs::base_pkg(name).unwrap_or_default();
            let main = !pkg.is_empty() && name == pkg;
            let uid = if process_uid > 0 { process_uid } else { package_uid };
            debug!("onProcessStarted: pid={pid} uid={uid} pkg=[{pkg}] main={main}");
            // An empty package name is resolved from the uid by the worker.
            if !pkg.is_empty() || crate::state::is_app(uid) {
                send(Event::Started { pid, uid, pkg, main });
            }
            return Ok(());
        }
        if c.died != 0 && code == c.died {
            let pid = reader.read_i32().unwrap_or(-1);
            let uid = reader.read_i32().unwrap_or(-1);
            send(Event::Died { pid, uid });
            return Ok(());
        }
        if c.fg_svc != 0 && code == c.fg_svc {
            return Ok(());
        }
        warn!("unknown transaction from the observer: code={code}");
        Err(rsbinder::StatusCode::UnknownTransaction)
    }

    fn on_dump(&self, _writer: &mut dyn std::io::Write, _args: &[String]) -> rsbinder::Result<()> {
        Ok(())
    }
}

/// Strong reference keeping the registered observer binder alive for the
/// process lifetime (dropping it would unregister the callback).
static REGISTERED_OBSERVER: Mutex<Option<rsbinder::SIBinder>> = Mutex::new(None);
static RECONNECTING: AtomicBool = AtomicBool::new(false);

/// Register the process observer with ActivityManager over rsbinder.
/// Returns false when the registration transaction fails; callers degrade
/// to focused-task polling.
pub(crate) fn register(am: &rsbinder::SIBinder) -> bool {
    let binder = rsbinder::Binder::new(ProcessObserverStub);
    let sibinder = rsbinder::Interface::as_binder(&binder);
    let ok = rbinder::transact("activity", am, codes().reg, |p| {
        let _ = p.write(&sibinder);
    })
    .is_some();
    if ok {
        if let Ok(mut slot) = REGISTERED_OBSERVER.lock() {
            *slot = Some(sibinder);
        }
    }
    ok
}

struct AmDeathRecipient;

impl rsbinder::DeathRecipient for AmDeathRecipient {
    fn binder_died(&self, _who: &rsbinder::WIBinder) {
        if RECONNECTING.swap(true, Ordering::SeqCst) {
            return;
        }
        error!("ActivityManager died (system_server restart), scheduling reconnect");
        thread::spawn(|| {
            let mut reconnected = false;
            for _ in 0..60 {
                thread::sleep(Duration::from_secs(1));
                if let Some(am_binder) = rbinder::service("activity") {
                    if let Some(recipient) = AM_DEATH_RECIPIENT.get() {
                        match am_binder.link_to_death_arc(recipient) {
                            Ok(()) => debug!("linkToDeath re-registered on ActivityManager"),
                            Err(e) => warn!("linkToDeath re-register failed: {e}"),
                        }
                    }
                    if register(&am_binder) {
                        info!("reconnected to ActivityManager after system_server restart");
                    } else {
                        warn!("reconnected to ActivityManager, but registerProcessObserver failed");
                    }
                    reconnected = true;
                    break;
                }
            }
            if !reconnected {
                warn!("ActivityManager did not return within 60s after death");
            }
            RECONNECTING.store(false, Ordering::SeqCst);
        });
    }
}

/// Kept alive for the process lifetime: the death link holds only a weak
/// reference to the recipient.
static AM_DEATH_RECIPIENT: OnceLock<Arc<AmDeathRecipient>> = OnceLock::new();

/// Link a death recipient on the ActivityManager binder. The daemon exits
/// on AM death so its supervisor restarts it against the new system_server.
pub(crate) fn link_am_death(am: &rsbinder::SIBinder) {
    let recipient = Arc::new(AmDeathRecipient);
    if AM_DEATH_RECIPIENT.set(recipient.clone()).is_err() {
        return;
    }
    match am.link_to_death_arc(&recipient) {
        Ok(()) => debug!("linkToDeath registered on ActivityManager"),
        Err(e) => warn!("linkToDeath failed: {e}"),
    }
}
