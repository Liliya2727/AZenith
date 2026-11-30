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
// ---------------- libbinder_ndk via dlsym (like BinderNDK.cpp in encore) ----------------
use std::ffi::{c_void, CStr};
use std::os::raw::c_char;
use std::ptr::{null, null_mut};
use std::sync::OnceLock;
use std::{thread, time::Duration};

use crate::log::{debug, error, info, warn};

pub(crate) type P = *mut c_void;
pub(crate) const UNKNOWN: i32 = i32::MIN;

macro_rules! ndk {
    ($($name:ident($($a:ty),*) $(-> $r:ty)?;)*) => {
        #[allow(non_snake_case)]
        pub(crate) struct Ndk { $(pub(crate) $name: unsafe extern "C" fn($($a),*) $(-> $r)?),* }
        fn load() -> Ndk {
            unsafe {
                let mut path = "/system/lib64/libbinder_ndk.so";
                let mut h = libc::dlopen(c"/system/lib64/libbinder_ndk.so".as_ptr(), libc::RTLD_NOW);
                if h.is_null() {
                    warn!("dlopen {path} failed, falling back to the library name only");
                    path = "libbinder_ndk.so";
                    h = libc::dlopen(c"libbinder_ndk.so".as_ptr(), libc::RTLD_NOW);
                }
                if h.is_null() {
                    error!("dlopen libbinder_ndk.so failed");
                    std::process::exit(1);
                }

                let names: &[&str] = &[$(stringify!($name)),*];
                let mut miss = Vec::new();
                for nm in names {
                    let c = std::ffi::CString::new(*nm).unwrap();
                    if libc::dlsym(h, c.as_ptr()).is_null() { miss.push(*nm) }
                }
                if !miss.is_empty() {
                    error!("missing libbinder_ndk symbols: {miss:?}");
                    std::process::exit(1);
                }
                info!("libbinder_ndk loaded from {path} ({} symbols)", names.len());

                Ndk { $($name: {
                    let p = libc::dlsym(h, concat!(stringify!($name), "\0").as_ptr() as *const c_char);
                    std::mem::transmute::<*mut c_void, unsafe extern "C" fn($($a),*) $(-> $r)?>(p)
                }),* }
            }
        }
    };
}

// Every symbol listed below must be exported by libbinder_ndk on Android 10
// (API 29 / LIBBINDER_NDK), the oldest release the module supports. A symbol
// that only exists on newer Android is not just a missing feature: dlsym()
// fails and the whole monitor aborts, which in turn makes archdaemon time out
// waiting for java.lock. Add new symbols with that in mind. (AParcel_marshal is
// API 33, AParcel_getDataSize is API 31, AStatus_getDescription is API 30.)
ndk! {
    AServiceManager_getService(*const c_char) -> P;
    AIBinder_Class_define(*const c_char, unsafe extern "C" fn(P) -> P,
        unsafe extern "C" fn(P), unsafe extern "C" fn(P, u32, P, P) -> i32) -> P;
    AIBinder_new(P, P) -> P;
    AIBinder_associateClass(P, P) -> bool;
    AIBinder_prepareTransaction(P, *mut P) -> i32;
    AIBinder_transact(P, u32, *mut P, *mut P, u32) -> i32;
    AIBinder_dump(P, i32, *const *const c_char, u32) -> i32;
    AIBinder_DeathRecipient_new(unsafe extern "C" fn(P)) -> P;
    AIBinder_linkToDeath(P, P, P) -> i32;
    AParcel_delete(P);
    AParcel_writeStrongBinder(P, P) -> i32;
    AParcel_writeInt32(P, i32) -> i32;
    AParcel_writeString(P, *const c_char) -> i32;
    AParcel_readInt32(P, *mut i32) -> i32;
    AParcel_readFloat(P, *mut f32) -> i32;
    AParcel_readBool(P, *mut bool) -> i32;
    AParcel_readString(P, P, unsafe extern "C" fn(P, i32, *mut *mut c_char) -> bool) -> i32;
    AParcel_readStatusHeader(P, *mut P) -> i32;
    AStatus_isOk(P) -> bool;
    AStatus_getExceptionCode(P) -> i32;
    AStatus_getMessage(P) -> *const c_char;
    AStatus_delete(P);
    ABinderProcess_startThreadPool();
    ABinderProcess_joinThreadPool();
}

pub(crate) fn n() -> &'static Ndk {
    static N: OnceLock<Ndk> = OnceLock::new();
    N.get_or_init(load)
}

// ---------------- synchronous transactions ----------------
// Outgoing transactions carry no interface token: AParcel_writeInterfaceToken is not
// available in libbinder_ndk, and Java services accept transactions like this (verified
// directly on device).

pub(crate) fn call(b: P, code: u32, fill: impl FnOnce(P)) -> Option<P> {
    let n = n();
    unsafe {
        let (mut i, mut o): (P, P) = (null_mut(), null_mut());
        let r = (n.AIBinder_prepareTransaction)(b, &mut i);
        if r != 0 { error!("prepareTransaction failed, status={r}"); return None; }
        fill(i);
        let r = (n.AIBinder_transact)(b, code, &mut i, &mut o, 0);
        if r != 0 {
            error!("transact code={code} failed, status={r}");
            if !o.is_null() { (n.AParcel_delete)(o); }
            return None;
        }
        let mut sp: P = null_mut();
        let hr = (n.AParcel_readStatusHeader)(o, &mut sp);
        let ok = hr == 0 && !sp.is_null() && (n.AStatus_isOk)(sp);
        if !ok {
            // AStatus_getDescription/deleteDescription only exists from Android 11
            // (LIBBINDER_NDK30); Android 10 has only the exception code and message.
            let ec = if sp.is_null() { 0 } else { (n.AStatus_getExceptionCode)(sp) };
            let msg_ptr = if sp.is_null() { null() } else { (n.AStatus_getMessage)(sp) };
            let msg = if msg_ptr.is_null() { String::new() }
                      else { format!(" ({})", CStr::from_ptr(msg_ptr).to_string_lossy()) };
            error!("reply code={code} not OK (readStatusHeader={hr}, exception={ec}){msg}");
        }
        if !sp.is_null() { (n.AStatus_delete)(sp); }
        if ok { Some(o) } else { (n.AParcel_delete)(o); None }
    }
}

pub(crate) fn call_i32(b: P, code: u32) -> Option<i32> {
    let o = call(b, code, |_| {})?;
    let mut v = 0i32;
    let r = unsafe { (n().AParcel_readInt32)(o, &mut v) };
    unsafe { (n().AParcel_delete)(o); }
    (r == 0).then_some(v)
}

/// The bytes of the reply payload that are left after the status header.
///
/// `AParcel_marshal` cannot be used on a received parcel (it returns ENOSYS)
/// and does not exist before Android 13 (LIBBINDER_NDK33), so the payload is
/// read word by word until the parcel runs out. A word is just four bytes,
/// whatever AIDL type it belongs to: the UTF-16 text of a string, an int, a
/// binder handle. Reassembling them gives the same blob that `AParcel_marshal`
/// would have returned, which is all the task parcel scanner needs.
///
/// `AParcel_getDataSize` is not used either: it is only exported from Android
/// 12 (LIBBINDER_NDK31) while the module supports Android 10. `AParcel_readInt32`
/// fails once the parcel is exhausted, which is a version independent end
/// marker.
pub(crate) fn parcel_words(parcel: P) -> Option<Vec<u8>> {
    const MAX_BYTES: usize = 10 * 1024 * 1024;
    let n = n();
    let mut out = Vec::new();
    loop {
        let mut v = 0i32;
        if unsafe { (n.AParcel_readInt32)(parcel, &mut v) } != 0 { break; }
        if out.len() + 4 > MAX_BYTES { return None; }
        out.extend_from_slice(&v.to_le_bytes());
    }
    (!out.is_empty()).then_some(out)
}

unsafe extern "C" fn noop_create(a: P) -> P { a }
unsafe extern "C" fn noop_destroy(_: P) {}
unsafe extern "C" fn noop_tx(_: P, _: u32, _: P, _: P) -> i32 { UNKNOWN }

pub(crate) fn class(desc: &CStr, tx: unsafe extern "C" fn(P, u32, P, P) -> i32) -> P {
    unsafe { (n().AIBinder_Class_define)(desc.as_ptr(), noop_create, noop_destroy, tx) }
}

pub(crate) fn service_try(name: &CStr, desc: &CStr, tries: u32) -> P {
    let cl = class(desc, noop_tx);
    for attempt in 1..=tries {
        let b = unsafe { (n().AServiceManager_getService)(name.as_ptr()) };
        if !b.is_null() && unsafe { (n().AIBinder_associateClass)(b, cl) } {
            // Callers that re-resolve the service on every poll would otherwise flood the log;
            // only a lookup that needed retries is worth an info line.
            if attempt == 1 {
                debug!("service {} acquired", name.to_string_lossy());
            } else {
                info!("service {} acquired (attempt {attempt})", name.to_string_lossy());
            }
            return b;
        }
        if attempt == 1 { warn!("service {} not available yet, waiting...", name.to_string_lossy()); }
        thread::sleep(Duration::from_millis(100));
    }
    error!("service {} not available after {} ms", name.to_string_lossy(), tries * 100);
    null_mut()
}

pub(crate) fn service(name: &CStr, desc: &CStr) -> P { service_try(name, desc, 100) }

/// Invokes `AIBinder_dump` on a ServiceManager service and captures its text
/// output via an OS pipe + reader thread (zero shell fork, no pipe deadlock).
pub(crate) fn dump_service(name: &CStr, args: &[&CStr]) -> Option<String> {
    let n = n();
    let binder = unsafe { (n.AServiceManager_getService)(name.as_ptr()) };
    if binder.is_null() {
        warn!("dump_service: service {} not found", name.to_string_lossy());
        return None;
    }

    let mut fds = [-1i32; 2];
    if unsafe { libc::pipe(fds.as_mut_ptr()) } != 0 {
        error!("dump_service: pipe() failed");
        return None;
    }
    let (rfd, wfd) = (fds[0], fds[1]);

    // Drain read end concurrently so large dumps (>64 KB pipe buffer) never block.
    let reader = thread::spawn(move || {
        use std::io::Read;
        use std::os::fd::FromRawFd;
        let mut f = unsafe { std::fs::File::from_raw_fd(rfd) };
        let mut buf = Vec::with_capacity(64 * 1024);
        let _ = f.read_to_end(&mut buf);
        buf
    });

    let ptrs: Vec<*const c_char> = args.iter().map(|s| s.as_ptr()).collect();
    let argv = if ptrs.is_empty() { null() } else { ptrs.as_ptr() };
    let status = unsafe { (n.AIBinder_dump)(binder, wfd, argv, ptrs.len() as u32) };
    unsafe { libc::close(wfd); }

    let bytes = reader.join().ok()?;
    if status != 0 && bytes.is_empty() {
        warn!("dump_service: AIBinder_dump({}) status={status}", name.to_string_lossy());
        return None;
    }
    Some(String::from_utf8_lossy(&bytes).into_owned())
}

// size already includes the NUL terminator; size <= 0 means a null string.
// For a null string libbinder_ndk passes buffer == null, so `out` is only
// written when it is valid.
pub(crate) unsafe extern "C" fn str_alloc(data: P, size: i32, out: *mut *mut c_char) -> bool {
    unsafe {
        if out.is_null() { return size <= 0; }
        if size <= 0 { *out = null_mut(); return true; }
        if data.is_null() { *out = null_mut(); return false; }
        let v = &mut *(data as *mut Vec<u8>);
        v.clear();
        v.resize(size as usize, 0);
        *out = v.as_mut_ptr() as *mut c_char;
    }
    true
}
