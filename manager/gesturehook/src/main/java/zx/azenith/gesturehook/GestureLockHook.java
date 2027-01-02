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
 * Reads {@code Settings.Secure "zx_gaming_gesture_lock"} (0/1) via a cached
 * {@link ContentObserver} registered asynchronously on the main looper so
 * touch/input paths incur zero reflection, zero IPC, and zero lock-inversion risk.
 */
public final class GestureLockHook extends XposedModule {

    private static final String TAG = "AZGestureHook";
    private static final String SETTING_KEY = "zx_gaming_gesture_lock";
    private static final long OBSERVER_RETRY_BACKOFF_MS = 5_000L;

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
                log(Log.ERROR, TAG, "onPackageReady error in SystemUI", t);
            }
            return;
        }
        if (pkg != null && !"android".equals(pkg)) {
            try {
                hookLauncher(pkg, cl);
            } catch (Throwable t) {
                log(Log.ERROR, TAG, "onPackageReady error in " + pkg, t);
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
            log(Log.ERROR, TAG, "onSystemServerStarting error", t);
        }
    }

    private void hookSystemUi(ClassLoader cl) {
        Class<?> handlerClass = findFirstClassOrNull(EDGE_BACK_CLASSES, cl);
        if (handlerClass == null) {
            log(Log.WARN, TAG, "EdgeBackGestureHandler not found in SystemUI");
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
            log(Log.INFO, TAG, "hooked " + handlerClass.getSimpleName()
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
        log(Log.INFO, TAG, "hooked " + handlerClass.getSimpleName()
                + " fallback (count=" + hookedFallback + ")");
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
            log(Log.INFO, TAG, "hooked launcher isInSwipeUpTouchRegion in " + pkg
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
            log(Log.INFO, TAG, "hooked launcher TouchInteractionService.onInputEvent in " + pkg
                    + " (count=" + hookedInput + ")");
        }
    }

    private void hookSystemServer(ClassLoader cl) {
        Class<?> policyClass = findClassOrNull("com.android.server.wm.DisplayPolicy", cl);
        if (policyClass == null) {
            log(Log.WARN, TAG, "DisplayPolicy not found in system_server");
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
        log(Log.INFO, TAG, "hooked DisplayPolicy.requestTransientBars (count=" + hooked + ")");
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
                    Uri uri = Settings.Secure.getUriFor(SETTING_KEY);
                    cr.registerContentObserver(uri, false, new ContentObserver(mainHandler) {
                        @Override
                        public void onChange(boolean selfChange) {
                            refreshLockState(cr);
                        }
                    });
                    sObserverRegistered.set(true);
                    log(Log.INFO, TAG, "registered ContentObserver for " + SETTING_KEY);
                } catch (Throwable t) {
                    log(Log.WARN, TAG, "ContentObserver registration failed", t);
                } finally {
                    sObserverPending.set(false);
                }
            });
        } catch (Throwable t) {
            sObserverPending.set(false);
            log(Log.WARN, TAG, "failed to post ContentObserver registration", t);
        }
    }

    private static void refreshLockState(ContentResolver cr) {
        if (cr == null) {
            return;
        }
        try {
            sLocked = Settings.Secure.getInt(cr, SETTING_KEY, 0) == 1;
        } catch (Throwable ignored) {
            sLocked = false;
        }
    }
}
