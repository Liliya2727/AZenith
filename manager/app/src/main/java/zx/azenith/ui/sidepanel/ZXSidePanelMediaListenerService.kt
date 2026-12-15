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

package zx.azenith.ui.sidepanel

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService

/**
 * Lightweight NotificationListenerService used solely to authorize
 * [android.media.session.MediaSessionManager] queries for the sidepanel
 * Now Playing widget.
 */
class ZXSidePanelMediaListenerService : NotificationListenerService() {
    companion object {
        const val COMPONENT_FLAT = "zx.azenith/zx.azenith.ui.sidepanel.ZXSidePanelMediaListenerService"

        fun componentName(context: Context): ComponentName =
            ComponentName(context, ZXSidePanelMediaListenerService::class.java)

        fun isEnabled(context: Context): Boolean {
            val flat = runCatching {
                Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
            }.getOrNull().orEmpty()
            return flat.contains(ZXSidePanelMediaListenerService::class.java.name) ||
                flat.contains(COMPONENT_FLAT)
        }
    }
}
