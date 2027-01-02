/*
 * Copyright (C) 2026-2027 Zexshia
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package zx.azenith.gesturehook;

import android.app.Application;
import android.content.ContentResolver;
import android.content.Context;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import android.view.InputEvent;
import android.view.MotionEvent;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicBoolean;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface;

/**
 * Modern libxposed API 101 companion module ("AZenith Gesture") for Sidepanel Lock Gesture.
 *
 * Reads {@code Settings.Global "zx_gaming_gesture_lock"} (with legacy {@code Settings.Secure}
 * fallback) via a cached {@link ContentObserver} registered asynchronously on the main looper
 * so touch/input paths incur zero reflection, zero IPC, and zero lock-inversion risk.
 */
public final class GestureLockHook extends XposedModule {

    private static final String TAG = "AZGestureHook";
    private static final String SETTING_KEY = "zx_gaming_gesture_lock";
    private static final String BOOT_MARKER_SYSFW = "zx_gesture_hook_sysfw_boot";
    private static final String BOOT_MARKER_SYSUI = "zx_gesture_hook_sysui_boot";
    private static final long OBSERVER_RETRY_BACKOFF_MS = 5_000L;

    private static final String OPLUS_SIDE_PREPROCESS_CLASS =
            "com.oplus.systemui.navigationbar.gesture.sidegesture.OplusSideGesturePreProcess";
    private static final String OPLUS_SIDE_DETECTOR_CLASS =
            "com.oplus.systemui.navigationbar.gesture.sidegesture.SideGestureDetector";

    private static final String[] EDGE_BACK_CLASSES = {
            "com.android.systemui.navigationbar.gestural.EdgeBackGestureHandler",
            "com.android.systemui.statusbar.phone.EdgeBackGestureHandler"
    };

    private static final String[] LAUNCHER_REGION_CLASSES = {
            "com.android.quickstep.RotationTouchHelper",
            "com.android.quickstep.RecentsAnimationDeviceState"
    };

    private static final String[] LAUNCHER_INPUT_CLASSES = {
            "com.android.quickstep.OplusBaseTouchInteractionService",
            "com.android.quickstep.TouchInteractionService",
            "com.miui.home.recents.TouchInteractionService"
    };

    private static volatile boolean sLocked = false;
    private static volatile long sLastRegAttemptMs = -OBSERVER_RETRY_BACKOFF_MS;
    private static volatile String sBootMarkerKey = null;
    private static final AtomicBoolean sObserverRegistered = new AtomicBoolean(false);
    private static final AtomicBoolean sObserverPending = new AtomicBoolean(false);
    private static final AtomicBoolean sSystemUiHooked = new AtomicBoolean(false);
    private static final AtomicBoolean sLauncherHooked = new AtomicBoolean(false);
    private static volatile Field sDpLeftHostField;
    private static volatile Field sDpRightHostField;
    private static volatile Field sDpTopHostField;
    private static volatile Field sDpBottomHostField;
    private static volatile Field sDpStatusBarField;
    private static volatile Field sDpNavBarField;

    @Override
    public void onPackageReady(XposedModuleInterface.PackageReadyParam param) {
        if (param == null) {
            return;
        }
        String pkg = param.getPackageName();
        ClassLoader cl = param.getClassLoader();
        if ("com.android.systemui".equals(pkg)) {
            if (!sSystemUiHooked.compareAndSet(false, true)) {
                return;
            }
            try {
                hookSystemUi(cl);
            } catch (Throwable t) {
                sSystemUiHooked.set(false);
                logError("onPackageReady error in SystemUI", t);
            }
            return;
        }
        if (pkg != null && !"android".equals(pkg)) {
            try {
                hookLauncher(pkg, cl);
            } catch (Throwable t) {
                logError("onPackageReady error in " + pkg, t);
            }
        }
    }

    @Override
    public void onSystemServerStarting(XposedModuleInterface.SystemServerStartingParam param) {
        if (param == null) {
            return;
        }
        try {
            hookSystemServer(param.getClassLoader());
        } catch (Throwable t) {
            logError("onSystemServerStarting error", t);
        }
    }

    private void hookSystemUi(ClassLoader cl) {
        // ColorOS / Oplus SystemUI intercepts edge touches (0..90px) and re-injects them
        // to underlying overlays via EventInterceptInjectHelper.injectValidEvent when
        // mAllowGesture == false. Rejecting at OplusSideGesturePreProcess.checkSideGesture
        // keeps re-injection intact so sidepanel/Game Space edge handles work from x=0px.
        if (hookOplusSideGesture(cl)) {
            return;
        }

        Class<?> handlerClass = findFirstClassOrNull(EDGE_BACK_CLASSES, cl);
        if (handlerClass == null) {
            logWarn("EdgeBackGestureHandler not found in SystemUI", null);
            return;
        }

        // Prefer rejecting Back at isWithinTouchRegion(...) so EdgeBackGestureHandler
        // treats the touch like an excluded region: never calls pilferPointers(), keeps
        // isHandlingGestures() intact, and leaves overlay/OEM edge bars unaffected.
        int hookedRegion = 0;
        for (Method m : handlerClass.getDeclaredMethods()) {
            if ("isWithinTouchRegion".equals(m.getName())
                    && m.getReturnType() == boolean.class) {
                hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> {
                            if (isGestureLocked(chain.getThisObject())) {
                                return Boolean.FALSE;
                            }
                            return chain.proceed();
                        });
                hookedRegion++;
            }
        }

        if (hookedRegion > 0) {
            sBootMarkerKey = BOOT_MARKER_SYSUI;
            hookSystemUiAttachInit(handlerClass);
            logInfo("hooked " + handlerClass.getSimpleName()
                    + ".isWithinTouchRegion (count=" + hookedRegion + ")");
            return;
        }

        // Fallback if an OEM ROM removed/renamed isWithinTouchRegion: prefer onMotionEvent
        // over onInputEvent so receiver completion and OEM edge delegates stay intact.
        int hookedFallback = 0;
        for (Method m : handlerClass.getDeclaredMethods()) {
            Class<?>[] params = m.getParameterTypes();
            if ("onMotionEvent".equals(m.getName())
                    && params.length == 1
                    && MotionEvent.class.isAssignableFrom(params[0])
                    && m.getReturnType() == void.class) {
                hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> {
                            if (isGestureLocked(chain.getThisObject())) {
                                return null;
                            }
                            return chain.proceed();
                        });
                hookedFallback++;
            }
        }

        if (hookedFallback == 0) {
            for (Method m : handlerClass.getDeclaredMethods()) {
                String name = m.getName();
                Class<?>[] params = m.getParameterTypes();
                if ((name.equals("onInputEvent") || name.startsWith("onInputEvent$"))
                        && params.length == 1
                        && InputEvent.class.isAssignableFrom(params[0])
                        && m.getReturnType() == void.class) {
                    hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept(chain -> {
                                if (isGestureLocked(chain.getThisObject())) {
                                    return null;
                                }
                                return chain.proceed();
                            });
                    hookedFallback++;
                }
            }
        }
        if (hookedFallback > 0) {
            sBootMarkerKey = BOOT_MARKER_SYSUI;
            hookSystemUiAttachInit(handlerClass);
        }
        logInfo("hooked " + handlerClass.getSimpleName()
                + " fallback (count=" + hookedFallback + ")");
    }

    private void hookSystemUiAttachInit(Class<?> handlerClass) {
        for (Method m : handlerClass.getDeclaredMethods()) {
            if ("onNavBarAttached".equals(m.getName()) && m.getParameterTypes().length == 0) {
                hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> {
                            Object res = chain.proceed();
                            if (!sObserverRegistered.get()) {
                                Context ctx = resolveContext(chain.getThisObject());
                                if (ctx != null) {
                                    scheduleObserverRegistration(ctx);
                                }
                            }
                            return res;
                        });
                break;
            }
        }
    }

    private boolean hookOplusSideGesture(ClassLoader cl) {
        Class<?> preProcessClass = findClassOrNull(OPLUS_SIDE_PREPROCESS_CLASS, cl);
        if (preProcessClass == null) {
            return false;
        }
        int hooked = 0;
        for (Method m : preProcessClass.getDeclaredMethods()) {
            if ("checkSideGesture".equals(m.getName())
                    && m.getReturnType() == boolean.class) {
                final boolean hasArgs = m.getParameterTypes().length > 0;
                hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> {
                            Object ctxHint = hasArgs ? chain.getArg(0) : chain.getThisObject();
                            if (isGestureLocked(ctxHint)) {
                                return Boolean.FALSE;
                            }
                            return chain.proceed();
                        });
                hooked++;
            }
        }
        if (hooked == 0) {
            return false;
        }
        sBootMarkerKey = BOOT_MARKER_SYSUI;

        Class<?> detectorClass = findClassOrNull(OPLUS_SIDE_DETECTOR_CLASS, cl);
        if (detectorClass != null) {
            for (Method m : detectorClass.getDeclaredMethods()) {
                if ("registerSmartSideBarRegion".equals(m.getName())
                        && m.getParameterTypes().length == 0) {
                    hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept(chain -> {
                                Object res = chain.proceed();
                                if (!sObserverRegistered.get()) {
                                    Context ctx = resolveContext(chain.getThisObject());
                                    if (ctx != null) {
                                        scheduleObserverRegistration(ctx);
                                    }
                                }
                                return res;
                            });
                    break;
                }
            }
        }
        logInfo("hooked OplusSideGesturePreProcess.checkSideGesture (count=" + hooked + ")");
        return true;
    }

    private void hookLauncher(String pkg, ClassLoader cl) {
        if (sLauncherHooked.get()) {
            return;
        }
        int hookedRegion = 0;
        for (String clsName : LAUNCHER_REGION_CLASSES) {
            Class<?> cls = findClassOrNull(clsName, cl);
            if (cls == null) {
                continue;
            }
            for (Method m : cls.getDeclaredMethods()) {
                if ("isInSwipeUpTouchRegion".equals(m.getName())
                        && m.getReturnType() == boolean.class) {
                    hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept(chain -> {
                                if (isGestureLocked(chain.getThisObject())) {
                                    return Boolean.FALSE;
                                }
                                return chain.proceed();
                            });
                    hookedRegion++;
                }
            }
        }
        if (hookedRegion > 0) {
            sLauncherHooked.set(true);
            logInfo("hooked launcher isInSwipeUpTouchRegion in " + pkg
                    + " (count=" + hookedRegion + ")");
            return;
        }

        int hookedInput = 0;
        for (String clsName : LAUNCHER_INPUT_CLASSES) {
            Class<?> cls = findClassOrNull(clsName, cl);
            if (cls == null) {
                continue;
            }
            for (Method m : cls.getDeclaredMethods()) {
                String name = m.getName();
                Class<?>[] params = m.getParameterTypes();
                if ((name.equals("onInputEvent") || name.startsWith("onInputEvent$"))
                        && params.length == 1
                        && InputEvent.class.isAssignableFrom(params[0])
                        && m.getReturnType() == void.class) {
                    hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept(chain -> {
                                if (isGestureLocked(chain.getThisObject())) {
                                    return null;
                                }
                                return chain.proceed();
                            });
                    hookedInput++;
                }
            }
        }
        if (hookedInput > 0) {
            sLauncherHooked.set(true);
            logInfo("hooked launcher TouchInteractionService.onInputEvent in " + pkg
                    + " (count=" + hookedInput + ")");
        }
    }

    private void hookSystemServer(ClassLoader cl) {
        Class<?> policyClass = findClassOrNull("com.android.server.wm.DisplayPolicy", cl);
        if (policyClass == null) {
            logWarn("DisplayPolicy not found in system_server", null);
            return;
        }

        sDpLeftHostField = findFieldOrNull(policyClass, "mLeftGestureHost");
        sDpRightHostField = findFieldOrNull(policyClass, "mRightGestureHost");
        sDpTopHostField = findFieldOrNull(policyClass, "mTopGestureHost");
        sDpBottomHostField = findFieldOrNull(policyClass, "mBottomGestureHost");
        sDpStatusBarField = findFieldOrNull(policyClass, "mStatusBar");
        sDpNavBarField = findFieldOrNull(policyClass, "mNavigationBar");

        int hooked = 0;
        for (Method m : policyClass.getDeclaredMethods()) {
            String name = m.getName();
            if ("requestTransientBars".equals(name) && m.getReturnType() == void.class) {
                final boolean hasArgs = m.getParameterTypes().length > 0;
                hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> {
                            Object self = chain.getThisObject();
                            Object target = hasArgs ? chain.getArg(0) : null;
                            if (isGestureLocked(self)
                                    && !isNonSystemBarSideHost(self, target)) {
                                return null;
                            }
                            return chain.proceed();
                        });
                hooked++;
            } else if ("systemReady".equals(name) && m.getParameterTypes().length == 0) {
                hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> {
                            Object res = chain.proceed();
                            if (!sObserverRegistered.get()) {
                                Context ctx = resolveContext(chain.getThisObject());
                                if (ctx != null) {
                                    scheduleObserverRegistration(ctx);
                                }
                            }
                            return res;
                        });
            }
        }
        if (hooked > 0) {
            sBootMarkerKey = BOOT_MARKER_SYSFW;
        }
        logInfo("hooked DisplayPolicy.requestTransientBars (count=" + hooked + ")");
    }

    private static boolean isNonSystemBarSideHost(Object policy, Object target) {
        if (policy == null || target == null) {
            return false;
        }
        Object left = readFieldOrNull(sDpLeftHostField, policy);
        Object right = readFieldOrNull(sDpRightHostField, policy);
        if (target != left && target != right) {
            return false;
        }
        Object top = readFieldOrNull(sDpTopHostField, policy);
        Object bottom = readFieldOrNull(sDpBottomHostField, policy);
        Object statusBar = readFieldOrNull(sDpStatusBarField, policy);
        Object navBar = readFieldOrNull(sDpNavBarField, policy);
        return target != top && target != bottom && target != statusBar && target != navBar;
    }

    private static Field findFieldOrNull(Class<?> cls, String name) {
        while (cls != null && cls != Object.class) {
            try {
                Field f = cls.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException e) {
                cls = cls.getSuperclass();
            } catch (Throwable ignored) {
                return null;
            }
        }
        return null;
    }

    private static Object readFieldOrNull(Field f, Object instance) {
        if (f == null || instance == null) {
            return null;
        }
        try {
            return f.get(instance);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Class<?> findFirstClassOrNull(String[] names, ClassLoader cl) {
        for (String name : names) {
            Class<?> cls = findClassOrNull(name, cl);
            if (cls != null) {
                return cls;
            }
        }
        return null;
    }

    private static Class<?> findClassOrNull(String name, ClassLoader cl) {
        if (cl == null) {
            return null;
        }
        try {
            return Class.forName(name, false, cl);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Context resolveContext(Object target) {
        if (target instanceof Context) {
            return (Context) target;
        }
        if (target != null) {
            Class<?> cls = target.getClass();
            while (cls != null && cls != Object.class) {
                try {
                    Field f = cls.getDeclaredField("mContext");
                    f.setAccessible(true);
                    Object val = f.get(target);
                    if (val instanceof Context) {
                        return (Context) val;
                    }
                    break;
                } catch (NoSuchFieldException e) {
                    cls = cls.getSuperclass();
                } catch (Throwable ignored) {
                    break;
                }
            }
        }
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Object app = at.getMethod("currentApplication").invoke(null);
            if (app instanceof Application) {
                return (Application) app;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private boolean isGestureLocked(Object target) {
        if (sObserverRegistered.get()) {
            return sLocked;
        }
        long now = SystemClock.uptimeMillis();
        if (now - sLastRegAttemptMs >= OBSERVER_RETRY_BACKOFF_MS) {
            sLastRegAttemptMs = now;
            Context ctx = resolveContext(target);
            if (ctx != null) {
                scheduleObserverRegistration(ctx);
            }
        }
        return sLocked;
    }

    private void scheduleObserverRegistration(Context ctx) {
        final Context appCtx = ctx.getApplicationContext() != null ? ctx.getApplicationContext() : ctx;
        final ContentResolver cr = appCtx.getContentResolver();
        if (cr == null) {
            return;
        }
        if (!sObserverPending.compareAndSet(false, true)) {
            return;
        }
        try {
            final Handler mainHandler = new Handler(Looper.getMainLooper());
            mainHandler.post(() -> {
                try {
                    if (sObserverRegistered.get()) {
                        return;
                    }
                    refreshLockState(cr);
                    publishBootActiveMarker(cr);
                    ContentObserver observer = new ContentObserver(mainHandler) {
                        @Override
                        public void onChange(boolean selfChange) {
                            refreshLockState(cr);
                        }
                    };
                    Uri globalUri = Settings.Global.getUriFor(SETTING_KEY);
                    cr.registerContentObserver(globalUri, false, observer);
                    try {
                        Uri secureUri = Settings.Secure.getUriFor(SETTING_KEY);
                        cr.registerContentObserver(secureUri, false, observer);
                    } catch (Throwable ignored) {
                    }
                    sObserverRegistered.set(true);
                    logInfo("registered ContentObserver for " + SETTING_KEY);
                } catch (Throwable t) {
                    logWarn("ContentObserver registration failed", t);
                } finally {
                    sObserverPending.set(false);
                }
            });
        } catch (Throwable t) {
            sObserverPending.set(false);
            logWarn("failed to post ContentObserver registration", t);
        }
    }

    private void logInfo(String msg) {
        try {
            log(Log.INFO, TAG, msg);
        } catch (Throwable ignored) {
        }
        try {
            Log.i(TAG, msg);
        } catch (Throwable ignored) {
        }
    }

    private void logWarn(String msg, Throwable t) {
        try {
            if (t != null) {
                log(Log.WARN, TAG, msg, t);
            } else {
                log(Log.WARN, TAG, msg);
            }
        } catch (Throwable ignored) {
        }
        try {
            if (t != null) {
                Log.w(TAG, msg, t);
            } else {
                Log.w(TAG, msg);
            }
        } catch (Throwable ignored) {
        }
    }

    private void logError(String msg, Throwable t) {
        try {
            if (t != null) {
                log(Log.ERROR, TAG, msg, t);
            } else {
                log(Log.ERROR, TAG, msg);
            }
        } catch (Throwable ignored) {
        }
        try {
            if (t != null) {
                Log.e(TAG, msg, t);
            } else {
                Log.e(TAG, msg);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void publishBootActiveMarker(ContentResolver cr) {
        String markerKey = sBootMarkerKey;
        if (cr == null || markerKey == null) {
            return;
        }
        try {
            int bootCount = Settings.Global.getInt(cr, Settings.Global.BOOT_COUNT, -1);
            if (bootCount > 0) {
                Settings.Global.putInt(cr, markerKey, bootCount);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void refreshLockState(ContentResolver cr) {
        if (cr == null) {
            return;
        }
        boolean globalOn = false;
        boolean secureOn = false;
        try {
            globalOn = Settings.Global.getInt(cr, SETTING_KEY, 0) == 1;
        } catch (Throwable ignored) {
        }
        try {
            secureOn = Settings.Secure.getInt(cr, SETTING_KEY, 0) == 1;
        } catch (Throwable ignored) {
        }
        sLocked = globalOn || secureOn;
    }
}
