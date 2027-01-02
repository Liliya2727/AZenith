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
 * {@link ContentObserver} so touch/input paths incur zero IPC overhead.
 */
public final class GestureLockHook extends XposedModule {

    private static final String TAG = "AZGestureHook";
    private static final String SETTING_KEY = "zx_gaming_gesture_lock";

    private static volatile boolean sLocked = false;
    private static volatile long sLastPollMs = 0L;
    private static final AtomicBoolean sObserverRegistered = new AtomicBoolean(false);

    @Override
    public void onPackageReady(XposedModuleInterface.PackageReadyParam param) {
        if (param == null || !"com.android.systemui".equals(param.getPackageName())) {
            return;
        }
        try {
            hookSystemUi(param.getClassLoader());
        } catch (Throwable t) {
            log(Log.ERROR, TAG, "onPackageReady error in SystemUI", t);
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
        Class<?> handlerClass = findClassOrNull(
                "com.android.systemui.navigationbar.gestural.EdgeBackGestureHandler", cl);
        if (handlerClass == null) {
            log(Log.WARN, TAG, "EdgeBackGestureHandler not found in SystemUI");
            return;
        }

        int hookedInput = 0;
        for (Method m : handlerClass.getDeclaredMethods()) {
            String name = m.getName();
            Class<?>[] params = m.getParameterTypes();
            if ((name.equals("onInputEvent") || name.startsWith("onInputEvent$"))
                    && params.length == 1
                    && InputEvent.class.isAssignableFrom(params[0])) {
                hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> {
                            if (isGestureLocked(resolveContext(chain.getThisObject()))) {
                                return null;
                            }
                            return chain.proceed();
                        });
                hookedInput++;
            } else if (name.equals("isHandlingGestures")
                    && params.length == 0
                    && m.getReturnType() == boolean.class) {
                hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> {
                            if (isGestureLocked(resolveContext(chain.getThisObject()))) {
                                return Boolean.FALSE;
                            }
                            return chain.proceed();
                        });
            }
        }
        log(Log.INFO, TAG, "hooked EdgeBackGestureHandler (inputMethods=" + hookedInput + ")");
    }

    private void hookSystemServer(ClassLoader cl) {
        Class<?> policyClass = findClassOrNull("com.android.server.wm.DisplayPolicy", cl);
        if (policyClass == null) {
            log(Log.WARN, TAG, "DisplayPolicy not found in system_server");
            return;
        }

        int hooked = 0;
        for (Method m : policyClass.getDeclaredMethods()) {
            if ("requestTransientBars".equals(m.getName())) {
                hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> {
                            if (isGestureLocked(resolveContext(chain.getThisObject()))) {
                                return null;
                            }
                            return chain.proceed();
                        });
                hooked++;
            }
        }
        log(Log.INFO, TAG, "hooked DisplayPolicy.requestTransientBars (count=" + hooked + ")");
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

    private boolean isGestureLocked(Context ctx) {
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

    private void tryRegisterObserver(Context ctx) {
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
            log(Log.INFO, TAG, "registered ContentObserver for " + SETTING_KEY);
        } catch (Throwable t) {
            sObserverRegistered.set(false);
            log(Log.WARN, TAG, "ContentObserver registration failed", t);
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
