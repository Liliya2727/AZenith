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
import android.os.Build;
import android.os.IBinder;
import android.os.Looper;
import android.os.Process;
import android.view.Surface;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;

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
    private static native void nativePushAudioPcm(ByteBuffer pcm, int len, long ptsUs);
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
        final int width = Math.max(16, Integer.parseInt(args[2]) & ~15);
        final int height = Math.max(16, Integer.parseInt(args[3]) & ~15);
        final int bitrate = Integer.parseInt(args[4]);
        final int fps = Integer.parseInt(args[5]);
        final boolean captureAudio = args.length < 7 || !"0".equals(args[6]);

        System.err.println("ScreenRecMain: init " + width + "x" + height + " @" + fps + "fps audio=" + captureAudio + " uid=" + Process.myUid() + " out=" + outMp4);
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
        if (captureAudio && Build.VERSION.SDK_INT >= 33) {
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
     * Attempts Android 13+ AudioPolicy loopback+render capture (matching scrcpy's AudioPlaybackCapture)
     * so game audio is duplicated into the MP4 while continuing to play on speakers/headphones.
     */
    private static boolean tryStartInternalAudioCapture() {
        try {
            Context shellCtx = createShellContext();
            if (shellCtx == null) {
                System.err.println("ScreenRecMain: unable to create shell context for audio");
                return false;
            }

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
            Object policy = policyBuilderClass.getMethod("build").invoke(policyBuilder);

            Method registerStatic = AudioManager.class.getDeclaredMethod("registerAudioPolicyStatic", policyClass);
            registerStatic.setAccessible(true);
            int regStatus = (Integer) registerStatic.invoke(null, policy);
            if (regStatus != 0) {
                System.err.println("ScreenRecMain: registerAudioPolicyStatic failed status=" + regStatus);
                return false;
            }

            activeAudioPolicy = policy;

            Method createSink = policyClass.getMethod("createAudioRecordSink", mixClass);
            AudioRecord record = (AudioRecord) createSink.invoke(policy, audioMix);
            if (record == null || record.getState() != AudioRecord.STATE_INITIALIZED) {
                System.err.println("ScreenRecMain: createAudioRecordSink not initialized");
                stopInternalAudioCapture();
                return false;
            }

            if (nativeInitAudio(AUDIO_SAMPLE_RATE, AUDIO_CHANNELS, AUDIO_BITRATE) != 0) {
                record.release();
                stopInternalAudioCapture();
                return false;
            }

            record.startRecording();
            activeAudioRecord = record;

            final AudioRecord finalRecord = record;
            Thread reader = new Thread(new Runnable() {
                @Override
                public void run() {
                    // 4 AAC-LC frames (4 * 4096 = 16384 bytes, ~85.3 ms @ 48kHz stereo)
                    // in a direct ByteBuffer for zero-copy JNI and ~12 pushes/sec.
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
                            int n = finalRecord.read(dst, batchBytes - filled);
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
            return true;
        } catch (Throwable t) {
            System.err.println("ScreenRecMain: internal audio unavailable: " + t.getClass().getSimpleName() + ": " + t.getMessage());
            t.printStackTrace(System.err);
            stopInternalAudioCapture();
            return false;
        }
    }

    private static Context createShellContext() {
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

            Context shellCtx = new ContextWrapper(sysCtx) {
                @Override
                public String getPackageName() {
                    return "com.android.shell";
                }

                @Override
                public String getOpPackageName() {
                    return "com.android.shell";
                }

                @Override
                public AttributionSource getAttributionSource() {
                    return new AttributionSource.Builder(Process.myUid())
                            .setPackageName("com.android.shell")
                            .build();
                }

                @Override
                public Context getApplicationContext() {
                    return this;
                }
            };

            try {
                Application app = Instrumentation.newApplication(Application.class, shellCtx);
                Field initAppField = atClass.getDeclaredField("mInitialApplication");
                initAppField.setAccessible(true);
                initAppField.set(at, app);
            } catch (Throwable t) {
                System.err.println("ScreenRecMain: fillAppContext failed: " + t.getMessage());
            }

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
