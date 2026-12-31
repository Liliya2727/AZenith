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

package zx.azenith.TileService

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.Icon
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.widget.ImageView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.core.graphics.ColorUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import zx.azenith.R
import zx.azenith.ipc.AZenithIpcClient
import zx.azenith.ui.viewmodel.AutoModeBus
import zx.azenith.ui.util.ConfigUtils
import zx.azenith.ui.util.RootUtils

class ProfileTileService : TileService() {

    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private data class DialogPalette(
        val dialogBg: Int,
        val itemBg: Int,
        val selectedItemBg: Int,
        val autoCardBg: Int,
        val primary: Int,
        val onSurface: Int,
        val onSurfaceVariant: Int,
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

    override fun onStartListening() {
        super.onStartListening()
        AZenithIpcClient.ensureConnected()
        updateTileState()
    }

    override fun onTileAdded() {
        super.onTileAdded()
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
        if (tile.state == Tile.STATE_UNAVAILABLE) return

        serviceScope.launch {
            AZenithIpcClient.ensureConnected()
            val daemonReady = AZenithIpcClient.daemonConnected.value || RootUtils.isRootGranted()
            if (!daemonReady) {
                withContext(Dispatchers.Main) {
                    tile.state = Tile.STATE_UNAVAILABLE
                    tile.updateTile()
                }
                return@launch
            }
            val autoMode = if (AZenithIpcClient.daemonConnected.value) {
                AZenithIpcClient.autoMode.value == 1
            } else {
                ConfigUtils.load().autoMode
            }
            val currentProfile = RootUtils.getCurrentProfileValue()

            withContext(Dispatchers.Main) {
                showProfileDialog(autoMode, currentProfile)
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility", "UseSwitchCompatOrMaterialCode")
    private fun showProfileDialog(initialAutoMode: Boolean, currentProfile: String) {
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

        val badgeIcon = view.findViewById<ImageView>(R.id.dialog_header_icon)
        badgeIcon.background = GradientDrawable().apply {
            setColor(ColorUtils.setAlphaComponent(palette.primary, 36))
            cornerRadius = dpToPx(14f).toFloat()
        }
        badgeIcon.imageTintList = ColorStateList.valueOf(palette.primary)

        view.findViewById<TextView>(R.id.dialog_title).setTextColor(palette.onSurface)

        val autoCard = view.findViewById<View>(R.id.card_auto_mode)
        val autoIcon = view.findViewById<ImageView>(R.id.icon_auto_mode)
        val autoTitle = view.findViewById<TextView>(R.id.title_auto_mode)
        val autoSwitch = view.findViewById<Switch>(R.id.switch_auto_mode)

        autoTitle.setTextColor(palette.onSurface)
        autoIcon.background = GradientDrawable().apply {
            setColor(ColorUtils.setAlphaComponent(palette.primary, 31))
            cornerRadius = dpToPx(12f).toFloat()
        }
        autoIcon.imageTintList = ColorStateList.valueOf(palette.primary)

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

        val profilesContainer = view.findViewById<View>(R.id.profiles_container)
        var isAutoMode = initialAutoMode

        fun styleAutoCard(active: Boolean) {
            val radius = dpToPx(20f).toFloat()
            val bg = GradientDrawable().apply {
                setColor(if (active) palette.selectedItemBg else palette.autoCardBg)
                cornerRadius = radius
            }
            val mask = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = radius
            }
            autoCard.background = RippleDrawable(ColorStateList.valueOf(palette.ripple), bg, mask)
            autoTitle.setTextColor(if (active) palette.onPrimaryContainer else palette.onSurface)
            autoIcon.imageTintList = ColorStateList.valueOf(
                if (active) palette.onPrimaryContainer else palette.primary
            )
            autoIcon.background = GradientDrawable().apply {
                setColor(
                    ColorUtils.setAlphaComponent(
                        if (active) palette.onPrimaryContainer else palette.primary,
                        36
                    )
                )
                cornerRadius = dpToPx(12f).toFloat()
            }
            profilesContainer.animate()
                .alpha(if (active) 0.42f else 1f)
                .setDuration(180L)
                .start()
        }

        autoSwitch.isChecked = isAutoMode
        styleAutoCard(isAutoMode)

        fun toggleAutoMode(nextAuto: Boolean) {
            if (isAutoMode == nextAuto) return
            isAutoMode = nextAuto
            autoSwitch.isChecked = nextAuto
            styleAutoCard(nextAuto)
            applyAutoMode(nextAuto)
        }

        autoSwitch.setOnCheckedChangeListener { _, checked ->
            toggleAutoMode(checked)
        }
        autoCard.setOnClickListener {
            toggleAutoMode(!isAutoMode)
        }

        val iconCornerPx = dpToPx(12f).toFloat()
        val selectedPillRadiusPx = dpToPx(24f).toFloat()
        val checkBadgeRadiusPx = dpToPx(12f).toFloat()

        for (row in rows) {
            val isSelected = row.id == currentProfile
            val container = view.findViewById<View>(row.containerId)
            val icon = view.findViewById<ImageView>(row.iconId)
            val title = view.findViewById<TextView>(row.titleId)
            val check = view.findViewById<ImageView>(row.checkId)

            val radii = if (isSelected) {
                FloatArray(8) { selectedPillRadiusPx }
            } else {
                val topPx = dpToPx(row.topRadiusDp).toFloat()
                val bottomPx = dpToPx(row.bottomRadiusDp).toFloat()
                floatArrayOf(topPx, topPx, topPx, topPx, bottomPx, bottomPx, bottomPx, bottomPx)
            }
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
                ColorUtils.setAlphaComponent(palette.onPrimaryContainer, 40)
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
            check.background = GradientDrawable().apply {
                setColor(ColorUtils.setAlphaComponent(palette.onPrimaryContainer, 36))
                cornerRadius = checkBadgeRadiusPx
            }
            check.imageTintList = ColorStateList.valueOf(palette.onPrimaryContainer)

            container.setOnTouchListener { v, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        if (!isAutoMode) {
                            v.animate().scaleX(0.97f).scaleY(0.97f).setDuration(90L).start()
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        v.animate().scaleX(1f).scaleY(1f).setDuration(140L).start()
                    }
                }
                false
            }

            container.setOnClickListener {
                if (isAutoMode) return@setOnClickListener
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
            layoutParams.width = minOf((displayMetrics.widthPixels * 0.86f).toInt(), dpToPx(360f))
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
                    autoCardBg = context.getColor(android.R.color.system_neutral2_800),
                    primary = primary,
                    onSurface = onSurface,
                    onSurfaceVariant = context.getColor(android.R.color.system_neutral2_200),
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
                    autoCardBg = context.getColor(android.R.color.system_neutral2_100),
                    primary = primary,
                    onSurface = onSurface,
                    onSurfaceVariant = context.getColor(android.R.color.system_neutral2_700),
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
            autoCardBg = itemBg,
            primary = accent,
            onSurface = onSurface,
            onSurfaceVariant = ColorUtils.setAlphaComponent(onSurface, 180),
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

    private fun applyAutoMode(autoEnabled: Boolean) {
        val modeInt = if (autoEnabled) 1 else 0
        AutoModeBus.notify(modeInt.toString())
        serviceScope.launch {
            ConfigUtils.setBool("auto_mode", autoEnabled)
            AZenithIpcClient.setAutoMode(modeInt)
            updateTileState()
        }
    }

    private fun applyProfile(nextProfile: String) {
        serviceScope.launch {
            val modeInt = nextProfile.toIntOrNull() ?: return@launch
            if (AZenithIpcClient.setProfile(modeInt)) {
                updateTileState()
            }
        }
    }

    private fun iconForState(autoMode: Boolean, profileCode: String): Icon {
        val resId = if (autoMode) {
            R.drawable.ic_launcher_monochrome
        } else {
            when (profileCode) {
                "1" -> R.drawable.ic_performance
                "2" -> R.drawable.ic_balanced
                "3" -> R.drawable.ic_eco
                else -> R.drawable.ic_launcher_monochrome
            }
        }
        return Icon.createWithResource(this, resId)
    }

    private fun updateTileState() {
        val tile = qsTile ?: return
        serviceScope.launch {
            val daemonReady = AZenithIpcClient.daemonConnected.value || RootUtils.isRootGranted()
            if (!daemonReady) {
                withContext(Dispatchers.Main) {
                    tile.state = Tile.STATE_UNAVAILABLE
                    tile.icon = Icon.createWithResource(this@ProfileTileService, R.drawable.ic_launcher_monochrome)
                    updateSubtitle(tile, getString(R.string.status_inactive))
                    tile.updateTile()
                }
                return@launch
            }

            val aiEnabled = if (AZenithIpcClient.daemonConnected.value) {
                AZenithIpcClient.autoMode.value == 1
            } else {
                ConfigUtils.load().autoMode
            }
            val profileCode = RootUtils.getCurrentProfileValue()
            val profileRes = RootUtils.getCurrentProfileRes()

            withContext(Dispatchers.Main) {
                tile.icon = iconForState(aiEnabled, profileCode)
                if (aiEnabled) {
                    tile.state = Tile.STATE_ACTIVE
                    updateSubtitle(tile, getString(R.string.str_auto_mode))
                } else {
                    tile.state = Tile.STATE_ACTIVE
                    updateSubtitle(tile, getString(profileRes))
                }
                tile.updateTile()
            }
        }
    }

    private fun updateSubtitle(tile: Tile, text: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = text
        }
    }
}
