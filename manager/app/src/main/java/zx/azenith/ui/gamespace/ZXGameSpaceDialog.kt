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

package zx.azenith.ui.gamespace

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import zx.azenith.ui.component.AZenithDialog
import zx.azenith.ui.component.DialogSpec
import zx.azenith.ui.component.LocalGamepadFocusEnabled
import zx.azenith.ui.component.RootAppDialog
import zx.azenith.ui.util.AudioUtil

/**
 * GameSpace bridge over [AZenithDialog] hosted in [RootAppDialog].
 *
 * Centralizes [GameSpaceOverlayState] acquisition/release, [LocalGamepadFocusEnabled],
 * dismiss cancel SFX, haze blur backdrop, scrim, corner personalization (`azShape`), and
 * enter/exit motion so every GameSpace modal matches Main Manager.
 */
@Composable
internal fun GameSpaceDialog(
    visible: Boolean,
    overlayTag: String,
    onDismiss: () -> Unit,
    spec: DialogSpec = DialogSpec.Confirm,
    playDismissSfx: Boolean = true,
    sharedKey: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val context = LocalContext.current
    val currentDensity by rememberUpdatedState(LocalDensity.current)
    val overlayToken = remember { Any() }

    DisposableEffect(visible, overlayToken) {
        if (visible) {
            GameSpaceOverlayState.acquire(overlayToken, overlayTag)
        }
        onDispose {
            if (visible) {
                GameSpaceOverlayState.release(overlayToken)
            }
        }
    }

    val handleDismiss: () -> Unit = {
        if (playDismissSfx) {
            AudioUtil.playCancel(context)
        }
        onDismiss()
    }

    RootAppDialog {
        CompositionLocalProvider(
            LocalDensity provides currentDensity,
            LocalGamepadFocusEnabled provides true
        ) {
            AZenithDialog(
                visible = visible,
                onDismiss = handleDismiss,
                modifier = modifier,
                spec = spec,
                sharedKey = sharedKey,
                content = content
            )
        }
    }
}
