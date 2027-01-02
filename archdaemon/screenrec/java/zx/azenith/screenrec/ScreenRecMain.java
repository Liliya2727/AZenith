/*
 * Copyright (C) 2026-2027 Zexshia
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package zx.azenith.screenrec;

import android.app.Application;
import android.app.Instrumentation;
import android.content.AttributionSource;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.pm.ApplicationInfo;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.IBinder;
import android.os.Looper;
import android.os.Process;
import android.view.Surface;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Thin app_process entry point for AZenith screen recording (zero-copy video + optional
 * Android 13+ internal playback audio via AudioPolicy loopback+render).
 *
 * Usage:
 *   CLASSPATH=<dex> app_process64 /system/bin zx.azenith.screenrec.ScreenRecMain \
 *       <soPath> <outMp4> <width> <height> <bitrate> <fps>
 */
public final class ScreenRecMain {

    private static final int AUDIO_SAMPLE_RATE = 48000;
    private static final int AUDIO_CHANNELS = 2;
    private static final int AUDIO_BITRATE = 128000;

    private static final int AUDIO_MODE_NONE = 0;
    private static final int AUDIO_MODE_INTERNAL = 1;
    private static final int AUDIO_MODE_MIC = 2;
    private static final int AUDIO_MODE_BOTH = 3;

    private static native Surface nativeCreateSurface(int width, int height, int bitrate, int fps);
    private static native int nativeInitAudio(int sampleRate, int channelCount, int bitrate);
    private static native void nativePushAudioPcm(ByteBuffer pcm, int len, long ptsUs);
    private static native int nativeDrainLoop(String outPath);
    private static native void nativeCleanup();
    private static native void nativeRequestStop();
    private static native boolean nativeIsStopRequested();

    private static VirtualDisplay activeVirtualDisplay;
    private static IBinder activeSurfaceControlToken;
    private static Class<?> surfaceControlClass;

    private static Context cachedShellContext;
    private static AudioManager activeAudioManager;
    private static Object activeAudioPolicy;
    private static AudioRecord activeAudioRecord;
    private static AudioRecord activeMicRecord;
    private static Thread activeAudioThread;
    private static Thread activeMicThread;

    public static void main(String[] args) {
        try {
            runMain(args);
        } catch (Throwable t) {
            t.printStackTrace(System.err);
            System.err.flush();
            System.exit(6);
        }
    }

    private static void runMain(String[] args) {
        if (args.length < 6) {
            System.err.println("Usage: ScreenRecMain <soPath> <outMp4> <width> <height> <bitrate> <fps>");
            System.exit(2);
            return;
        }

        final String soPath = args[0];
        final String outMp4 = args[1];
        final int width = Math.max(16, Integer.parseInt(args[2]) & ~15);
        final int height = Math.max(16, Integer.parseInt(args[3]) & ~15);
        final int bitrate = Integer.parseInt(args[4]);
        final int fps = Integer.parseInt(args[5]);
        int parsedAudioMode = AUDIO_MODE_INTERNAL;
        if (args.length >= 7) {
            try {
                parsedAudioMode = Integer.parseInt(args[6]);
            } catch (NumberFormatException ignored) {
                parsedAudioMode = "0".equals(args[6]) ? AUDIO_MODE_NONE : AUDIO_MODE_INTERNAL;
            }
        }
        final int audioMode = Math.max(AUDIO_MODE_NONE, Math.min(AUDIO_MODE_BOTH, parsedAudioMode));

        System.err.println("ScreenRecMain: init " + width + "x" + height + " @" + fps + "fps audioMode=" + audioMode + " uid=" + Process.myUid() + " out=" + outMp4);
        System.err.flush();

        try {
            Looper.prepareMainLooper();
        } catch (Throwable ignored) {
        }

        System.load(soPath);

        Surface surface = nativeCreateSurface(width, height, bitrate, fps);
        if (surface == null) {
            System.err.println("ScreenRecMain: nativeCreateSurface returned null");
            System.err.flush();
            System.exit(3);
            return;
        }

        // Start audio capture before mirror display so AudioRecord + AAC format are
        // warmed up before SurfaceFlinger emits the first video frame.
        if (audioMode != AUDIO_MODE_NONE) {
            boolean audioOk = tryStartAudioCapture(audioMode);
            System.err.println("ScreenRecMain: audio capture mode=" + audioMode + " ok=" + audioOk);
            System.err.flush();
        }

        if (!createMirrorDisplay(width, height, surface)) {
            System.err.println("ScreenRecMain: failed to create mirror display");
            System.err.flush();
            nativeRequestStop();
            stopInternalAudioCapture();
            nativeCleanup();
            surface.release();
            System.exit(4);
            return;
        }

        System.err.println("ScreenRecMain: mirror display active, entering drain loop");
        System.err.flush();

        Runtime.getRuntime().addShutdownHook(new Thread(new Runnable() {
            @Override
            public void run() {
                nativeRequestStop();
            }
        }));

        int rc = -1;
        try {
            rc = nativeDrainLoop(outMp4);
        } finally {
            nativeRequestStop();
            stopInternalAudioCapture();
            nativeCleanup();
            releaseMirrorDisplay();
            try {
                surface.release();
            } catch (Throwable ignored) {
            }
        }

        System.err.println("ScreenRecMain: finished rc=" + rc);
        System.err.flush();
        System.exit(rc == 0 ? 0 : 5);
    }

    /**
     * Starts audio capture according to audioMode:
     * 1 = Internal (AudioPolicy loopback+render, Android 13+)
     * 2 = Microphone (AudioRecord MIC)
     * 3 = Internal + Microphone (parallel capture + PCM 16-bit saturating mix)
     */
    private static boolean tryStartAudioCapture(int audioMode) {
        try {
            Context shellCtx = createShellContext();
            if (shellCtx == null) {
                System.err.println("ScreenRecMain: unable to create shell context for audio");
                return false;
            }

            final boolean wantInternal = (audioMode == AUDIO_MODE_INTERNAL || audioMode == AUDIO_MODE_BOTH)
                    && Build.VERSION.SDK_INT >= 33;
            final boolean wantMic = (audioMode == AUDIO_MODE_MIC || audioMode == AUDIO_MODE_BOTH);

            AudioRecord internalRec = wantInternal ? createInternalAudioRecord(shellCtx) : null;
            MicHandle micHandle = wantMic ? createMicAudioRecord(shellCtx) : null;

            if (internalRec == null && micHandle == null) {
                stopInternalAudioCapture();
                return false;
            }

            if (nativeInitAudio(AUDIO_SAMPLE_RATE, AUDIO_CHANNELS, AUDIO_BITRATE) != 0) {
                if (internalRec != null) {
                    try { internalRec.release(); } catch (Throwable ignored) {}
                }
                if (micHandle != null) {
                    try { micHandle.record.release(); } catch (Throwable ignored) {}
                }
                stopInternalAudioCapture();
                return false;
            }

            if (internalRec != null && micHandle != null) {
                startMixedAudioThreads(internalRec, micHandle);
            } else if (internalRec != null) {
                startSingleStereoAudioThread(internalRec);
            } else {
                startMicOnlyAudioThread(micHandle);
            }
            return true;
        } catch (Throwable t) {
            System.err.println("ScreenRecMain: audio capture unavailable: " + t.getClass().getSimpleName() + ": " + t.getMessage());
            t.printStackTrace(System.err);
            stopInternalAudioCapture();
            return false;
        }
    }

    private static final class MicHandle {
        final AudioRecord record;
        final int channels;
        MicHandle(AudioRecord record, int channels) {
            this.record = record;
            this.channels = channels;
        }
    }

    private static final class ShortRingBuffer {
        private final short[] buf;
        private int readPos = 0;
        private int writePos = 0;
        private int available = 0;

        ShortRingBuffer(int capacityShorts) {
            this.buf = new short[capacityShorts];
        }

        synchronized void writeStereoFromRaw(byte[] raw, int bytes, int srcChannels) {
            if (bytes < 2) return;
            int srcSamples = bytes / 2;
            int cap = buf.length;
            if (srcChannels == 1) {
                for (int i = 0; i < srcSamples; i++) {
                    short s = (short) ((raw[i * 2] & 0xFF) | (raw[i * 2 + 1] << 8));
                    pushOne(s, cap);
                    pushOne(s, cap);
                }
            } else {
                for (int i = 0; i < srcSamples; i++) {
                    short s = (short) ((raw[i * 2] & 0xFF) | (raw[i * 2 + 1] << 8));
                    pushOne(s, cap);
                }
            }
        }

        private void pushOne(short s, int cap) {
            buf[writePos] = s;
            writePos = (writePos + 1) % cap;
            if (available == cap) {
                readPos = (readPos + 1) % cap;
            } else {
                available++;
            }
        }

        synchronized int readInto(short[] dst, int count) {
            int n = Math.min(count, available);
            int cap = buf.length;
            for (int i = 0; i < n; i++) {
                dst[i] = buf[readPos];
                readPos = (readPos + 1) % cap;
            }
            available -= n;
            return n;
        }
    }

    private static AudioRecord createInternalAudioRecord(Context shellCtx) {
        if (Build.VERSION.SDK_INT >= 34) {
            AudioRecord rec = createInternalAudioRecord(shellCtx, true);
            if (rec != null) {
                return rec;
            }
            System.err.println("ScreenRecMain: retrying internal audio policy without USAGE_VOICE_COMMUNICATION");
        }
        return createInternalAudioRecord(shellCtx, false);
    }

    private static AudioRecord createInternalAudioRecord(Context shellCtx, boolean includeVoiceComm) {
        Object policy = null;
        try {
            Class<?> ruleClass = Class.forName("android.media.audiopolicy.AudioMixingRule");
            Class<?> ruleBuilderClass = Class.forName("android.media.audiopolicy.AudioMixingRule$Builder");
            Class<?> mixClass = Class.forName("android.media.audiopolicy.AudioMix");
            Class<?> mixBuilderClass = Class.forName("android.media.audiopolicy.AudioMix$Builder");
            Class<?> policyClass = Class.forName("android.media.audiopolicy.AudioPolicy");
            Class<?> policyBuilderClass = Class.forName("android.media.audiopolicy.AudioPolicy$Builder");

            Object ruleBuilder = ruleBuilderClass.getConstructor().newInstance();

            int mixRolePlayers = ruleClass.getField("MIX_ROLE_PLAYERS").getInt(null);
            ruleBuilderClass.getMethod("setTargetMixRole", int.class).invoke(ruleBuilder, mixRolePlayers);

            int matchAttrUsage = ruleClass.getField("RULE_MATCH_ATTRIBUTE_USAGE").getInt(null);
            Method addMixRule = ruleBuilderClass.getMethod("addMixRule", int.class, Object.class);

            int[] usages = new int[] {
                    AudioAttributes.USAGE_MEDIA,
                    AudioAttributes.USAGE_GAME,
                    AudioAttributes.USAGE_UNKNOWN,
                    AudioAttributes.USAGE_ASSISTANCE_SONIFICATION,
                    AudioAttributes.USAGE_ASSISTANT
            };
            for (int usage : usages) {
                AudioAttributes attrs = new AudioAttributes.Builder().setUsage(usage).build();
                addMixRule.invoke(ruleBuilder, matchAttrUsage, attrs);
            }
            // Capturing USAGE_VOICE_COMMUNICATION requires CAPTURE_VOICE_COMMUNICATION_OUTPUT,
            // which is only granted to com.android.shell starting in Android 14 (API 34).
            if (includeVoiceComm && Build.VERSION.SDK_INT >= 34) {
                AudioAttributes voiceAttrs = new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .build();
                addMixRule.invoke(ruleBuilder, matchAttrUsage, voiceAttrs);
                try {
                    Method allowVoice = ruleBuilderClass.getMethod("voiceCommunicationCaptureAllowed", boolean.class);
                    allowVoice.invoke(ruleBuilder, true);
                } catch (Throwable ignored) {
                }
            }
            Object mixingRule = ruleBuilderClass.getMethod("build").invoke(ruleBuilder);

            AudioFormat format = new AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(AUDIO_SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
                    .build();

            Constructor<?> mixBuilderCtor = mixBuilderClass.getConstructor(ruleClass);
            Object mixBuilder = mixBuilderCtor.newInstance(mixingRule);
            mixBuilderClass.getMethod("setFormat", AudioFormat.class).invoke(mixBuilder, format);
            int routeLoopBackRender = mixClass.getField("ROUTE_FLAG_LOOP_BACK_RENDER").getInt(null);
            mixBuilderClass.getMethod("setRouteFlags", int.class).invoke(mixBuilder, routeLoopBackRender);
            Object audioMix = mixBuilderClass.getMethod("build").invoke(mixBuilder);

            Constructor<?> policyBuilderCtor = policyBuilderClass.getConstructor(Context.class);
            Object policyBuilder = policyBuilderCtor.newInstance(shellCtx);
            policyBuilderClass.getMethod("addMix", mixClass).invoke(policyBuilder, audioMix);
            policy = policyBuilderClass.getMethod("build").invoke(policyBuilder);

            Method registerStatic = AudioManager.class.getDeclaredMethod("registerAudioPolicyStatic", policyClass);
            registerStatic.setAccessible(true);
            int regStatus = (Integer) registerStatic.invoke(null, policy);
            if (regStatus != 0) {
                System.err.println("ScreenRecMain: registerAudioPolicyStatic failed status=" + regStatus
                        + " voiceComm=" + includeVoiceComm);
                return null;
            }

            Method createSink = policyClass.getMethod("createAudioRecordSink", mixClass);
            AudioRecord record = (AudioRecord) createSink.invoke(policy, audioMix);
            if (record == null || record.getState() != AudioRecord.STATE_INITIALIZED) {
                System.err.println("ScreenRecMain: createAudioRecordSink not initialized");
                if (record != null) {
                    try { record.release(); } catch (Throwable ignored) {}
                }
                unregisterAudioPolicyQuietly(null, policy);
                return null;
            }
            activeAudioPolicy = policy;
            return record;
        } catch (Throwable t) {
            System.err.println("ScreenRecMain: internal audio setup failed: " + t.getClass().getSimpleName() + ": " + t.getMessage());
            if (policy != null && activeAudioPolicy == null) {
                unregisterAudioPolicyQuietly(null, policy);
            }
            return null;
        }
    }

    private static MicHandle createMicAudioRecord(Context shellCtx) {
        int[] sources = new int[] {
                MediaRecorder.AudioSource.MIC,
                MediaRecorder.AudioSource.DEFAULT
        };
        int[] masks = new int[] {
                AudioFormat.CHANNEL_IN_STEREO,
                AudioFormat.CHANNEL_IN_MONO
        };
        for (int source : sources) {
            for (int mask : masks) {
                int channels = (mask == AudioFormat.CHANNEL_IN_STEREO) ? 2 : 1;
                try {
                    int minBuf = AudioRecord.getMinBufferSize(
                            AUDIO_SAMPLE_RATE,
                            mask,
                            AudioFormat.ENCODING_PCM_16BIT
                    );
                    if (minBuf <= 0) continue;
                    int bufSize = Math.max(minBuf * 4, 16384);
                    AudioFormat fmt = new AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(AUDIO_SAMPLE_RATE)
                            .setChannelMask(mask)
                            .build();
                    AudioRecord.Builder builder = new AudioRecord.Builder()
                            .setAudioSource(source)
                            .setAudioFormat(fmt)
                            .setBufferSizeInBytes(bufSize);
                    try {
                        Method setCtx = AudioRecord.Builder.class.getMethod("setContext", Context.class);
                        setCtx.invoke(builder, shellCtx);
                    } catch (Throwable ignored) {
                    }
                    try {
                        Method setPriv = AudioRecord.Builder.class.getMethod("setPrivacySensitive", boolean.class);
                        setPriv.invoke(builder, false);
                    } catch (Throwable ignored) {
                    }
                    AudioRecord rec = builder.build();
                    if (rec.getState() == AudioRecord.STATE_INITIALIZED) {
                        System.err.println("ScreenRecMain: mic initialized source=" + source + " ch=" + channels);
                        return new MicHandle(rec, channels);
                    }
                    rec.release();
                } catch (Throwable t) {
                    System.err.println("ScreenRecMain: mic attempt failed source=" + source + " ch=" + channels + ": " + t.getMessage());
                }
            }
        }
        return null;
    }

    private static void startSingleStereoAudioThread(final AudioRecord record) {
        record.startRecording();
        activeAudioRecord = record;

        Thread reader = new Thread(new Runnable() {
            @Override
            public void run() {
                final int batchBytes = 16384;
                final ByteBuffer pcm = ByteBuffer.allocateDirect(batchBytes);
                final int bytesPerFrame = AUDIO_CHANNELS * 2;
                while (!nativeIsStopRequested()) {
                    int filled = 0;
                    while (filled < batchBytes && !nativeIsStopRequested()) {
                        ByteBuffer dst;
                        if (filled == 0) {
                            pcm.clear();
                            dst = pcm;
                        } else {
                            pcm.position(filled);
                            dst = pcm.slice();
                        }
                        int n = record.read(dst, batchBytes - filled);
                        if (n > 0) {
                            filled += n;
                        } else if (n < 0) {
                            filled = -1;
                            break;
                        }
                    }
                    if (filled > 0) {
                        long nowUs = System.nanoTime() / 1000L;
                        long frames = filled / bytesPerFrame;
                        long batchDurUs = (frames * 1_000_000L) / AUDIO_SAMPLE_RATE;
                        long batchStartWallUs = nowUs - batchDurUs;
                        nativePushAudioPcm(pcm, filled, batchStartWallUs);
                    } else if (filled < 0) {
                        break;
                    }
                }
            }
        }, "AZenithAudioCap");
        reader.setDaemon(true);
        reader.start();
        activeAudioThread = reader;
    }

    private static void startMicOnlyAudioThread(final MicHandle mic) {
        mic.record.startRecording();
        activeMicRecord = mic.record;

        Thread reader = new Thread(new Runnable() {
            @Override
            public void run() {
                final int stereoBatchBytes = 16384;
                final int readBatchBytes = (mic.channels == 1) ? (stereoBatchBytes / 2) : stereoBatchBytes;
                final byte[] raw = new byte[readBatchBytes];
                final ByteBuffer pcm = ByteBuffer.allocateDirect(stereoBatchBytes).order(ByteOrder.LITTLE_ENDIAN);
                final int bytesPerFrame = AUDIO_CHANNELS * 2;
                while (!nativeIsStopRequested()) {
                    int filled = 0;
                    while (filled < readBatchBytes && !nativeIsStopRequested()) {
                        int n = mic.record.read(raw, filled, readBatchBytes - filled);
                        if (n > 0) {
                            filled += n;
                        } else if (n < 0) {
                            filled = -1;
                            break;
                        }
                    }
                    if (filled > 0) {
                        pcm.clear();
                        int outBytes;
                        if (mic.channels == 1) {
                            int samples = filled / 2;
                            for (int i = 0; i < samples; i++) {
                                short s = (short) ((raw[i * 2] & 0xFF) | (raw[i * 2 + 1] << 8));
                                pcm.putShort(s);
                                pcm.putShort(s);
                            }
                            outBytes = samples * 4;
                        } else {
                            pcm.put(raw, 0, filled);
                            outBytes = filled;
                        }
                        pcm.flip();
                        long nowUs = System.nanoTime() / 1000L;
                        long frames = outBytes / bytesPerFrame;
                        long batchDurUs = (frames * 1_000_000L) / AUDIO_SAMPLE_RATE;
                        long batchStartWallUs = nowUs - batchDurUs;
                        nativePushAudioPcm(pcm, outBytes, batchStartWallUs);
                    } else if (filled < 0) {
                        break;
                    }
                }
            }
        }, "AZenithMicCap");
        reader.setDaemon(true);
        reader.start();
        activeAudioThread = reader;
    }

    private static void startMixedAudioThreads(final AudioRecord internalRec, final MicHandle mic) {
        final ShortRingBuffer micRing = new ShortRingBuffer(AUDIO_SAMPLE_RATE * AUDIO_CHANNELS / 2);

        mic.record.startRecording();
        activeMicRecord = mic.record;
        Thread micReader = new Thread(new Runnable() {
            @Override
            public void run() {
                final byte[] chunk = new byte[mic.channels == 1 ? 2048 : 4096];
                while (!nativeIsStopRequested()) {
                    int n = mic.record.read(chunk, 0, chunk.length);
                    if (n > 0) {
                        micRing.writeStereoFromRaw(chunk, n, mic.channels);
                    } else if (n < 0) {
                        break;
                    }
                }
            }
        }, "AZenithMicMix");
        micReader.setDaemon(true);
        micReader.start();
        activeMicThread = micReader;

        internalRec.startRecording();
        activeAudioRecord = internalRec;
        Thread mixReader = new Thread(new Runnable() {
            @Override
            public void run() {
                final int batchBytes = 16384;
                final int batchShorts = batchBytes / 2;
                final byte[] intBuf = new byte[batchBytes];
                final short[] micShorts = new short[batchShorts];
                final ByteBuffer pcm = ByteBuffer.allocateDirect(batchBytes).order(ByteOrder.LITTLE_ENDIAN);
                final int bytesPerFrame = AUDIO_CHANNELS * 2;

                while (!nativeIsStopRequested()) {
                    int filled = 0;
                    while (filled < batchBytes && !nativeIsStopRequested()) {
                        int n = internalRec.read(intBuf, filled, batchBytes - filled);
                        if (n > 0) {
                            filled += n;
                        } else if (n < 0) {
                            filled = -1;
                            break;
                        }
                    }
                    if (filled > 0) {
                        int samples = filled / 2;
                        int micGot = micRing.readInto(micShorts, samples);
                        pcm.clear();
                        for (int i = 0; i < samples; i++) {
                            int intSample = (short) ((intBuf[i * 2] & 0xFF) | (intBuf[i * 2 + 1] << 8));
                            int micSample = (i < micGot) ? micShorts[i] : 0;
                            int mixed = intSample + micSample;
                            if (mixed > 32767) mixed = 32767;
                            else if (mixed < -32768) mixed = -32768;
                            pcm.putShort((short) mixed);
                        }
                        pcm.flip();
                        int outBytes = samples * 2;
                        long nowUs = System.nanoTime() / 1000L;
                        long frames = outBytes / bytesPerFrame;
                        long batchDurUs = (frames * 1_000_000L) / AUDIO_SAMPLE_RATE;
                        long batchStartWallUs = nowUs - batchDurUs;
                        nativePushAudioPcm(pcm, outBytes, batchStartWallUs);
                    } else if (filled < 0) {
                        break;
                    }
                }
            }
        }, "AZenithAudioMixCap");
        mixReader.setDaemon(true);
        mixReader.start();
        activeAudioThread = mixReader;
    }

    private static class ShellContextBase extends ContextWrapper {
        ShellContextBase(Context base) {
            super(base);
        }

        @Override
        public String getPackageName() {
            return "com.android.shell";
        }

        @Override
        public String getOpPackageName() {
            return "com.android.shell";
        }

        @Override
        public Context getApplicationContext() {
            return this;
        }
    }

    /**
     * Separate API 31+ subclass so Android 10–11 (API 29–30) never attempts to
     * resolve android.content.AttributionSource when loading ShellContextBase.
     */
    private static final class ShellContextApi31 extends ShellContextBase {
        ShellContextApi31(Context base) {
            super(base);
        }

        @Override
        public AttributionSource getAttributionSource() {
            return new AttributionSource.Builder(Process.myUid())
                    .setPackageName("com.android.shell")
                    .build();
        }
    }

    private static Context createShellContext() {
        if (cachedShellContext != null) {
            return cachedShellContext;
        }
        try {
            Class<?> atClass = Class.forName("android.app.ActivityThread");
            Object at = atClass.getMethod("systemMain").invoke(null);
            Context sysCtx = (Context) atClass.getMethod("getSystemContext").invoke(at);
            if (sysCtx == null) return null;

            // Populate ActivityThread.mBoundApplication.appInfo.packageName = "com.android.shell"
            // so ActivityThread.currentOpPackageName() (used internally by AudioPolicy.createAudioRecordSink)
            // returns "com.android.shell" matching UID 2000 instead of "android".
            try {
                Class<?> appBindDataClass = Class.forName("android.app.ActivityThread$AppBindData");
                Constructor<?> bindCtor = appBindDataClass.getDeclaredConstructor();
                bindCtor.setAccessible(true);
                Object appBindData = bindCtor.newInstance();

                ApplicationInfo appInfo = new ApplicationInfo();
                appInfo.packageName = "com.android.shell";

                Field appInfoField = appBindDataClass.getDeclaredField("appInfo");
                appInfoField.setAccessible(true);
                appInfoField.set(appBindData, appInfo);

                Field boundAppField = atClass.getDeclaredField("mBoundApplication");
                boundAppField.setAccessible(true);
                boundAppField.set(at, appBindData);
            } catch (Throwable t) {
                System.err.println("ScreenRecMain: fillAppInfo failed: " + t.getMessage());
            }

            Context shellCtx = (Build.VERSION.SDK_INT >= 31)
                    ? new ShellContextApi31(sysCtx)
                    : new ShellContextBase(sysCtx);

            try {
                Application app = Instrumentation.newApplication(Application.class, shellCtx);
                Field initAppField = atClass.getDeclaredField("mInitialApplication");
                initAppField.setAccessible(true);
                initAppField.set(at, app);
            } catch (Throwable t) {
                System.err.println("ScreenRecMain: fillAppContext failed: " + t.getMessage());
            }

            cachedShellContext = shellCtx;
            return shellCtx;
        } catch (Throwable t) {
            System.err.println("ScreenRecMain: createShellContext failed: " + t.getMessage());
            return null;
        }
    }

    private static void unregisterAudioPolicyQuietly(AudioManager am, Object policy) {
        if (policy == null) return;
        try {
            Class<?> policyClass = Class.forName("android.media.audiopolicy.AudioPolicy");
            Method unregisterStatic = AudioManager.class.getDeclaredMethod("unregisterAudioPolicyAsyncStatic", policyClass);
            unregisterStatic.setAccessible(true);
            unregisterStatic.invoke(null, policy);
        } catch (Throwable ignored) {
            if (am != null) {
                try {
                    Class<?> policyClass = Class.forName("android.media.audiopolicy.AudioPolicy");
                    AudioManager.class.getMethod("unregisterAudioPolicy", policyClass).invoke(am, policy);
                } catch (Throwable ignored2) {
                }
            }
        }
    }

    private static void stopInternalAudioCapture() {
        AudioRecord rec = activeAudioRecord;
        activeAudioRecord = null;
        AudioRecord mic = activeMicRecord;
        activeMicRecord = null;
        if (rec != null) {
            try { rec.stop(); } catch (Throwable ignored) {}
        }
        if (mic != null) {
            try { mic.stop(); } catch (Throwable ignored) {}
        }
        Thread t = activeAudioThread;
        activeAudioThread = null;
        if (t != null) {
            try { t.join(500L); } catch (InterruptedException ignored) {}
        }
        Thread mt = activeMicThread;
        activeMicThread = null;
        if (mt != null) {
            try { mt.join(500L); } catch (InterruptedException ignored) {}
        }
        if (rec != null) {
            try { rec.release(); } catch (Throwable ignored) {}
        }
        if (mic != null) {
            try { mic.release(); } catch (Throwable ignored) {}
        }
        unregisterAudioPolicyQuietly(activeAudioManager, activeAudioPolicy);
        activeAudioPolicy = null;
        activeAudioManager = null;
    }

    /**
     * Feature-probing mirror setup:
     * 1) Hidden static DisplayManager.createVirtualDisplay(name, w, h, displayIdToMirror, surface)
     * 2) Fallback: SurfaceControl.createDisplay + transaction (Android <= 14)
     */
    private static boolean createMirrorDisplay(int width, int height, Surface surface) {
        // 1. Try hidden static DisplayManager.createVirtualDisplay(String, int, int, int, Surface)
        try {
            Method m = DisplayManager.class.getDeclaredMethod(
                    "createVirtualDisplay",
                    String.class, int.class, int.class, int.class, Surface.class
            );
            m.setAccessible(true);
            Object vd = m.invoke(null, "azenith-screenrec", width, height, 0, surface);
            if (vd instanceof VirtualDisplay) {
                activeVirtualDisplay = (VirtualDisplay) vd;
                return true;
            }
        } catch (Throwable t) {
            System.err.println("ScreenRecMain: DisplayManager.createVirtualDisplay unavailable: " + t.getMessage());
        }

        // 2. Fallback: SurfaceControl.createDisplay
        try {
            Class<?> sc = Class.forName("android.view.SurfaceControl");
            surfaceControlClass = sc;
            Method createDisplay = sc.getDeclaredMethod("createDisplay", String.class, boolean.class);
            createDisplay.setAccessible(true);

            IBinder token = null;
            try {
                token = (IBinder) createDisplay.invoke(null, "azenith-screenrec", true);
            } catch (Throwable ignored) {
            }
            if (token == null) {
                // On Android <= 13 under uid 2000 (shell), SurfaceFlinger may reject
                // secure=true by returning null instead of throwing.
                token = (IBinder) createDisplay.invoke(null, "azenith-screenrec", false);
            }
            if (token == null) {
                System.err.println("ScreenRecMain: SurfaceControl.createDisplay returned null (secure & non-secure)");
                return false;
            }
            activeSurfaceControlToken = token;

            Method openTx = sc.getDeclaredMethod("openTransaction");
            Method closeTx = sc.getDeclaredMethod("closeTransaction");
            Method setSurface = sc.getDeclaredMethod("setDisplaySurface", IBinder.class, Surface.class);
            Method setProj = sc.getDeclaredMethod(
                    "setDisplayProjection", IBinder.class, int.class, Rect.class, Rect.class
            );
            Method setLayerStack = sc.getDeclaredMethod("setDisplayLayerStack", IBinder.class, int.class);

            Rect dstRect = new Rect(0, 0, width, height);
            Rect srcRect = queryPhysicalDisplayBounds(width, height);
            openTx.invoke(null);
            try {
                setSurface.invoke(null, token, surface);
                setProj.invoke(null, token, 0, srcRect, dstRect);
                setLayerStack.invoke(null, token, 0);
            } finally {
                closeTx.invoke(null);
            }
            return true;
        } catch (Throwable t) {
            System.err.println("ScreenRecMain: SurfaceControl fallback failed: " + t.getMessage());
            return false;
        }
    }

    private static Rect queryPhysicalDisplayBounds(int fallbackW, int fallbackH) {
        try {
            Context ctx = createShellContext();
            if (ctx != null) {
                DisplayManager dm = (DisplayManager) ctx.getSystemService(Context.DISPLAY_SERVICE);
                if (dm != null) {
                    android.view.Display disp = dm.getDisplay(android.view.Display.DEFAULT_DISPLAY);
                    if (disp != null) {
                        android.graphics.Point size = new android.graphics.Point();
                        disp.getRealSize(size);
                        if (size.x > 0 && size.y > 0) {
                            return new Rect(0, 0, size.x, size.y);
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return new Rect(0, 0, fallbackW, fallbackH);
    }

    private static void releaseMirrorDisplay() {
        if (activeVirtualDisplay != null) {
            try {
                activeVirtualDisplay.release();
            } catch (Throwable ignored) {
            }
            activeVirtualDisplay = null;
        }
        if (activeSurfaceControlToken != null && surfaceControlClass != null) {
            try {
                Method destroy = surfaceControlClass.getDeclaredMethod("destroyDisplay", IBinder.class);
                destroy.setAccessible(true);
                destroy.invoke(null, activeSurfaceControlToken);
            } catch (Throwable ignored) {
            }
            activeSurfaceControlToken = null;
        }
    }
}
