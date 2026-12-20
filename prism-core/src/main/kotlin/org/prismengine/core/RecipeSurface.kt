// SPDX-License-Identifier: Apache-2.0
package org.prismengine.core

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.launch
import org.prismengine.core.choreography.ChoreographyRecipe
import org.prismengine.core.choreography.ChoreographyRole
import org.prismengine.core.choreography.LocalPrismChoreographer
import org.prismengine.core.choreography.LocalPrismChoreographyRecipe
import org.prismengine.core.choreography.PrismChoreographyHost
import org.prismengine.core.choreography.prismChoreographyElement

/** Exposes the active [PrismAppearance] tokens to [PrismNode.Custom] descendants inside [PrismHost]. */
val LocalPrismAppearance = staticCompositionLocalOf { BaselineMd3eArchetype.appearance }

/** Exposes the active [LayoutRecipe] to [PrismNode.Custom] descendants inside [PrismHost]. */
val LocalPrismRecipe = staticCompositionLocalOf { BaselineMd3eArchetype.recipe }

@Composable
fun resolvePrismColorScheme(
    appearance: PrismAppearance,
    dark: Boolean = isSystemInDarkTheme(),
    hostColorScheme: ColorScheme? = null,
    followHostColors: Boolean = true,
): ColorScheme {
    val context = LocalContext.current
    // Monet: the platform's wallpaper palette. Read once per context/mode; Studio recreates the
    // activity when the wallpaper changes so this stays in sync with the system.
    val monet = remember(context, dark) { PrismMd3eTheme.dynamic(context, dark) }
    val wallpaperSeed = remember(context) { PrismMd3eTheme.wallpaperSeed(context) }
    // A host scheme is only adopted when it actually matches the requested light/dark mode, so a
    // host that forgot to re-theme on uiMode change cannot leak a light palette into dark mode.
    val host = hostColorScheme?.takeIf { followHostColors && it.matchesMode(dark) }
    val base = remember(appearance.palette, appearance.seed, dark, monet, host, wallpaperSeed) {
        when (appearance.palette) {
            // Official Material You: system Monet palette, then wallpaper seed, then baseline.
            PaletteMode.Dynamic -> host ?: monet ?: PrismMd3eTheme.seed(
                seed = wallpaperSeed ?: PrismMd3eTheme.BASELINE_SEED,
                dark = dark,
            )
            // The untouched Compose Material 3 Expressive token palette.
            PaletteMode.Baseline -> PrismMd3eTheme.baseline(dark)
            // Official Material Color Utilities tonal-spot scheme from the pack seed.
            PaletteMode.Seed -> PrismMd3eTheme.seed(appearance.seed, dark)
            PaletteMode.Oled -> PrismMd3eTheme.seed(appearance.seed, dark, amoled = dark)
            PaletteMode.Exact -> PrismMd3eTheme.seed(appearance.seed, dark, amoled = dark, exact = true)
        }
    }
    // Sparse per-pack role overrides always win, independently for light and dark role sets.
    // Derive the full 48-role surface container ladder from explicit surface/background overrides
    // so GroupedCards and floating capsules stay coherent with custom palettes.
    val roles = if (dark) appearance.darkRoles else appearance.roles
    return remember(base, roles, dark) {
        if (!roles.isExplicit()) {
            base
        } else {
            val primary = roles.primary?.let(::Color) ?: base.primary
            val onPrimary = roles.onPrimary?.let(::Color) ?: base.onPrimary
            val background = roles.background?.let(::Color) ?: base.background
            val onBackground = roles.onBackground?.let(::Color) ?: base.onBackground
            val surface = roles.surface?.let(::Color) ?: base.surface
            val onSurface = roles.onSurface?.let(::Color) ?: base.onSurface
            val surfaceVariant = roles.surfaceVariant?.let(::Color) ?: base.surfaceVariant
            val onSurfaceVariant = roles.onSurfaceVariant?.let(::Color) ?: base.onSurfaceVariant
            val deriveSurfaces = roles.surface != null || roles.background != null
            val surfaceLowest = if (deriveSurfaces) {
                if (dark) lerp(background, Color.Black, 0.25f) else lerp(surface, Color.White, 0.65f)
            } else base.surfaceContainerLowest
            val surfaceLow = if (deriveSurfaces) {
                lerp(background, surface, 0.35f)
            } else base.surfaceContainerLow
            val surfaceContainer = if (deriveSurfaces) {
                lerp(background, surfaceVariant, if (dark) 0.28f else 0.30f)
            } else base.surfaceContainer
            val surfaceHigh = if (deriveSurfaces) {
                lerp(surface, surfaceVariant, if (dark) 0.45f else 0.48f)
            } else base.surfaceContainerHigh
            val surfaceHighest = if (deriveSurfaces) {
                lerp(surface, surfaceVariant, if (dark) 0.72f else 0.75f)
            } else base.surfaceContainerHighest
            val surfaceBright = if (deriveSurfaces) {
                if (dark) lerp(surface, surfaceVariant, 0.55f) else lerp(surface, Color.White, 0.50f)
            } else base.surfaceBright
            val surfaceDim = if (deriveSurfaces) {
                if (dark) background else lerp(background, surfaceVariant, 0.45f)
            } else base.surfaceDim
            base.copy(
                primary = primary,
                onPrimary = onPrimary,
                background = background,
                onBackground = onBackground,
                surface = surface,
                onSurface = onSurface,
                surfaceVariant = surfaceVariant,
                onSurfaceVariant = onSurfaceVariant,
                surfaceTint = primary,
                surfaceBright = surfaceBright,
                surfaceDim = surfaceDim,
                surfaceContainerLowest = surfaceLowest,
                surfaceContainerLow = surfaceLow,
                surfaceContainer = surfaceContainer,
                surfaceContainerHigh = surfaceHigh,
                surfaceContainerHighest = surfaceHighest,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PrismRecipeSurface(
    shell: PrismShell,
    recipe: LayoutRecipe,
    appearance: PrismAppearance,
    modifier: Modifier = Modifier,
    effects: RecipeEffects = ExpressiveEffects,
    resourceLoader: ((String) -> ByteArray?)? = null,
    choreography: ChoreographyRecipe? = null,
) {
    val colors = resolvePrismColorScheme(appearance)
    // A host may pass the theme loader explicitly or provide it once through
    // LocalPrismResourceLoader (PrismHost does this). Pack fonts and pack icon fonts both need it.
    val ambientLoader = LocalPrismResourceLoader.current
    val loader: (String) -> ByteArray? = resourceLoader ?: ambientLoader
    val activeChoreography = choreography ?: LocalPrismChoreographyRecipe.current
    val bodyFont = remember(appearance.font, loader) {
        resolvePrismFontFamily(appearance.font, loader)
    }
    val displayFont = remember(appearance.displayFont, loader) {
        resolvePrismFontFamily(appearance.displayFont, loader)
    }
    val iconFont = remember(appearance.iconFont, loader) {
        resolvePrismFontFamily(appearance.iconFont, loader)
    }
    val iconSpec = remember(iconFont, appearance.iconMap) {
        PrismIconSpec(iconFont, appearance.iconMap)
    }
    val typography = remember(bodyFont, displayFont) {
        applyPrismFonts(PrismMd3eTypography, bodyFont, displayFont)
    }
    PrismTheme(colorScheme = colors, typography = typography) {
        CompositionLocalProvider(
            LocalPrismIconSpec provides iconSpec,
            LocalPrismAppearance provides appearance,
            LocalPrismRecipe provides recipe,
        ) {
            val holder = rememberSaveableStateHolder()
            Surface(modifier.fillMaxSize(), color = colors.background, contentColor = colors.onBackground) {
                PrismChoreographyHost(
                    recipe = activeChoreography,
                    resourceLoader = loader,
                ) {
                    if (shell.sections.isNotEmpty()) {
                        val selected = shell.sections.indexOfFirst { it.id == shell.selectedSection }.coerceAtLeast(0)
                        when (recipe.shell) {
                            ShellTopology.BottomBar, ShellTopology.FloatingCapsule ->
                                StandardShell(shell, selected, recipe, appearance, loader) { section, padding ->
                                    holder.SaveableStateProvider(section.id) {
                                        RenderSection(section, recipe, appearance, effects, Modifier.fillMaxSize(), padding = padding, resourceLoader = loader)
                                    }
                                }
                            ShellTopology.PanoramaPivot -> PanoramaShell(shell, selected, appearance) { page, mod, offset ->
                                val section = shell.sections[page]
                                RenderSection(section, recipe, appearance, effects, mod, offset, resourceLoader = loader)
                            }
                        }
                    }
                    SemanticOverlay(shell.overlay, recipe, appearance)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StandardShell(
    shell: PrismShell, selected: Int, recipe: LayoutRecipe, appearance: PrismAppearance,
    resourceLoader: (String) -> ByteArray? = { null },
    content: @Composable (PrismSection, PaddingValues) -> Unit,
) {
    val sections = shell.sections
    val count = sections.size
    val pager = rememberPagerState(initialPage = selected.coerceIn(0, (count - 1).coerceAtLeast(0))) { count }
    val scope = rememberCoroutineScope()
    val currentShell by rememberUpdatedState(shell)
    val choreographer = LocalPrismChoreographer.current
    var lastObservedIndex by remember { mutableIntStateOf(selected.coerceIn(0, (count - 1).coerceAtLeast(0))) }

    LaunchedEffect(pager, count) {
        snapshotFlow { pager.settledPage }.collect { page ->
            val target = currentShell.sections.getOrNull(page) ?: return@collect
            if (currentShell.selectedSection != target.id) {
                currentShell.onSelectSection(target.id)
            }
        }
    }
    LaunchedEffect(selected, count) {
        val target = selected.coerceIn(0, (count - 1).coerceAtLeast(0))
        if (target != lastObservedIndex) {
            val fromSection = sections.getOrNull(lastObservedIndex)
            val toSection = sections.getOrNull(target)
            val dir = if (target >= lastObservedIndex) 1 else -1
            lastObservedIndex = target
            if (fromSection != null && toSection != null) {
                choreographer?.beginTransition(scope, fromSection.id, toSection.id, dir)
            }
        }
        if (pager.currentPage != target) {
            pager.animateScrollToPage(target)
        }
    }

    val activeIndex = pager.currentPage.coerceIn(0, (count - 1).coerceAtLeast(0))
    val section = sections[activeIndex]
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val pageBackground = if (recipe.collection == CollectionTopology.GroupedCards) {
        MaterialTheme.colorScheme.surfaceContainer
    } else {
        MaterialTheme.colorScheme.background
    }
    val useFloatingCapsule = count > 1 && recipe.shell == ShellTopology.FloatingCapsule
    val useDockedBar = count > 1 && recipe.shell == ShellTopology.BottomBar
    val layoutDir = LocalLayoutDirection.current
    val density = LocalDensity.current
    var capsuleOuterHeightPx by remember { mutableIntStateOf(0) }
    val navBottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.nestedScroll(scroll.nestedScrollConnection).imePadding(),
            containerColor = pageBackground,
            topBar = {
                LargeTopAppBar(
                    title = {
                        Text(
                            appearance.text.apply(section.title, TextScope.Section),
                            Modifier
                                .prismChoreographyElement(
                                    id = "${section.id}/header",
                                    pageId = section.id,
                                    role = ChoreographyRole.Header,
                                    title = section.title,
                                    iconToken = section.icon,
                                )
                                .semantics { heading() },
                        )
                    },
                    colors = TopAppBarDefaults.largeTopAppBarColors(
                        containerColor = pageBackground,
                        scrolledContainerColor = pageBackground,
                    ),
                    actions = {
                        if (shell.commands.size == 1) {
                            val single = shell.commands[0]
                            val resolved = resolvePrismIcon(single.label.icon)
                            if (resolved != null) {
                                IconButton(
                                    onClick = single.invoke,
                                    enabled = single.enabled,
                                    modifier = Modifier.semantics {
                                        contentDescription = appearance.text.apply(single.title, TextScope.Button)
                                    },
                                ) {
                                    Text(
                                        text = resolved.text,
                                        fontSize = 22.sp,
                                        fontFamily = resolved.fontFamily,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            } else {
                                CommandMenu(shell.commands, appearance)
                            }
                        } else if (shell.commands.isNotEmpty()) {
                            CommandMenu(shell.commands, appearance)
                        }
                    },
                    scrollBehavior = scroll,
                )
            },
            bottomBar = {
                if (useDockedBar) {
                    // Stock SukiSU Nova MD3E BottomBarMaterial: ShortNavigationBar + ShortNavigationBarItem.
                    ShortNavigationBar(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        windowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout).only(
                            WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
                        ),
                    ) {
                        sections.forEachIndexed { index, item ->
                            val isSelected = index == activeIndex
                            ShortNavigationBarItem(
                                selected = isSelected,
                                onClick = {
                                    if (!isSelected) {
                                        shell.onSelectSection(item.id)
                                        scope.launch { pager.animateScrollToPage(index) }
                                    }
                                },
                                icon = {
                                    val icon = resolvePrismIcon(item.icon) ?: PrismResolvedIcon("•")
                                    Text(icon.text, fontSize = 20.sp, fontFamily = icon.fontFamily)
                                },
                                label = {
                                    Text(
                                        appearance.text.apply(item.title, TextScope.Section),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                            )
                        }
                    }
                }
            },
        ) { padding ->
            val measuredCapsuleDp = if (capsuleOuterHeightPx > 0) {
                with(density) { capsuleOuterHeightPx.toDp() }
            } else {
                navBottomInset + 88.dp
            }
            val effectivePadding = if (useFloatingCapsule) {
                PaddingValues(
                    start = padding.calculateStartPadding(layoutDir),
                    top = padding.calculateTopPadding(),
                    end = padding.calculateEndPadding(layoutDir),
                    bottom = maxOf(padding.calculateBottomPadding(), measuredCapsuleDp) + 8.dp,
                )
            } else {
                PaddingValues(
                    start = padding.calculateStartPadding(layoutDir),
                    top = padding.calculateTopPadding(),
                    end = padding.calculateEndPadding(layoutDir),
                    bottom = maxOf(padding.calculateBottomPadding(), navBottomInset),
                )
            }
            if (count <= 1) {
                content(section, effectivePadding)
            } else {
                HorizontalPager(
                    state = pager,
                    modifier = Modifier.fillMaxSize(),
                    key = { page -> sections[page].id },
                ) { page ->
                    content(sections[page], effectivePadding)
                }
            }
        }
        if (useFloatingCapsule) {
            NovaFloatingCapsuleBar(
                shell = shell,
                selected = activeIndex,
                appearance = appearance,
                capsuleShader = recipe.shaders.capsule,
                resourceLoader = resourceLoader,
                onSelectIndex = { idx ->
                    val target = sections.getOrNull(idx) ?: return@NovaFloatingCapsuleBar
                    shell.onSelectSection(target.id)
                    scope.launch { pager.animateScrollToPage(idx) }
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .onSizeChanged { capsuleOuterHeightPx = it.height },
            )
        }
    }
}

/**
 * SukiSU Nova-inspired floating pill navigation bar for multi-section MD3E & HyperSmooth shells.
 * Supports tap selection, damped horizontal drag scrubbing across tabs, smooth color & width
 * transitions, animated label expansion, optional sandboxed AGSL capsule shader, and unified
 * PrismGlassCapsuleSurface backdrop.
 */
@Composable
private fun NovaFloatingCapsuleBar(
    shell: PrismShell,
    selected: Int,
    appearance: PrismAppearance,
    capsuleShader: String? = null,
    resourceLoader: (String) -> ByteArray? = { null },
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val count = shell.sections.size
    var barWidthPx by remember { mutableIntStateOf(1) }
    var dragging by remember { mutableStateOf(false) }
    var dragPreviewIndex by remember { mutableIntStateOf(selected) }
    LaunchedEffect(selected) {
        if (!dragging) dragPreviewIndex = selected
    }
    val activeVisual = if (dragging) dragPreviewIndex else selected
    val latestOnSelect by rememberUpdatedState(onSelectIndex)
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .prismAgslEffect(
                    shaderName = capsuleShader,
                    resourceLoader = resourceLoader,
                    cornerDp = 999f,
                    press = if (dragging) 1f else 0f,
                    accentColor = colors.primary,
                )
                .widthIn(max = 460.dp)
                .onSizeChanged { barWidthPx = it.width.coerceAtLeast(1) }
                .pointerInput(count, isRtl) {
                    var dragX = 0f
                    fun indexForX(x: Float): Int {
                        val frac = (x / barWidthPx).coerceIn(0f, 0.9999f)
                        val directed = if (isRtl) 1f - frac else frac
                        return (directed * count).toInt().coerceIn(0, count - 1)
                    }
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            dragging = true
                            dragX = offset.x
                            dragPreviewIndex = indexForX(dragX)
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            dragX = (dragX + dragAmount).coerceIn(0f, barWidthPx.toFloat())
                            dragPreviewIndex = indexForX(dragX)
                        },
                        onDragEnd = {
                            dragging = false
                            latestOnSelect(dragPreviewIndex)
                        },
                        onDragCancel = {
                            dragging = false
                            dragPreviewIndex = selected
                        },
                    )
                },
        ) {
            val capsuleContent: @Composable () -> Unit = {
                Row(
                    modifier = Modifier
                        .selectableGroup()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    shell.sections.forEachIndexed { index, item ->
                        val isSelected = index == activeVisual
                        val pillColor by animateColorAsState(
                            targetValue = if (isSelected) colors.primary else Color.Transparent,
                            animationSpec = tween(180),
                            label = "nova_pill_color",
                        )
                        val unselectedColor = if (!capsuleShader.isNullOrBlank()) {
                            colors.onSurface.copy(alpha = 0.80f)
                        } else {
                            colors.onSurfaceVariant
                        }
                        val itemColor by animateColorAsState(
                            targetValue = if (isSelected) colors.onPrimary else unselectedColor,
                            animationSpec = tween(180),
                            label = "nova_item_color",
                        )
                        val icon = resolvePrismIcon(item.icon)
                        val compact = count >= 4 && icon != null
                        Row(
                            modifier = Modifier
                                .height(48.dp)
                                .clip(CircleShape)
                                .background(pillColor)
                                .selectable(
                                    selected = isSelected,
                                    role = Role.Tab,
                                    onClick = { onSelectIndex(index) },
                                )
                                .padding(horizontal = if (isSelected) 16.dp else 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (icon != null) {
                                Text(icon.text, fontSize = 18.sp, color = itemColor, maxLines = 1, fontFamily = icon.fontFamily)
                            }
                            AnimatedVisibility(
                                visible = isSelected || !compact,
                                enter = fadeIn(tween(140)) + expandHorizontally(tween(160)),
                                exit = fadeOut(tween(100)) + shrinkHorizontally(tween(140)),
                            ) {
                                Text(
                                    text = appearance.text.apply(item.title, TextScope.Section),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = itemColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
            // When the pack ships its own sandboxed AGSL capsule shader, render on a high-contrast
            // translucent Surface with a subtle outline so labels remain legible even when AGSL falls back.
            if (!capsuleShader.isNullOrBlank()) {
                Surface(
                    shape = CircleShape,
                    color = colors.surfaceContainerHigh.copy(alpha = 0.90f),
                    contentColor = colors.onSurface,
                    tonalElevation = 4.dp,
                    shadowElevation = 6.dp,
                    border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.45f)),
                ) {
                    capsuleContent()
                }
            } else {
                PrismGlassCapsuleSurface(shape = CircleShape) {
                    capsuleContent()
                }
            }
        }
    }
}

@Composable
private fun PanoramaShell(
    shell: PrismShell, selected: Int, appearance: PrismAppearance,
    content: @Composable (Int, Modifier, PageProgress) -> Unit,
) {
    val sections = shell.sections
    val count = sections.size
    val middle = (Int.MAX_VALUE / 2 / count) * count
    val pager = rememberPagerState(initialPage = if (count == 1) 0 else middle + selected) { if (count > 1) Int.MAX_VALUE else 1 }
    val scope = rememberCoroutineScope()
    val currentShell by rememberUpdatedState(shell)
    val choreographer = LocalPrismChoreographer.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var lastObservedIndex by remember { mutableIntStateOf(selected.coerceIn(0, (count - 1).coerceAtLeast(0))) }
    LaunchedEffect(pager, count) {
        snapshotFlow { pager.settledPage }.collect { page ->
            val section = currentShell.sections[page % count]
            if (currentShell.selectedSection != section.id) currentShell.onSelectSection(section.id)
        }
    }
    LaunchedEffect(selected, count) {
        val page = pager.settledPage
        val relative = selected - page % count
        val offset = when {
            relative > count / 2 -> relative - count
            relative < -count / 2 -> relative + count
            else -> relative
        }
        val target = selected.coerceIn(0, (count - 1).coerceAtLeast(0))
        if (target != lastObservedIndex) {
            val fromSection = sections.getOrNull(lastObservedIndex)
            val toSection = sections.getOrNull(target)
            lastObservedIndex = target
            if (fromSection != null && toSection != null) {
                choreographer?.beginTransition(scope, fromSection.id, toSection.id, if (offset >= 0) 1 else -1)
            }
        }
        if (offset != 0) pager.animateScrollToPage(page + offset)
    }
    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding(),
    ) {
        val rawHeader = when {
            appearance.label.isBlank() -> shell.title
            "{title}" in appearance.label -> appearance.label.replace("{title}", shell.title)
            else -> appearance.label
        }
        val headerLabel = appearance.text.apply(rawHeader, TextScope.AppTitle)
        val hideDuplicateHeader = count == 1 && headerLabel.equals(sections[0].title, ignoreCase = true)
        if (!hideDuplicateHeader) {
            Text(
                headerLabel.uppercase(),
                Modifier.padding(start = appearance.outerPadding.dp, end = appearance.outerPadding.dp, top = 12.dp),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.4.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val active = pager.currentPage % count
        Box(Modifier.fillMaxWidth().selectableGroup()) {
            Row(
                Modifier.fillMaxWidth().align(Alignment.CenterStart)
                    .padding(start = appearance.outerPadding.dp, end = appearance.outerPadding.dp, top = 2.dp, bottom = 10.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(22.dp),
            ) {
                val displayed = if (count == 1) 1 else 2
                val parallaxSign = if (isRtl) 1f else -1f
                repeat(displayed) { index ->
                    val section = sections[(active + index) % count]
                    Text(
                        appearance.text.apply(section.title, TextScope.Section),
                        modifier = Modifier.heightIn(min = 48.dp).graphicsLayer {
                            translationX = parallaxSign * (pager.currentPageOffsetFraction * 44.dp.toPx())
                        }.then(if (index == 0) Modifier else Modifier.widthIn(max = 150.dp))
                            .selectable(index == 0, role = Role.Tab, onClick = {
                                if (index != 0) scope.launch { pager.animateScrollToPage(pager.currentPage + index) }
                            }).semantics { heading() },
                        fontSize = appearance.pivotTitleSize.sp,
                        lineHeight = (appearance.pivotTitleSize * 1.08f).sp,
                        fontWeight = FontWeight(appearance.headingWeight),
                        fontFamily = MaterialTheme.typography.displayLarge.fontFamily,
                        color = if (index == 0) MaterialTheme.colorScheme.onBackground
                            else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.34f),
                        maxLines = 1, overflow = TextOverflow.Clip,
                    )
                }
            }
        }
        HorizontalPager(
            state = pager, modifier = Modifier.weight(1f), userScrollEnabled = count > 1,
            key = { page -> page },
        ) { page ->
            val progress = remember(pager, page) {
                object : PageProgress {
                    override fun offset() = (pager.currentPage - page) + pager.currentPageOffsetFraction
                    override fun departing() = page == pager.settledPage
                }
            }
            content(page % count, Modifier.fillMaxSize(), progress)
        }
        if (shell.commands.isNotEmpty()) {
            PivotCommandBar(shell.commands, appearance)
        }
    }
}

@Composable
private fun PivotCommandBar(commands: List<PrismNode.Action>, appearance: PrismAppearance) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val quickActions = commands.filter { !it.label.icon.isNullOrBlank() }.take(3)
    val overflowActions = commands.filter { it !in quickActions }
    Column(
        Modifier
            .fillMaxWidth()
            .background(colors.surface)
            .animateContentSize(animationSpec = tween(240, easing = CubicBezierEasing(0.1f, 0.9f, 0.2f, 1f))),
    ) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.onSurface.copy(alpha = 0.16f)))
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = appearance.outerPadding.dp, vertical = 8.dp),
        ) {
            Row(
                Modifier.align(Alignment.Center),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalAlignment = Alignment.Top,
            ) {
                quickActions.forEach { command ->
                    val alpha = if (command.enabled) 1f else 0.36f
                    Column(
                        modifier = Modifier
                            .widthIn(min = 56.dp, max = 88.dp)
                            .clickable(enabled = command.enabled, role = Role.Button) {
                                expanded = false
                                command.invoke()
                            }
                            .semantics(mergeDescendants = true) {
                                contentDescription = command.title
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Box(
                            Modifier
                                .size(38.dp)
                                .border(BorderStroke(1.5.dp, colors.onSurface.copy(alpha = 0.9f * alpha)), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            val icon = resolvePrismIcon(command.label.icon)
                            if (icon != null) {
                                Text(
                                    icon.text,
                                    fontSize = 18.sp,
                                    color = colors.onSurface.copy(alpha = alpha),
                                    maxLines = 1,
                                    fontFamily = icon.fontFamily,
                                )
                            }
                        }
                        if (expanded) {
                            Text(
                                appearance.text.apply(command.title, TextScope.Button),
                                fontSize = 11.sp,
                                color = colors.onSurface.copy(alpha = 0.85f * alpha),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .heightIn(min = 38.dp)
                    .widthIn(min = 48.dp)
                    .clickable(role = Role.Button) { expanded = !expanded }
                    .semantics {
                        contentDescription = "更多命令"
                        stateDescription = if (expanded) "已展开" else "已收起"
                    },
                contentAlignment = Alignment.CenterEnd,
            ) { Text("•••", fontSize = 20.sp, color = colors.onSurface) }
        }
        if (expanded && overflowActions.isNotEmpty()) {
            overflowActions.forEach { command ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable(enabled = command.enabled, role = Role.Button) {
                            expanded = false
                            command.invoke()
                        }
                        .padding(horizontal = appearance.outerPadding.dp, vertical = 12.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        appearance.text.apply(command.title, TextScope.Button),
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.onSurface.copy(alpha = if (command.enabled) 1f else 0.4f),
                    )
                }
            }
        }
    }
}

@Composable
private fun CommandMenu(commands: List<PrismNode.Action>, appearance: PrismAppearance) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val shape = RoundedCornerShape(appearance.corner.dp)
    Box {
        TextButton(onClick = { expanded = !expanded }, shape = shape,
            modifier = Modifier.semantics { contentDescription = "更多命令" }) { Text("•••", fontSize = 21.sp) }
        DropdownMenu(
            expanded, onDismissRequest = { expanded = false }, shape = shape,
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            commands.forEach { command ->
                DropdownMenuItem(
                    text = { Text(appearance.text.apply(command.title, TextScope.Button)) },
                    onClick = { expanded = false; command.invoke() },
                    enabled = command.enabled,
                )
            }
        }
    }
}

@Composable
internal fun RenderSection(
    section: PrismSection, recipe: LayoutRecipe, appearance: PrismAppearance, effects: RecipeEffects,
    modifier: Modifier, progress: PageProgress? = null, padding: PaddingValues = PaddingValues(),
    resourceLoader: (String) -> ByteArray? = { null },
) {
    val density = androidx.compose.ui.platform.LocalLayoutDirection.current
    val outer = appearance.outerPadding.dp
    val shape = remember(appearance.corner) { RoundedCornerShape(appearance.corner.dp) }
    val pageId = section.id
    LazyColumn(
        modifier.semantics { isTraversalGroup = true },
        contentPadding = PaddingValues(
            start = outer + padding.calculateStartPadding(density), end = outer + padding.calculateEndPadding(density),
            top = 8.dp + padding.calculateTopPadding(), bottom = 16.dp + padding.calculateBottomPadding(),
        ),
    ) {
        section.collections.forEachIndexed { colIndex, collection ->
            val hasHeading = collection.title != null && appearance.showSectionHeading
            if (hasHeading) {
                item(key = "${collection.id}/heading", contentType = "section-heading") {
                    val isGrouped = recipe.collectionFor(collection.role) == CollectionTopology.GroupedCards
                    Text(
                        appearance.text.apply(collection.title!!, TextScope.Heading),
                        Modifier
                            .prismChoreographyElement(
                                id = "$pageId/heading/${collection.id}",
                                pageId = pageId,
                                role = ChoreographyRole.Title,
                                title = collection.title,
                                index = colIndex,
                                count = section.collections.size,
                            )
                            .padding(
                                start = if (isGrouped) 8.dp else 0.dp,
                                top = if (colIndex == 0) 8.dp else 16.dp,
                                bottom = 8.dp,
                            )
                            .semantics { heading() },
                        style = if (isGrouped) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            } else if (colIndex > 0) {
                item(key = "${collection.id}/group-spacer", contentType = "group-spacer") {
                    Spacer(Modifier.height(12.dp))
                }
            }
            when (recipe.collectionFor(collection.role)) {
                CollectionTopology.TileGrid -> tileItems(pageId, collection, recipe, appearance, shape, effects, progress, resourceLoader)
                CollectionTopology.GroupedCards, CollectionTopology.VerticalList -> {
                    val grouped = recipe.collectionFor(collection.role) == CollectionTopology.GroupedCards
                    items(
                        collection.nodes.size, key = { "${collection.id}/node/${collection.nodes[it].id}" },
                        contentType = { collection.nodes[it].kind },
                    ) { index ->
                        val node = collection.nodes[index]
                        val isCustom = node is PrismNode.Custom
                        val container = if (!grouped || isCustom) shape else {
                            val top = if (index == 0) appearance.corner.dp else 4.dp
                            val bottom = if (index == collection.nodes.lastIndex) appearance.corner.dp else 4.dp
                            RoundedCornerShape(top, top, bottom, bottom)
                        }
                        val bottomGap = when {
                            isCustom -> if (index < collection.nodes.lastIndex) 12.dp else 0.dp
                            grouped -> 2.dp
                            else -> appearance.gap.dp
                        }
                        val base = Modifier.fillMaxWidth().padding(bottom = bottomGap)
                        val surfaceBg = if (grouped && !isCustom) MaterialTheme.colorScheme.surfaceBright else Color.Transparent
                        SemanticNode(
                            node, recipe.slots.getValue(node.kind), appearance,
                            if (grouped && !isCustom) base.clip(container).background(surfaceBg) else base,
                            NodePosition(index, collection.nodes.size, index, 0), progress, effects, shape = container,
                            controlStyle = recipe.controls,
                            controlRecipe = recipe.controlRecipe,
                            surfaceShader = recipe.shaders.surface,
                            resourceLoader = resourceLoader,
                            pageId = pageId,
                            ghostSurfaceColor = surfaceBg,
                            cornerRadiusDp = if (grouped && !isCustom && index > 0 && index < collection.nodes.lastIndex) 4f else appearance.corner,
                        )
                    }
                }
            }
        }
    }
}

private fun LazyListScope.tileItems(
    pageId: String,
    collection: PrismCollection, recipe: LayoutRecipe, appearance: PrismAppearance,
    shape: RoundedCornerShape, effects: RecipeEffects, progress: PageProgress?,
    resourceLoader: (String) -> ByteArray? = { null },
) {
    val tiles = placeTiles(collection.nodes.map(recipe::spanOf), recipe.trackCount)
    var start = 0
    while (start < tiles.size) {
        val first = start
        val row = tiles[first].row
        var endRow = row + tiles[first].height
        do {
            val tile = tiles[start++]
            endRow = maxOf(endRow, tile.row + tile.height)
        } while (start < tiles.size && tiles[start].row < endRow)
        val last = start
        val cells = endRow - row
        item(key = "${collection.id}/band/${collection.nodes[first].id}", contentType = "tile-band") {
            val gap = appearance.gap.dp
            val height = appearance.tileTrackHeight.dp
            Layout(
                modifier = Modifier.fillMaxWidth().height((height + gap) * cells).semantics { isTraversalGroup = true },
                content = {
                    for (index in first until last) {
                        val node = collection.nodes[index]
                        val tile = tiles[index]
                        key(node.id) {
                            SemanticNode(
                                node, recipe.slots.getValue(node.kind), appearance, Modifier.fillMaxSize(),
                                NodePosition(index, tiles.size, tile.row, tile.column), progress, effects, tile = true, shape = shape,
                                controlStyle = recipe.controls,
                                controlRecipe = recipe.controlRecipe,
                                surfaceShader = recipe.shaders.surface,
                                resourceLoader = resourceLoader,
                                pageId = pageId,
                                ghostSurfaceColor = MaterialTheme.colorScheme.surface,
                                cornerRadiusDp = appearance.corner,
                            )
                        }
                    }
                },
            ) { children, constraints ->
                val gapPx = gap.roundToPx()
                val heightPx = height.roundToPx()
                val available = (constraints.maxWidth - (recipe.trackCount - 1) * gapPx).coerceAtLeast(recipe.trackCount)
                fun boundary(track: Int) = available * track / recipe.trackCount + gapPx * track
                val measured = children.mapIndexed { index, child ->
                    val tile = tiles[first + index]
                    val width = boundary(tile.column + tile.width) - boundary(tile.column) - gapPx
                    child.measure(Constraints.fixed(width, (heightPx + gapPx) * tile.height - gapPx))
                }
                layout(constraints.maxWidth, constraints.maxHeight) {
                    measured.forEachIndexed { index, child ->
                        val tile = tiles[first + index]
                        child.placeRelative(boundary(tile.column), (heightPx + gapPx) * (tile.row - row))
                    }
                }
            }
        }
    }
}
