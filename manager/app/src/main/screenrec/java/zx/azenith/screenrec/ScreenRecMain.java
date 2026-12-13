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

import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.os.IBinder;
import android.os.Looper;
import android.view.Surface;

import java.lang.reflect.Method;

/**
 * Thin app_process entry point for AZenith video-only screen recording.
 *
 * Usage:
 *   app_process64 -Djava.class.path=<dex> /system/bin zx.azenith.screenrec.ScreenRecMain \
 *       <soPath> <outMp4> <width> <height> <bitrate> <fps>
 */
public final class ScreenRecMain {

    private static native Surface nativeCreateSurface(int width, int height, int bitrate, int fps);
    private static native int nativeDrainLoop(String outPath);
    private static native void nativeRequestStop();

    private static VirtualDisplay activeVirtualDisplay;
    private static IBinder activeSurfaceControlToken;
    private static Class<?> surfaceControlClass;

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
