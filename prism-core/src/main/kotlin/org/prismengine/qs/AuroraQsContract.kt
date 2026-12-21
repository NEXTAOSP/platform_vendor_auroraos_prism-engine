// SPDX-License-Identifier: Apache-2.0
package org.prismengine.qs

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.provider.Settings

/**
 * Unified, decoupled Quick Settings personalization contract shared across Prism Engine
 * (`aurora_prism_core`), Prism Studio (`QsStudioActivity`), SystemUI
 * (`com.android.systemui.qs.panels.ui.compose`), and Settings / Powerhub.
 *
 * Unifies three layers under a single source of truth:
 * 1. MistOS 17 / Axion Compose QS (`ax_qs_*`, `system_blur_radius_pct`, `media_waveform_seekbar`)
 * 2. RisingOS QS Widgets rewritten as native `AxQsMixedGrid` Compose controls (`aurora_qs_widgets_*`)
 * 3. Prism surface, geometry, AGSL liquid glass, and Recoil motion overrides (`aurora_qs_prism_*`)
 */
object AuroraQsContract {

    /** Implicit intent action for launching the WYSIWYG Quick Settings Studio. */
    const val ACTION_QS_STUDIO = "org.auroraaosp.action.QS_STUDIO"

    /** Sentinel value persisted in [KEY_WIDGETS_SPECS] when the user explicitly disables all widgets. */
    const val WIDGETS_NONE_SENTINEL = "none"

    // =========================================================================
    // 1. MistOS 17 / Axion Compose QS Keys (Settings.Secure unless noted)
    // =========================================================================

    /** QS style selector (`0` = Android 17 default, `1` = Mistify/Axion custom Compose QS). */
    const val KEY_AX_QS_STYLE = "ax_qs_style"

    /** Panel mode (`0` = Together unified shade, `1` = Separate QS & Notifications). */
    const val KEY_AX_QS_PANEL_MODE = "ax_qs_panel_mode"

    /** Separate mode pull-down side (`0` = Right for QS, `1` = Left for QS). */
    const val KEY_AX_QS_QUICK_PANEL_ON_LEFT = "ax_qs_quick_panel_on_left"

    /** QQS grid columns (2..6, default 4). */
    const val KEY_AX_QQS_TILE_COLUMNS = "ax_qqs_tile_columns"

    /** QQS grid rows (1..3, default 1). */
    const val KEY_AX_QQS_TILE_ROWS = "ax_qqs_tile_rows"

    /** QQS control columns (1..4, default 4). */
    const val KEY_AX_QQS_CONTROL_COLUMNS = "ax_qqs_control_columns"

    /** Expanded QS grid columns (2..6, default 4). */
    const val KEY_AX_QS_TILE_COLUMNS = "ax_qs_tile_columns"

    /** Expanded QS grid rows (2..6, default 3). */
    const val KEY_AX_QS_TILE_ROWS = "ax_qs_tile_rows"

    /** Expanded QS control columns (1..4, default 4). */
    const val KEY_AX_QS_CONTROL_COLUMNS = "ax_qs_control_columns"

    /** Show text labels beneath QS tiles (`1` = on, `0` = off). */
    const val KEY_AX_QS_SHOW_TILE_LABELS = "ax_qs_show_tile_labels"

    /** Show weather info in QS header (`1` = on, `0` = off). */
    const val KEY_AX_QS_SHOW_WEATHER = "ax_qs_show_weather"

    /** Show daily data usage in QS header (`1` = on, `0` = off). */
    const val KEY_AX_QS_SHOW_DATA_USAGE = "ax_qs_show_data_usage"

    /** QS header top margin in dp (0..40, default 0). */
    const val KEY_AX_QS_HEADER_TOP_MARGIN = "ax_qs_header_top_margin"

    /** Vertical brightness slider style (`0` = Material 3 Expressive, `1` = Platform). */
    const val KEY_AX_QS_BRIGHTNESS_SLIDER_STYLE = "ax_qs_brightness_vertical_slider_style"

    /** Vertical volume slider style (`0` = Material 3 Expressive, `1` = Platform). */
    const val KEY_AX_QS_VOLUME_SLIDER_STYLE = "ax_qs_volume_vertical_slider_style"

    /** Backdrop blur radius percentage for QS and extended brightness panel (0..100, default 80). */
    const val KEY_SYSTEM_BLUR_RADIUS_PCT = "system_blur_radius_pct"

    /** Active tile & slider image fill toggle (`1` = on, `0` = off). */
    const val KEY_AX_QS_IMAGE_FILL_ENABLED = "ax_qs_image_fill_enabled"

    /** Persisted URI of the image used for active tiles & slider fills. */
    const val KEY_AX_QS_IMAGE_FILL_URI = "ax_qs_image_fill_uri"

    /** Media seekbar style in `Settings.System` (`0` default, `1` waveform, `2` glowing, `3` gradient wave, `4` COS). */
    const val KEY_MEDIA_SEEKBAR_STYLE = "media_waveform_seekbar"

    /** COS status glow & media ripple AGSL shader toggle (`1` = on, `0` = off). */
    const val KEY_AX_QS_COS_LIGHT_SHADERS = "ax_qs_cos_light_shaders"

    /** Layout order & span keys reset together on layout reset. */
    val AX_LAYOUT_RESET_KEYS: List<String> = listOf(
        "ax_qqs_tile_order",
        "ax_qs_tile_order",
        "ax_qqs_control_order",
        "ax_qs_control_order",
        "ax_qqs_spans",
        "ax_qs_spans",
        "ax_qqs_control_positions",
        "ax_qs_control_positions",
    )

    // =========================================================================
    // 2. RisingOS Compose QS Widgets in AxQsMixedGrid (Settings.Secure)
    // =========================================================================

    /** Master toggle for RisingOS Compose Widgets inside `AxQsMixedGrid` (`1` = on, `0` = off). */
    const val KEY_WIDGETS_ENABLED = "aurora_qs_widgets_enabled"

    /**
     * Ordered comma-separated widget specs with spans, e.g.
     * `media:2x2,connectivity:2x2,weather:2x1,access:4x1,memory:2x1,sliders:4x1`.
     * Uses [WIDGETS_NONE_SENTINEL] when explicitly emptied by the user.
     */
    const val KEY_WIDGETS_SPECS = "aurora_qs_widgets_specs"

    /** Enable HorizontalPager swipe between widget pages inside a shared slot (`1` = on, `0` = off). */
    const val KEY_WIDGETS_PAGER_ENABLED = "aurora_qs_widgets_pager_enabled"

    /** Show page indicator dots below paged RisingOS widgets (`1` = on, `0` = off). */
    const val KEY_WIDGETS_PAGER_INDICATOR = "aurora_qs_widgets_pager_indicator"

    /** Allow active widget controls to inherit MistOS image fill (`1` = on, `0` = off). */
    const val KEY_WIDGETS_SHARE_IMAGE_FILL = "aurora_qs_widgets_share_image_fill"

    /** Haptic feedback when interacting with RisingOS Compose widgets (`1` = on, `0` = off). */
    const val KEY_WIDGETS_HAPTICS = "aurora_qs_widgets_haptics"

    // =========================================================================
    // 3. Prism QS Surface, Geometry & Motion Overrides (Settings.Secure)
    // =========================================================================

    /** Active high-level QS preset (`stock_a17`, `mist_frosted`, `prism_liquid_glass`, `ios_fusion`, `custom`). */
    const val KEY_PRISM_PRESET = "aurora_qs_prism_preset"

    /** Surface rendering mode (`m3_expressive`, `liquid_glass`, `mist_frosted`, `frosted_outline`). */
    const val KEY_PRISM_SURFACE_MATERIAL = "aurora_qs_surface_material"

    /** Active QS tile corner radius in dp (8..32, default 22). */
    const val KEY_PRISM_TILE_RADIUS_ACTIVE = "aurora_qs_tile_radius_active_dp"

    /** Inactive QS tile corner radius in dp (8..32, default 28). */
    const val KEY_PRISM_TILE_RADIUS_INACTIVE = "aurora_qs_tile_radius_inactive_dp"

    /** Brightness/volume slider corner radius in dp (8..32, default 20). */
    const val KEY_PRISM_SLIDER_RADIUS = "aurora_qs_slider_radius_dp"

    /** RisingOS Compose widget card corner radius in dp (12..36, default 24). */
    const val KEY_PRISM_WIDGET_RADIUS = "aurora_qs_widget_radius_dp"

    /** Directional rim glow intensity (0..100, mapped to 0f..1f, default 45). */
    const val KEY_PRISM_RIM_GLOW_PCT = "aurora_qs_rim_glow_pct"

    /** Recoil spring stiffness (150..900, default 420). */
    const val KEY_PRISM_RECOIL_STIFFNESS = "aurora_qs_recoil_stiffness"

    /** Recoil spring damping ratio scaled x100 (50..100 -> 0.50f..1.00f, default 78). */
    const val KEY_PRISM_RECOIL_DAMPING_X100 = "aurora_qs_recoil_damping_x100"

    /** QS tile toggle animation style (`none`, `flip`, `rotate`, `bounce`, `prism_ripple`). */
    const val KEY_PRISM_TILE_TOGGLE_ANIM = "aurora_qs_tile_toggle_anim"

    // =========================================================================
    // Defaults & Catalogs
    // =========================================================================

    const val DEFAULT_AX_QS_STYLE = 1
    const val DEFAULT_AX_QS_PANEL_MODE = 1
    const val DEFAULT_AX_QS_QUICK_PANEL_ON_LEFT = 0
    const val DEFAULT_AX_QQS_TILE_COLUMNS = 4
    const val DEFAULT_AX_QQS_TILE_ROWS = 1
    const val DEFAULT_AX_QQS_CONTROL_COLUMNS = 4
    const val DEFAULT_AX_QS_TILE_COLUMNS = 4
    const val DEFAULT_AX_QS_TILE_ROWS = 3
    const val DEFAULT_AX_QS_CONTROL_COLUMNS = 4
    const val DEFAULT_AX_QS_SHOW_TILE_LABELS = true
    const val DEFAULT_AX_QS_SHOW_WEATHER = true
    const val DEFAULT_AX_QS_SHOW_DATA_USAGE = false
    const val DEFAULT_AX_QS_HEADER_TOP_MARGIN = 0
    const val DEFAULT_AX_QS_SLIDER_STYLE = 0
    const val DEFAULT_SYSTEM_BLUR_RADIUS_PCT = 80
    const val DEFAULT_AX_QS_IMAGE_FILL_ENABLED = false
    const val DEFAULT_MEDIA_SEEKBAR_STYLE = 3 // Gradient Wave
    const val DEFAULT_AX_QS_COS_LIGHT_SHADERS = true

    const val DEFAULT_WIDGETS_ENABLED = true
    const val DEFAULT_WIDGETS_SPECS = "media:2x2,connectivity:2x2,weather:2x1,access:4x1"
    const val DEFAULT_WIDGETS_PAGER_ENABLED = true
    const val DEFAULT_WIDGETS_PAGER_INDICATOR = true
    const val DEFAULT_WIDGETS_SHARE_IMAGE_FILL = true
    const val DEFAULT_WIDGETS_HAPTICS = true

    const val DEFAULT_PRISM_PRESET = "prism_liquid_glass"
    const val DEFAULT_PRISM_SURFACE_MATERIAL = "liquid_glass"
    const val DEFAULT_PRISM_TILE_RADIUS_ACTIVE = 22
    const val DEFAULT_PRISM_TILE_RADIUS_INACTIVE = 28
    const val DEFAULT_PRISM_SLIDER_RADIUS = 20
    const val DEFAULT_PRISM_WIDGET_RADIUS = 24
    const val DEFAULT_PRISM_RIM_GLOW_PCT = 45
    const val DEFAULT_PRISM_RECOIL_STIFFNESS = 420
    const val DEFAULT_PRISM_RECOIL_DAMPING_X100 = 78
    const val DEFAULT_PRISM_TILE_TOGGLE_ANIM = "prism_ripple"

    val PRISM_PRESETS = listOf(
        "stock_a17",
        "mist_frosted",
        "prism_liquid_glass",
        "ios_fusion",
        "custom",
    )

    val SURFACE_MATERIALS = listOf(
        "m3_expressive",
        "liquid_glass",
        "mist_frosted",
        "frosted_outline",
    )

    val MEDIA_SEEKBAR_STYLES = listOf(0, 1, 2, 3, 4)

    val TILE_TOGGLE_ANIMS = listOf(
        "none",
        "bounce",
        "prism_ripple",
        "flip",
        "rotate",
    )

    val WIDGET_CATALOG = listOf(
        "media",
        "connectivity",
        "weather",
        "access",
        "memory",
        "sliders",
    )

    val WIDGET_SPANS = listOf("1x1", "2x1", "2x2", "4x1", "4x2")

    /** All `Settings.Secure` keys to observe in SystemUI & Prism Studio. */
    val ALL_SECURE_KEYS: List<String> = listOf(
        KEY_AX_QS_STYLE,
        KEY_AX_QS_PANEL_MODE,
        KEY_AX_QS_QUICK_PANEL_ON_LEFT,
        KEY_AX_QQS_TILE_COLUMNS,
        KEY_AX_QQS_TILE_ROWS,
        KEY_AX_QQS_CONTROL_COLUMNS,
        KEY_AX_QS_TILE_COLUMNS,
        KEY_AX_QS_TILE_ROWS,
        KEY_AX_QS_CONTROL_COLUMNS,
        KEY_AX_QS_SHOW_TILE_LABELS,
        KEY_AX_QS_SHOW_WEATHER,
        KEY_AX_QS_SHOW_DATA_USAGE,
        KEY_AX_QS_HEADER_TOP_MARGIN,
        KEY_AX_QS_BRIGHTNESS_SLIDER_STYLE,
        KEY_AX_QS_VOLUME_SLIDER_STYLE,
        KEY_SYSTEM_BLUR_RADIUS_PCT,
        KEY_AX_QS_IMAGE_FILL_ENABLED,
        KEY_AX_QS_IMAGE_FILL_URI,
        KEY_AX_QS_COS_LIGHT_SHADERS,
        KEY_WIDGETS_ENABLED,
        KEY_WIDGETS_SPECS,
        KEY_WIDGETS_PAGER_ENABLED,
        KEY_WIDGETS_PAGER_INDICATOR,
        KEY_WIDGETS_SHARE_IMAGE_FILL,
        KEY_WIDGETS_HAPTICS,
        KEY_PRISM_PRESET,
        KEY_PRISM_SURFACE_MATERIAL,
        KEY_PRISM_TILE_RADIUS_ACTIVE,
        KEY_PRISM_TILE_RADIUS_INACTIVE,
        KEY_PRISM_SLIDER_RADIUS,
        KEY_PRISM_WIDGET_RADIUS,
        KEY_PRISM_RIM_GLOW_PCT,
        KEY_PRISM_RECOIL_STIFFNESS,
        KEY_PRISM_RECOIL_DAMPING_X100,
        KEY_PRISM_TILE_TOGGLE_ANIM,
    )

    /** `Settings.System` keys observed alongside [ALL_SECURE_KEYS]. */
    val ALL_SYSTEM_KEYS: List<String> = listOf(
        KEY_MEDIA_SEEKBAR_STYLE,
    )

    data class WidgetSpec(
        val id: String,
        val colSpan: Int,
        val rowSpan: Int,
    ) {
        val spanTag: String
            get() = "${colSpan}x${rowSpan}"

        fun serialize(): String = "$id:$spanTag"
    }

    data class Config(
        // MistOS / Axion QS
        val qsStyle: Int = DEFAULT_AX_QS_STYLE,
        val panelMode: Int = DEFAULT_AX_QS_PANEL_MODE,
        val quickPanelOnLeft: Boolean = DEFAULT_AX_QS_QUICK_PANEL_ON_LEFT != 0,
        val qqsTileColumns: Int = DEFAULT_AX_QQS_TILE_COLUMNS,
        val qqsTileRows: Int = DEFAULT_AX_QQS_TILE_ROWS,
        val qqsControlColumns: Int = DEFAULT_AX_QQS_CONTROL_COLUMNS,
        val qsTileColumns: Int = DEFAULT_AX_QS_TILE_COLUMNS,
        val qsTileRows: Int = DEFAULT_AX_QS_TILE_ROWS,
        val qsControlColumns: Int = DEFAULT_AX_QS_CONTROL_COLUMNS,
        val showTileLabels: Boolean = DEFAULT_AX_QS_SHOW_TILE_LABELS,
        val showWeather: Boolean = DEFAULT_AX_QS_SHOW_WEATHER,
        val showDataUsage: Boolean = DEFAULT_AX_QS_SHOW_DATA_USAGE,
        val headerTopMarginDp: Int = DEFAULT_AX_QS_HEADER_TOP_MARGIN,
        val brightnessSliderStyle: Int = DEFAULT_AX_QS_SLIDER_STYLE,
        val volumeSliderStyle: Int = DEFAULT_AX_QS_SLIDER_STYLE,
        val blurRadiusPct: Int = DEFAULT_SYSTEM_BLUR_RADIUS_PCT,
        val imageFillEnabled: Boolean = DEFAULT_AX_QS_IMAGE_FILL_ENABLED,
        val imageFillUri: String = "",
        val mediaSeekbarStyle: Int = DEFAULT_MEDIA_SEEKBAR_STYLE,
        val cosLightShaders: Boolean = DEFAULT_AX_QS_COS_LIGHT_SHADERS,
        // RisingOS Compose Widgets in AxQsMixedGrid
        val widgetsEnabled: Boolean = DEFAULT_WIDGETS_ENABLED,
        val widgetSpecs: List<WidgetSpec> = parseWidgetSpecs(DEFAULT_WIDGETS_SPECS),
        val widgetsPagerEnabled: Boolean = DEFAULT_WIDGETS_PAGER_ENABLED,
        val widgetsPagerIndicator: Boolean = DEFAULT_WIDGETS_PAGER_INDICATOR,
        val widgetsShareImageFill: Boolean = DEFAULT_WIDGETS_SHARE_IMAGE_FILL,
        val widgetsHaptics: Boolean = DEFAULT_WIDGETS_HAPTICS,
        // Prism QS Overrides
        val prismPreset: String = DEFAULT_PRISM_PRESET,
        val surfaceMaterial: String = DEFAULT_PRISM_SURFACE_MATERIAL,
        val tileRadiusActiveDp: Int = DEFAULT_PRISM_TILE_RADIUS_ACTIVE,
        val tileRadiusInactiveDp: Int = DEFAULT_PRISM_TILE_RADIUS_INACTIVE,
        val sliderRadiusDp: Int = DEFAULT_PRISM_SLIDER_RADIUS,
        val widgetRadiusDp: Int = DEFAULT_PRISM_WIDGET_RADIUS,
        val rimGlowPct: Int = DEFAULT_PRISM_RIM_GLOW_PCT,
        val recoilStiffness: Int = DEFAULT_PRISM_RECOIL_STIFFNESS,
        val recoilDampingX100: Int = DEFAULT_PRISM_RECOIL_DAMPING_X100,
        val tileToggleAnim: String = DEFAULT_PRISM_TILE_TOGGLE_ANIM,
    ) {
        val isCustomQsEnabled: Boolean
            get() = qsStyle == 1

        val isSeparateMode: Boolean
            get() = panelMode == 1

        val rimGlowIntensity: Float
            get() = (rimGlowPct.coerceIn(0, 100)) / 100f

        val recoilDampingRatio: Float
            get() = (recoilDampingX100.coerceIn(50, 100)) / 100f
    }

    fun parseWidgetSpecs(raw: String?): List<WidgetSpec> {
        if (raw == null) return parseWidgetSpecsFallback()
        val normalized = raw.trim().lowercase()
        if (normalized == WIDGETS_NONE_SENTINEL) return emptyList()
        if (normalized.isEmpty()) return parseWidgetSpecsFallback()

        val seen = LinkedHashSet<String>()
        val result = mutableListOf<WidgetSpec>()
        normalized.split(',').forEach { token ->
            val trimmed = token.trim()
            if (trimmed.isEmpty()) return@forEach
            val parts = trimmed.split(':')
            val id = parts.getOrElse(0) { "" }.trim()
            if (id !in WIDGET_CATALOG || !seen.add(id)) return@forEach
            val span = parts.getOrElse(1) { defaultSpanFor(id) }.trim()
            val dims = span.split('x')
            val col = dims.getOrNull(0)?.toIntOrNull()?.coerceIn(1, 4) ?: defaultColSpan(id)
            val row = dims.getOrNull(1)?.toIntOrNull()?.coerceIn(1, 2) ?: defaultRowSpan(id)
            result.add(WidgetSpec(id = id, colSpan = col, rowSpan = row))
        }
        return if (result.isEmpty()) parseWidgetSpecsFallback() else result
    }

    private fun parseWidgetSpecsFallback(): List<WidgetSpec> = listOf(
        WidgetSpec("media", 2, 2),
        WidgetSpec("connectivity", 2, 2),
        WidgetSpec("weather", 2, 1),
        WidgetSpec("access", 4, 1),
    )

    fun serializeWidgetSpecs(specs: List<WidgetSpec>): String {
        val seen = LinkedHashSet<String>()
        val items = specs.mapNotNull { spec ->
            val id = spec.id.trim().lowercase()
            if (id !in WIDGET_CATALOG || !seen.add(id)) null
            else WidgetSpec(id, spec.colSpan.coerceIn(1, 4), spec.rowSpan.coerceIn(1, 2)).serialize()
        }
        return if (items.isEmpty()) WIDGETS_NONE_SENTINEL else items.joinToString(",")
    }

    fun defaultSpanFor(id: String): String = when (id) {
        "media", "connectivity" -> "2x2"
        "access", "sliders" -> "4x1"
        else -> "2x1"
    }

    private fun defaultColSpan(id: String): Int = when (id) {
        "access", "sliders" -> 4
        else -> 2
    }

    private fun defaultRowSpan(id: String): Int = when (id) {
        "media", "connectivity" -> 2
        else -> 1
    }

    fun read(cr: ContentResolver): Config = Config(
        qsStyle = readSecureInt(cr, KEY_AX_QS_STYLE, DEFAULT_AX_QS_STYLE).coerceIn(0, 1),
        panelMode = readSecureInt(cr, KEY_AX_QS_PANEL_MODE, DEFAULT_AX_QS_PANEL_MODE).coerceIn(0, 1),
        quickPanelOnLeft = readSecureBool(cr, KEY_AX_QS_QUICK_PANEL_ON_LEFT, DEFAULT_AX_QS_QUICK_PANEL_ON_LEFT != 0),
        qqsTileColumns = readSecureInt(cr, KEY_AX_QQS_TILE_COLUMNS, DEFAULT_AX_QQS_TILE_COLUMNS).coerceIn(2, 6),
        qqsTileRows = readSecureInt(cr, KEY_AX_QQS_TILE_ROWS, DEFAULT_AX_QQS_TILE_ROWS).coerceIn(1, 3),
        qqsControlColumns = readSecureInt(cr, KEY_AX_QQS_CONTROL_COLUMNS, DEFAULT_AX_QQS_CONTROL_COLUMNS).coerceIn(1, 4),
        qsTileColumns = readSecureInt(cr, KEY_AX_QS_TILE_COLUMNS, DEFAULT_AX_QS_TILE_COLUMNS).coerceIn(2, 6),
        qsTileRows = readSecureInt(cr, KEY_AX_QS_TILE_ROWS, DEFAULT_AX_QS_TILE_ROWS).coerceIn(2, 6),
        qsControlColumns = readSecureInt(cr, KEY_AX_QS_CONTROL_COLUMNS, DEFAULT_AX_QS_CONTROL_COLUMNS).coerceIn(1, 4),
        showTileLabels = readSecureBool(cr, KEY_AX_QS_SHOW_TILE_LABELS, DEFAULT_AX_QS_SHOW_TILE_LABELS),
        showWeather = readSecureBool(cr, KEY_AX_QS_SHOW_WEATHER, DEFAULT_AX_QS_SHOW_WEATHER),
        showDataUsage = readSecureBool(cr, KEY_AX_QS_SHOW_DATA_USAGE, DEFAULT_AX_QS_SHOW_DATA_USAGE),
        headerTopMarginDp = readSecureInt(cr, KEY_AX_QS_HEADER_TOP_MARGIN, DEFAULT_AX_QS_HEADER_TOP_MARGIN).coerceIn(0, 40),
        brightnessSliderStyle = readSecureInt(cr, KEY_AX_QS_BRIGHTNESS_SLIDER_STYLE, DEFAULT_AX_QS_SLIDER_STYLE).coerceIn(0, 1),
        volumeSliderStyle = readSecureInt(cr, KEY_AX_QS_VOLUME_SLIDER_STYLE, DEFAULT_AX_QS_SLIDER_STYLE).coerceIn(0, 1),
        blurRadiusPct = readSecureInt(cr, KEY_SYSTEM_BLUR_RADIUS_PCT, DEFAULT_SYSTEM_BLUR_RADIUS_PCT).coerceIn(0, 100),
        imageFillEnabled = readSecureBool(cr, KEY_AX_QS_IMAGE_FILL_ENABLED, DEFAULT_AX_QS_IMAGE_FILL_ENABLED),
        imageFillUri = readSecureRawString(cr, KEY_AX_QS_IMAGE_FILL_URI, ""),
        mediaSeekbarStyle = readSystemInt(cr, KEY_MEDIA_SEEKBAR_STYLE, DEFAULT_MEDIA_SEEKBAR_STYLE).coerceIn(0, 4),
        cosLightShaders = readSecureBool(cr, KEY_AX_QS_COS_LIGHT_SHADERS, DEFAULT_AX_QS_COS_LIGHT_SHADERS),
        widgetsEnabled = readSecureBool(cr, KEY_WIDGETS_ENABLED, DEFAULT_WIDGETS_ENABLED),
        widgetSpecs = parseWidgetSpecs(readSecureNullableString(cr, KEY_WIDGETS_SPECS)),
        widgetsPagerEnabled = readSecureBool(cr, KEY_WIDGETS_PAGER_ENABLED, DEFAULT_WIDGETS_PAGER_ENABLED),
        widgetsPagerIndicator = readSecureBool(cr, KEY_WIDGETS_PAGER_INDICATOR, DEFAULT_WIDGETS_PAGER_INDICATOR),
        widgetsShareImageFill = readSecureBool(cr, KEY_WIDGETS_SHARE_IMAGE_FILL, DEFAULT_WIDGETS_SHARE_IMAGE_FILL),
        widgetsHaptics = readSecureBool(cr, KEY_WIDGETS_HAPTICS, DEFAULT_WIDGETS_HAPTICS),
        prismPreset = readSecureString(cr, KEY_PRISM_PRESET, DEFAULT_PRISM_PRESET)
            .takeIf { it in PRISM_PRESETS } ?: DEFAULT_PRISM_PRESET,
        surfaceMaterial = readSecureString(cr, KEY_PRISM_SURFACE_MATERIAL, DEFAULT_PRISM_SURFACE_MATERIAL)
            .takeIf { it in SURFACE_MATERIALS } ?: DEFAULT_PRISM_SURFACE_MATERIAL,
        tileRadiusActiveDp = readSecureInt(cr, KEY_PRISM_TILE_RADIUS_ACTIVE, DEFAULT_PRISM_TILE_RADIUS_ACTIVE).coerceIn(8, 32),
        tileRadiusInactiveDp = readSecureInt(cr, KEY_PRISM_TILE_RADIUS_INACTIVE, DEFAULT_PRISM_TILE_RADIUS_INACTIVE).coerceIn(8, 32),
        sliderRadiusDp = readSecureInt(cr, KEY_PRISM_SLIDER_RADIUS, DEFAULT_PRISM_SLIDER_RADIUS).coerceIn(8, 32),
        widgetRadiusDp = readSecureInt(cr, KEY_PRISM_WIDGET_RADIUS, DEFAULT_PRISM_WIDGET_RADIUS).coerceIn(12, 36),
        rimGlowPct = readSecureInt(cr, KEY_PRISM_RIM_GLOW_PCT, DEFAULT_PRISM_RIM_GLOW_PCT).coerceIn(0, 100),
        recoilStiffness = readSecureInt(cr, KEY_PRISM_RECOIL_STIFFNESS, DEFAULT_PRISM_RECOIL_STIFFNESS).coerceIn(150, 900),
        recoilDampingX100 = readSecureInt(cr, KEY_PRISM_RECOIL_DAMPING_X100, DEFAULT_PRISM_RECOIL_DAMPING_X100).coerceIn(50, 100),
        tileToggleAnim = readSecureString(cr, KEY_PRISM_TILE_TOGGLE_ANIM, DEFAULT_PRISM_TILE_TOGGLE_ANIM)
            .takeIf { it in TILE_TOGGLE_ANIMS } ?: DEFAULT_PRISM_TILE_TOGGLE_ANIM,
    )

    /** Applies a curated preset atomically across MistOS, RisingOS Widgets, and Prism keys. */
    fun applyPreset(context: Context, preset: String) {
        val valid = preset.takeIf { it in PRISM_PRESETS } ?: DEFAULT_PRISM_PRESET
        writeSecureString(context, KEY_PRISM_PRESET, valid)
        when (valid) {
            "stock_a17" -> {
                writeSecureInt(context, KEY_AX_QS_STYLE, 0)
                writeSecureInt(context, KEY_AX_QS_PANEL_MODE, 0)
                writeSecureString(context, KEY_PRISM_SURFACE_MATERIAL, "m3_expressive")
                writeSecureBool(context, KEY_WIDGETS_ENABLED, false)
                writeSecureInt(context, KEY_SYSTEM_BLUR_RADIUS_PCT, 50)
                writeSecureInt(context, KEY_PRISM_RIM_GLOW_PCT, 0)
                writeSystemInt(context, KEY_MEDIA_SEEKBAR_STYLE, 1)
            }
            "mist_frosted" -> {
                writeSecureInt(context, KEY_AX_QS_STYLE, 1)
                writeSecureInt(context, KEY_AX_QS_PANEL_MODE, 1)
                writeSecureString(context, KEY_PRISM_SURFACE_MATERIAL, "mist_frosted")
                writeSecureBool(context, KEY_WIDGETS_ENABLED, true)
                writeSecureInt(context, KEY_SYSTEM_BLUR_RADIUS_PCT, 85)
                writeSecureInt(context, KEY_PRISM_TILE_RADIUS_ACTIVE, 20)
                writeSecureInt(context, KEY_PRISM_TILE_RADIUS_INACTIVE, 28)
                writeSecureInt(context, KEY_PRISM_RIM_GLOW_PCT, 35)
                writeSecureBool(context, KEY_AX_QS_COS_LIGHT_SHADERS, true)
                writeSystemInt(context, KEY_MEDIA_SEEKBAR_STYLE, 3)
            }
            "prism_liquid_glass" -> {
                writeSecureInt(context, KEY_AX_QS_STYLE, 1)
                writeSecureInt(context, KEY_AX_QS_PANEL_MODE, 1)
                writeSecureString(context, KEY_PRISM_SURFACE_MATERIAL, "liquid_glass")
                writeSecureBool(context, KEY_WIDGETS_ENABLED, true)
                writeSecureInt(context, KEY_SYSTEM_BLUR_RADIUS_PCT, 90)
                writeSecureInt(context, KEY_PRISM_TILE_RADIUS_ACTIVE, 22)
                writeSecureInt(context, KEY_PRISM_TILE_RADIUS_INACTIVE, 28)
                writeSecureInt(context, KEY_PRISM_SLIDER_RADIUS, 22)
                writeSecureInt(context, KEY_PRISM_WIDGET_RADIUS, 26)
                writeSecureInt(context, KEY_PRISM_RIM_GLOW_PCT, 60)
                writeSecureInt(context, KEY_PRISM_RECOIL_STIFFNESS, 420)
                writeSecureInt(context, KEY_PRISM_RECOIL_DAMPING_X100, 76)
                writeSecureString(context, KEY_PRISM_TILE_TOGGLE_ANIM, "prism_ripple")
                writeSecureBool(context, KEY_AX_QS_COS_LIGHT_SHADERS, true)
                writeSystemInt(context, KEY_MEDIA_SEEKBAR_STYLE, 2)
            }
            "ios_fusion" -> {
                writeSecureInt(context, KEY_AX_QS_STYLE, 1)
                writeSecureInt(context, KEY_AX_QS_PANEL_MODE, 1)
                writeSecureString(context, KEY_PRISM_SURFACE_MATERIAL, "frosted_outline")
                writeSecureBool(context, KEY_WIDGETS_ENABLED, true)
                writeSecureBool(context, KEY_AX_QS_SHOW_TILE_LABELS, false)
                writeSecureInt(context, KEY_AX_QS_BRIGHTNESS_SLIDER_STYLE, 1)
                writeSecureInt(context, KEY_AX_QS_VOLUME_SLIDER_STYLE, 1)
                writeSecureInt(context, KEY_SYSTEM_BLUR_RADIUS_PCT, 95)
                writeSecureInt(context, KEY_PRISM_TILE_RADIUS_ACTIVE, 28)
                writeSecureInt(context, KEY_PRISM_TILE_RADIUS_INACTIVE, 28)
                writeSecureInt(context, KEY_PRISM_WIDGET_RADIUS, 28)
                writeSecureInt(context, KEY_PRISM_RIM_GLOW_PCT, 50)
                writeSystemInt(context, KEY_MEDIA_SEEKBAR_STYLE, 4)
            }
        }
    }

    fun resetGridLayout(context: Context) {
        AX_LAYOUT_RESET_KEYS.forEach { key ->
            writeSecureString(context, key, "")
        }
    }

    fun resetToDefaults(context: Context) {
        writeSecureInt(context, KEY_AX_QS_STYLE, DEFAULT_AX_QS_STYLE)
        writeSecureInt(context, KEY_AX_QS_PANEL_MODE, DEFAULT_AX_QS_PANEL_MODE)
        writeSecureInt(context, KEY_AX_QS_QUICK_PANEL_ON_LEFT, DEFAULT_AX_QS_QUICK_PANEL_ON_LEFT)
        writeSecureInt(context, KEY_AX_QQS_TILE_COLUMNS, DEFAULT_AX_QQS_TILE_COLUMNS)
        writeSecureInt(context, KEY_AX_QQS_TILE_ROWS, DEFAULT_AX_QQS_TILE_ROWS)
        writeSecureInt(context, KEY_AX_QQS_CONTROL_COLUMNS, DEFAULT_AX_QQS_CONTROL_COLUMNS)
        writeSecureInt(context, KEY_AX_QS_TILE_COLUMNS, DEFAULT_AX_QS_TILE_COLUMNS)
        writeSecureInt(context, KEY_AX_QS_TILE_ROWS, DEFAULT_AX_QS_TILE_ROWS)
        writeSecureInt(context, KEY_AX_QS_CONTROL_COLUMNS, DEFAULT_AX_QS_CONTROL_COLUMNS)
        writeSecureBool(context, KEY_AX_QS_SHOW_TILE_LABELS, DEFAULT_AX_QS_SHOW_TILE_LABELS)
        writeSecureBool(context, KEY_AX_QS_SHOW_WEATHER, DEFAULT_AX_QS_SHOW_WEATHER)
        writeSecureBool(context, KEY_AX_QS_SHOW_DATA_USAGE, DEFAULT_AX_QS_SHOW_DATA_USAGE)
        writeSecureInt(context, KEY_AX_QS_HEADER_TOP_MARGIN, DEFAULT_AX_QS_HEADER_TOP_MARGIN)
        writeSecureInt(context, KEY_AX_QS_BRIGHTNESS_SLIDER_STYLE, DEFAULT_AX_QS_SLIDER_STYLE)
        writeSecureInt(context, KEY_AX_QS_VOLUME_SLIDER_STYLE, DEFAULT_AX_QS_SLIDER_STYLE)
        writeSecureInt(context, KEY_SYSTEM_BLUR_RADIUS_PCT, DEFAULT_SYSTEM_BLUR_RADIUS_PCT)
        writeSecureBool(context, KEY_AX_QS_IMAGE_FILL_ENABLED, DEFAULT_AX_QS_IMAGE_FILL_ENABLED)
        writeSecureString(context, KEY_AX_QS_IMAGE_FILL_URI, "")
        writeSystemInt(context, KEY_MEDIA_SEEKBAR_STYLE, DEFAULT_MEDIA_SEEKBAR_STYLE)
        writeSecureBool(context, KEY_AX_QS_COS_LIGHT_SHADERS, DEFAULT_AX_QS_COS_LIGHT_SHADERS)
        writeSecureBool(context, KEY_WIDGETS_ENABLED, DEFAULT_WIDGETS_ENABLED)
        writeSecureString(context, KEY_WIDGETS_SPECS, DEFAULT_WIDGETS_SPECS)
        writeSecureBool(context, KEY_WIDGETS_PAGER_ENABLED, DEFAULT_WIDGETS_PAGER_ENABLED)
        writeSecureBool(context, KEY_WIDGETS_PAGER_INDICATOR, DEFAULT_WIDGETS_PAGER_INDICATOR)
        writeSecureBool(context, KEY_WIDGETS_SHARE_IMAGE_FILL, DEFAULT_WIDGETS_SHARE_IMAGE_FILL)
        writeSecureBool(context, KEY_WIDGETS_HAPTICS, DEFAULT_WIDGETS_HAPTICS)
        writeSecureString(context, KEY_PRISM_PRESET, DEFAULT_PRISM_PRESET)
        writeSecureString(context, KEY_PRISM_SURFACE_MATERIAL, DEFAULT_PRISM_SURFACE_MATERIAL)
        writeSecureInt(context, KEY_PRISM_TILE_RADIUS_ACTIVE, DEFAULT_PRISM_TILE_RADIUS_ACTIVE)
        writeSecureInt(context, KEY_PRISM_TILE_RADIUS_INACTIVE, DEFAULT_PRISM_TILE_RADIUS_INACTIVE)
        writeSecureInt(context, KEY_PRISM_SLIDER_RADIUS, DEFAULT_PRISM_SLIDER_RADIUS)
        writeSecureInt(context, KEY_PRISM_WIDGET_RADIUS, DEFAULT_PRISM_WIDGET_RADIUS)
        writeSecureInt(context, KEY_PRISM_RIM_GLOW_PCT, DEFAULT_PRISM_RIM_GLOW_PCT)
        writeSecureInt(context, KEY_PRISM_RECOIL_STIFFNESS, DEFAULT_PRISM_RECOIL_STIFFNESS)
        writeSecureInt(context, KEY_PRISM_RECOIL_DAMPING_X100, DEFAULT_PRISM_RECOIL_DAMPING_X100)
        writeSecureString(context, KEY_PRISM_TILE_TOGGLE_ANIM, DEFAULT_PRISM_TILE_TOGGLE_ANIM)
        resetGridLayout(context)
    }

    fun createStudioIntent(): Intent = Intent(ACTION_QS_STUDIO).apply {
        addCategory(Intent.CATEGORY_DEFAULT)
    }

    fun writeSecureBool(context: Context, key: String, value: Boolean) {
        runCatching {
            Settings.Secure.putInt(context.contentResolver, key, if (value) 1 else 0)
        }
    }

    fun writeSecureInt(context: Context, key: String, value: Int) {
        runCatching {
            Settings.Secure.putInt(context.contentResolver, key, value)
        }
    }

    fun writeSecureString(context: Context, key: String, value: String) {
        runCatching {
            Settings.Secure.putString(context.contentResolver, key, value)
        }
    }

    fun writeSystemInt(context: Context, key: String, value: Int) {
        runCatching {
            Settings.System.putInt(context.contentResolver, key, value)
        }
    }

    private fun readSecureBool(cr: ContentResolver, key: String, default: Boolean): Boolean =
        runCatching {
            Settings.Secure.getInt(cr, key, if (default) 1 else 0) != 0
        }.getOrDefault(default)

    private fun readSecureInt(cr: ContentResolver, key: String, default: Int): Int =
        runCatching {
            Settings.Secure.getInt(cr, key, default)
        }.getOrDefault(default)

    private fun readSystemInt(cr: ContentResolver, key: String, default: Int): Int =
        runCatching {
            Settings.System.getInt(cr, key, default)
        }.getOrDefault(default)

    private fun readSecureString(cr: ContentResolver, key: String, default: String): String =
        runCatching {
            Settings.Secure.getString(cr, key)?.takeIf { it.isNotBlank() } ?: default
        }.getOrDefault(default)

    private fun readSecureRawString(cr: ContentResolver, key: String, default: String): String =
        runCatching {
            Settings.Secure.getString(cr, key) ?: default
        }.getOrDefault(default)

    private fun readSecureNullableString(cr: ContentResolver, key: String): String? =
        runCatching {
            Settings.Secure.getString(cr, key)
        }.getOrNull()
}
