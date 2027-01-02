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
import android.view.InputEvent;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicBoolean;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * Lightweight LSPosed/Xposed companion hook for AZenith Sidepanel Lock Gesture.
 *
 * Reads {@code Settings.Secure "zx_gaming_gesture_lock"} (0/1) via a cached
 * {@link ContentObserver} so touch/input paths incur zero IPC overhead.
 */
public final class GestureLockHook implements IXposedHookLoadPackage {

    private static final String TAG = "AZGestureHook";
    private static final String SETTING_KEY = "zx_gaming_gesture_lock";

    private static volatile boolean sLocked = false;
    private static volatile long sLastPollMs = 0L;
    private static final AtomicBoolean sObserverRegistered = new AtomicBoolean(false);

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if (lpparam == null || lpparam.packageName == null) {
            return;
        }
        try {
            if ("com.android.systemui".equals(lpparam.packageName)) {
                hookSystemUi(lpparam.classLoader);
            } else if ("android".equals(lpparam.packageName)) {
                hookSystemServer(lpparam.classLoader);
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": handleLoadPackage error in " + lpparam.packageName + ": " + t);
        }
    }

    private static void hookSystemUi(ClassLoader cl) {
        Class<?> handlerClass = XposedHelpers.findClassIfExists(
                "com.android.systemui.navigationbar.gestural.EdgeBackGestureHandler", cl);
        if (handlerClass == null) {
            XposedBridge.log(TAG + ": EdgeBackGestureHandler not found in SystemUI");
            return;
        }

        int hookedInput = 0;
        for (Method m : handlerClass.getDeclaredMethods()) {
            String name = m.getName();
            Class<?>[] params = m.getParameterTypes();
            if ((name.equals("onInputEvent") || name.startsWith("onInputEvent$"))
                    && params.length == 1
                    && InputEvent.class.isAssignableFrom(params[0])) {
                XposedBridge.hookMethod(m, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (isGestureLocked(resolveContext(param.thisObject))) {
                            param.setResult(null);
                        }
                    }
                });
                hookedInput++;
            } else if (name.equals("isHandlingGestures") && params.length == 0
                    && m.getReturnType() == boolean.class) {
                XposedBridge.hookMethod(m, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (isGestureLocked(resolveContext(param.thisObject))) {
                            param.setResult(Boolean.FALSE);
                        }
                    }
                });
            }
        }
        XposedBridge.log(TAG + ": hooked EdgeBackGestureHandler (inputMethods=" + hookedInput + ")");
    }

    private static void hookSystemServer(ClassLoader cl) {
        Class<?> policyClass = XposedHelpers.findClassIfExists(
                "com.android.server.wm.DisplayPolicy", cl);
        if (policyClass == null) {
            XposedBridge.log(TAG + ": DisplayPolicy not found in system_server");
            return;
        }

        int hooked = 0;
        for (Method m : policyClass.getDeclaredMethods()) {
            if ("requestTransientBars".equals(m.getName())) {
                XposedBridge.hookMethod(m, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (isGestureLocked(resolveContext(param.thisObject))) {
                            param.setResult(null);
                        }
                    }
                });
                hooked++;
            }
        }
        XposedBridge.log(TAG + ": hooked DisplayPolicy.requestTransientBars (count=" + hooked + ")");
    }

    private static Context resolveContext(Object target) {
        if (target != null) {
            try {
                Field f = XposedHelpers.findFieldIfExists(target.getClass(), "mContext");
                if (f != null) {
                    Object val = f.get(target);
                    if (val instanceof Context) {
                        return (Context) val;
                    }
                }
            } catch (Throwable ignored) {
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

    private static boolean isGestureLocked(Context ctx) {
        if (ctx != null && !sObserverRegistered.get()) {
            tryRegisterObserver(ctx);
        }
        if (!sObserverRegistered.get() && ctx != null) {
            long now = SystemClock.uptimeMillis();
            if (now - sLastPollMs >= 250L) {
                sLastPollMs = now;
                refreshLockState(ctx.getContentResolver());
            }
        }
        return sLocked;
    }

    private static void tryRegisterObserver(Context ctx) {
        final ContentResolver cr = ctx.getContentResolver();
        if (cr == null) {
            return;
        }
        if (!sObserverRegistered.compareAndSet(false, true)) {
            return;
        }
        try {
            refreshLockState(cr);
            Uri uri = Settings.Secure.getUriFor(SETTING_KEY);
            Handler handler = new Handler(Looper.getMainLooper());
            cr.registerContentObserver(uri, false, new ContentObserver(handler) {
                @Override
                public void onChange(boolean selfChange) {
                    refreshLockState(cr);
                }
            });
            XposedBridge.log(TAG + ": registered ContentObserver for " + SETTING_KEY);
        } catch (Throwable t) {
            sObserverRegistered.set(false);
            XposedBridge.log(TAG + ": ContentObserver registration failed: " + t);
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
