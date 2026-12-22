// SPDX-License-Identifier: Apache-2.0
package org.prismengine.runtime

import kotlinx.serialization.Serializable
import org.prismengine.core.choreography.ChoreographyRecipe

/**
 * Optional system-level theme declarations compiled from `system/<domain>.json` entries inside
 * a `.prism` archive. Core UI hosts (`:prism-core`) never depend on these; only privileged AOSP
 * bridges (`:prism-system-bridge`) and `:prism-studio` consume them.
 */
data class PrismSystemTheme(
    val icons: SystemIconsSpec? = null,
    val audio: SystemAudioSpec? = null,
    val haptics: SystemHapticsSpec? = null,
    val qsHeader: SystemQsHeaderSpec? = null,
    val udfps: SystemUdfpsSpec? = null,
    val wallpaper: SystemWallpaperSpec? = null,
    val lockscreen: SystemLockscreenSpec? = null,
    val glass: SystemGlassSpec? = null,
    val motion: SystemMotionSpec? = null,
    val volumePanel: SystemVolumePanelSpec? = null,
    val powerMenu: SystemPowerMenuSpec? = null,
    val batteryBar: SystemBatteryBarSpec? = null,
    val cutoutRing: SystemCutoutRingSpec? = null,
    val dynamicBar: SystemDynamicBarSpec? = null,
    val bootAnimation: SystemBootAnimationSpec? = null,
    val aod: SystemAodSpec? = null,
    val clockWidget: SystemClockWidgetSpec? = null,
    val qsPanel: SystemQsPanelSpec? = null,
    val notifications: SystemNotificationsSpec? = null,
    val choreography: ChoreographyRecipe? = null,
) {
    val isEmpty: Boolean
        get() = icons == null && audio == null && haptics == null &&
            qsHeader == null && udfps == null && wallpaper == null && lockscreen == null &&
            glass == null && motion == null && volumePanel == null && powerMenu == null &&
            batteryBar == null && cutoutRing == null && dynamicBar == null &&
            bootAnimation == null && aod == null && clockWidget == null &&
            qsPanel == null && notifications == null && choreography == null
}

@Serializable
data class SystemIconsSpec(
    /** Maps `<targetPackage>/<drawableName>` (e.g. `com.android.systemui/ic_qs_wifi`) to `resources/<sha256>.(png|webp)`. */
    val system: Map<String, String> = emptyMap(),
    /** Maps app package names (e.g. `com.android.settings`) to launcher icon `resources/<sha256>.(png|webp)`. */
    val launcher: Map<String, String> = emptyMap(),
    /** Optional scale factor (0.6..1.15) applied to un-themed icons when framing is enabled. */
    val iconScale: Float = 1f,
    /** Optional decorative frame image `resources/<sha256>.(png|webp)` overlaid on un-themed icons. */
    val iconFrame: String? = null,
    /** Optional `#RRGGBB` / `#AARRGGBB` backdrop color for un-themed icons. */
    val iconBackgroundColor: String? = null,
)

@Serializable
data class SystemAudioSpec(
    val ringtone: String? = null,
    val notification: String? = null,
    val alarm: String? = null,
    val lock: String? = null,
    val unlock: String? = null,
    val trusted: String? = null,
    val charging: String? = null,
    val wirelessCharging: String? = null,
    /** UI sound effects mapped by AOSP SoundEffectsHelper key (e.g. `click`, `keypress_standard`, `navigation_up`). */
    val effects: Map<String, String> = emptyMap(),
)

@Serializable
enum class HapticPrimitiveKind {
    CLICK, TICK, LOW_TICK, THUD, SPIN, QUICK_RISE, QUICK_FALL, SLOW_RISE,
}

@Serializable
data class HapticPrimitiveStep(
    val primitive: HapticPrimitiveKind,
    val scale: Float = 1f,
    val delayMs: Int = 0,
)

@Serializable
data class HapticWaveformSpec(
    val timingsMs: List<Long>,
    val amplitudes: List<Int> = emptyList(),
    val repeat: Int = -1,
)

@Serializable
data class SystemHapticsSpec(
    /** Interaction event key (e.g. `click`, `toggle`, `qs_tile`, `slider`, `back_gesture`, `udfps_success`, `udfps_error`). */
    val interactions: Map<String, List<HapticPrimitiveStep>> = emptyMap(),
    val ringtoneWaveform: HapticWaveformSpec? = null,
    val notificationWaveform: HapticWaveformSpec? = null,
)

@Serializable
data class SystemQsHeaderSpec(
    val image: String? = null,
    /** Optional time-of-day image map (`morning`, `afternoon`, `evening`, `night`). */
    val daylight: Map<String, String> = emptyMap(),
    val heightDp: Int = 148,
    val scrimAlpha: Float = 0.28f,
    val blurRadiusDp: Float = 0f,
)

@Serializable
data class SystemUdfpsSpec(
    val icon: String? = null,
    val animationFrames: List<String> = emptyList(),
    val frameDurationMs: Int = 33,
    val motionFunction: String? = null,
    val sizeDp: Int = 64,
)

@Serializable
data class SystemWallpaperSpec(
    val home: String? = null,
    val lock: String? = null,
)

/**
 * Optional per-surface optical overrides for a specific liquid-glass region.
 * Any null field inherits the top-level [SystemGlassSpec] value.
 */
@Serializable
data class GlassSurfaceOverride(
    val style: String? = null,
    val refraction: Float? = null,
    val refractionHeightDp: Float? = null,
    val depthEffect: Float? = null,
    val blurRadiusDp: Float? = null,
    val edgeHighlight: Float? = null,
    val chromatic: Float? = null,
    val saturation: Float? = null,
    val lightAngleDeg: Float? = null,
    val cornerRadiusDp: Float? = null,
    val tint: String? = null,
    val softGlow: Float? = null,
    val brightness: Float? = null,
    val reflection: Float? = null,
    val directionalLight: Float? = null,
    val innerTint: String? = null,
    val burn: Float? = null,
    val borderThicknessDp: Float? = null,
    val dynamicBorder: Boolean? = null,
)

/**
 * Unified Kyant0 & HyperLight dual-style liquid-glass optics controlled by Prism across all system
 * surfaces (lock-screen/home clock glyphs, Quick Settings, volume panel, power menu, Launcher
 * search bar, Recents dock, and Prism UI surfaces).
 */
@Serializable
data class SystemGlassSpec(
    /** Global master switch for liquid glass. */
    val enabled: Boolean = true,
    /** "kyant" (Kyant0 optical liquid glass) or "hyperlight" (HyperLight soft/liquid glass). */
    val style: String = "kyant",
    /** Displacement strength at the rim, 0 = flat glass, 1 = strong lens. */
    val refraction: Float = 0.48f,
    /** Rim lens thickness in dp, 4..64. */
    val refractionHeightDp: Float = 24f,
    /** Interior radial curvature strength, 0..1. */
    val depthEffect: Float = 0.85f,
    /** Hardware Gaussian backdrop blur radius in dp; 0 disables blur. */
    val blurRadiusDp: Float = 6f,
    /** Directional Fresnel rim highlight intensity, 0..1. */
    val edgeHighlight: Float = 0.50f,
    /** 7-band spectral chromatic dispersion at the rim, 0..0.5. */
    val chromatic: Float = 0.12f,
    /** Backdrop saturation boost inside the lens, 0.5..2.0. */
    val saturation: Float = 1.40f,
    /** Directional light azimuth angle in degrees, 0..360 (235 = top-left specular in screen coordinates). */
    val lightAngleDeg: Float = 235f,
    /** Corner radius of glass containers in dp. */
    val cornerRadiusDp: Float = 28f,
    /** Optional `#RRGGBB` or `#AARRGGBB` tint mixed over the refracted backdrop. */
    val tint: String? = null,
    /** HyperLight: soft internal diffuse glow intensity, 0..1. */
    val softGlow: Float = 0.38f,
    /** HyperLight: backdrop brightness multiplier, 0.6..1.6. */
    val brightness: Float = 1.06f,
    /** HyperLight: angled environmental reflection sheen, 0..1. */
    val reflection: Float = 0.32f,
    /** HyperLight: directional Fresnel rim light intensity, 0..1. */
    val directionalLight: Float = 0.45f,
    /** HyperLight: optional inner tint `#RRGGBB` / `#AARRGGBB`. */
    val innerTint: String? = null,
    /** HyperLight: burn / highlight depth boost, 0..1. */
    val burn: Float = 0.18f,
    /** HyperLight: rim border thickness in dp, 0.25..2.5. */
    val borderThicknessDp: Float = 0.85f,
    /** HyperLight: dynamic angle-modulated border vs uniform rim. */
    val dynamicBorder: Boolean = true,
    /** Whether the Quick Settings panel uses liquid glass. */
    val qs: Boolean = true,
    /** Whether the lock-screen clock glyphs themselves render as liquid glass (no plate). */
    val lock: Boolean = true,
    /** Whether the Launcher search bar uses liquid glass. */
    val launcherSearch: Boolean = true,
    /** Whether the Recents overview dock uses liquid glass. */
    val recentsDock: Boolean = true,
    /** Whether Prism UI floating capsules/overlays use liquid glass. */
    val prismUi: Boolean = true,
    /** Whether the multi-style volume panel uses liquid glass. */
    val volumePanel: Boolean = true,
    /** Whether the customizable power menu uses liquid glass. */
    val powerMenu: Boolean = true,
    /** Whether Dynamic Bar expanded cards and pills use liquid glass. */
    val dynamicBar: Boolean = true,
    val qsOverride: GlassSurfaceOverride? = null,
    val lockClockOverride: GlassSurfaceOverride? = null,
    val launcherSearchOverride: GlassSurfaceOverride? = null,
    val recentsDockOverride: GlassSurfaceOverride? = null,
    val prismUiOverride: GlassSurfaceOverride? = null,
    val volumePanelOverride: GlassSurfaceOverride? = null,
    val powerMenuOverride: GlassSurfaceOverride? = null,
    val dynamicBarOverride: GlassSurfaceOverride? = null,
)

@Serializable
data class SystemVolumePanelSpec(
    /** 0 = Default AOSP, 1 = Expandable, 2 = One UI, 3 = MyUI, 4 = ColorOS. */
    val style: Int = 0,
    /** Null inherits device default; true = Left, false = Right. */
    val onLeft: Boolean? = null,
    /** 0 = system default; otherwise 1500..10000 ms. */
    val timeoutMs: Int = 0,
    val useGlass: Boolean = true,
    /** 0 = style default; otherwise 4..36 dp. */
    val cornerRadiusDp: Int = 0,
    val cosSlimAnimation: Boolean = true,
    val cosTouchWiden: Boolean = true,
    val activeColor: String? = null,
    val inactiveColor: String? = null,
)

@Serializable
data class SystemPowerMenuSpec(
    val useComposeDialog: Boolean = true,
    /** 0 = Prism Glass, 1 = MD3 Expressive, 2 = Minimal Outline. */
    val visualStyle: Int = 0,
    val columns: Int = 4,
    val slideToConfirm: Boolean = true,
    val showEditButton: Boolean = true,
    val useGlass: Boolean = true,
    val cornerRadiusDp: Int = 24,
    val dimAlpha: Float = 0.42f,
    val accentColor: String? = null,
)

/**
 * Declarative lock-screen presentation. Widgets are app-widget bindings owned by the user;
 * the theme only controls the semantic area: whether the area is present, grid capacity,
 * spacing, corner radius and alignment. This keeps shareable `.prism` packs free of
 * device-specific AppWidget ids while still letting a theme shape the lock screen.
 */
@Serializable
data class SystemBatteryBarSpec(
    val enabled: Boolean? = null,
    val thicknessDp: Int? = null,
    val style: Int? = null,
    val blendColor: Boolean? = null,
    val blendColorReverse: Boolean? = null,
    val useGradient: Boolean? = null,
    val animate: Boolean? = null,
    val color: String? = null,
    val chargingColor: String? = null,
    val lowColor: String? = null,
    val highColor: String? = null,
)

@Serializable
data class SystemCutoutRingSpec(
    val enabled: Boolean? = null,
    val colorMode: Int? = null,
    val ringColor: String? = null,
    val bgRingColor: String? = null,
    val opacity: Int? = null,
    val strokeWidthDp10: Int? = null,
    val glowEnabled: Boolean? = null,
    val glowRadiusDp10: Int? = null,
    val batteryRingEnabled: Boolean? = null,
    val musicRingEnabled: Boolean? = null,
)

@Serializable
data class SystemDynamicBarSpec(
    val enabled: Boolean? = null,
    val cardStyle: Int? = null,
    val useGlass: Boolean = true,
    val haptics: Boolean? = null,
    val chipMorph: Boolean? = null,
    val centerIsland: Boolean? = null,
    val accentColor: String? = null,
)

@Serializable
data class SystemLockscreenSpec(
    val widgets: LockScreenWidgetsSpec = LockScreenWidgetsSpec(),
    val clock: LockScreenClockSpec? = null,
)

@Serializable
data class SystemBootAnimationSpec(
    /** Static AOSP bootanimation ZIP (`resources/<sha256>.zip`) validated for desc.txt & image frames only. */
    val archive: String? = null,
)

@Serializable
data class SystemAodSpec(
    /** Optional static AOD graphic (`resources/<sha256>.(png|jpg|webp)`). */
    val image: String? = null,
    /** Optional finite animation frames (max 60) played on entering AOD (plays once by default to save OLED/battery). */
    val animationFrames: List<String> = emptyList(),
    /** Per-frame duration in milliseconds (24..500). */
    val frameDurationMs: Int = 50,
    /** When false (default), plays animation once and holds the final frame. */
    val loop: Boolean = false,
    /** Optional custom clock digit sprites (`"0".."9"` and `"colon"`) -> `resources/<sha256>.(png|webp)`. */
    val clockDigits: Map<String, String> = emptyMap(),
    /** Optional `#RRGGBB` / `#AARRGGBB` accent tint for AOD elements. */
    val accentColor: String? = null,
    /** Graphic container width/height in dp (96..360). */
    val imageSizeDp: Int = 240,
    /** Vertical anchor fraction (0.1..0.85) on the AOD screen. */
    val positionYFraction: Float = 0.42f,
    val showBattery: Boolean = true,
    val showDate: Boolean = true,
)

@Serializable
data class SystemClockWidgetSpec(
    /** Optional 4x2 widget background artwork (`resources/<sha256>.(png|jpg|webp)`). */
    val background: String? = null,
    /** Optional custom clock digit sprites (`"0".."9"` and `"colon"`) -> `resources/<sha256>.(png|webp)`. */
    val digitImages: Map<String, String> = emptyMap(),
    /** Fallback text color `#RRGGBB` / `#AARRGGBB` when digitImages are absent. */
    val textColor: String? = null,
    /** Optional accent color `#RRGGBB` / `#AARRGGBB` for date / border accents. */
    val accentColor: String? = null,
    /** Normalized horizontal center (0.05..0.95) of the clock digits within the 4x2 widget. */
    val clockCenterXFraction: Float = 0.27f,
    /** Normalized vertical center (0.1..0.9) of the clock digits within the 4x2 widget. */
    val clockCenterYFraction: Float = 0.49f,
    /** Normalized digit height relative to widget height (0.12..0.6). */
    val digitHeightFraction: Float = 0.26f,
    /** Optional short label/badge shown on the widget (max 32 chars). */
    val label: String? = null,
)

@Serializable
data class LockScreenClockSpec(
    /** Optional AOSP/plugin clock id; null keeps the user's current face. */
    val clockId: String? = null,
    /** Optional `#RRGGBB` seed color; null keeps the current clock color. */
    val seedColor: String? = null,
    /** Optional PenguinOS custom clock style index (0 = AOSP). */
    val style: Int? = null,
    /** Optional custom clock digit sprites (`"0".."9"` and `"colon"`) -> `resources/<sha256>.(png|webp)`. */
    val digitImages: Map<String, String> = emptyMap(),
    /** Optional decorative lockscreen accent sticker (`resources/<sha256>.(png|webp)`). */
    val accentImage: String? = null,
)

@Serializable
data class LockScreenWidgetsSpec(
    val enabled: Boolean = true,
    val gridColumns: Int = 4,
    val maxRows: Int = 2,
    val cellGapDp: Int = 4,
    val sidePaddingDp: Int = 14,
    val cornerRadiusDp: Int = 16,
    val maxHeightDp: Int = 220,
    /** Semantic alignment: `start`, `center` or `end`; the host maps it to layout gravity. */
    val alignment: String = "center",
)

/**
 * Declarative, programmable system motion & PixelMotionSuite primitives compiled from
 * `system/motion.json`. Every timing, spring, curve, recents dock geometry, ambient AOD
 * policy and splash layer rule can be overridden by a `.prism` theme pack while retaining
 * strict bounds validation and safe fallback to native behavior.
 */
@Serializable
data class MotionCurveSpec(
    /** One of `preset`, `cubic`, `piecewise`, `expression`. */
    val type: String = "preset",
    /** Preset name when `type == "preset"`. */
    val name: String = "a10_exaggerated",
    /** Cubic bezier control points (also segment 1 when `type == "piecewise"`). */
    val x1: Float = 0.2f,
    val y1: Float = 0f,
    val x2: Float = 0f,
    val y2: Float = 1f,
    /** Segment 2 control points and split point when `type == "piecewise"`. */
    val x3: Float = 0.2f,
    val y3: Float = 0.9f,
    val x4: Float = 0.5f,
    val y4: Float = 1f,
    val splitX: Float = 0.166666f,
    val splitY: Float = 0.4f,
    /** Prism MotionVm expression (`t` in 0..1) when `type == "expression"`. */
    val expression: String? = null,
)

@Serializable
data class OpeningZoneTimingSpec(
    val dxMs: Int = 250,
    val dyMs: Int = 450,
    val iconFadeDelayMs: Int = 25,
    val iconFadeMs: Int = 50,
)

@Serializable
data class SystemOpeningMotionSpec(
    val enabled: Boolean = true,
    val a10TotalMs: Int = 450,
    val fallbackDurationScale: Float = 1.27f,
    val lowerOrNearCenter: OpeningZoneTimingSpec = OpeningZoneTimingSpec(250, 450, 25, 50),
    val upper: OpeningZoneTimingSpec = OpeningZoneTimingSpec(360, 200, 25, 40),
    val scaleMs: Int = 450,
    val cropRadiusMs: Int = 375,
    val startAdvanceMs: Int = 16,
    val positionCurve: MotionCurveSpec = MotionCurveSpec(type = "cubic", x1 = 0.2f, y1 = 0f, x2 = 0f, y2 = 1f),
    val scaleCurve: MotionCurveSpec = MotionCurveSpec(type = "preset", name = "a10_exaggerated"),
    val cropCurve: MotionCurveSpec = MotionCurveSpec(type = "preset", name = "a10_exaggerated"),
)

@Serializable
data class IconLayerSpringSpec(
    val enabled: Boolean = true,
    val openingStiffness: Float = 180f,
    val openingDamping: Float = 0.65f,
    val landingStiffness: Float = 220f,
    val landingDamping: Float = 0.72f,
)

@Serializable
data class SystemHomeLandingMotionSpec(
    val enabled: Boolean = true,
    val stiffness: Float = 200f,
    val dampingRatio: Float = 0.8f,
    val settleDampingRatio: Float = 1.0f,
    val forceTopTracking: Boolean = true,
    val redirectFling: Boolean = true,
    val diagonalMinAngleDeg: Float = 15f,
    val iconLayerSpring: IconLayerSpringSpec = IconLayerSpringSpec(),
)

@Serializable
data class SystemWorkspaceShiftSpec(
    val enabled: Boolean = true,
    val dipDistanceDp: Float = 24f,
    val staggerMs: Int = 18,
    val durationMs: Int = 320,
    val curve: MotionCurveSpec = MotionCurveSpec(type = "cubic", x1 = 0.2f, y1 = 0f, x2 = 0f, y2 = 1f),
)

@Serializable
data class SystemPageRecoilSpec(
    val enabled: Boolean = true,
    val overshootTension: Float = 1.0f,
    val maxOvershootFraction: Float = 0.12f,
    val settleDurationMs: Int = 260,
)

@Serializable
data class SystemRecentsDockSpec(
    val enabled: Boolean = true,
    /** One of `auto` (portrait bottom / landscape right), `bottom`, `right`, `left`, `top`. */
    val edgeMode: String = "auto",
    val maxIcons: Int = 5,
    val iconSizeDp: Int = 52,
    val cornerRadiusDp: Int = 28,
    val entryOvershoot: Float = 1.2f,
    val entryCurve: MotionCurveSpec = MotionCurveSpec(type = "preset", name = "a10_overview_overshoot"),
    val fitTaskAboveShelf: Boolean = true,
    val cardScale: Float = 1.0f,
    val floatLaunchEnabled: Boolean = true,
    val useGlass: Boolean = true,
)

@Serializable
data class SystemAmbientAodSpec(
    val enabled: Boolean = false,
    /** Milliseconds before blanking to black Doze; 0 disables auto-blanking. */
    val timeoutMs: Int = 10_000,
    val scrimAlpha: Float = 0.8984375f,
    val brightnessFloor: Float = 0.025f,
    val pickupToAod: Boolean = true,
)

@Serializable
data class SystemSplashLayersSpec(
    val enabled: Boolean = true,
    /** One of `dominant`, `solid`, `custom`. */
    val backgroundMode: String = "dominant",
    val customBackgroundColor: String? = null,
    val foregroundScale: Float = 1.0f,
    val lifetimeMs: Int = 1200,
)

@Serializable
data class SystemFluidClockMotionSpec(
    /** Enables ColorOS-style continuous lockscreen-to-home clock unlock animation. */
    val enabled: Boolean = true,
    /** Enables FluidDigits variable-stretch digits when using the default lockscreen clock. */
    val useFluidDigits: Boolean = true,
    /** Fraction (0..1) of lockscreen-to-home travel that follows finger swipe before handoff. */
    val followHandFactor: Float = 0.24f,
    /** Spring response period in seconds (0.15..1.0) for the clock flight to home. */
    val clockResponse: Float = 0.42f,
    /** Spring damping ratio (0.5..1.0) for the clock flight to home. */
    val clockDamping: Float = 0.92f,
    /** Spring response period in seconds (0.15..1.0) for launcher icons scaling in. */
    val iconResponse: Float = 0.40f,
    /** Bounce amount (0..0.4) for launcher icons scaling in. */
    val iconBounce: Float = 0.06f,
    /** Unlock fraction (0.1..0.8) by which non-clock lockscreen elements finish fading out. */
    val fadeEnd: Float = 0.33f,
    /** FluidDigits stretch height for large lockscreen clock (50..1000). */
    val largeStretch: Float = 450f,
    /** FluidDigits stretch height for small lockscreen clock (1..500). */
    val smallStretch: Float = 80f,
    /** FluidDigits stretch height for landed home clock (50..1000). */
    val homeStretch: Float = 330f,
    /** Renders lockscreen clock digits through the Kyant0 glyph liquid-glass shader when glass.lock is on. */
    val glassDigits: Boolean = true,
)

@Serializable
data class SystemMotionSpec(
    /** Semantic preset hint: `pixel_a10`, `pixel_a11`, `stock`, `snappy`, `bouncy`, `custom`. */
    val preset: String = "pixel_a10",
    val opening: SystemOpeningMotionSpec = SystemOpeningMotionSpec(),
    val homeLanding: SystemHomeLandingMotionSpec = SystemHomeLandingMotionSpec(),
    val workspaceShift: SystemWorkspaceShiftSpec = SystemWorkspaceShiftSpec(),
    val pageRecoil: SystemPageRecoilSpec = SystemPageRecoilSpec(),
    val recentsDock: SystemRecentsDockSpec = SystemRecentsDockSpec(),
    val ambientAod: SystemAmbientAodSpec = SystemAmbientAodSpec(),
    val splashLayers: SystemSplashLayersSpec = SystemSplashLayersSpec(),
    val fluidClock: SystemFluidClockMotionSpec = SystemFluidClockMotionSpec(),
)


@Serializable
data class SystemQsTileSpec(
    val columns: Int = 4,
    val gapDp: Float = 12f,
    val cornerRadiusDp: Float = 20f,
    val activeColor: String? = null,
    val inactiveColor: String? = null,
    val borderColor: String? = null,
    val borderWidthDp: Float = 0f,
    val showLabels: Boolean = true,
)

@Serializable
data class SystemQsSurfaceSpec(
    val useRegionGlass: Boolean = false,
    val cardCornerRadiusDp: Float = 24f,
    val sliderCornerRadiusDp: Float = 24f,
    val backdropScrimColor: String? = null,
)

@Serializable
data class SystemQsMotionSpec(
    val pressScale: Float = 0.96f,
    val pressTiltDeg: Float = 0f,
    val cascadeMotion: Boolean = false,
)

@Serializable
data class SystemQsRenderEngineSpec(
    val mode: String = "stock",
    val regionGlassShader: String? = null,
    val cardSurfaceShader: String? = null,
    val edgeSweepShader: String? = null,
    val blurRadiusDp: Float = 26f,
    val refractionHeightDp: Float = 22f,
    val refractionAmountDp: Float = 44f,
    val chromaticAberration: Boolean = true,
    val depthEffect: Boolean = true,
    val directionalLight: Float = 0.42f,
    val saturation: Float = 1.24f,
    val tintAlpha: Float = 0.22f,
    val tintColor: String? = null,
    val useRealSceneGlass: Boolean = false,
)

@Serializable
data class SystemQsFooterSpec(
    val style: String = "stock",
    val showSettings: Boolean = true,
    val showPower: Boolean = true,
    val showEdit: Boolean = true,
    val showExpandToggle: Boolean = false,
)

@Serializable
data class SystemQsLockscreenCompatSpec(
    val disableGlassOnAod: Boolean = true,
    val disableGlassOnKeyguard: Boolean = false,
    val preserveKeyguardClock: Boolean = true,
    val preserveUdfpsLayer: Boolean = true,
    val zeroBlurOnDoze: Boolean = true,
)

@Serializable
data class SystemQsPanelSpec(
    val enabled: Boolean = true,
    val layoutMode: String = "stock",
    val qqsColumns: Int = 4,
    val tiles: SystemQsTileSpec = SystemQsTileSpec(),
    val surface: SystemQsSurfaceSpec = SystemQsSurfaceSpec(),
    val motion: SystemQsMotionSpec = SystemQsMotionSpec(),
    val renderEngine: SystemQsRenderEngineSpec = SystemQsRenderEngineSpec(),
    val footer: SystemQsFooterSpec = SystemQsFooterSpec(),
    val lockscreenCompat: SystemQsLockscreenCompatSpec = SystemQsLockscreenCompatSpec(),
)

@Serializable
data class SystemNotificationsSpec(
    val enabled: Boolean = true,
    val style: String = "stock",
    val cornerRadiusDp: Float? = null,
    val borderWidthDp: Float = 0f,
    val borderColor: String? = null,
    val accentStripeWidthDp: Float = 0f,
    val accentColor: String? = null,
    val cardAlphaScale: Float = 0.36f,
    val useRealSceneGlass: Boolean = false,
    val regionGlassShader: String? = null,
    val disableGlassOnAod: Boolean = true,
    val disableGlassOnKeyguard: Boolean = false,
)

internal object SystemCapabilities {
    const val FONT = "system.font.v1"
    const val ICONS = "system.icons.v1"
    const val AUDIO = "system.audio.v1"
    const val HAPTICS = "system.haptics.v1"
    const val QS_HEADER = "system.qs_header.v1"
    const val UDFPS = "system.udfps.v1"
    const val WALLPAPER = "system.wallpaper.v1"
    const val LOCKSCREEN = "system.lockscreen.v1"
    const val GLASS = "system.glass.v1"
    const val MOTION = "system.motion.v1"
    const val VOLUME_PANEL = "system.volume_panel.v1"
    const val POWER_MENU = "system.power_menu.v1"
    const val BATTERY_BAR = "system.battery_bar.v1"
    const val CUTOUT_RING = "system.cutout_ring.v1"
    const val DYNAMIC_BAR = "system.dynamic_bar.v1"
    const val BOOT_ANIMATION = "system.bootanimation.v1"
    const val AOD = "system.aod.v1"
    const val CLOCK_WIDGET = "system.clock_widget.v1"
    const val QS_PANEL = "system.qs_panel.v1"
    const val NOTIFICATIONS = "system.notifications.v1"
    const val CHOREOGRAPHY = "system.choreography.v1"

    val ALL = setOf(
        FONT, ICONS, AUDIO, HAPTICS, QS_HEADER, UDFPS, WALLPAPER, LOCKSCREEN, GLASS, MOTION,
        VOLUME_PANEL, POWER_MENU, BATTERY_BAR, CUTOUT_RING, DYNAMIC_BAR,
        BOOT_ANIMATION, AOD, CLOCK_WIDGET, QS_PANEL, NOTIFICATIONS, CHOREOGRAPHY,
    )

    val RESERVED = emptySet<String>()

    /** Human-readable warnings for reserved capabilities a pack declares. */
    fun reservedWarnings(capabilities: Set<String>): List<String> =
        RESERVED.filter { it in capabilities }.sorted().map { capability ->
            "$capability is reserved and has no system consumer yet"
        }
}

internal val SYSTEM_DOCUMENTS = setOf(
    "icons", "audio", "haptics", "qs_header", "udfps", "wallpaper", "lockscreen", "glass", "motion",
    "volume_panel", "power_menu", "battery_bar", "cutout_ring", "dynamic_bar",
    "bootanimation", "aod", "clock_widget", "qs_panel", "notifications", "choreography",
)

private val IMAGE_RESOURCE_PATH = Regex("resources/[0-9a-f]{64}\\.(png|jpg|webp)")
private val ICON_RESOURCE_PATH = Regex("resources/[0-9a-f]{64}\\.(png|webp)")
private val AUDIO_RESOURCE_PATH = Regex("resources/[0-9a-f]{64}\\.ogg")
private val ZIP_RESOURCE_PATH = Regex("resources/[0-9a-f]{64}\\.zip")
private val SHADER_RESOURCE_PATH = Regex("shaders/[a-z0-9_-]{1,48}\\.agsl")
private val SYSTEM_ICON_KEY = Regex("[a-zA-Z][a-zA-Z0-9_.]*/[a-zA-Z0-9_]+")
private val AUDIO_EFFECT_KEY = Regex("[a-z][a-z0-9_]{0,47}")
private val DAYLIGHT_SLOTS = setOf("morning", "afternoon", "evening", "night")
private val DIGIT_KEYS = setOf("0", "1", "2", "3", "4", "5", "6", "7", "8", "9", "colon")
private val HEX_COLOR = Regex("#[0-9a-fA-F]{6,8}")

internal fun compileSystemTheme(
    systemDocs: Map<String, kotlinx.serialization.json.JsonObject>,
    capabilities: Set<String>,
    resources: Map<String, ByteArray>,
): PrismSystemTheme {
    fun requireRes(path: String, pattern: Regex, kind: String) {
        require(pattern.matches(path)) { "Invalid $kind resource path: $path" }
        require(path in resources) { "Missing referenced $kind resource: $path" }
    }

    val icons = systemDocs["icons"]?.let { obj ->
        require(SystemCapabilities.ICONS in capabilities) { "system/icons.json requires capability ${SystemCapabilities.ICONS}" }
        PackJson.decodeStrict<SystemIconsSpec>(obj).also { spec ->
            require(spec.system.size <= 1024 && spec.launcher.size <= 1024) { "System icons count limit exceeded" }
            spec.system.forEach { (k, v) ->
                require(SYSTEM_ICON_KEY.matches(k)) { "Invalid system icon key: $k" }
                requireRes(v, ICON_RESOURCE_PATH, "icon")
            }
            spec.launcher.forEach { (k, v) ->
                require(PACKAGE_NAME.matches(k)) { "Invalid launcher package key: $k" }
                requireRes(v, ICON_RESOURCE_PATH, "launcher icon")
            }
            require(spec.iconScale.isFinite() && spec.iconScale in 0.6f..1.15f) { "iconScale out of range" }
            spec.iconFrame?.let { requireRes(it, ICON_RESOURCE_PATH, "iconFrame") }
            spec.iconBackgroundColor?.let { require(HEX_COLOR.matches(it)) { "Invalid iconBackgroundColor: $it" } }
        }
    }

    val audio = systemDocs["audio"]?.let { obj ->
        require(SystemCapabilities.AUDIO in capabilities) { "system/audio.json requires capability ${SystemCapabilities.AUDIO}" }
        PackJson.decodeStrict<SystemAudioSpec>(obj).also { spec ->
            listOfNotNull(
                spec.ringtone, spec.notification, spec.alarm,
                spec.lock, spec.unlock, spec.trusted,
                spec.charging, spec.wirelessCharging,
            ).forEach { requireRes(it, AUDIO_RESOURCE_PATH, "audio") }
            require(spec.effects.size <= 32) { "Too many audio effect mappings" }
            spec.effects.forEach { (k, v) ->
                require(AUDIO_EFFECT_KEY.matches(k)) { "Invalid audio effect key: $k" }
                requireRes(v, AUDIO_RESOURCE_PATH, "audio effect")
            }
        }
    }

    val haptics = systemDocs["haptics"]?.let { obj ->
        require(SystemCapabilities.HAPTICS in capabilities) { "system/haptics.json requires capability ${SystemCapabilities.HAPTICS}" }
        PackJson.decodeStrict<SystemHapticsSpec>(obj).also { spec ->
            require(spec.interactions.size <= 32) { "Too many haptic interaction mappings" }
            spec.interactions.forEach { (event, steps) ->
                require(AUDIO_EFFECT_KEY.matches(event)) { "Invalid haptic event key: $event" }
                require(steps.size in 1..16) { "Haptic composition for $event must have 1..16 steps" }
                steps.forEach { step ->
                    require(step.scale.isFinite() && step.scale in 0.05f..1f) { "Haptic scale out of range" }
                    require(step.delayMs in 0..1000) { "Haptic delay out of range" }
                }
            }
            fun validateWaveform(wf: HapticWaveformSpec?, label: String) {
                if (wf == null) return
                require(wf.timingsMs.size in 1..64) { "$label timings must have 1..64 entries" }
                require(wf.timingsMs.all { it in 0L..5000L }) { "$label timing out of range" }
                require(wf.amplitudes.isEmpty() || wf.amplitudes.size == wf.timingsMs.size) { "$label amplitudes length mismatch" }
                require(wf.amplitudes.all { it in 0..255 }) { "$label amplitude out of range" }
                require(wf.repeat in -1 until wf.timingsMs.size) { "$label repeat index out of range" }
            }
            validateWaveform(spec.ringtoneWaveform, "ringtoneWaveform")
            validateWaveform(spec.notificationWaveform, "notificationWaveform")
        }
    }

    val qsHeader = systemDocs["qs_header"]?.let { obj ->
        require(SystemCapabilities.QS_HEADER in capabilities) { "system/qs_header.json requires capability ${SystemCapabilities.QS_HEADER}" }
        PackJson.decodeStrict<SystemQsHeaderSpec>(obj).also { spec ->
            spec.image?.let { requireRes(it, IMAGE_RESOURCE_PATH, "qs_header image") }
            spec.daylight.forEach { (slot, path) ->
                require(slot in DAYLIGHT_SLOTS) { "Invalid daylight slot: $slot" }
                requireRes(path, IMAGE_RESOURCE_PATH, "qs_header daylight image")
            }
            require(spec.heightDp in 64..320) { "qs_header heightDp out of range" }
            require(spec.scrimAlpha.isFinite() && spec.scrimAlpha in 0f..0.9f) { "qs_header scrimAlpha out of range" }
            require(spec.blurRadiusDp.isFinite() && spec.blurRadiusDp in 0f..48f) { "qs_header blurRadiusDp out of range" }
        }
    }

    val udfps = systemDocs["udfps"]?.let { obj ->
        require(SystemCapabilities.UDFPS in capabilities) { "system/udfps.json requires capability ${SystemCapabilities.UDFPS}" }
        PackJson.decodeStrict<SystemUdfpsSpec>(obj).also { spec ->
            spec.icon?.let { requireRes(it, ICON_RESOURCE_PATH, "udfps icon") }
            require(spec.animationFrames.size <= 48) { "udfps animationFrames limit exceeded" }
            spec.animationFrames.forEach { requireRes(it, ICON_RESOURCE_PATH, "udfps frame") }
            require(spec.frameDurationMs in 16..250) { "udfps frameDurationMs out of range" }
            require(spec.sizeDp in 36..128) { "udfps sizeDp out of range" }
        }
    }

    val wallpaper = systemDocs["wallpaper"]?.let { obj ->
        require(SystemCapabilities.WALLPAPER in capabilities) { "system/wallpaper.json requires capability ${SystemCapabilities.WALLPAPER}" }
        PackJson.decodeStrict<SystemWallpaperSpec>(obj).also { spec ->
            spec.home?.let { requireRes(it, IMAGE_RESOURCE_PATH, "home wallpaper") }
            spec.lock?.let { requireRes(it, IMAGE_RESOURCE_PATH, "lock wallpaper") }
        }
    }

    val lockscreen = systemDocs["lockscreen"]?.let { obj ->
        require(SystemCapabilities.LOCKSCREEN in capabilities) {
            "system/lockscreen.json requires capability ${SystemCapabilities.LOCKSCREEN}"
        }
        PackJson.decodeStrict<SystemLockscreenSpec>(obj).also { spec ->
            val widgets = spec.widgets
            require(widgets.gridColumns in 2..6) { "lockscreen widgets gridColumns out of range" }
            require(widgets.maxRows in 1..4) { "lockscreen widgets maxRows out of range" }
            require(widgets.cellGapDp in 0..24) { "lockscreen widgets cellGapDp out of range" }
            require(widgets.sidePaddingDp in 0..48) { "lockscreen widgets sidePaddingDp out of range" }
            require(widgets.cornerRadiusDp in 0..48) { "lockscreen widgets cornerRadiusDp out of range" }
            require(widgets.maxHeightDp in 80..400) { "lockscreen widgets maxHeightDp out of range" }
            require(widgets.alignment in setOf("start", "center", "end")) {
                "lockscreen widgets alignment must be start, center or end"
            }
            spec.clock?.let { clock ->
                clock.clockId?.let { id ->
                    require(Regex("[a-z][a-z0-9._-]{0,63}").matches(id)) { "Invalid lock-screen clockId" }
                }
                clock.seedColor?.let { color(it) }
                clock.style?.let { require(it in 0..93) { "lock-screen clock style out of range" } }
                clock.digitImages.forEach { (digit, path) ->
                    require(digit in DIGIT_KEYS) { "Invalid lockscreen clock digit key: $digit" }
                    requireRes(path, ICON_RESOURCE_PATH, "lockscreen clock digit")
                }
                clock.accentImage?.let { requireRes(it, ICON_RESOURCE_PATH, "lockscreen accentImage") }
            }
        }
    }

    val glass = systemDocs["glass"]?.let { obj ->
        require(SystemCapabilities.GLASS in capabilities) {
            "system/glass.json requires capability ${SystemCapabilities.GLASS}"
        }
        PackJson.decodeStrict<SystemGlassSpec>(obj).also { spec ->
            require(spec.refraction.isFinite() && spec.refraction in 0f..1f) {
                "glass refraction out of range"
            }
            require(spec.refractionHeightDp.isFinite() && spec.refractionHeightDp in 4f..64f) {
                "glass refractionHeightDp out of range"
            }
            require(spec.depthEffect.isFinite() && spec.depthEffect in 0f..1f) {
                "glass depthEffect out of range"
            }
            require(spec.blurRadiusDp.isFinite() && spec.blurRadiusDp in 0f..48f) {
                "glass blurRadiusDp out of range"
            }
            require(spec.edgeHighlight.isFinite() && spec.edgeHighlight in 0f..1f) {
                "glass edgeHighlight out of range"
            }
            require(spec.chromatic.isFinite() && spec.chromatic in 0f..0.5f) {
                "glass chromatic out of range"
            }
            require(spec.saturation.isFinite() && spec.saturation in 0.5f..2f) {
                "glass saturation out of range"
            }
            require(spec.lightAngleDeg.isFinite() && spec.lightAngleDeg in 0f..360f) {
                "glass lightAngleDeg out of range"
            }
            require(spec.cornerRadiusDp.isFinite() && spec.cornerRadiusDp in 0f..48f) {
                "glass cornerRadiusDp out of range"
            }
            spec.tint?.let {
                require(Regex("#[0-9a-fA-F]{6,8}").matches(it)) { "Invalid glass tint: $it" }
            }
        }
    }

    val motion = systemDocs["motion"]?.let { obj ->
        require(SystemCapabilities.MOTION in capabilities) {
            "system/motion.json requires capability ${SystemCapabilities.MOTION}"
        }
        PackJson.decodeStrict<SystemMotionSpec>(obj).also { spec ->
            validateMotionSpec(spec)
        }
    }

    val volumePanel = systemDocs["volume_panel"]?.let { obj ->
        require(SystemCapabilities.VOLUME_PANEL in capabilities) {
            "system/volume_panel.json requires capability ${SystemCapabilities.VOLUME_PANEL}"
        }
        PackJson.decodeStrict<SystemVolumePanelSpec>(obj).also { spec ->
            require(spec.style in 0..4) { "volumePanel.style out of range" }
            require(spec.timeoutMs == 0 || spec.timeoutMs in 1500..10_000) { "volumePanel.timeoutMs out of range" }
            require(spec.cornerRadiusDp == 0 || spec.cornerRadiusDp in 4..36) { "volumePanel.cornerRadiusDp out of range" }
            spec.activeColor?.let { require(HEX_COLOR.matches(it)) { "Invalid volumePanel.activeColor: $it" } }
            spec.inactiveColor?.let { require(HEX_COLOR.matches(it)) { "Invalid volumePanel.inactiveColor: $it" } }
        }
    }

    val powerMenu = systemDocs["power_menu"]?.let { obj ->
        require(SystemCapabilities.POWER_MENU in capabilities) {
            "system/power_menu.json requires capability ${SystemCapabilities.POWER_MENU}"
        }
        PackJson.decodeStrict<SystemPowerMenuSpec>(obj).also { spec ->
            require(spec.visualStyle in 0..2) { "powerMenu.visualStyle out of range" }
            require(spec.columns in 2..6) { "powerMenu.columns out of range" }
            require(spec.cornerRadiusDp in 0..48) { "powerMenu.cornerRadiusDp out of range" }
            require(spec.dimAlpha.isFinite() && spec.dimAlpha in 0f..0.9f) { "powerMenu.dimAlpha out of range" }
            spec.accentColor?.let { require(HEX_COLOR.matches(it)) { "Invalid powerMenu.accentColor: $it" } }
        }
    }

    val batteryBar = systemDocs["battery_bar"]?.let { obj ->
        require(SystemCapabilities.BATTERY_BAR in capabilities) {
            "system/battery_bar.json requires capability ${SystemCapabilities.BATTERY_BAR}"
        }
        PackJson.decodeStrict<SystemBatteryBarSpec>(obj).also { spec ->
            spec.thicknessDp?.let { require(it in 1..12) { "batteryBar.thicknessDp out of range" } }
            spec.style?.let { require(it in 0..2) { "batteryBar.style out of range" } }
            listOfNotNull(spec.color, spec.chargingColor, spec.lowColor, spec.highColor).forEach {
                require(HEX_COLOR.matches(it)) { "Invalid batteryBar color: $it" }
            }
        }
    }

    val cutoutRing = systemDocs["cutout_ring"]?.let { obj ->
        require(SystemCapabilities.CUTOUT_RING in capabilities) {
            "system/cutout_ring.json requires capability ${SystemCapabilities.CUTOUT_RING}"
        }
        PackJson.decodeStrict<SystemCutoutRingSpec>(obj).also { spec ->
            spec.colorMode?.let { require(it in 0..3) { "cutoutRing.colorMode out of range" } }
            spec.opacity?.let { require(it in 0..255) { "cutoutRing.opacity out of range" } }
            spec.strokeWidthDp10?.let { require(it in 5..80) { "cutoutRing.strokeWidthDp10 out of range" } }
            spec.glowRadiusDp10?.let { require(it in 0..120) { "cutoutRing.glowRadiusDp10 out of range" } }
            spec.ringColor?.let { require(HEX_COLOR.matches(it)) { "Invalid cutoutRing.ringColor: $it" } }
            spec.bgRingColor?.let { require(HEX_COLOR.matches(it)) { "Invalid cutoutRing.bgRingColor: $it" } }
        }
    }

    val dynamicBar = systemDocs["dynamic_bar"]?.let { obj ->
        require(SystemCapabilities.DYNAMIC_BAR in capabilities) {
            "system/dynamic_bar.json requires capability ${SystemCapabilities.DYNAMIC_BAR}"
        }
        PackJson.decodeStrict<SystemDynamicBarSpec>(obj).also { spec ->
            spec.cardStyle?.let { require(it in 0..3) { "dynamicBar.cardStyle out of range" } }
            spec.accentColor?.let { require(HEX_COLOR.matches(it)) { "Invalid dynamicBar.accentColor: $it" } }
        }
    }

    val bootAnimation = systemDocs["bootanimation"]?.let { obj ->
        require(SystemCapabilities.BOOT_ANIMATION in capabilities) {
            "system/bootanimation.json requires capability ${SystemCapabilities.BOOT_ANIMATION}"
        }
        PackJson.decodeStrict<SystemBootAnimationSpec>(obj).also { spec ->
            spec.archive?.let { requireRes(it, ZIP_RESOURCE_PATH, "bootanimation archive") }
        }
    }

    val aod = systemDocs["aod"]?.let { obj ->
        require(SystemCapabilities.AOD in capabilities) {
            "system/aod.json requires capability ${SystemCapabilities.AOD}"
        }
        PackJson.decodeStrict<SystemAodSpec>(obj).also { spec ->
            spec.image?.let { requireRes(it, IMAGE_RESOURCE_PATH, "aod image") }
            require(spec.animationFrames.size <= 60) { "aod animationFrames limit exceeded" }
            spec.animationFrames.forEach { requireRes(it, IMAGE_RESOURCE_PATH, "aod frame") }
            require(spec.frameDurationMs in 24..500) { "aod frameDurationMs out of range" }
            spec.clockDigits.forEach { (digit, path) ->
                require(digit in DIGIT_KEYS) { "Invalid aod clock digit key: $digit" }
                requireRes(path, ICON_RESOURCE_PATH, "aod clock digit")
            }
            spec.accentColor?.let { require(HEX_COLOR.matches(it)) { "Invalid aod.accentColor: $it" } }
            require(spec.imageSizeDp in 96..360) { "aod.imageSizeDp out of range" }
            require(spec.positionYFraction.isFinite() && spec.positionYFraction in 0.1f..0.85f) {
                "aod.positionYFraction out of range"
            }
        }
    }

    val clockWidget = systemDocs["clock_widget"]?.let { obj ->
        require(SystemCapabilities.CLOCK_WIDGET in capabilities) {
            "system/clock_widget.json requires capability ${SystemCapabilities.CLOCK_WIDGET}"
        }
        PackJson.decodeStrict<SystemClockWidgetSpec>(obj).also { spec ->
            spec.background?.let { requireRes(it, IMAGE_RESOURCE_PATH, "clock_widget background") }
            spec.digitImages.forEach { (digit, path) ->
                require(digit in DIGIT_KEYS) { "Invalid clock_widget digit key: $digit" }
                requireRes(path, ICON_RESOURCE_PATH, "clock_widget digit")
            }
            spec.textColor?.let { require(HEX_COLOR.matches(it)) { "Invalid clock_widget.textColor: $it" } }
            spec.accentColor?.let { require(HEX_COLOR.matches(it)) { "Invalid clock_widget.accentColor: $it" } }
            require(spec.clockCenterXFraction.isFinite() && spec.clockCenterXFraction in 0.05f..0.95f) {
                "clock_widget.clockCenterXFraction out of range"
            }
            require(spec.clockCenterYFraction.isFinite() && spec.clockCenterYFraction in 0.1f..0.9f) {
                "clock_widget.clockCenterYFraction out of range"
            }
            require(spec.digitHeightFraction.isFinite() && spec.digitHeightFraction in 0.12f..0.6f) {
                "clock_widget.digitHeightFraction out of range"
            }
            spec.label?.let { require(it.length <= 32) { "clock_widget.label too long" } }
        }
    }

    val qsPanel = systemDocs["qs_panel"]?.let { obj ->
        require(SystemCapabilities.QS_PANEL in capabilities) {
            "system/qs_panel.json requires capability ${SystemCapabilities.QS_PANEL}"
        }
        PackJson.decodeStrict<SystemQsPanelSpec>(obj).also { spec ->
            require(spec.qqsColumns in 2..6) { "qs_panel.qqsColumns out of range" }
            require(spec.tiles.columns in 2..6) { "qs_panel.tiles.columns out of range" }
            require(spec.tiles.gapDp.isFinite() && spec.tiles.gapDp in 0f..32f) { "qs_panel.tiles.gapDp out of range" }
            require(spec.tiles.cornerRadiusDp.isFinite() && spec.tiles.cornerRadiusDp in 0f..48f) {
                "qs_panel.tiles.cornerRadiusDp out of range"
            }
            require(spec.tiles.borderWidthDp.isFinite() && spec.tiles.borderWidthDp in 0f..4f) {
                "qs_panel.tiles.borderWidthDp out of range"
            }
            listOfNotNull(
                spec.tiles.activeColor,
                spec.tiles.inactiveColor,
                spec.tiles.borderColor,
                spec.surface.backdropScrimColor,
                spec.renderEngine.tintColor,
            ).forEach { require(HEX_COLOR.matches(it)) { "Invalid qs_panel color: $it" } }
            require(spec.surface.cardCornerRadiusDp.isFinite() && spec.surface.cardCornerRadiusDp in 0f..48f) {
                "qs_panel.surface.cardCornerRadiusDp out of range"
            }
            require(spec.surface.sliderCornerRadiusDp.isFinite() && spec.surface.sliderCornerRadiusDp in 0f..48f) {
                "qs_panel.surface.sliderCornerRadiusDp out of range"
            }
            require(spec.motion.pressScale.isFinite() && spec.motion.pressScale in 0.85f..1f) {
                "qs_panel.motion.pressScale out of range"
            }
            require(spec.motion.pressTiltDeg.isFinite() && spec.motion.pressTiltDeg in 0f..12f) {
                "qs_panel.motion.pressTiltDeg out of range"
            }
            require(spec.renderEngine.blurRadiusDp.isFinite() && spec.renderEngine.blurRadiusDp in 0f..64f) {
                "qs_panel.renderEngine.blurRadiusDp out of range"
            }
            require(spec.renderEngine.refractionHeightDp.isFinite() && spec.renderEngine.refractionHeightDp in 0f..64f) {
                "qs_panel.renderEngine.refractionHeightDp out of range"
            }
            require(spec.renderEngine.refractionAmountDp.isFinite() && spec.renderEngine.refractionAmountDp in 0f..128f) {
                "qs_panel.renderEngine.refractionAmountDp out of range"
            }
            require(spec.renderEngine.directionalLight.isFinite() && spec.renderEngine.directionalLight in 0f..1f) {
                "qs_panel.renderEngine.directionalLight out of range"
            }
            require(spec.renderEngine.saturation.isFinite() && spec.renderEngine.saturation in 0.5f..2.5f) {
                "qs_panel.renderEngine.saturation out of range"
            }
            require(spec.renderEngine.tintAlpha.isFinite() && spec.renderEngine.tintAlpha in 0f..1f) {
                "qs_panel.renderEngine.tintAlpha out of range"
            }
            listOfNotNull(
                spec.renderEngine.regionGlassShader,
                spec.renderEngine.cardSurfaceShader,
                spec.renderEngine.edgeSweepShader,
            ).forEach { requireRes(it, SHADER_RESOURCE_PATH, "qs_panel shader") }
        }
    }

    val notifications = systemDocs["notifications"]?.let { obj ->
        require(SystemCapabilities.NOTIFICATIONS in capabilities) {
            "system/notifications.json requires capability ${SystemCapabilities.NOTIFICATIONS}"
        }
        PackJson.decodeStrict<SystemNotificationsSpec>(obj).also { spec ->
            spec.cornerRadiusDp?.let {
                require(it.isFinite() && it in 0f..48f) { "notifications.cornerRadiusDp out of range" }
            }
            require(spec.borderWidthDp.isFinite() && spec.borderWidthDp in 0f..4f) {
                "notifications.borderWidthDp out of range"
            }
            require(spec.accentStripeWidthDp.isFinite() && spec.accentStripeWidthDp in 0f..8f) {
                "notifications.accentStripeWidthDp out of range"
            }
            require(spec.cardAlphaScale.isFinite() && spec.cardAlphaScale in 0.05f..1f) {
                "notifications.cardAlphaScale out of range"
            }
            listOfNotNull(spec.borderColor, spec.accentColor).forEach {
                require(HEX_COLOR.matches(it)) { "Invalid notifications color: $it" }
            }
            spec.regionGlassShader?.let { requireRes(it, SHADER_RESOURCE_PATH, "notifications shader") }
        }
    }

    val choreography = systemDocs["choreography"]?.let { obj ->
        require(SystemCapabilities.CHOREOGRAPHY in capabilities) {
            "system/choreography.json requires capability ${SystemCapabilities.CHOREOGRAPHY}"
        }
        PackJson.decodeStrict<ChoreographyContract>(obj).compile(resources)
    }

    return PrismSystemTheme(
        icons = icons,
        audio = audio,
        haptics = haptics,
        qsHeader = qsHeader,
        udfps = udfps,
        wallpaper = wallpaper,
        lockscreen = lockscreen,
        glass = glass,
        motion = motion,
        volumePanel = volumePanel,
        powerMenu = powerMenu,
        batteryBar = batteryBar,
        cutoutRing = cutoutRing,
        dynamicBar = dynamicBar,
        bootAnimation = bootAnimation,
        aod = aod,
        clockWidget = clockWidget,
        qsPanel = qsPanel,
        notifications = notifications,
        choreography = choreography,
    )
}

private val MOTION_PRESETS = setOf("pixel_a10", "pixel_a11", "stock", "snappy", "bouncy", "custom")
private val CURVE_TYPES = setOf("preset", "cubic", "piecewise", "expression")
private val CURVE_PRESETS = setOf(
    "stock", "linear", "a10_exaggerated", "a11_exaggerated",
    "a11_aggressive", "a10_overview_overshoot", "snappy", "bouncy",
)
private val DOCK_EDGE_MODES = setOf("auto", "bottom", "right", "left", "top")
private val SPLASH_BG_MODES = setOf("dominant", "solid", "custom")

private fun validateMotionCurve(curve: MotionCurveSpec, label: String) {
    require(curve.type in CURVE_TYPES) { "$label invalid curve type: ${curve.type}" }
    when (curve.type) {
        "preset" -> require(curve.name in CURVE_PRESETS) { "$label unknown curve preset: ${curve.name}" }
        "cubic" -> {
            require(curve.x1.isFinite() && curve.x1 in 0f..1f) { "$label x1 out of range" }
            require(curve.x2.isFinite() && curve.x2 in 0f..1f) { "$label x2 out of range" }
            require(curve.y1.isFinite() && curve.y1 in -2f..3f) { "$label y1 out of range" }
            require(curve.y2.isFinite() && curve.y2 in -2f..3f) { "$label y2 out of range" }
        }
        "piecewise" -> {
            require(curve.x1.isFinite() && curve.x1 in 0f..1f) { "$label x1 out of range" }
            require(curve.x2.isFinite() && curve.x2 in 0f..1f) { "$label x2 out of range" }
            require(curve.x3.isFinite() && curve.x3 in 0f..1f) { "$label x3 out of range" }
            require(curve.x4.isFinite() && curve.x4 in 0f..1f) { "$label x4 out of range" }
            require(curve.y1.isFinite() && curve.y1 in -2f..3f) { "$label y1 out of range" }
            require(curve.y2.isFinite() && curve.y2 in -2f..3f) { "$label y2 out of range" }
            require(curve.y3.isFinite() && curve.y3 in -2f..3f) { "$label y3 out of range" }
            require(curve.y4.isFinite() && curve.y4 in -2f..3f) { "$label y4 out of range" }
            require(curve.splitX.isFinite() && curve.splitX in 0.05f..0.95f) { "$label splitX out of range" }
            require(curve.splitY.isFinite() && curve.splitY in 0f..1f) { "$label splitY out of range" }
        }
        "expression" -> {
            val expr = requireNotNull(curve.expression?.takeIf { it.isNotBlank() }) {
                "$label expression curve requires non-blank expression"
            }
            // Compile with Prism MotionVm at pack validation time so broken expressions fail early.
            MotionProgram.compile(expr)
        }
    }
}

private fun validateMotionSpec(spec: SystemMotionSpec) {
    require(spec.preset in MOTION_PRESETS) { "Invalid motion preset: ${spec.preset}" }
    val op = spec.opening
    require(op.a10TotalMs in 80..1200) { "opening.a10TotalMs out of range" }
    require(op.fallbackDurationScale.isFinite() && op.fallbackDurationScale in 0.4f..2.5f) {
        "opening.fallbackDurationScale out of range"
    }
    require(op.scaleMs in 80..1200) { "opening.scaleMs out of range" }
    require(op.cropRadiusMs in 80..1200) { "opening.cropRadiusMs out of range" }
    require(op.startAdvanceMs in 0..64) { "opening.startAdvanceMs out of range" }
    listOf("lowerOrNearCenter" to op.lowerOrNearCenter, "upper" to op.upper).forEach { (name, z) ->
        require(z.dxMs in 50..1200) { "opening.$name.dxMs out of range" }
        require(z.dyMs in 50..1200) { "opening.$name.dyMs out of range" }
        require(z.iconFadeDelayMs in 0..300) { "opening.$name.iconFadeDelayMs out of range" }
        require(z.iconFadeMs in 16..400) { "opening.$name.iconFadeMs out of range" }
    }
    validateMotionCurve(op.positionCurve, "opening.positionCurve")
    validateMotionCurve(op.scaleCurve, "opening.scaleCurve")
    validateMotionCurve(op.cropCurve, "opening.cropCurve")

    val hl = spec.homeLanding
    require(hl.stiffness.isFinite() && hl.stiffness in 50f..2000f) { "homeLanding.stiffness out of range" }
    require(hl.dampingRatio.isFinite() && hl.dampingRatio in 0.2f..2f) { "homeLanding.dampingRatio out of range" }
    require(hl.settleDampingRatio.isFinite() && hl.settleDampingRatio in 0.2f..2f) {
        "homeLanding.settleDampingRatio out of range"
    }
    require(hl.diagonalMinAngleDeg.isFinite() && hl.diagonalMinAngleDeg in 5f..60f) {
        "homeLanding.diagonalMinAngleDeg out of range"
    }
    val layer = hl.iconLayerSpring
    require(layer.openingStiffness.isFinite() && layer.openingStiffness in 50f..2000f) {
        "homeLanding.iconLayerSpring.openingStiffness out of range"
    }
    require(layer.openingDamping.isFinite() && layer.openingDamping in 0.2f..2f) {
        "homeLanding.iconLayerSpring.openingDamping out of range"
    }
    require(layer.landingStiffness.isFinite() && layer.landingStiffness in 50f..2000f) {
        "homeLanding.iconLayerSpring.landingStiffness out of range"
    }
    require(layer.landingDamping.isFinite() && layer.landingDamping in 0.2f..2f) {
        "homeLanding.iconLayerSpring.landingDamping out of range"
    }

    val ws = spec.workspaceShift
    require(ws.dipDistanceDp.isFinite() && ws.dipDistanceDp in 0f..96f) { "workspaceShift.dipDistanceDp out of range" }
    require(ws.staggerMs in 0..120) { "workspaceShift.staggerMs out of range" }
    require(ws.durationMs in 80..1000) { "workspaceShift.durationMs out of range" }
    validateMotionCurve(ws.curve, "workspaceShift.curve")

    val pr = spec.pageRecoil
    require(pr.overshootTension.isFinite() && pr.overshootTension in 0f..3f) { "pageRecoil.overshootTension out of range" }
    require(pr.maxOvershootFraction.isFinite() && pr.maxOvershootFraction in 0f..0.35f) {
        "pageRecoil.maxOvershootFraction out of range"
    }
    require(pr.settleDurationMs in 80..800) { "pageRecoil.settleDurationMs out of range" }

    val rd = spec.recentsDock
    require(rd.edgeMode in DOCK_EDGE_MODES) { "recentsDock.edgeMode invalid: ${rd.edgeMode}" }
    require(rd.maxIcons in 3..8) { "recentsDock.maxIcons out of range" }
    require(rd.iconSizeDp in 36..72) { "recentsDock.iconSizeDp out of range" }
    require(rd.cornerRadiusDp in 0..48) { "recentsDock.cornerRadiusDp out of range" }
    require(rd.entryOvershoot.isFinite() && rd.entryOvershoot in 0f..3f) { "recentsDock.entryOvershoot out of range" }
    require(rd.cardScale.isFinite() && rd.cardScale in 0.7f..1.15f) { "recentsDock.cardScale out of range" }
    validateMotionCurve(rd.entryCurve, "recentsDock.entryCurve")

    val aod = spec.ambientAod
    require(aod.timeoutMs == 0 || aod.timeoutMs in 3000..60_000) { "ambientAod.timeoutMs out of range" }
    require(aod.scrimAlpha.isFinite() && aod.scrimAlpha in 0f..1f) { "ambientAod.scrimAlpha out of range" }
    require(aod.brightnessFloor.isFinite() && aod.brightnessFloor in 0f..0.15f) {
        "ambientAod.brightnessFloor out of range"
    }

    val sp = spec.splashLayers
    require(sp.backgroundMode in SPLASH_BG_MODES) { "splashLayers.backgroundMode invalid: ${sp.backgroundMode}" }
    sp.customBackgroundColor?.let {
        require(Regex("#[0-9a-fA-F]{6,8}").matches(it)) { "Invalid splashLayers.customBackgroundColor: $it" }
    }
    require(sp.foregroundScale.isFinite() && sp.foregroundScale in 0.5f..1.5f) {
        "splashLayers.foregroundScale out of range"
    }
    require(sp.lifetimeMs in 200..5000) { "splashLayers.lifetimeMs out of range" }
}
