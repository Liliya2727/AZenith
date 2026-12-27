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

package zx.azenith

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import zx.azenith.ipc.AZenithIpcClient

class RefreshRateReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "AZenith"
        private const val MOD_DIR = "/data/adb/.config/AZenith"
        private const val RR_MODES_FILE = "$MOD_DIR/rr_modes.json"

        /**
         * Apply refresh rate directly via sysdaemon Binder (zero shell fork).
         * Falls back to a single root shell command if sysdaemon is unavailable or older.
         */
        fun applyRefreshRateDirect(fps: Int): Boolean {
            if (fps <= 0) return false
            if (AZenithIpcClient.setRefreshRate(fps)) {
                Log.d(TAG, "Refresh rate locked via sysdaemon binder → ${fps}Hz ✓")
                return true
            }
            return applyRefreshRateShell(fps)
        }

        private fun applyRefreshRateShell(fps: Int): Boolean {
            val script = """
                id=""
                if [ -f "$RR_MODES_FILE" ]; then
                    id=$(grep -o '{"id":[0-9]*,"hz":$fps}' "$RR_MODES_FILE" | head -n1 | grep -o '[0-9]*' | head -n1)
                fi
                if [ -z "${'$'}id" ]; then
                    id=$(dumpsys SurfaceFlinger | grep -oE 'id=[0-9]+,[^}]*vsyncRate=[0-9.]+' | grep "vsyncRate=$fps\." | head -n1 | sed -E 's/.*id=([0-9]+).*/\1/')
                fi
                [ -n "${'$'}id" ] || exit 2
                service call SurfaceFlinger 1035 i32 "${'$'}id" >/dev/null
                echo "${'$'}id" > "$MOD_DIR/current_rr.txt"
                setprop persist.vendor.display.refresh_rate $fps
                setprop persist.sys.display.refresh_rate $fps
            """.trimIndent()

            val result = Shell.cmd(script).exec()
            return if (result.isSuccess) {
                Log.d(TAG, "Refresh rate locked via shell → ${fps}Hz ✓")
                true
            } else {
                Log.w(TAG, "Failed to lock refresh rate (${fps}Hz): ${result.err}")
                false
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != "zx.azenith.SET_FPS") return

        val fps = intent.getIntExtra("fps", 60)
        Log.d(TAG, "Applying refresh rate: ${fps}Hz")

        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                applyRefreshRateDirect(fps)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
