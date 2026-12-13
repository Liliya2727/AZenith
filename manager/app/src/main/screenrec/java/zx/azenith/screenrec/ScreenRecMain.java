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

import android.content.Context;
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
import android.view.Surface;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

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

    private static native Surface nativeCreateSurface(int width, int height, int bitrate, int fps);
    private static native int nativeInitAudio(int sampleRate, int channelCount, int bitrate);
    private static native void nativePushAudioPcm(byte[] pcm, int len, long ptsUs);
    private static native int nativeDrainLoop(String outPath);
    private static native void nativeRequestStop();
    private static native boolean nativeIsStopRequested();

    private static VirtualDisplay activeVirtualDisplay;
    private static IBinder activeSurfaceControlToken;
    private static Class<?> surfaceControlClass;

    private static AudioManager activeAudioManager;
    private static Object activeAudioPolicy;
    private static AudioRecord activeAudioRecord;
    private static Thread activeAudioThread;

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
        final int width = Integer.parseInt(args[2]) & ~1;
        final int height = Integer.parseInt(args[3]) & ~1;
        final int bitrate = Integer.parseInt(args[4]);
        final int fps = Integer.parseInt(args[5]);

        System.err.println("ScreenRecMain: init " + width + "x" + height + " @" + fps + "fps out=" + outMp4);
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

        if (!createMirrorDisplay(width, height, surface)) {
            System.err.println("ScreenRecMain: failed to create mirror display");
            System.err.flush();
            surface.release();
            System.exit(4);
            return;
        }

        // Best-effort Android 13+ internal playback audio capture (keeps speaker playing).
        if (Build.VERSION.SDK_INT >= 33) {
            boolean audioOk = tryStartInternalAudioCapture();
            System.err.println("ScreenRecMain: internal audio capture=" + audioOk);
            System.err.flush();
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
            stopInternalAudioCapture();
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
     * Attempts Android 13+ AudioPolicy loopback+render capture (ROUTE_FLAG_LOOP_BACK | ROUTE_FLAG_RENDER)
     * so game audio is duplicated into the MP4 while continuing to play on speakers/headphones.
     */
    private static boolean tryStartInternalAudioCapture() {
        try {
            Context shellCtx = createShellContext();
            if (shellCtx == null) {
                System.err.println("ScreenRecMain: unable to create shell context for audio");
                return false;
            }

            AudioManager am = (AudioManager) shellCtx.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) {
                return false;
            }

            Class<?> ruleClass = Class.forName("android.media.audiopolicy.AudioMixingRule");
            Class<?> ruleBuilderClass = Class.forName("android.media.audiopolicy.AudioMixingRule$Builder");
            Class<?> mixClass = Class.forName("android.media.audiopolicy.AudioMix");
            Class<?> mixBuilderClass = Class.forName("android.media.audiopolicy.AudioMix$Builder");
            Class<?> policyClass = Class.forName("android.media.audiopolicy.AudioPolicy");
            Class<?> policyBuilderClass = Class.forName("android.media.audiopolicy.AudioPolicy$Builder");

            Object ruleBuilder = ruleBuilderClass.getDeclaredConstructor().newInstance();
            Method addRule = ruleBuilderClass.getMethod("addRule", AudioAttributes.class, int.class);
            int matchAttrUsage = ruleClass.getField("RULE_MATCH_ATTRIBUTE_USAGE").getInt(null);

            int[] usages = new int[] {
                    AudioAttributes.USAGE_MEDIA,
                    AudioAttributes.USAGE_GAME,
                    AudioAttributes.USAGE_UNKNOWN
            };
            for (int usage : usages) {
                AudioAttributes attrs = new AudioAttributes.Builder().setUsage(usage).build();
                addRule.invoke(ruleBuilder, attrs, matchAttrUsage);
            }
            Object mixingRule = ruleBuilderClass.getMethod("build").invoke(ruleBuilder);

            AudioFormat outFormat = new AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(AUDIO_SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                    .build();

            Constructor<?> mixBuilderCtor = mixBuilderClass.getDeclaredConstructor(ruleClass);
            Object mixBuilder = mixBuilderCtor.newInstance(mixingRule);
            mixBuilderClass.getMethod("setFormat", AudioFormat.class).invoke(mixBuilder, outFormat);
            // ROUTE_FLAG_RENDER (0x1) | ROUTE_FLAG_LOOP_BACK (0x2) = 0x3 (keep speaker active)
            int routeLoopBackRender = mixClass.getField("ROUTE_FLAG_RENDER").getInt(null)
                    | mixClass.getField("ROUTE_FLAG_LOOP_BACK").getInt(null);
            mixBuilderClass.getMethod("setRouteFlags", int.class).invoke(mixBuilder, routeLoopBackRender);
            Object audioMix = mixBuilderClass.getMethod("build").invoke(mixBuilder);

            Constructor<?> policyBuilderCtor = policyBuilderClass.getDeclaredConstructor(Context.class);
            Object policyBuilder = policyBuilderCtor.newInstance(shellCtx);
            policyBuilderClass.getMethod("addMix", mixClass).invoke(policyBuilder, audioMix);
            Object policy = policyBuilderClass.getMethod("build").invoke(policyBuilder);

            Method registerPolicy = AudioManager.class.getMethod("registerAudioPolicy", policyClass);
            int regStatus = (Integer) registerPolicy.invoke(am, policy);
            if (regStatus != 0) {
                System.err.println("ScreenRecMain: registerAudioPolicy failed status=" + regStatus);
                return false;
            }

            // Build AudioRecord explicitly with shellCtx (com.android.shell) so UID 2000 attribution passes.
            // AudioPolicy.createAudioRecordSink() uses ActivityThread.currentOpPackageName() ("android")
            // which fails AttributionSource validation under UID 2000 and leaves AudioRecord uninitialized.
            AudioRecord record = buildPolicyAudioRecord(shellCtx, mixClass, audioMix);
            if (record == null || record.getState() != AudioRecord.STATE_INITIALIZED) {
                Method createSink = policyClass.getMethod("createAudioRecordSink", mixClass);
                record = (AudioRecord) createSink.invoke(policy, audioMix);
            }
            if (record == null || record.getState() != AudioRecord.STATE_INITIALIZED) {
                System.err.println("ScreenRecMain: AudioRecord sink not initialized");
                unregisterAudioPolicyQuietly(am, policy);
                return false;
            }

            if (nativeInitAudio(AUDIO_SAMPLE_RATE, AUDIO_CHANNELS, AUDIO_BITRATE) != 0) {
                record.release();
                unregisterAudioPolicyQuietly(am, policy);
                return false;
            }

            record.startRecording();
            activeAudioManager = am;
            activeAudioPolicy = policy;
            activeAudioRecord = record;

            final AudioRecord finalRecord = record;
            Thread reader = new Thread(new Runnable() {
                @Override
                public void run() {
                    byte[] pcm = new byte[4096];
                    while (!nativeIsStopRequested()) {
                        int n = finalRecord.read(pcm, 0, pcm.length);
                        if (n > 0) {
                            long ptsUs = System.nanoTime() / 1000L;
                            nativePushAudioPcm(pcm, n, ptsUs);
                        } else if (n < 0) {
                            break;
                        }
                    }
                }
            }, "AZenithAudioCap");
            reader.setDaemon(true);
            reader.start();
            activeAudioThread = reader;
            return true;
        } catch (Throwable t) {
            System.err.println("ScreenRecMain: internal audio unavailable: " + t.getClass().getSimpleName() + ": " + t.getMessage());
            stopInternalAudioCapture();
            return false;
        }
    }

    private static AudioRecord buildPolicyAudioRecord(Context shellCtx, Class<?> mixClass, Object audioMix) {
        try {
            String reg = (String) mixClass.getMethod("getRegistration").invoke(audioMix);
            AudioAttributes.Builder attrBuilder = new AudioAttributes.Builder();
            Method setInternalPreset = AudioAttributes.Builder.class.getMethod("setInternalCapturePreset", int.class);
            setInternalPreset.invoke(attrBuilder, MediaRecorder.AudioSource.REMOTE_SUBMIX);
            Method addTag = AudioAttributes.Builder.class.getMethod("addTag", String.class);
            if (reg != null && !reg.isEmpty()) {
                addTag.invoke(attrBuilder, "addr=" + reg);
            }
            addTag.invoke(attrBuilder, "fixedVolume");
            AudioAttributes attrs = attrBuilder.build();

            AudioFormat inFormat = new AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(AUDIO_SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
                    .build();

            int minBuf = AudioRecord.getMinBufferSize(
                    AUDIO_SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_STEREO,
                    AudioFormat.ENCODING_PCM_16BIT
            );
            int bufSize = Math.max(minBuf * 2, 16384);

            AudioRecord.Builder recBuilder = new AudioRecord.Builder()
                    .setContext(shellCtx)
                    .setAudioFormat(inFormat)
                    .setBufferSizeInBytes(bufSize);
            Method setAudioAttrs = AudioRecord.Builder.class.getMethod("setAudioAttributes", AudioAttributes.class);
            setAudioAttrs.invoke(recBuilder, attrs);
            return recBuilder.build();
        } catch (Throwable t) {
            System.err.println("ScreenRecMain: buildPolicyAudioRecord failed: " + t.getClass().getSimpleName() + ": " + t.getMessage());
            return null;
        }
    }

    private static Context createShellContext() {
        try {
            Class<?> atClass = Class.forName("android.app.ActivityThread");
            Object at = atClass.getMethod("systemMain").invoke(null);
            Context sysCtx = (Context) atClass.getMethod("getSystemContext").invoke(at);
            if (sysCtx == null) return null;
            try {
                return sysCtx.createPackageContext("com.android.shell", Context.CONTEXT_IGNORE_SECURITY);
            } catch (Throwable ignored) {
                return sysCtx;
            }
        } catch (Throwable t) {
            System.err.println("ScreenRecMain: createShellContext failed: " + t.getMessage());
            return null;
        }
    }

    private static void unregisterAudioPolicyQuietly(AudioManager am, Object policy) {
        if (am == null || policy == null) return;
        try {
            Class<?> policyClass = Class.forName("android.media.audiopolicy.AudioPolicy");
            Method unregister = AudioManager.class.getMethod("unregisterAudioPolicy", policyClass);
            unregister.invoke(am, policy);
        } catch (Throwable ignored) {
        }
    }

    private static void stopInternalAudioCapture() {
        AudioRecord rec = activeAudioRecord;
        activeAudioRecord = null;
        if (rec != null) {
            try {
                rec.stop();
            } catch (Throwable ignored) {
            }
        }
        Thread t = activeAudioThread;
        activeAudioThread = null;
        if (t != null) {
            try {
                t.join(500L);
            } catch (InterruptedException ignored) {
            }
        }
        if (rec != null) {
            try {
                rec.release();
            } catch (Throwable ignored) {
            }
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

            IBinder token;
            try {
                token = (IBinder) createDisplay.invoke(null, "azenith-screenrec", true);
            } catch (Throwable secureErr) {
                token = (IBinder) createDisplay.invoke(null, "azenith-screenrec", false);
            }
            if (token == null) {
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

            Rect rect = new Rect(0, 0, width, height);
            openTx.invoke(null);
            try {
                setSurface.invoke(null, token, surface);
                setProj.invoke(null, token, 0, rect, rect);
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
