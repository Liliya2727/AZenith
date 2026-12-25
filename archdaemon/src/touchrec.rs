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

//! Native touchscreen recorder (`/dev/input/eventX` evdev) and playback
//! engine (`/dev/uinput` virtual multitouch touchscreen).

use serde::{Deserialize, Serialize};
use std::fs;
use std::io::Write;
use std::mem;
use std::os::unix::io::RawFd;
use std::path::Path;
use std::sync::Arc;
use std::sync::atomic::{AtomicBool, Ordering};
use std::thread;
use std::time::{Duration, Instant};

const EV_SYN: u16 = 0x00;
const EV_KEY: u16 = 0x01;
const EV_ABS: u16 = 0x03;

const SYN_REPORT: u16 = 0x00;
const BTN_TOUCH: u16 = 0x14a;

const ABS_MT_SLOT: u16 = 0x2f;
const ABS_MT_TOUCH_MAJOR: u16 = 0x30;
const ABS_MT_POSITION_X: u16 = 0x35;
const ABS_MT_POSITION_Y: u16 = 0x36;
const ABS_MT_TRACKING_ID: u16 = 0x39;
const ABS_MT_PRESSURE: u16 = 0x3a;

const INPUT_PROP_DIRECT: libc::c_ulong = 0x01;
const ABS_CNT: usize = 64;
const BUS_VIRTUAL: u16 = 0x06;
const MAX_RECORD_EVENTS: usize = 500_000;

const IOC_NONE: u32 = 0;
const IOC_WRITE: u32 = 1;
const IOC_READ: u32 = 2;

const fn ioc(dir: u32, ty: u32, nr: u32, size: u32) -> u32 {
    (dir << 30) | (size << 16) | (ty << 8) | nr
}

const EVIOCGID: u32 = ioc(IOC_READ, b'E' as u32, 0x02, mem::size_of::<InputId>() as u32);

const fn eviocgprop(len: u32) -> u32 {
    ioc(IOC_READ, b'E' as u32, 0x09, len)
}

const fn eviocgmtslots(len: u32) -> u32 {
    ioc(IOC_READ, b'E' as u32, 0x0a, len)
}

const fn eviocgbit(ev: u32, len: u32) -> u32 {
    ioc(IOC_READ, b'E' as u32, 0x20 + ev, len)
}

const fn eviocgabs(abs: u32) -> u32 {
    ioc(IOC_READ, b'E' as u32, 0x40 + abs, mem::size_of::<libc::input_absinfo>() as u32)
}

const UI_DEV_CREATE: u32 = ioc(IOC_NONE, b'U' as u32, 1, 0);
const UI_DEV_DESTROY: u32 = ioc(IOC_NONE, b'U' as u32, 2, 0);
const UI_SET_EVBIT: u32 = ioc(IOC_WRITE, b'U' as u32, 100, mem::size_of::<libc::c_int>() as u32);
const UI_SET_KEYBIT: u32 = ioc(IOC_WRITE, b'U' as u32, 101, mem::size_of::<libc::c_int>() as u32);
const UI_SET_ABSBIT: u32 = ioc(IOC_WRITE, b'U' as u32, 103, mem::size_of::<libc::c_int>() as u32);
const UI_SET_PROPBIT: u32 = ioc(IOC_WRITE, b'U' as u32, 110, mem::size_of::<libc::c_int>() as u32);

#[repr(C)]
struct InputId {
    bustype: u16,
    vendor: u16,
    product: u16,
    version: u16,
}

#[repr(C)]
struct UinputUserDev {
    name: [u8; 80],
    id: InputId,
    ff_effects_max: u32,
    absmax: [i32; ABS_CNT],
    absmin: [i32; ABS_CNT],
    absfuzz: [i32; ABS_CNT],
    absflat: [i32; ABS_CNT],
}

#[derive(Serialize, Deserialize, Debug, Clone)]
pub struct TouchRecording {
    #[serde(default)]
    pub event_path: Option<String>,
    pub max_x: i32,
    pub max_y: i32,
    pub duration_ms: u64,
    /// Compact tuples: `[dt_us, type, code, value]`
    pub events: Vec<[i64; 4]>,
}

struct TouchDeviceInfo {
    path: String,
    max_x: i32,
    max_y: i32,
}

fn bit_is_set(buf: &[u8], bit: usize) -> bool {
    let idx = bit / 8;
    let mask = 1u8 << (bit % 8);
    buf.get(idx).map(|b| (b & mask) != 0).unwrap_or(false)
}

fn probe_touch_device(path: &str) -> Option<(TouchDeviceInfo, bool)> {
    let cpath = std::ffi::CString::new(path).ok()?;
    let fd = unsafe { libc::open(cpath.as_ptr(), libc::O_RDONLY | libc::O_NONBLOCK) };
    if fd < 0 {
        return None;
    }

    // Skip virtual input devices (including our own uinput fallback).
    let mut id: InputId = unsafe { mem::zeroed() };
    if unsafe { libc::ioctl(fd, EVIOCGID as _, &mut id) } >= 0 && id.bustype == BUS_VIRTUAL {
        unsafe { libc::close(fd) };
        return None;
    }

    let mut ev_bits = [0u8; 8];
    let mut abs_bits = [0u8; 16];
    let ok_ev = unsafe { libc::ioctl(fd, eviocgbit(0, ev_bits.len() as u32) as _, ev_bits.as_mut_ptr()) } >= 0;
    let ok_abs = ok_ev
        && bit_is_set(&ev_bits, EV_ABS as usize)
        && unsafe {
            libc::ioctl(
                fd,
                eviocgbit(EV_ABS as u32, abs_bits.len() as u32) as _,
                abs_bits.as_mut_ptr(),
            )
        } >= 0;

    let result = if ok_abs
        && bit_is_set(&abs_bits, ABS_MT_POSITION_X as usize)
        && bit_is_set(&abs_bits, ABS_MT_POSITION_Y as usize)
    {
        let mut abs_x: libc::input_absinfo = unsafe { mem::zeroed() };
        let mut abs_y: libc::input_absinfo = unsafe { mem::zeroed() };
        let gx = unsafe { libc::ioctl(fd, eviocgabs(ABS_MT_POSITION_X as u32) as _, &mut abs_x) } >= 0;
        let gy = unsafe { libc::ioctl(fd, eviocgabs(ABS_MT_POSITION_Y as u32) as _, &mut abs_y) } >= 0;
        let mut prop_bits = [0u8; 4];
        let is_direct = unsafe {
            libc::ioctl(fd, eviocgprop(prop_bits.len() as u32) as _, prop_bits.as_mut_ptr())
        } >= 0
            && bit_is_set(&prop_bits, INPUT_PROP_DIRECT as usize);
        if gx && gy && abs_x.maximum > 0 && abs_y.maximum > 0 {
            Some((
                TouchDeviceInfo {
                    path: path.to_string(),
                    max_x: abs_x.maximum,
                    max_y: abs_y.maximum,
                },
                is_direct,
            ))
        } else {
            None
        }
    } else {
        None
    };

    unsafe { libc::close(fd) };
    result
}

fn find_touchscreen() -> Option<TouchDeviceInfo> {
    let entries = fs::read_dir("/dev/input").ok()?;
    let mut paths: Vec<(u32, String)> = entries
        .filter_map(|e| e.ok())
        .filter_map(|e| {
            let name = e.file_name().into_string().ok()?;
            let idx_str = name.strip_prefix("event")?;
            let idx = idx_str.parse::<u32>().ok()?;
            Some((idx, format!("/dev/input/{name}")))
        })
        .collect();
    paths.sort_by_key(|(idx, _)| *idx);

    let mut fallback: Option<TouchDeviceInfo> = None;
    for (_, path) in paths {
        if let Some((info, is_direct)) = probe_touch_device(&path) {
            if is_direct {
                return Some(info);
            }
            if fallback.is_none() {
                fallback = Some(info);
            }
        }
    }
    fallback
}

fn write_status(status_path: Option<&str>, text: &str) {
    if let Some(p) = status_path {
        let _ = fs::write(p, text);
    }
}

fn install_stop_flag() -> Arc<AtomicBool> {
    let stop = Arc::new(AtomicBool::new(false));
    let _ = signal_hook::flag::register(signal_hook::consts::SIGTERM, Arc::clone(&stop));
    let _ = signal_hook::flag::register(signal_hook::consts::SIGINT, Arc::clone(&stop));
    stop
}

fn event_time_us(ev: &libc::input_event) -> i64 {
    if ev.time.tv_sec == 0 && ev.time.tv_usec == 0 {
        return 0;
    }
    (ev.time.tv_sec as i64)
        .saturating_mul(1_000_000)
        .saturating_add(ev.time.tv_usec as i64)
}

fn is_recorded_event(ev: &libc::input_event) -> bool {
    match ev.type_ {
        EV_SYN => ev.code == SYN_REPORT,
        EV_KEY => ev.code == BTN_TOUCH,
        EV_ABS => matches!(
            ev.code,
            ABS_MT_SLOT
                | ABS_MT_TRACKING_ID
                | ABS_MT_POSITION_X
                | ABS_MT_POSITION_Y
                | ABS_MT_TOUCH_MAJOR
                | ABS_MT_PRESSURE
        ),
        _ => false,
    }
}

/// Record multitouch events from the physical touchscreen.
/// Stays in `standby` until the first touch down, then records until SIGTERM/SIGINT
/// or `stop_flag_path` is created.
pub fn cmd_record(out_path: &str, status_path: Option<&str>, stop_flag_path: Option<&str>) -> i32 {
    let Some(dev) = find_touchscreen() else {
        eprintln!("touchrec: no multitouch touchscreen found");
        write_status(status_path, "error:no_touchscreen");
        return 1;
    };

    let cpath = match std::ffi::CString::new(dev.path.as_str()) {
        Ok(c) => c,
        Err(_) => return 1,
    };
    let fd = unsafe { libc::open(cpath.as_ptr(), libc::O_RDONLY | libc::O_NONBLOCK) };
    if fd < 0 {
        eprintln!("touchrec: failed to open {}", dev.path);
        write_status(status_path, "error:open_failed");
        return 1;
    }

    let stop = install_stop_flag();
    if let Some(sf) = stop_flag_path {
        let _ = fs::remove_file(sf);
    }
    write_status(status_path, "standby");

    let mut started = false;
    let mut start_instant = Instant::now();
    let mut last_event_instant = Instant::now();
    let mut last_ev_us: Option<i64> = None;
    let mut events: Vec<[i64; 4]> = Vec::with_capacity(4096);
    let mut pending_batch: Vec<libc::input_event> = Vec::with_capacity(32);

    let ev_size = mem::size_of::<libc::input_event>();
    let mut buf = [0u8; mem::size_of::<libc::input_event>() * 64];

    while !stop.load(Ordering::Relaxed) {
        if let Some(sf) = stop_flag_path {
            if Path::new(sf).exists() {
                break;
            }
        }
        let mut pfd = libc::pollfd {
            fd,
            events: libc::POLLIN,
            revents: 0,
        };
        let pr = unsafe { libc::poll(&mut pfd, 1, 25) };
        if pr <= 0 {
            continue;
        }
        let n = unsafe { libc::read(fd, buf.as_mut_ptr() as *mut libc::c_void, buf.len()) };
        if n <= 0 {
            continue;
        }
        let count = (n as usize) / ev_size;
        let now = Instant::now();

        for i in 0..count {
            let ev: libc::input_event = unsafe {
                std::ptr::read_unaligned(buf.as_ptr().add(i * ev_size) as *const libc::input_event)
            };
            if !is_recorded_event(&ev) {
                continue;
            }
            if !started {
                pending_batch.push(ev);
                if ev.type_ == EV_SYN && ev.code == SYN_REPORT {
                    let has_touch_down = pending_batch.iter().any(|e| {
                        (e.type_ == EV_ABS && e.code == ABS_MT_TRACKING_ID && e.value >= 0)
                            || (e.type_ == EV_KEY && e.code == BTN_TOUCH && e.value == 1)
                    });
                    if has_touch_down {
                        started = true;
                        start_instant = now;
                        last_event_instant = now;
                        let ev_us = event_time_us(&ev);
                        last_ev_us = if ev_us > 0 { Some(ev_us) } else { None };
                        write_status(status_path, "recording");
                        for pe in pending_batch.drain(..) {
                            events.push([0, pe.type_ as i64, pe.code as i64, pe.value as i64]);
                        }
                    } else {
                        pending_batch.clear();
                    }
                }
            } else {
                let ev_us = event_time_us(&ev);
                let dt_us = if ev_us > 0 {
                    match last_ev_us {
                        Some(prev) => {
                            let d = (ev_us - prev).max(0);
                            if ev_us >= prev {
                                last_ev_us = Some(ev_us);
                            }
                            d
                        }
                        None => {
                            last_ev_us = Some(ev_us);
                            0
                        }
                    }
                } else {
                    now.duration_since(last_event_instant).as_micros() as i64
                };
                last_event_instant = now;
                events.push([dt_us, ev.type_ as i64, ev.code as i64, ev.value as i64]);
                if events.len() >= MAX_RECORD_EVENTS {
                    stop.store(true, Ordering::Relaxed);
                    break;
                }
            }
        }
    }

    unsafe { libc::close(fd) };

    if !started || events.is_empty() {
        write_status(status_path, "cancelled");
        return 0;
    }

    // Trim the trailing tap on the floating Stop button (if a short touch occurred
    // within the last 220ms right before stopping).
    trim_trailing_stop_tap(&mut events);

    let total_us: i64 = events.iter().map(|e| e[0].max(0)).sum();
    let duration_ms = ((total_us as u64) / 1000).max(start_instant.elapsed().as_millis().min(1) as u64);

    let rec = TouchRecording {
        event_path: Some(dev.path),
        max_x: dev.max_x,
        max_y: dev.max_y,
        duration_ms,
        events,
    };

    if let Some(parent) = Path::new(out_path).parent() {
        let _ = fs::create_dir_all(parent);
    }
    match serde_json::to_string(&rec) {
        Ok(json) => {
            let tmp_path = format!("{out_path}.tmp");
            if let Err(e) = fs::write(&tmp_path, json).and_then(|_| fs::rename(&tmp_path, out_path)) {
                let _ = fs::remove_file(&tmp_path);
                eprintln!("touchrec: failed writing {out_path}: {e}");
                write_status(status_path, "error:write_failed");
                return 1;
            }
        }
        Err(e) => {
            eprintln!("touchrec: serialize error: {e}");
            write_status(status_path, "error:serialize_failed");
            return 1;
        }
    }

    write_status(status_path, "done");
    0
}

fn trim_trailing_stop_tap(events: &mut Vec<[i64; 4]>) {
    // Walk backward up to 220ms looking for a fresh touch-down (ABS_MT_TRACKING_ID >= 0)
    // that happened right before the user tapped the floating Stop button.
    let mut accum_us: i64 = 0;
    let mut cut_idx: Option<usize> = None;
    for i in (0..events.len()).rev() {
        let [dt, ty, code, val] = events[i];
        accum_us += dt.max(0);
        if accum_us > 220_000 {
            break;
        }
        if ty == EV_ABS as i64 && code == ABS_MT_TRACKING_ID as i64 && val >= 0 {
            // Cut just after the previous SYN_REPORT before this touch-down.
            let mut j = i;
            while j > 0 {
                j -= 1;
                if events[j][1] == EV_SYN as i64 && events[j][2] == SYN_REPORT as i64 {
                    cut_idx = Some(j + 1);
                    break;
                }
            }
            break;
        }
    }
    if let Some(idx) = cut_idx {
        if idx > 0 {
            events.truncate(idx);
        }
    }
}

fn push_evdev_event(buf: &mut Vec<libc::input_event>, ty: u16, code: u16, value: i32) {
    let mut ev: libc::input_event = unsafe { mem::zeroed() };
    ev.type_ = ty;
    ev.code = code;
    ev.value = value;
    buf.push(ev);
}

fn flush_evdev_events(fd: RawFd, buf: &mut Vec<libc::input_event>) {
    if buf.is_empty() {
        return;
    }
    let byte_len = buf.len() * mem::size_of::<libc::input_event>();
    let mut ptr = buf.as_ptr() as *const u8;
    let mut remaining = byte_len;
    while remaining > 0 {
        let written = unsafe { libc::write(fd, ptr as *const libc::c_void, remaining) };
        if written <= 0 {
            break;
        }
        let w = written as usize;
        ptr = unsafe { ptr.add(w) };
        remaining = remaining.saturating_sub(w);
    }
    buf.clear();
}

/// Query the kernel's live `ABS_MT_TRACKING_ID` for slots `0..=max_slot` via `EVIOCGMTSLOTS`.
fn read_mt_tracking_ids(fd: RawFd, max_slot: usize) -> Option<[i32; 10]> {
    let nslots = (max_slot + 1).min(10);
    #[repr(C)]
    struct MtSlotsReq {
        code: u32,
        values: [i32; 10],
    }
    let mut req = MtSlotsReq {
        code: ABS_MT_TRACKING_ID as u32,
        values: [-1; 10],
    };
    let byte_len = mem::size_of::<u32>() + nslots * mem::size_of::<i32>();
    let rc = unsafe { libc::ioctl(fd, eviocgmtslots(byte_len as u32) as _, &mut req) };
    if rc < 0 {
        return None;
    }
    Some(req.values)
}

/// On shared physical evdev, a concurrent real-finger IRQ can preempt `dev->mt->slot`
/// between our `ABS_MT_SLOT` and `ABS_MT_TRACKING_ID = -1` events, leaving a playback
/// slot permanently latched `>= 0` (ghost "O" touch). Verify against kernel truth via
/// `EVIOCGMTSLOTS` and emit a batched release retry for any playback slot still stuck.
fn heal_stuck_playback_slots(
    fd: RawFd,
    active_slots: &[bool; 10],
    slot_offset: usize,
    max_slot: usize,
    is_uinput: bool,
    frame_buf: &mut Vec<libc::input_event>,
) {
    if is_uinput || slot_offset == 0 {
        return;
    }
    let end = max_slot.min(active_slots.len().saturating_sub(1));
    for attempt in 0..4 {
        let Some(ids) = read_mt_tracking_ids(fd, end) else {
            return;
        };
        let mut any_stuck = false;
        for slot in slot_offset..=end {
            if !active_slots[slot] && ids[slot] >= 0 {
                push_evdev_event(frame_buf, EV_ABS, ABS_MT_SLOT, slot as i32);
                push_evdev_event(frame_buf, EV_ABS, ABS_MT_TRACKING_ID, -1);
                any_stuck = true;
            }
        }
        if !any_stuck {
            return;
        }
        push_evdev_event(frame_buf, EV_ABS, ABS_MT_SLOT, 0);
        push_evdev_event(frame_buf, EV_SYN, SYN_REPORT, 0);
        flush_evdev_events(fd, frame_buf);
        if attempt < 3 {
            thread::sleep(Duration::from_millis(2));
        }
    }
}

fn remap_playback_slot(
    rec_slot: usize,
    slot_map: &mut [Option<usize>; 10],
    active_slots: &[bool; 10],
    slot_offset: usize,
    max_slot: usize,
    cursor: &mut usize,
) -> usize {
    let safe_rec = rec_slot.min(slot_map.len() - 1);
    if slot_offset == 0 {
        return safe_rec.min(max_slot);
    }
    if let Some(mapped) = slot_map[safe_rec] {
        return mapped;
    }
    let capacity = max_slot.saturating_sub(slot_offset) + 1;
    let start = (*cursor).clamp(slot_offset, max_slot);
    for i in 0..capacity {
        let candidate = slot_offset + ((start - slot_offset + i) % capacity);
        if !active_slots[candidate] {
            slot_map[safe_rec] = Some(candidate);
            *cursor = slot_offset + ((candidate - slot_offset + 1) % capacity);
            return candidate;
        }
    }
    // All playback slots are simultaneously active; reuse deterministically.
    let fallback = slot_offset + (safe_rec % capacity);
    slot_map[safe_rec] = Some(fallback);
    fallback
}

fn release_active_slots(
    fd: RawFd,
    active_slots: &mut [bool; 10],
    slot_offset: usize,
    max_slot: usize,
    is_uinput: bool,
    force_btn_touch_up: bool,
) {
    let end = max_slot.min(active_slots.len().saturating_sub(1));
    let mut buf: Vec<libc::input_event> = Vec::with_capacity(32);

    // First batched pass: release every tracked active playback slot (or all playback slots on exit).
    let mut released_any = false;
    for slot in slot_offset..=end {
        if active_slots[slot] || force_btn_touch_up {
            push_evdev_event(&mut buf, EV_ABS, ABS_MT_SLOT, slot as i32);
            push_evdev_event(&mut buf, EV_ABS, ABS_MT_TRACKING_ID, -1);
            active_slots[slot] = false;
            released_any = true;
        }
    }

    // On physical evdev, never force BTN_TOUCH=0 while a real user finger is down in slots 0..slot_offset.
    let phys_finger_down = if !is_uinput && slot_offset > 0 {
        read_mt_tracking_ids(fd, end)
            .map(|ids| (0..slot_offset).any(|s| ids[s] >= 0))
            .unwrap_or(false)
    } else {
        false
    };

    if released_any || force_btn_touch_up {
        if force_btn_touch_up && !phys_finger_down {
            push_evdev_event(&mut buf, EV_KEY, BTN_TOUCH, 0);
        }
        push_evdev_event(&mut buf, EV_ABS, ABS_MT_SLOT, 0);
        push_evdev_event(&mut buf, EV_SYN, SYN_REPORT, 0);
        flush_evdev_events(fd, &mut buf);
    } else {
        push_evdev_event(&mut buf, EV_ABS, ABS_MT_SLOT, 0);
        flush_evdev_events(fd, &mut buf);
    }

    // Verify via EVIOCGMTSLOTS on physical evdev and retry if a concurrent Stop-button IRQ
    // stole `dev->mt->slot` during the release pass.
    if !is_uinput && slot_offset > 0 {
        for attempt in 0..10 {
            let Some(ids) = read_mt_tracking_ids(fd, end) else {
                break;
            };
            let mut still_stuck = false;
            for slot in slot_offset..=end {
                if ids[slot] >= 0 {
                    push_evdev_event(&mut buf, EV_ABS, ABS_MT_SLOT, slot as i32);
                    push_evdev_event(&mut buf, EV_ABS, ABS_MT_TRACKING_ID, -1);
                    still_stuck = true;
                }
            }
            if !still_stuck {
                break;
            }
            let any_phys_down = (0..slot_offset).any(|s| ids[s] >= 0);
            if force_btn_touch_up && !any_phys_down {
                push_evdev_event(&mut buf, EV_KEY, BTN_TOUCH, 0);
            }
            push_evdev_event(&mut buf, EV_ABS, ABS_MT_SLOT, 0);
            push_evdev_event(&mut buf, EV_SYN, SYN_REPORT, 0);
            flush_evdev_events(fd, &mut buf);
            if attempt < 9 {
                thread::sleep(Duration::from_millis(8));
            }
        }
    }
}

fn open_physical_touchscreen(preferred_path: Option<&str>) -> Option<(RawFd, i32, i32, i32)> {
    // Re-validate preferred_path via ioctl so reboot-shifted /dev/input/eventN indices
    // never open a non-touchscreen node or pair mismatched max_x/max_y bounds.
    let info = preferred_path
        .and_then(|p| probe_touch_device(p).map(|(d, _)| d))
        .or_else(find_touchscreen)?;

    let cpath = std::ffi::CString::new(info.path.as_str()).ok()?;
    let mut fd = unsafe { libc::open(cpath.as_ptr(), libc::O_RDWR) };
    if fd < 0 {
        fd = unsafe { libc::open(cpath.as_ptr(), libc::O_WRONLY) };
        if fd < 0 {
            return None;
        }
    }
    let mut slot_info: libc::input_absinfo = unsafe { mem::zeroed() };
    let max_slot = if unsafe { libc::ioctl(fd, eviocgabs(ABS_MT_SLOT as u32) as _, &mut slot_info) } >= 0
        && slot_info.maximum > 0
    {
        slot_info.maximum.clamp(0, 9)
    } else {
        9
    };
    Some((fd, info.max_x, info.max_y, max_slot))
}

fn create_uinput_touchscreen(max_x: i32, max_y: i32) -> Option<RawFd> {
    let cpath = std::ffi::CString::new("/dev/uinput").ok()?;
    let fd = unsafe { libc::open(cpath.as_ptr(), libc::O_WRONLY | libc::O_NONBLOCK) };
    if fd < 0 {
        return None;
    }

    unsafe {
        libc::ioctl(fd, UI_SET_EVBIT as _, EV_SYN as libc::c_int);
        libc::ioctl(fd, UI_SET_EVBIT as _, EV_KEY as libc::c_int);
        libc::ioctl(fd, UI_SET_EVBIT as _, EV_ABS as libc::c_int);
        libc::ioctl(fd, UI_SET_KEYBIT as _, BTN_TOUCH as libc::c_int);
        libc::ioctl(fd, UI_SET_PROPBIT as _, INPUT_PROP_DIRECT as libc::c_int);

        for abs in [
            ABS_MT_SLOT,
            ABS_MT_TRACKING_ID,
            ABS_MT_POSITION_X,
            ABS_MT_POSITION_Y,
            ABS_MT_TOUCH_MAJOR,
            ABS_MT_PRESSURE,
        ] {
            libc::ioctl(fd, UI_SET_ABSBIT as _, abs as libc::c_int);
        }

        let mut uidev: UinputUserDev = mem::zeroed();
        let name = b"azenith-touch-virtual";
        uidev.name[..name.len()].copy_from_slice(name);
        uidev.id = InputId {
            bustype: BUS_VIRTUAL,
            vendor: 0x18d1,
            product: 0x4ee7,
            version: 1,
        };
        uidev.absmin[ABS_MT_SLOT as usize] = 0;
        uidev.absmax[ABS_MT_SLOT as usize] = 9;
        uidev.absmin[ABS_MT_TRACKING_ID as usize] = 0;
        uidev.absmax[ABS_MT_TRACKING_ID as usize] = 65535;
        uidev.absmin[ABS_MT_POSITION_X as usize] = 0;
        uidev.absmax[ABS_MT_POSITION_X as usize] = max_x.max(1);
        uidev.absmin[ABS_MT_POSITION_Y as usize] = 0;
        uidev.absmax[ABS_MT_POSITION_Y as usize] = max_y.max(1);
        uidev.absmin[ABS_MT_TOUCH_MAJOR as usize] = 0;
        uidev.absmax[ABS_MT_TOUCH_MAJOR as usize] = 255;
        uidev.absmin[ABS_MT_PRESSURE as usize] = 0;
        uidev.absmax[ABS_MT_PRESSURE as usize] = 255;

        let written = libc::write(
            fd,
            &uidev as *const UinputUserDev as *const libc::c_void,
            mem::size_of::<UinputUserDev>(),
        );
        if written < 0 || libc::ioctl(fd, UI_DEV_CREATE as _) < 0 {
            libc::close(fd);
            return None;
        }
    }
    Some(fd)
}

fn should_stop(stop: &AtomicBool, stop_flag_path: Option<&str>) -> bool {
    if stop.load(Ordering::Relaxed) {
        return true;
    }
    if let Some(sf) = stop_flag_path {
        if Path::new(sf).exists() {
            stop.store(true, Ordering::Relaxed);
            return true;
        }
    }
    false
}

fn should_stop_throttled(
    stop: &AtomicBool,
    stop_flag_path: Option<&str>,
    next_check: &mut Instant,
) -> bool {
    if stop.load(Ordering::Relaxed) {
        return true;
    }
    if let Some(sf) = stop_flag_path {
        let now = Instant::now();
        if now >= *next_check {
            *next_check = now + Duration::from_millis(16);
            if Path::new(sf).exists() {
                stop.store(true, Ordering::Relaxed);
                return true;
            }
        }
    }
    false
}

/// Replay a recorded JSON touch stream.
/// Primary target: physical touchscreen `/dev/input/eventX` (already bound to display in InputReader).
/// Fallback: virtual `/dev/uinput` touchscreen.
/// `loop_count == 0` loops continuously until SIGTERM/SIGINT or `stop_flag_path` is created.
pub fn cmd_play(json_path: &str, speed: f32, loop_count: u32, stop_flag_path: Option<&str>) -> i32 {
    let raw = match fs::read_to_string(json_path) {
        Ok(s) => s,
        Err(e) => {
            eprintln!("touchrec: cannot read {json_path}: {e}");
            return 1;
        }
    };
    let rec: TouchRecording = match serde_json::from_str(&raw) {
        Ok(r) => r,
        Err(e) => {
            eprintln!("touchrec: invalid json {json_path}: {e}");
            return 1;
        }
    };
    if rec.events.is_empty() {
        return 0;
    }

    let (fd, is_uinput, target_max_x, target_max_y, max_slot) =
        if let Some((phys_fd, mx, my, ms)) = open_physical_touchscreen(rec.event_path.as_deref()) {
            (phys_fd, false, mx, my, ms)
        } else if let Some(u_fd) = create_uinput_touchscreen(rec.max_x, rec.max_y) {
            (u_fd, true, rec.max_x, rec.max_y, 9)
        } else {
            eprintln!("touchrec: failed to open touchscreen evdev or /dev/uinput");
            return 1;
        };

    // Shift playback slots to the upper half of the physical touchscreen (e.g. slots 5..9)
    // so the user's physical finger (slot 0) can always tap the Stop button cleanly.
    let max_slot_usize = max_slot.clamp(0, 9) as usize;
    let slot_offset: usize = if !is_uinput && max_slot_usize >= 9 {
        5
    } else if !is_uinput && max_slot_usize >= 5 {
        max_slot_usize - 2
    } else {
        0
    };
    let emit_btn_touch = slot_offset == 0;

    let stop = install_stop_flag();
    if let Some(sf) = stop_flag_path {
        let _ = fs::remove_file(sf);
    }
    let clamped_speed = if speed.is_finite() {
        speed.clamp(0.25, 4.0)
    } else {
        1.0
    } as f64;

    if is_uinput {
        // Allow Android InputReader to register the virtual input device.
        sleep_interruptible(Duration::from_millis(250), &stop, stop_flag_path);
    } else {
        // Let the user's tap on the floating trigger overlay finish lifting.
        sleep_interruptible(Duration::from_millis(50), &stop, stop_flag_path);
    }

    let mut iteration: u32 = 0;
    let mut next_tracking_id: i32 = 1000;
    let mut active_slots = [false; 10];
    let mut frame_buf: Vec<libc::input_event> = Vec::with_capacity(64);
    let mut next_stop_check = Instant::now();

    // Clear any leftover ghost playback slots from an interrupted prior run.
    heal_stuck_playback_slots(
        fd,
        &active_slots,
        slot_offset,
        max_slot_usize,
        is_uinput,
        &mut frame_buf,
    );

    while !should_stop(&stop, stop_flag_path) {
        let mut slot_map: [Option<usize>; 10] = [None; 10];
        let mut slot_cursor: usize = slot_offset;
        let mut current_rec_slot: usize = 0;
        let mut current_slot: usize = if slot_offset > 0 {
            remap_playback_slot(
                0,
                &mut slot_map,
                &active_slots,
                slot_offset,
                max_slot_usize,
                &mut slot_cursor,
            )
        } else {
            0
        };
        let mut slot_needs_select = !is_uinput && slot_offset > 0;
        if !slot_needs_select {
            push_evdev_event(&mut frame_buf, EV_ABS, ABS_MT_SLOT, current_slot as i32);
        }

        let playback_start = Instant::now();
        let mut cumulative_us: f64 = 0.0;
        let mut lifted_in_frame = false;

        for &[dt_us, ty, code, val] in &rec.events {
            if should_stop_throttled(&stop, stop_flag_path, &mut next_stop_check) {
                break;
            }
            if dt_us > 0 {
                // Flush any already-queued events before sleeping so they land on time.
                flush_evdev_events(fd, &mut frame_buf);
                cumulative_us += dt_us as f64;
                let target_us = (cumulative_us / clamped_speed).round().max(0.0) as u64;
                let deadline = playback_start + Duration::from_micros(target_us);
                sleep_until_interruptible(deadline, &stop, stop_flag_path, &mut next_stop_check);
                if stop.load(Ordering::Relaxed) {
                    break;
                }
            }

            let ty_u16 = ty as u16;
            let code_u16 = code as u16;
            let mut out_val = val as i32;

            // Keep BTN_TOUCH=1 during playback when using shifted slots so we never split
            // or cancel the user's physical finger tapping Stop on slot 0; BTN_TOUCH=0 is
            // always emitted cleanly on playback exit.
            if !emit_btn_touch && ty_u16 == EV_KEY && code_u16 == BTN_TOUCH && out_val == 0 {
                continue;
            }

            if ty_u16 == EV_ABS {
                if slot_needs_select && code_u16 != ABS_MT_SLOT {
                    push_evdev_event(&mut frame_buf, EV_ABS, ABS_MT_SLOT, current_slot as i32);
                    slot_needs_select = false;
                }
                match code_u16 {
                    ABS_MT_SLOT => {
                        current_rec_slot = out_val.max(0) as usize;
                        current_slot = remap_playback_slot(
                            current_rec_slot,
                            &mut slot_map,
                            &active_slots,
                            slot_offset,
                            max_slot_usize,
                            &mut slot_cursor,
                        );
                        out_val = current_slot as i32;
                        slot_needs_select = false;
                    }
                    ABS_MT_TRACKING_ID => {
                        if out_val >= 0 {
                            next_tracking_id = if next_tracking_id >= 60_000 { 1000 } else { next_tracking_id + 1 };
                            out_val = next_tracking_id;
                            active_slots[current_slot] = true;
                        } else {
                            out_val = -1;
                            active_slots[current_slot] = false;
                            lifted_in_frame = true;
                            if slot_offset > 0 && current_rec_slot < slot_map.len() {
                                slot_map[current_rec_slot] = None;
                            }
                        }
                    }
                    ABS_MT_POSITION_X => {
                        if target_max_x > 0 && rec.max_x > 0 && target_max_x != rec.max_x {
                            out_val = ((out_val as i64 * target_max_x as i64) / rec.max_x as i64)
                                .clamp(0, target_max_x as i64) as i32;
                        }
                    }
                    ABS_MT_POSITION_Y => {
                        if target_max_y > 0 && rec.max_y > 0 && target_max_y != rec.max_y {
                            out_val = ((out_val as i64 * target_max_y as i64) / rec.max_y as i64)
                                .clamp(0, target_max_y as i64) as i32;
                        }
                    }
                    _ => {}
                }
            }

            // Always return kernel ABS_MT_SLOT to 0 before SYN_REPORT so the physical
            // touchscreen driver's slot-0 touches never collide with shifted playback slots.
            if !is_uinput && slot_offset > 0 && ty_u16 == EV_SYN && code_u16 == SYN_REPORT {
                push_evdev_event(&mut frame_buf, EV_ABS, ABS_MT_SLOT, 0);
                slot_needs_select = true;
            }

            push_evdev_event(&mut frame_buf, ty_u16, code_u16, out_val);

            if ty_u16 == EV_SYN && code_u16 == SYN_REPORT {
                flush_evdev_events(fd, &mut frame_buf);
                if lifted_in_frame {
                    heal_stuck_playback_slots(
                        fd,
                        &active_slots,
                        slot_offset,
                        max_slot_usize,
                        is_uinput,
                        &mut frame_buf,
                    );
                    lifted_in_frame = false;
                }
            }
        }
        flush_evdev_events(fd, &mut frame_buf);

        release_active_slots(
            fd,
            &mut active_slots,
            slot_offset,
            max_slot_usize,
            is_uinput,
            emit_btn_touch,
        );
        iteration = iteration.saturating_add(1);
        if loop_count > 0 && iteration >= loop_count {
            break;
        }
        if !should_stop(&stop, stop_flag_path) {
            sleep_interruptible(Duration::from_millis(80), &stop, stop_flag_path);
        }
    }

    release_active_slots(
        fd,
        &mut active_slots,
        slot_offset,
        max_slot_usize,
        is_uinput,
        true,
    );
    if let Some(sf) = stop_flag_path {
        let _ = fs::remove_file(sf);
    }
    unsafe {
        if is_uinput {
            libc::ioctl(fd, UI_DEV_DESTROY as _);
        }
        libc::close(fd);
    }
    let _ = std::io::stdout().flush();
    0
}

fn sleep_until_interruptible(
    deadline: Instant,
    stop: &AtomicBool,
    stop_flag_path: Option<&str>,
    next_stop_check: &mut Instant,
) {
    while !should_stop_throttled(stop, stop_flag_path, next_stop_check) {
        let now = Instant::now();
        if now >= deadline {
            break;
        }
        let rem = deadline - now;
        thread::sleep(rem.min(Duration::from_millis(16)));
    }
}

fn sleep_interruptible(dur: Duration, stop: &AtomicBool, stop_flag_path: Option<&str>) {
    let deadline = Instant::now() + dur;
    let mut next_check = Instant::now();
    sleep_until_interruptible(deadline, stop, stop_flag_path, &mut next_check);
}

pub fn handle_touchrec_cli(args: &[String]) -> i32 {
    let sub = args.get(2).map(String::as_str).unwrap_or("");
    match sub {
        "record" => {
            let Some(out_path) = args.get(3) else {
                eprintln!("Usage: {} --touchrec record <out_json> [status_file] [stop_flag_file]", args[0]);
                return 1;
            };
            let status_path = args.get(4).map(String::as_str);
            let stop_flag = args.get(5).map(String::as_str);
            cmd_record(out_path, status_path, stop_flag)
        }
        "play" => {
            let Some(json_path) = args.get(3) else {
                eprintln!("Usage: {} --touchrec play <json_path> [speed] [loop_count] [stop_flag_file]", args[0]);
                return 1;
            };
            let speed = args.get(4).and_then(|s| s.parse::<f32>().ok()).unwrap_or(1.0);
            let loops = args.get(5).and_then(|s| s.parse::<u32>().ok()).unwrap_or(1);
            let stop_flag = args.get(6).map(String::as_str);
            cmd_play(json_path, speed, loops, stop_flag)
        }
        _ => {
            eprintln!("Usage: {} --touchrec <record|play> ...", args[0]);
            1
        }
    }
}
