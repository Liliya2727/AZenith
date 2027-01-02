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
use std::sync::atomic::{AtomicBool, AtomicI64, AtomicPtr, AtomicU64, Ordering};
use std::sync::mpsc;
use std::sync::{Mutex, OnceLock};
use std::thread;
use std::time::{Duration, Instant};

// --- Minimal JNI definitions (matching jni.h ABI) ---

type JniEnvPtr = *mut *const JniNativeInterface;
type JObject = *mut c_void;
type JClass = JObject;
type JString = JObject;
type JInt = i32;
type JLong = i64;
type JBoolean = u8;

#[repr(C)]
#[allow(dead_code)]
pub struct JniNativeInterface {
    reserved0: *mut c_void,
    reserved1: *mut c_void,
    reserved2: *mut c_void,
    reserved3: *mut c_void,
    _pad1: [*mut c_void; 165],
    // index 169
    get_string_utf_chars:
        unsafe extern "C" fn(env: JniEnvPtr, s: JString, is_copy: *mut JBoolean) -> *const c_char,
    // index 170
    release_string_utf_chars:
        unsafe extern "C" fn(env: JniEnvPtr, s: JString, chars: *const c_char),
    _pad2: [*mut c_void; 59],
    // index 230 (verified from jni.h)
    get_direct_buffer_address: unsafe extern "C" fn(env: JniEnvPtr, buf: JObject) -> *mut c_void,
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
const AAC_OBJECT_LC: i32 = 2;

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
    format_set_float: unsafe extern "C" fn(*mut AMediaFormat, *const c_char, f32),

    codec_create_encoder: unsafe extern "C" fn(*const c_char) -> *mut AMediaCodec,
    codec_get_name: Option<unsafe extern "C" fn(*mut AMediaCodec, *mut *mut c_char) -> MediaStatus>,
    codec_release_name: Option<unsafe extern "C" fn(*mut AMediaCodec, *mut c_char)>,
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
    codec_dequeue_input_buffer: unsafe extern "C" fn(*mut AMediaCodec, i64) -> isize,
    codec_get_input_buffer:
        unsafe extern "C" fn(*mut AMediaCodec, usize, *mut usize) -> *mut u8,
    codec_queue_input_buffer:
        unsafe extern "C" fn(*mut AMediaCodec, usize, usize, usize, u64, u32) -> MediaStatus,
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

unsafe impl Send for NdkFns {}
unsafe impl Sync for NdkFns {}

static NDK_FNS: OnceLock<Option<NdkFns>> = OnceLock::new();

unsafe fn sym<T>(handle: *mut c_void, name: &[u8]) -> Option<T> {
    let p = dlsym(handle, name.as_ptr() as *const c_char);
    if p.is_null() {
        eprintln!(
            "azenith_screenrec: missing symbol {}",
            String::from_utf8_lossy(name)
        );
        return None;
    }
    Some(std::mem::transmute_copy(&p))
}

unsafe fn sym_opt<T>(handle: *mut c_void, name: &[u8]) -> Option<T> {
    let p = dlsym(handle, name.as_ptr() as *const c_char);
    if p.is_null() {
        return None;
    }
    Some(std::mem::transmute_copy(&p))
}

fn get_ndk() -> Option<&'static NdkFns> {
    NDK_FNS
        .get_or_init(|| unsafe {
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
                format_set_float: sym(libmedia, b"AMediaFormat_setFloat\0")?,
                codec_create_encoder: sym(libmedia, b"AMediaCodec_createEncoderByType\0")?,
                codec_get_name: sym_opt(libmedia, b"AMediaCodec_getName\0"),
                codec_release_name: sym_opt(libmedia, b"AMediaCodec_releaseName\0"),
                codec_configure: sym(libmedia, b"AMediaCodec_configure\0")?,
                codec_create_input_surface: sym(libmedia, b"AMediaCodec_createInputSurface\0")?,
                codec_start: sym(libmedia, b"AMediaCodec_start\0")?,
                codec_stop: sym(libmedia, b"AMediaCodec_stop\0")?,
                codec_delete: sym(libmedia, b"AMediaCodec_delete\0")?,
                codec_dequeue_input_buffer: sym(libmedia, b"AMediaCodec_dequeueInputBuffer\0")?,
                codec_get_input_buffer: sym(libmedia, b"AMediaCodec_getInputBuffer\0")?,
                codec_queue_input_buffer: sym(libmedia, b"AMediaCodec_queueInputBuffer\0")?,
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
        })
        .as_ref()
}

enum MuxMsg {
    VideoFormat(*mut AMediaFormat),
    AudioFormat(*mut AMediaFormat),
    VideoSample {
        data: Vec<u8>,
        flags: u32,
        pts_us: i64,
    },
    AudioSample {
        data: Vec<u8>,
        flags: u32,
    },
    TryStart,
    Finish,
}

unsafe impl Send for MuxMsg {}

struct MuxerState {
    muxer: *mut AMediaMuxer,
    fd: c_int,
    video_track: isize,
    audio_track: isize,
    expect_audio: bool,
    started: bool,
    open_at: Instant,
    base_pts_us: Option<i64>,
    audio_samples_written: u64,
    audio_sample_rate: u64,
    last_video_pts: i64,
}

unsafe impl Send for MuxerState {}

impl MuxerState {
    fn try_start(&mut self, ndk: &NdkFns) {
        if self.started || self.muxer.is_null() || self.video_track < 0 {
            return;
        }
        let audio_ready = !self.expect_audio
            || self.audio_track >= 0
            || self.open_at.elapsed() >= Duration::from_millis(1500);
        if audio_ready {
            if self.expect_audio && self.audio_track < 0 {
                eprintln!("azenith_screenrec: audio track format timed out, starting video-only muxer");
                self.expect_audio = false;
            }
            if unsafe { (ndk.muxer_start)(self.muxer) } == 0 {
                self.started = true;
            } else {
                eprintln!("azenith_screenrec: AMediaMuxer_start failed");
            }
        }
    }
}

static STOP_REQUESTED: AtomicBool = AtomicBool::new(false);
static ACTIVE_VIDEO_CODEC: AtomicPtr<AMediaCodec> = AtomicPtr::new(ptr::null_mut());
static ACTIVE_AUDIO_CODEC: AtomicPtr<AMediaCodec> = AtomicPtr::new(ptr::null_mut());
static PENDING_AUDIO_FORMAT: AtomicPtr<AMediaFormat> = AtomicPtr::new(ptr::null_mut());
static ACTIVE_WINDOW: AtomicPtr<ANativeWindow> = AtomicPtr::new(ptr::null_mut());

// Lock-free timeline state shared between video drain loop and audio thread.
static BASE_PTS_US: AtomicI64 = AtomicI64::new(i64::MIN);
static AUDIO_BASE_WALL_US: AtomicI64 = AtomicI64::new(i64::MIN);
static AUDIO_SAMPLES_QUEUED: AtomicU64 = AtomicU64::new(0);
static AUDIO_TRACK_READY: AtomicBool = AtomicBool::new(false);
static AUDIO_ANCHORED: AtomicBool = AtomicBool::new(false);
static AUDIO_SAMPLE_RATE: AtomicU64 = AtomicU64::new(48_000);
static MUX_WRITE_ERROR: AtomicBool = AtomicBool::new(false);

static AUDIO_CODEC_LOCK: OnceLock<Mutex<()>> = OnceLock::new();
static MUXER_TX: OnceLock<Mutex<Option<mpsc::SyncSender<MuxMsg>>>> = OnceLock::new();

fn audio_codec_lock() -> &'static Mutex<()> {
    AUDIO_CODEC_LOCK.get_or_init(|| Mutex::new(()))
}

fn muxer_tx_slot() -> &'static Mutex<Option<mpsc::SyncSender<MuxMsg>>> {
    MUXER_TX.get_or_init(|| Mutex::new(None))
}

#[inline]
fn send_mux_msg(msg: MuxMsg) {
    if let Ok(guard) = muxer_tx_slot().lock() {
        if let Some(tx) = guard.as_ref() {
            let _ = tx.send(msg);
        }
    }
}

#[inline]
fn try_send_mux_msg(msg: MuxMsg) {
    if let Ok(guard) = muxer_tx_slot().lock() {
        if let Some(tx) = guard.as_ref() {
            let _ = tx.try_send(msg);
        }
    }
}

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

    let Some(ndk) = get_ndk() else {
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

    let aligned_w = (width & !15).max(16);
    let aligned_h = (height & !15).max(16);
    let clamped_fps = fps.clamp(15, 120);

    if let Some(get_name) = ndk.codec_get_name {
        let mut name_ptr: *mut c_char = ptr::null_mut();
        if get_name(codec, &mut name_ptr) == 0 && !name_ptr.is_null() {
            let name = CStr::from_ptr(name_ptr).to_string_lossy();
            let is_sw = name.starts_with("c2.android.")
                || name.starts_with("OMX.google.")
                || name.to_ascii_lowercase().contains(".sw.");
            if is_sw {
                eprintln!("azenith_screenrec: WARNING software video encoder selected: {name}");
            } else {
                eprintln!("azenith_screenrec: video encoder: {name}");
            }
            if let Some(release_name) = ndk.codec_release_name {
                release_name(codec, name_ptr);
            }
        }
    }

    (ndk.format_set_string)(fmt, b"mime\0".as_ptr() as *const c_char, mime);
    (ndk.format_set_int32)(fmt, b"width\0".as_ptr() as *const c_char, aligned_w);
    (ndk.format_set_int32)(fmt, b"height\0".as_ptr() as *const c_char, aligned_h);
    (ndk.format_set_int32)(
        fmt,
        b"color-format\0".as_ptr() as *const c_char,
        COLOR_FORMAT_SURFACE,
    );
    (ndk.format_set_int32)(
        fmt,
        b"bitrate\0".as_ptr() as *const c_char,
        bitrate.max(1_000_000),
    );
    (ndk.format_set_int32)(fmt, b"frame-rate\0".as_ptr() as *const c_char, clamped_fps);
    // Cap input frame rate to the configured target FPS.
    (ndk.format_set_float)(
        fmt,
        b"max-fps-to-encoder\0".as_ptr() as *const c_char,
        clamped_fps as f32,
    );
    // Longer keyframe interval + CBR + non-realtime priority keep bitrate within
    // gallery/player decoder limits (prevents 75+ Mbps VBR spikes at 90/120fps).
    (ndk.format_set_int32)(fmt, b"i-frame-interval\0".as_ptr() as *const c_char, 2);
    (ndk.format_set_int32)(fmt, b"bitrate-mode\0".as_ptr() as *const c_char, 2);
    (ndk.format_set_int32)(fmt, b"priority\0".as_ptr() as *const c_char, 1);
    // Repeat previous frame at target frame interval (~16.6ms @ 60fps, ~8.3ms @ 120fps)
    // so the MP4 stays close to CFR for WhatsApp/Telegram transcoders.
    let frame_period_us = (1_000_000 / clamped_fps).max(8_333);
    (ndk.format_set_int32)(
        fmt,
        b"repeat-previous-frame-after\0".as_ptr() as *const c_char,
        frame_period_us,
    );

    let cfg_rc = (ndk.codec_configure)(
        codec,
        fmt,
        ptr::null_mut(),
        ptr::null_mut(),
        AMEDIACODEC_CONFIGURE_FLAG_ENCODE,
    );
    (ndk.format_delete)(fmt);
    if cfg_rc != 0 {
        eprintln!("azenith_screenrec: AMediaCodec_configure(video) failed: {cfg_rc}");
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
        eprintln!("azenith_screenrec: AMediaCodec_start(video) failed: {start_rc}");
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

    ACTIVE_VIDEO_CODEC.store(codec, Ordering::SeqCst);
    ACTIVE_WINDOW.store(window, Ordering::SeqCst);
    surface_obj
}

#[no_mangle]
pub unsafe extern "C" fn Java_zx_azenith_screenrec_ScreenRecMain_nativeInitAudio(
    _env: JniEnvPtr,
    _cls: JClass,
    sample_rate: JInt,
    channel_count: JInt,
    bitrate: JInt,
) -> JInt {
    let Some(ndk) = get_ndk() else {
        return -1;
    };

    let mime = b"audio/mp4a-latm\0".as_ptr() as *const c_char;
    let codec = (ndk.codec_create_encoder)(mime);
    if codec.is_null() {
        eprintln!("azenith_screenrec: AMediaCodec_createEncoderByType(audio/mp4a-latm) failed");
        return -2;
    }

    let fmt = (ndk.format_new)();
    if fmt.is_null() {
        (ndk.codec_delete)(codec);
        return -3;
    }

    (ndk.format_set_string)(fmt, b"mime\0".as_ptr() as *const c_char, mime);
    (ndk.format_set_int32)(fmt, b"sample-rate\0".as_ptr() as *const c_char, sample_rate);
    (ndk.format_set_int32)(fmt, b"channel-count\0".as_ptr() as *const c_char, channel_count);
    (ndk.format_set_int32)(fmt, b"bitrate\0".as_ptr() as *const c_char, bitrate.max(64_000));
    (ndk.format_set_int32)(fmt, b"aac-profile\0".as_ptr() as *const c_char, AAC_OBJECT_LC);
    (ndk.format_set_int32)(fmt, b"max-input-size\0".as_ptr() as *const c_char, 16_384);

    let cfg_rc = (ndk.codec_configure)(
        codec,
        fmt,
        ptr::null_mut(),
        ptr::null_mut(),
        AMEDIACODEC_CONFIGURE_FLAG_ENCODE,
    );
    (ndk.format_delete)(fmt);
    if cfg_rc != 0 {
        eprintln!("azenith_screenrec: AMediaCodec_configure(audio) failed: {cfg_rc}");
        (ndk.codec_delete)(codec);
        return -4;
    }

    let start_rc = (ndk.codec_start)(codec);
    if start_rc != 0 {
        eprintln!("azenith_screenrec: AMediaCodec_start(audio) failed: {start_rc}");
        (ndk.codec_delete)(codec);
        return -5;
    }

    AUDIO_SAMPLE_RATE.store(sample_rate.max(8_000) as u64, Ordering::Relaxed);
    ACTIVE_AUDIO_CODEC.store(codec, Ordering::SeqCst);
    0
}

const AAC_FRAME_BYTES: usize = 4096; // 1024 stereo 16-bit PCM samples

unsafe fn queue_pcm_bytes(
    ndk: &NdkFns,
    codec: *mut AMediaCodec,
    data: &[u8],
    start_pts_us: u64,
    sample_rate: u64,
) {
    let mut offset = 0usize;
    let total = data.len();
    let mut samples_sent: u64 = 0;
    let sr = sample_rate.max(8_000);
    while offset < total && !STOP_REQUESTED.load(Ordering::SeqCst) {
        let in_idx = (ndk.codec_dequeue_input_buffer)(codec, 50_000);
        if in_idx >= 0 {
            let mut buf_cap: usize = 0;
            let dst = (ndk.codec_get_input_buffer)(codec, in_idx as usize, &mut buf_cap);
            if !dst.is_null() && buf_cap > 0 {
                let to_copy = (total - offset).min(buf_cap).min(AAC_FRAME_BYTES);
                ptr::copy_nonoverlapping(data.as_ptr().add(offset), dst, to_copy);
                let chunk_pts_us = start_pts_us + (samples_sent * 1_000_000) / sr;
                let _ = (ndk.codec_queue_input_buffer)(
                    codec,
                    in_idx as usize,
                    0,
                    to_copy,
                    chunk_pts_us,
                    0,
                );
                offset += to_copy;
                samples_sent += (to_copy as u64) / 4;
            } else {
                break;
            }
        } else {
            break;
        }
        drain_audio_output_nonblocking(ndk, codec);
    }
}

#[no_mangle]
pub unsafe extern "C" fn Java_zx_azenith_screenrec_ScreenRecMain_nativePushAudioPcm(
    env: JniEnvPtr,
    _cls: JClass,
    pcm_buf: JObject,
    len: JInt,
    pts_us: JLong,
) {
    if STOP_REQUESTED.load(Ordering::SeqCst) || len <= 0 || env.is_null() || pcm_buf.is_null() {
        return;
    }
    let Some(ndk) = get_ndk() else { return; };
    let _audio_guard = match audio_codec_lock().lock() {
        Ok(g) => g,
        Err(e) => e.into_inner(),
    };
    let codec = ACTIVE_AUDIO_CODEC.load(Ordering::SeqCst);
    if codec.is_null() {
        return;
    }

    // Lock-free audio timeline check: before base_pts_us is anchored by the first
    // video frame, push a single silence warm-up frame so AAC emits INFO_OUTPUT_FORMAT_CHANGED,
    // then wait until base_pts_us is set. On anchor, align audio to video base_pts_us (trimming
    // leading overlap if audio starts before video, or padding the initial silence lead-in ONCE
    // before chunk #1 if audio starts after video) so A/V stays in sync with zero startup stutter.
    let mut pad_samples: u64 = 0;
    let mut pad_start_pts_us: u64 = 0;
    let mut trim_bytes: usize = 0;
    let mut warmup_only = false;
    let mut should_push = true;
    let mut queued_pts_us: u64 = 0;
    let sample_rate = AUDIO_SAMPLE_RATE.load(Ordering::Relaxed).max(8_000);
    let chunk_samples = (len as u64) / 4; // 2 channels * 2 bytes (PCM 16-bit)
    let chunk_dur_us = ((chunk_samples * 1_000_000) / sample_rate) as i64;

    let base = BASE_PTS_US.load(Ordering::Acquire);
    if base != i64::MIN {
        if !AUDIO_ANCHORED.load(Ordering::Acquire) {
            let offset_us = pts_us - base;
            // Fallback only if video/audio come from genuinely different clock epochs (>60s apart).
            if offset_us.abs() > 60_000_000 {
                drain_audio_output_nonblocking(ndk, codec);
                AUDIO_BASE_WALL_US.store(pts_us, Ordering::Release);
                AUDIO_SAMPLES_QUEUED.store(chunk_samples, Ordering::Relaxed);
                AUDIO_ANCHORED.store(true, Ordering::Release);
                queued_pts_us = 0;
            } else if offset_us <= -chunk_dur_us {
                // Entire chunk occurred before video frame #0; drop until audio reaches `base`.
                should_push = false;
            } else if offset_us < 0 {
                // Chunk straddles video frame #0: trim leading samples before `base`.
                drain_audio_output_nonblocking(ndk, codec);
                let skip_us = (-offset_us) as u64;
                let skip_samples = ((skip_us * sample_rate) / 1_000_000).min(chunk_samples);
                trim_bytes = (skip_samples as usize) * 4;
                let rem_samples = chunk_samples - skip_samples;
                AUDIO_BASE_WALL_US.store(base, Ordering::Release);
                AUDIO_SAMPLES_QUEUED.store(rem_samples, Ordering::Relaxed);
                AUDIO_ANCHORED.store(true, Ordering::Release);
                queued_pts_us = 0;
                if rem_samples == 0 {
                    should_push = false;
                }
            } else {
                // Audio starts at or after video frame #0: pad the entire initial lead-in
                // silence ONCE before chunk #1 so audio syncs with video without chopping.
                drain_audio_output_nonblocking(ndk, codec);
                AUDIO_BASE_WALL_US.store(base, Ordering::Release);
                AUDIO_ANCHORED.store(true, Ordering::Release);
                if offset_us > 20_000 {
                    pad_start_pts_us = 0;
                    pad_samples = ((offset_us as u64) * sample_rate) / 1_000_000;
                    queued_pts_us = (pad_samples * 1_000_000) / sample_rate;
                    AUDIO_SAMPLES_QUEUED.store(pad_samples + chunk_samples, Ordering::Relaxed);
                } else {
                    queued_pts_us = 0;
                    AUDIO_SAMPLES_QUEUED.store(chunk_samples, Ordering::Relaxed);
                }
            }
        } else {
            let audio_base = AUDIO_BASE_WALL_US.load(Ordering::Acquire);
            let origin = if audio_base != i64::MIN { audio_base } else { base };
            let queued = AUDIO_SAMPLES_QUEUED.load(Ordering::Relaxed);
            let expected_wall_us =
                origin + ((queued * 1_000_000) / sample_rate) as i64;
            let drift_us = pts_us - expected_wall_us;
            if drift_us < -100_000 {
                should_push = false;
            } else if drift_us > 100_000 {
                let gap_us = (drift_us as u64).min(5_000_000);
                pad_start_pts_us = (queued * 1_000_000) / sample_rate;
                pad_samples = (gap_us * sample_rate) / 1_000_000;
                let new_queued = queued + pad_samples;
                queued_pts_us = (new_queued * 1_000_000) / sample_rate;
                AUDIO_SAMPLES_QUEUED.store(new_queued + chunk_samples, Ordering::Relaxed);
            } else {
                queued_pts_us = (queued * 1_000_000) / sample_rate;
                AUDIO_SAMPLES_QUEUED.store(queued + chunk_samples, Ordering::Relaxed);
            }
        }
    } else if !AUDIO_TRACK_READY.load(Ordering::Acquire) {
        // Warm up AAC with a single 4KB silence frame to trigger INFO_OUTPUT_FORMAT_CHANGED.
        warmup_only = true;
    } else {
        // Audio format already obtained; wait for first video frame before queuing audio.
        should_push = false;
    }

    if !should_push {
        drain_audio_output_nonblocking(ndk, codec);
        return;
    }

    if warmup_only {
        let silence = [0u8; AAC_FRAME_BYTES];
        queue_pcm_bytes(ndk, codec, &silence, 0, sample_rate);
        drain_audio_output_nonblocking(ndk, codec);
        return;
    }

    // Pad silent PCM frames if needed so audio lands at the exact video wall-clock time.
    if pad_samples > 0 {
        let silence = [0u8; AAC_FRAME_BYTES];
        let mut remaining_bytes = (pad_samples * 4) as usize;
        let mut pad_sent_samples: u64 = 0;
        while remaining_bytes > 0 && !STOP_REQUESTED.load(Ordering::SeqCst) {
            let n = remaining_bytes.min(silence.len());
            let pts = pad_start_pts_us + (pad_sent_samples * 1_000_000) / sample_rate;
            queue_pcm_bytes(ndk, codec, &silence[..n], pts, sample_rate);
            remaining_bytes -= n;
            pad_sent_samples += (n as u64) / 4;
        }
    }

    let funcs = *env;
    let raw_ptr = ((*funcs).get_direct_buffer_address)(env, pcm_buf);
    if raw_ptr.is_null() {
        return;
    }

    let slice = std::slice::from_raw_parts(raw_ptr as *const u8, len as usize);
    if trim_bytes < slice.len() {
        queue_pcm_bytes(ndk, codec, &slice[trim_bytes..], queued_pts_us, sample_rate);
    }
    drain_audio_output_nonblocking(ndk, codec);
}

unsafe fn drain_audio_output_nonblocking(ndk: &NdkFns, codec: *mut AMediaCodec) {
    let mut info = AMediaCodecBufferInfo {
        offset: 0,
        size: 0,
        presentation_time_us: 0,
        flags: 0,
    };

    loop {
        let idx = (ndk.codec_dequeue_output_buffer)(codec, &mut info, 0);
        if idx == AMEDIACODEC_INFO_TRY_AGAIN_LATER || idx == AMEDIACODEC_INFO_OUTPUT_BUFFERS_CHANGED {
            break;
        } else if idx == AMEDIACODEC_INFO_OUTPUT_FORMAT_CHANGED {
            let out_fmt = (ndk.codec_get_output_format)(codec);
            if !out_fmt.is_null() {
                AUDIO_TRACK_READY.store(true, Ordering::Release);
                let sent = if let Ok(guard) = muxer_tx_slot().lock() {
                    if let Some(tx) = guard.as_ref() {
                        tx.send(MuxMsg::AudioFormat(out_fmt)).is_ok()
                    } else {
                        false
                    }
                } else {
                    false
                };
                if !sent {
                    // Muxer writer thread is not created yet; stash format.
                    let prev = PENDING_AUDIO_FORMAT.swap(out_fmt, Ordering::SeqCst);
                    if !prev.is_null() {
                        (ndk.format_delete)(prev);
                    }
                }
            }
        } else if idx >= 0 {
            let buf_idx = idx as usize;
            let mut buf_size: usize = 0;
            let buf_ptr = (ndk.codec_get_output_buffer)(codec, buf_idx, &mut buf_size);

            if (info.flags & AMEDIACODEC_BUFFER_FLAG_CODEC_CONFIG) != 0 {
                info.size = 0;
            }

            if info.size > 0 && !buf_ptr.is_null() && AUDIO_ANCHORED.load(Ordering::Acquire) {
                let data = std::slice::from_raw_parts(buf_ptr, info.size as usize).to_vec();
                send_mux_msg(MuxMsg::AudioSample {
                    data,
                    flags: info.flags,
                });
            }
            let _ = (ndk.codec_release_output_buffer)(codec, buf_idx, false);
        } else {
            break;
        }
    }
}

#[no_mangle]
pub unsafe extern "C" fn Java_zx_azenith_screenrec_ScreenRecMain_nativeRequestStop(
    _env: JniEnvPtr,
    _cls: JClass,
) {
    STOP_REQUESTED.store(true, Ordering::SeqCst);
}

#[no_mangle]
pub unsafe extern "C" fn Java_zx_azenith_screenrec_ScreenRecMain_nativeIsStopRequested(
    _env: JniEnvPtr,
    _cls: JClass,
) -> JBoolean {
    if STOP_REQUESTED.load(Ordering::SeqCst) { 1 } else { 0 }
}

#[no_mangle]
pub unsafe extern "C" fn Java_zx_azenith_screenrec_ScreenRecMain_nativeCleanup(
    _env: JniEnvPtr,
    _cls: JClass,
) {
    let Some(ndk) = get_ndk() else {
        return;
    };
    let _audio_guard = match audio_codec_lock().lock() {
        Ok(g) => g,
        Err(e) => e.into_inner(),
    };
    cleanup_codecs(ndk);
}

#[no_mangle]
pub unsafe extern "C" fn Java_zx_azenith_screenrec_ScreenRecMain_nativeDrainLoop(
    env: JniEnvPtr,
    _cls: JClass,
    out_path: JString,
) -> JInt {
    let Some(ndk) = get_ndk() else {
        return -1;
    };
    let codec = ACTIVE_VIDEO_CODEC.load(Ordering::SeqCst);
    if codec.is_null() {
        return -2;
    }
    let Some(path_c) = jstring_to_cstring(env, out_path) else {
        return -3;
    };

    let fd = open(path_c.as_ptr(), O_RDWR | O_CREAT | O_TRUNC, 0o644);
    if fd < 0 {
        eprintln!("azenith_screenrec: open({:?}) failed", path_c);
        return -4;
    }

    let muxer = (ndk.muxer_new)(fd, AMEDIAMUXER_OUTPUT_FORMAT_MPEG_4);
    if muxer.is_null() {
        eprintln!("azenith_screenrec: AMediaMuxer_new failed");
        close(fd);
        return -5;
    }

    let has_audio = !ACTIVE_AUDIO_CODEC.load(Ordering::SeqCst).is_null();
    let active_sr = AUDIO_SAMPLE_RATE.load(Ordering::Relaxed).max(8_000);

    // Bounded channel caps memory if FUSE/storage stalls at high bitrate while
    // keeping ~4 seconds of buffer at 60 fps.
    let (tx, rx) = mpsc::sync_channel::<MuxMsg>(256);

    let mut initial_audio_track: isize = -1;
    {
        // Synchronize with audio thread so PENDING_AUDIO_FORMAT cannot race with muxer_tx setup.
        let _audio_guard = match audio_codec_lock().lock() {
            Ok(g) => g,
            Err(e) => e.into_inner(),
        };
        if let Ok(mut guard) = muxer_tx_slot().lock() {
            *guard = Some(tx);
        }
        let pending_fmt = PENDING_AUDIO_FORMAT.swap(ptr::null_mut(), Ordering::SeqCst);
        if !pending_fmt.is_null() {
            initial_audio_track = (ndk.muxer_add_track)(muxer, pending_fmt);
            (ndk.format_delete)(pending_fmt);
        }
        BASE_PTS_US.store(i64::MIN, Ordering::Release);
        AUDIO_BASE_WALL_US.store(i64::MIN, Ordering::Release);
        AUDIO_SAMPLES_QUEUED.store(0, Ordering::Relaxed);
        AUDIO_ANCHORED.store(false, Ordering::Release);
        AUDIO_TRACK_READY.store(initial_audio_track >= 0, Ordering::Release);
        MUX_WRITE_ERROR.store(false, Ordering::Release);
    }

    let initial_ms = MuxerState {
        muxer,
        fd,
        video_track: -1,
        audio_track: initial_audio_track,
        expect_audio: has_audio,
        started: false,
        open_at: Instant::now(),
        base_pts_us: None,
        audio_samples_written: 0,
        audio_sample_rate: active_sr,
        last_video_pts: -1,
    };

    // Dedicated writer thread: isolates FUSE / AMediaMuxer_writeSample latency
    // completely from both the video encoder drain loop and the audio capture thread.
    let writer_handle = thread::Builder::new()
        .name("az-mux-writer".into())
        .spawn(move || {
            let mut ms = initial_ms;
            let mut info = AMediaCodecBufferInfo {
                offset: 0,
                size: 0,
                presentation_time_us: 0,
                flags: 0,
            };
            while let Ok(msg) = rx.recv() {
                match msg {
                    MuxMsg::VideoFormat(out_fmt) => {
                        if !out_fmt.is_null() {
                            if ms.video_track < 0 && !ms.started {
                                ms.video_track = (ndk.muxer_add_track)(ms.muxer, out_fmt);
                                ms.try_start(ndk);
                            }
                            (ndk.format_delete)(out_fmt);
                        }
                    }
                    MuxMsg::AudioFormat(out_fmt) => {
                        if !out_fmt.is_null() {
                            if ms.audio_track < 0 && !ms.started && !ms.muxer.is_null() {
                                ms.audio_track = (ndk.muxer_add_track)(ms.muxer, out_fmt);
                                ms.try_start(ndk);
                            }
                            (ndk.format_delete)(out_fmt);
                        }
                    }
                    MuxMsg::TryStart => {
                        ms.try_start(ndk);
                    }
                    MuxMsg::VideoSample { data, flags, pts_us } => {
                        ms.try_start(ndk);
                        if ms.started && ms.video_track >= 0 {
                            let base = *ms.base_pts_us.get_or_insert(pts_us);
                            BASE_PTS_US.compare_exchange(
                                i64::MIN,
                                base,
                                Ordering::Release,
                                Ordering::Relaxed,
                            ).ok();
                            let mut rel = (pts_us - base).max(0);
                            // MP4 muxer uses a 90 kHz timescale (~11.1 us/tick); enforce at least
                            // +1000 us (1 ms = 90 ticks) on collisions to avoid duplicate DTS.
                            if rel <= ms.last_video_pts {
                                rel = ms.last_video_pts + 1_000;
                            }
                            ms.last_video_pts = rel;
                            info.offset = 0;
                            info.size = data.len() as i32;
                            info.presentation_time_us = rel;
                            info.flags = flags;
                            let rc = (ndk.muxer_write_sample)(
                                ms.muxer,
                                ms.video_track as usize,
                                data.as_ptr(),
                                &info,
                            );
                            if rc != 0 && !MUX_WRITE_ERROR.swap(true, Ordering::AcqRel) {
                                eprintln!("azenith_screenrec: AMediaMuxer_writeSampleData(video) failed: {rc}");
                                STOP_REQUESTED.store(true, Ordering::SeqCst);
                            }
                        }
                    }
                    MuxMsg::AudioSample { data, flags } => {
                        if ms.started && ms.audio_track >= 0 && !ms.muxer.is_null() && ms.base_pts_us.is_some() {
                            let rel = ((ms.audio_samples_written * 1_000_000) / ms.audio_sample_rate) as i64;
                            ms.audio_samples_written += 1024;
                            info.offset = 0;
                            info.size = data.len() as i32;
                            info.presentation_time_us = rel;
                            info.flags = flags;
                            let rc = (ndk.muxer_write_sample)(
                                ms.muxer,
                                ms.audio_track as usize,
                                data.as_ptr(),
                                &info,
                            );
                            if rc != 0 && !MUX_WRITE_ERROR.swap(true, Ordering::AcqRel) {
                                eprintln!("azenith_screenrec: AMediaMuxer_writeSampleData(audio) failed: {rc}");
                                STOP_REQUESTED.store(true, Ordering::SeqCst);
                            }
                        }
                    }
                    MuxMsg::Finish => break,
                }
            }
            let was_started = ms.started;
            if ms.started && !ms.muxer.is_null() {
                let _ = (ndk.muxer_stop)(ms.muxer);
            }
            if !ms.muxer.is_null() {
                let _ = (ndk.muxer_delete)(ms.muxer);
            }
            close(ms.fd);
            was_started
        })
        .expect("spawn az-mux-writer");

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
            if BASE_PTS_US.load(Ordering::Acquire) == i64::MIN {
                try_send_mux_msg(MuxMsg::TryStart);
            }
            if eos_signaled && BASE_PTS_US.load(Ordering::Acquire) == i64::MIN {
                break;
            }
            continue;
        } else if idx == AMEDIACODEC_INFO_OUTPUT_FORMAT_CHANGED {
            let out_fmt = (ndk.codec_get_output_format)(codec);
            if !out_fmt.is_null() {
                send_mux_msg(MuxMsg::VideoFormat(out_fmt));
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

            if info.size > 0 && !buf_ptr.is_null() {
                let data = std::slice::from_raw_parts(buf_ptr, info.size as usize).to_vec();
                send_mux_msg(MuxMsg::VideoSample {
                    data,
                    flags: info.flags,
                    pts_us: info.presentation_time_us,
                });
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

    // Drain any final audio samples under AUDIO_CODEC_LOCK so we never race
    // with the audio capture thread, then close the muxer. Codec destruction is
    // deferred to nativeCleanup() after ScreenRecMain joins the audio threads.
    STOP_REQUESTED.store(true, Ordering::SeqCst);
    {
        let _audio_guard = match audio_codec_lock().lock() {
            Ok(g) => g,
            Err(e) => e.into_inner(),
        };
        let audio_codec = ACTIVE_AUDIO_CODEC.load(Ordering::SeqCst);
        if !audio_codec.is_null() {
            drain_audio_output_nonblocking(ndk, audio_codec);
        }
    }

    send_mux_msg(MuxMsg::Finish);
    if let Ok(mut guard) = muxer_tx_slot().lock() {
        *guard = None;
    }
    let was_started = writer_handle.join().unwrap_or(false);

    if MUX_WRITE_ERROR.load(Ordering::Acquire) {
        -7
    } else if was_started {
        0
    } else {
        -6
    }
}

unsafe fn cleanup_codecs(ndk: &NdkFns) {
    let vcodec = ACTIVE_VIDEO_CODEC.swap(ptr::null_mut(), Ordering::SeqCst);
    if !vcodec.is_null() {
        let _ = (ndk.codec_stop)(vcodec);
        let _ = (ndk.codec_delete)(vcodec);
    }
    let acodec = ACTIVE_AUDIO_CODEC.swap(ptr::null_mut(), Ordering::SeqCst);
    if !acodec.is_null() {
        let _ = (ndk.codec_stop)(acodec);
        let _ = (ndk.codec_delete)(acodec);
    }
    let pending_fmt = PENDING_AUDIO_FORMAT.swap(ptr::null_mut(), Ordering::SeqCst);
    if !pending_fmt.is_null() {
        let _ = (ndk.format_delete)(pending_fmt);
    }
    let window = ACTIVE_WINDOW.swap(ptr::null_mut(), Ordering::SeqCst);
    if !window.is_null() {
        (ndk.window_release)(window);
    }
}
