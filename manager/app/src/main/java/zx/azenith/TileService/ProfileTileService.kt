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

package zx.azenith.TileService

import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.core.graphics.ColorUtils
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import zx.azenith.R
import zx.azenith.ipc.AZenithIpcClient
import zx.azenith.ui.util.ConfigUtils
import zx.azenith.ui.util.RootUtils

class ProfileTileService : TileService() {

    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private data class DialogPalette(
        val dialogBg: Int,
        val itemBg: Int,
        val selectedItemBg: Int,
        val primary: Int,
        val onSurface: Int,
        val onPrimaryContainer: Int,
        val ripple: Int
    )

    private data class ProfileRow(
        val id: String,
        val containerId: Int,
        val iconId: Int,
        val titleId: Int,
        val checkId: Int,
        val topRadiusDp: Float,
        val bottomRadiusDp: Float
    )

    companion object {
        private const val DAEMON_BIN = "/data/adb/modules/AZenith/system/bin/sys.azenith-service"
    }

    override fun onCreate() {
        super.onCreate()
        serviceScope.launch {
            RootUtils.isRootGranted()
        }
    }

    override fun onStartListening() {
        super.onStartListening()
        AZenithIpcClient.ensureConnected()
        updateTileState()
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }

    override fun onClick() {
        super.onClick()
        val tile = qsTile ?: return

        serviceScope.launch {
            val aiEnabled = ConfigUtils.load().autoMode
            val isRooted = RootUtils.isRootGranted()
            val currentProfile = if (!aiEnabled && isRooted) RootUtils.getCurrentProfileValue() else ""

            withContext(Dispatchers.Main) {
                if (aiEnabled || tile.state == Tile.STATE_UNAVAILABLE || !isRooted) {
                    return@withContext
                }
                showProfileDialog(currentProfile)
            }
        }
    }

    private fun showProfileDialog(currentProfile: String) {
        val themedContext = ContextThemeWrapper(this, android.R.style.Theme_DeviceDefault_DayNight)
        val palette = resolveDialogPalette(themedContext)
        val inflater = LayoutInflater.from(themedContext)
        val view = inflater.inflate(R.layout.dialog_profile_selector, null)

        val dialog = AlertDialog.Builder(themedContext, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setView(view)
            .create()

        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        view.findViewById<View>(R.id.dialog_root).background = GradientDrawable().apply {
            setColor(palette.dialogBg)
            cornerRadius = dpToPx(28f).toFloat()
        }
        view.findViewById<TextView>(R.id.dialog_title).setTextColor(palette.onSurface)

        val rows = listOf(
            ProfileRow(
                id = "1",
                containerId = R.id.item_performance,
                iconId = R.id.icon_performance,
                titleId = R.id.title_performance,
                checkId = R.id.check_performance,
                topRadiusDp = 20f,
                bottomRadiusDp = 6f
            ),
            ProfileRow(
                id = "2",
                containerId = R.id.item_balanced,
                iconId = R.id.icon_balanced,
                titleId = R.id.title_balanced,
                checkId = R.id.check_balanced,
                topRadiusDp = 6f,
                bottomRadiusDp = 6f
            ),
            ProfileRow(
                id = "3",
                containerId = R.id.item_eco,
                iconId = R.id.icon_eco,
                titleId = R.id.title_eco,
                checkId = R.id.check_eco,
                topRadiusDp = 6f,
                bottomRadiusDp = 20f
            )
        )

        val iconCornerPx = dpToPx(12f).toFloat()
        for (row in rows) {
            val isSelected = row.id == currentProfile
            val container = view.findViewById<View>(row.containerId)
            val icon = view.findViewById<ImageView>(row.iconId)
            val title = view.findViewById<TextView>(row.titleId)
            val check = view.findViewById<ImageView>(row.checkId)

            val topPx = dpToPx(row.topRadiusDp).toFloat()
            val bottomPx = dpToPx(row.bottomRadiusDp).toFloat()
            val radii = floatArrayOf(topPx, topPx, topPx, topPx, bottomPx, bottomPx, bottomPx, bottomPx)
            val contentBg = GradientDrawable().apply {
                setColor(if (isSelected) palette.selectedItemBg else palette.itemBg)
                cornerRadii = radii
            }
            val mask = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadii = radii
            }
            container.background = RippleDrawable(ColorStateList.valueOf(palette.ripple), contentBg, mask)

            val iconBgColor = if (isSelected) {
                ColorUtils.setAlphaComponent(palette.onPrimaryContainer, 38)
            } else {
                ColorUtils.setAlphaComponent(palette.primary, 31)
            }
            val iconTintColor = if (isSelected) palette.onPrimaryContainer else palette.primary
            icon.background = GradientDrawable().apply {
                setColor(iconBgColor)
                cornerRadius = iconCornerPx
            }
            icon.imageTintList = ColorStateList.valueOf(iconTintColor)

            title.setTextColor(if (isSelected) palette.onPrimaryContainer else palette.onSurface)

            check.visibility = if (isSelected) View.VISIBLE else View.GONE
            check.imageTintList = ColorStateList.valueOf(palette.onPrimaryContainer)

            container.setOnClickListener {
                if (!isSelected) {
                    showApplyingToast()
                    applyProfile(row.id)
                }
                dialog.dismiss()
            }
        }

        showDialog(dialog)

        dialog.window?.let { window ->
            val layoutParams = window.attributes
            val displayMetrics = resources.displayMetrics
            layoutParams.width = minOf((displayMetrics.widthPixels * 0.85f).toInt(), dpToPx(360f))
            window.attributes = layoutParams
        }
    }

    private fun resolveDialogPalette(context: Context): DialogPalette {
        val isDark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return if (isDark) {
                val primary = context.getColor(android.R.color.system_accent1_200)
                val onSurface = context.getColor(android.R.color.system_neutral1_10)
                DialogPalette(
                    dialogBg = context.getColor(android.R.color.system_neutral1_900),
                    itemBg = context.getColor(android.R.color.system_neutral1_800),
                    selectedItemBg = context.getColor(android.R.color.system_accent1_700),
                    primary = primary,
                    onSurface = onSurface,
                    onPrimaryContainer = context.getColor(android.R.color.system_accent1_100),
                    ripple = ColorUtils.setAlphaComponent(onSurface, 36)
                )
            } else {
                val primary = context.getColor(android.R.color.system_accent1_600)
                val onSurface = context.getColor(android.R.color.system_neutral1_900)
                DialogPalette(
                    dialogBg = context.getColor(android.R.color.system_neutral1_50),
                    itemBg = context.getColor(android.R.color.system_neutral1_100),
                    selectedItemBg = context.getColor(android.R.color.system_accent1_100),
                    primary = primary,
                    onSurface = onSurface,
                    onPrimaryContainer = context.getColor(android.R.color.system_accent1_900),
                    ripple = ColorUtils.setAlphaComponent(onSurface, 28)
                )
            }
        }

        val accent = resolveAttrColor(context, android.R.attr.colorAccent, Color.parseColor("#6750A4"))
        val dialogBg = resolveAttrColor(
            context,
            android.R.attr.colorBackgroundFloating,
            if (isDark) Color.parseColor("#1D1B20") else Color.parseColor("#F3EDF7")
        )
        val itemBg = resolveAttrColor(
            context,
            android.R.attr.colorBackground,
            if (isDark) Color.parseColor("#2B2930") else Color.parseColor("#FFFFFF")
        )
        val onSurface = resolveAttrColor(
            context,
            android.R.attr.textColorPrimary,
            if (isDark) Color.WHITE else Color.BLACK
        )
        val selectedItemBg = ColorUtils.blendARGB(itemBg, accent, if (isDark) 0.30f else 0.18f)
        return DialogPalette(
            dialogBg = dialogBg,
            itemBg = itemBg,
            selectedItemBg = selectedItemBg,
            primary = accent,
            onSurface = onSurface,
            onPrimaryContainer = onSurface,
            ripple = ColorUtils.setAlphaComponent(onSurface, 32)
        )
    }

    private fun resolveAttrColor(context: Context, attr: Int, fallback: Int): Int {
        val tv = TypedValue()
        return if (context.theme.resolveAttribute(attr, tv, true)) {
            if (tv.resourceId != 0) context.getColor(tv.resourceId) else tv.data
        } else {
            fallback
        }
    }

    private fun dpToPx(dp: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp, resources.displayMetrics).toInt()

    private fun showApplyingToast() {
        val message = getString(R.string.toast_applying_profile)
        Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show()
    }

    private fun applyProfile(nextProfile: String) {
        serviceScope.launch {
            val modeInt = nextProfile.toIntOrNull()
            if (modeInt != null && AZenithIpcClient.setProfile(modeInt)) {
                updateTileState()
            } else {
                Shell.cmd("$DAEMON_BIN -p $nextProfile").submit { result ->
                    if (result.isSuccess) {
                        updateTileState()
                    }
                }
            }
        }
    }

    private fun updateTileState() {
        val tile = qsTile ?: return
        serviceScope.launch {
            val aiEnabled = if (AZenithIpcClient.daemonConnected.value) {
                AZenithIpcClient.autoMode.value == 1
            } else {
                ConfigUtils.load().autoMode
            }

            if (aiEnabled) {
                withContext(Dispatchers.Main) {
                    tile.state = Tile.STATE_UNAVAILABLE
                    updateSubtitle(tile, getString(R.string.str_auto_mode))
                    tile.updateTile()
                }
            } else {
                val profileResStr = RootUtils.getCurrentProfileRes()

                withContext(Dispatchers.Main) {
                    tile.state = Tile.STATE_ACTIVE
                    updateSubtitle(tile, getString(profileResStr))
                    tile.updateTile()
                }
            }
        }
    }

    private fun updateSubtitle(tile: Tile, text: String) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            tile.subtitle = text
        }
    }
}
