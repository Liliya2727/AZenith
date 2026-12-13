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

use std::ffi::{c_char, c_int, c_void, CStr, CString};
use std::ptr;
use std::sync::atomic::{AtomicBool, AtomicPtr, Ordering};

// --- Minimal JNI definitions (matching jni.h ABI on aarch64/arm/x86_64) ---

type JniEnvPtr = *mut *const JniNativeInterface;
type JObject = *mut c_void;
type JClass = JObject;
type JString = JObject;
type JInt = i32;
type JBoolean = u8;

#[repr(C)]
pub struct JniNativeInterface {
    reserved0: *mut c_void,
    reserved1: *mut c_void,
    reserved2: *mut c_void,
    reserved3: *mut c_void,
    _pad: [*mut c_void; 165],
    get_string_utf_chars:
        unsafe extern "C" fn(env: JniEnvPtr, s: JString, is_copy: *mut JBoolean) -> *const c_char,
    release_string_utf_chars:
        unsafe extern "C" fn(env: JniEnvPtr, s: JString, chars: *const c_char),
}

unsafe fn jstring_to_cstring(env: JniEnvPtr, s: JString) -> Option<CString> {
    if env.is_null() || s.is_null() {
        return None;
    }
    let funcs = *env;
    let raw = ((*funcs).get_string_utf_chars)(env, s, ptr::null_mut());
    if raw.is_null() {
        return None;
    }
    let owned = CStr::from_ptr(raw).to_owned();
    ((*funcs).release_string_utf_chars)(env, s, raw);
    Some(owned)
}

// --- POSIX / dlopen FFI ---

const RTLD_NOW: c_int = 2;
const O_RDWR: c_int = 2;
const O_CREAT: c_int = 0o100;
const O_TRUNC: c_int = 0o1000;
const SIGINT: c_int = 2;
const SIGTERM: c_int = 15;

extern "C" {
    fn dlopen(filename: *const c_char, flag: c_int) -> *mut c_void;
    fn dlsym(handle: *mut c_void, symbol: *const c_char) -> *mut c_void;
    fn open(pathname: *const c_char, flags: c_int, ...) -> c_int;
    fn close(fd: c_int) -> c_int;
    fn signal(signum: c_int, handler: extern "C" fn(c_int)) -> usize;
}

// --- NDK MediaCodec / MediaFormat / MediaMuxer / NativeWindow ABI ---

#[repr(C)]
struct AMediaCodecBufferInfo {
    offset: i32,
    size: i32,
    presentation_time_us: i64,
    flags: u32,
}

const AMEDIACODEC_CONFIGURE_FLAG_ENCODE: u32 = 1;
const AMEDIACODEC_INFO_OUTPUT_BUFFERS_CHANGED: isize = -3;
const AMEDIACODEC_INFO_OUTPUT_FORMAT_CHANGED: isize = -2;
const AMEDIACODEC_INFO_TRY_AGAIN_LATER: isize = -1;
const AMEDIACODEC_BUFFER_FLAG_CODEC_CONFIG: u32 = 2;
const AMEDIACODEC_BUFFER_FLAG_END_OF_STREAM: u32 = 4;
const AMEDIAMUXER_OUTPUT_FORMAT_MPEG_4: c_int = 0;
const COLOR_FORMAT_SURFACE: i32 = 0x7F00_0789;

type MediaStatus = c_int;
type AMediaCodec = c_void;
type AMediaFormat = c_void;
type AMediaMuxer = c_void;
type ANativeWindow = c_void;

struct NdkFns {
    format_new: unsafe extern "C" fn() -> *mut AMediaFormat,
    format_delete: unsafe extern "C" fn(*mut AMediaFormat) -> MediaStatus,
    format_set_string: unsafe extern "C" fn(*mut AMediaFormat, *const c_char, *const c_char),
    format_set_int32: unsafe extern "C" fn(*mut AMediaFormat, *const c_char, i32),

    codec_create_encoder: unsafe extern "C" fn(*const c_char) -> *mut AMediaCodec,
    codec_configure: unsafe extern "C" fn(
        *mut AMediaCodec,
        *const AMediaFormat,
        *mut ANativeWindow,
        *mut c_void,
        u32,
    ) -> MediaStatus,
    codec_create_input_surface:
        unsafe extern "C" fn(*mut AMediaCodec, *mut *mut ANativeWindow) -> MediaStatus,
    codec_start: unsafe extern "C" fn(*mut AMediaCodec) -> MediaStatus,
    codec_stop: unsafe extern "C" fn(*mut AMediaCodec) -> MediaStatus,
    codec_delete: unsafe extern "C" fn(*mut AMediaCodec) -> MediaStatus,
    codec_dequeue_output_buffer:
        unsafe extern "C" fn(*mut AMediaCodec, *mut AMediaCodecBufferInfo, i64) -> isize,
    codec_get_output_buffer:
        unsafe extern "C" fn(*mut AMediaCodec, usize, *mut usize) -> *mut u8,
    codec_get_output_format: unsafe extern "C" fn(*mut AMediaCodec) -> *mut AMediaFormat,
    codec_release_output_buffer:
        unsafe extern "C" fn(*mut AMediaCodec, usize, bool) -> MediaStatus,
    codec_signal_eos: unsafe extern "C" fn(*mut AMediaCodec) -> MediaStatus,

    muxer_new: unsafe extern "C" fn(c_int, c_int) -> *mut AMediaMuxer,
    muxer_add_track: unsafe extern "C" fn(*mut AMediaMuxer, *const AMediaFormat) -> isize,
    muxer_start: unsafe extern "C" fn(*mut AMediaMuxer) -> MediaStatus,
    muxer_write_sample: unsafe extern "C" fn(
        *mut AMediaMuxer,
        usize,
        *const u8,
        *const AMediaCodecBufferInfo,
    ) -> MediaStatus,
    muxer_stop: unsafe extern "C" fn(*mut AMediaMuxer) -> MediaStatus,
    muxer_delete: unsafe extern "C" fn(*mut AMediaMuxer) -> MediaStatus,

    window_to_surface: unsafe extern "C" fn(JniEnvPtr, *mut ANativeWindow) -> JObject,
    window_release: unsafe extern "C" fn(*mut ANativeWindow),
}

unsafe fn sym<T>(handle: *mut c_void, name: &[u8]) -> Option<T> {
    let p = dlsym(handle, name.as_ptr() as *const c_char);
    if p.is_null() {
        eprintln!("azenith_screenrec: missing symbol {}", String::from_utf8_lossy(name));
        return None;
    }
    Some(std::mem::transmute_copy(&p))
}

unsafe fn load_ndk_fns() -> Option<NdkFns> {
    let libmedia = dlopen(b"libmediandk.so\0".as_ptr() as *const c_char, RTLD_NOW);
    if libmedia.is_null() {
        eprintln!("azenith_screenrec: failed to dlopen libmediandk.so");
        return None;
    }
    let libandroid = dlopen(b"libandroid.so\0".as_ptr() as *const c_char, RTLD_NOW);
    if libandroid.is_null() {
        eprintln!("azenith_screenrec: failed to dlopen libandroid.so");
        return None;
    }

    Some(NdkFns {
        format_new: sym(libmedia, b"AMediaFormat_new\0")?,
        format_delete: sym(libmedia, b"AMediaFormat_delete\0")?,
        format_set_string: sym(libmedia, b"AMediaFormat_setString\0")?,
        format_set_int32: sym(libmedia, b"AMediaFormat_setInt32\0")?,
        codec_create_encoder: sym(libmedia, b"AMediaCodec_createEncoderByType\0")?,
        codec_configure: sym(libmedia, b"AMediaCodec_configure\0")?,
        codec_create_input_surface: sym(libmedia, b"AMediaCodec_createInputSurface\0")?,
        codec_start: sym(libmedia, b"AMediaCodec_start\0")?,
        codec_stop: sym(libmedia, b"AMediaCodec_stop\0")?,
        codec_delete: sym(libmedia, b"AMediaCodec_delete\0")?,
        codec_dequeue_output_buffer: sym(libmedia, b"AMediaCodec_dequeueOutputBuffer\0")?,
        codec_get_output_buffer: sym(libmedia, b"AMediaCodec_getOutputBuffer\0")?,
        codec_get_output_format: sym(libmedia, b"AMediaCodec_getOutputFormat\0")?,
        codec_release_output_buffer: sym(libmedia, b"AMediaCodec_releaseOutputBuffer\0")?,
        codec_signal_eos: sym(libmedia, b"AMediaCodec_signalEndOfInputStream\0")?,
        muxer_new: sym(libmedia, b"AMediaMuxer_new\0")?,
        muxer_add_track: sym(libmedia, b"AMediaMuxer_addTrack\0")?,
        muxer_start: sym(libmedia, b"AMediaMuxer_start\0")?,
        muxer_write_sample: sym(libmedia, b"AMediaMuxer_writeSampleData\0")?,
        muxer_stop: sym(libmedia, b"AMediaMuxer_stop\0")?,
        muxer_delete: sym(libmedia, b"AMediaMuxer_delete\0")?,
        window_to_surface: sym(libandroid, b"ANativeWindow_toSurface\0")?,
        window_release: sym(libandroid, b"ANativeWindow_release\0")?,
    })
}

static STOP_REQUESTED: AtomicBool = AtomicBool::new(false);
static ACTIVE_CODEC: AtomicPtr<AMediaCodec> = AtomicPtr::new(ptr::null_mut());
static ACTIVE_WINDOW: AtomicPtr<ANativeWindow> = AtomicPtr::new(ptr::null_mut());

extern "C" fn handle_stop_signal(_sig: c_int) {
    STOP_REQUESTED.store(true, Ordering::SeqCst);
}

#[no_mangle]
pub unsafe extern "C" fn Java_zx_azenith_screenrec_ScreenRecMain_nativeCreateSurface(
    env: JniEnvPtr,
    _cls: JClass,
    width: JInt,
    height: JInt,
    bitrate: JInt,
    fps: JInt,
) -> JObject {
    STOP_REQUESTED.store(false, Ordering::SeqCst);
    signal(SIGTERM, handle_stop_signal);
    signal(SIGINT, handle_stop_signal);

    let Some(ndk) = load_ndk_fns() else {
        return ptr::null_mut();
    };

    let mime = b"video/avc\0".as_ptr() as *const c_char;
    let codec = (ndk.codec_create_encoder)(mime);
    if codec.is_null() {
        eprintln!("azenith_screenrec: AMediaCodec_createEncoderByType(video/avc) failed");
        return ptr::null_mut();
    }

    let fmt = (ndk.format_new)();
    if fmt.is_null() {
        (ndk.codec_delete)(codec);
        return ptr::null_mut();
    }

    // Align dimensions to even numbers for H.264 hardware encoders.
    let aligned_w = (width & !1).max(2);
    let aligned_h = (height & !1).max(2);

    (ndk.format_set_string)(fmt, b"mime\0".as_ptr() as *const c_char, mime);
    (ndk.format_set_int32)(fmt, b"width\0".as_ptr() as *const c_char, aligned_w);
    (ndk.format_set_int32)(fmt, b"height\0".as_ptr() as *const c_char, aligned_h);
    (ndk.format_set_int32)(
        fmt,
        b"color-format\0".as_ptr() as *const c_char,
        COLOR_FORMAT_SURFACE,
    );
    (ndk.format_set_int32)(fmt, b"bitrate\0".as_ptr() as *const c_char, bitrate.max(1_000_000));
    (ndk.format_set_int32)(fmt, b"frame-rate\0".as_ptr() as *const c_char, fps.clamp(15, 120));
    (ndk.format_set_int32)(fmt, b"i-frame-interval\0".as_ptr() as *const c_char, 2);

    let cfg_rc = (ndk.codec_configure)(
        codec,
        fmt,
        ptr::null_mut(),
        ptr::null_mut(),
        AMEDIACODEC_CONFIGURE_FLAG_ENCODE,
    );
    (ndk.format_delete)(fmt);
    if cfg_rc != 0 {
        eprintln!("azenith_screenrec: AMediaCodec_configure failed: {cfg_rc}");
        (ndk.codec_delete)(codec);
        return ptr::null_mut();
    }

    let mut window: *mut ANativeWindow = ptr::null_mut();
    let surf_rc = (ndk.codec_create_input_surface)(codec, &mut window);
    if surf_rc != 0 || window.is_null() {
        eprintln!("azenith_screenrec: AMediaCodec_createInputSurface failed: {surf_rc}");
        (ndk.codec_delete)(codec);
        return ptr::null_mut();
    }

    let start_rc = (ndk.codec_start)(codec);
    if start_rc != 0 {
        eprintln!("azenith_screenrec: AMediaCodec_start failed: {start_rc}");
        (ndk.window_release)(window);
        (ndk.codec_delete)(codec);
        return ptr::null_mut();
    }

    let surface_obj = (ndk.window_to_surface)(env, window);
    if surface_obj.is_null() {
        eprintln!("azenith_screenrec: ANativeWindow_toSurface failed");
        (ndk.codec_stop)(codec);
        (ndk.window_release)(window);
        (ndk.codec_delete)(codec);
        return ptr::null_mut();
    }

    ACTIVE_CODEC.store(codec, Ordering::SeqCst);
    ACTIVE_WINDOW.store(window, Ordering::SeqCst);
    surface_obj
}

#[no_mangle]
pub unsafe extern "C" fn Java_zx_azenith_screenrec_ScreenRecMain_nativeRequestStop(
    _env: JniEnvPtr,
    _cls: JClass,
) {
    STOP_REQUESTED.store(true, Ordering::SeqCst);
}

#[no_mangle]
pub unsafe extern "C" fn Java_zx_azenith_screenrec_ScreenRecMain_nativeDrainLoop(
    env: JniEnvPtr,
    _cls: JClass,
    out_path: JString,
) -> JInt {
    let Some(ndk) = load_ndk_fns() else {
        return -1;
    };
    let codec = ACTIVE_CODEC.load(Ordering::SeqCst);
    if codec.is_null() {
        return -2;
    }
    let Some(path_c) = jstring_to_cstring(env, out_path) else {
        return -3;
    };

    let fd = open(path_c.as_ptr(), O_RDWR | O_CREAT | O_TRUNC, 0o644);
    if fd < 0 {
        eprintln!("azenith_screenrec: open({:?}) failed", path_c);
        cleanup_codec(&ndk);
        return -4;
    }

    let muxer = (ndk.muxer_new)(fd, AMEDIAMUXER_OUTPUT_FORMAT_MPEG_4);
    if muxer.is_null() {
        eprintln!("azenith_screenrec: AMediaMuxer_new failed");
        close(fd);
        cleanup_codec(&ndk);
        return -5;
    }

    let mut track_idx: isize = -1;
    let mut muxer_started = false;
    let mut eos_signaled = false;
    let mut info = AMediaCodecBufferInfo {
        offset: 0,
        size: 0,
        presentation_time_us: 0,
        flags: 0,
    };

    loop {
        if STOP_REQUESTED.load(Ordering::SeqCst) && !eos_signaled {
            eos_signaled = true;
            let _ = (ndk.codec_signal_eos)(codec);
        }

        let idx = (ndk.codec_dequeue_output_buffer)(codec, &mut info, 50_000);
        if idx == AMEDIACODEC_INFO_TRY_AGAIN_LATER {
            if eos_signaled && !muxer_started {
                // Stopped before any frame was produced.
                break;
            }
            continue;
        } else if idx == AMEDIACODEC_INFO_OUTPUT_FORMAT_CHANGED {
            if !muxer_started {
                let out_fmt = (ndk.codec_get_output_format)(codec);
                if !out_fmt.is_null() {
                    track_idx = (ndk.muxer_add_track)(muxer, out_fmt);
                    (ndk.format_delete)(out_fmt);
                    if track_idx >= 0 && (ndk.muxer_start)(muxer) == 0 {
                        muxer_started = true;
                    } else {
                        eprintln!("azenith_screenrec: muxer addTrack/start failed");
                        break;
                    }
                }
            }
        } else if idx == AMEDIACODEC_INFO_OUTPUT_BUFFERS_CHANGED {
            continue;
        } else if idx >= 0 {
            let buf_idx = idx as usize;
            let mut buf_size: usize = 0;
            let buf_ptr = (ndk.codec_get_output_buffer)(codec, buf_idx, &mut buf_size);

            if (info.flags & AMEDIACODEC_BUFFER_FLAG_CODEC_CONFIG) != 0 {
                info.size = 0;
            }

            if info.size > 0 && muxer_started && track_idx >= 0 && !buf_ptr.is_null() {
                let _ = (ndk.muxer_write_sample)(muxer, track_idx as usize, buf_ptr, &info);
            }

            let _ = (ndk.codec_release_output_buffer)(codec, buf_idx, false);

            if (info.flags & AMEDIACODEC_BUFFER_FLAG_END_OF_STREAM) != 0 {
                break;
            }
        } else {
            eprintln!("azenith_screenrec: dequeueOutputBuffer error {idx}");
            break;
        }
    }

    if muxer_started {
        let _ = (ndk.muxer_stop)(muxer);
    }
    let _ = (ndk.muxer_delete)(muxer);
    close(fd);
    cleanup_codec(&ndk);

    if muxer_started { 0 } else { -6 }
}

unsafe fn cleanup_codec(ndk: &NdkFns) {
    let codec = ACTIVE_CODEC.swap(ptr::null_mut(), Ordering::SeqCst);
    if !codec.is_null() {
        let _ = (ndk.codec_stop)(codec);
        let _ = (ndk.codec_delete)(codec);
    }
    let window = ACTIVE_WINDOW.swap(ptr::null_mut(), Ordering::SeqCst);
    if !window.is_null() {
        (ndk.window_release)(window);
    }
}
