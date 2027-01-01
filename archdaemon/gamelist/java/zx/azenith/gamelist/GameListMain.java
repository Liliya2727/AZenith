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

package zx.azenith.gamelist;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Looper;

import java.util.List;

/**
 * Thin app_process entry point for first-install game list generation.
 *
 * Prints the package name of every installed app whose application
 * category is GAME, one per line, for `sys.azenith-service
 * --generate-game-list` to turn into `azenithApplist.json`.
 *
 * Usage:
 *   CLASSPATH=<dex> app_process64 /system/bin zx.azenith.gamelist.GameListMain
 */
public final class GameListMain {

    public static void main(String[] args) {
        try {
            run();
        } catch (Throwable t) {
            t.printStackTrace(System.err);
            System.err.flush();
            System.exit(6);
        }
        // ActivityThread.systemMain() starts non-daemon framework threads, so
        // returning from main() would leave this JVM alive forever.
        System.exit(0);
    }

    private static void run() throws Exception {
        Looper.prepareMainLooper();
        Class<?> atClass = Class.forName("android.app.ActivityThread");
        Object at = atClass.getMethod("systemMain").invoke(null);
        Context sysCtx = (Context) atClass.getMethod("getSystemContext").invoke(at);

        PackageManager pm = sysCtx.getPackageManager();
        List<PackageInfo> pkgs = pm.getInstalledPackages(0);
        for (PackageInfo pi : pkgs) {
            ApplicationInfo ai = pi.applicationInfo;
            if (ai == null || pi.packageName == null) {
                continue;
            }
            boolean isGame = ai.category == ApplicationInfo.CATEGORY_GAME;
            if (!isGame && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                // Pre-13 devices may only carry the legacy flag.
                isGame = (ai.flags & ApplicationInfo.FLAG_IS_GAME) != 0;
            }
            if (isGame) {
                System.out.println(pi.packageName);
            }
        }
        System.out.flush();
    }
}
