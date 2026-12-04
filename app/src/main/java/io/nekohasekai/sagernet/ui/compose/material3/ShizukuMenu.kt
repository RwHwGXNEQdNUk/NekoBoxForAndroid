package io.nekohasekai.sagernet.ui.compose.material3

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.MenuItemColors
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max

/**
 * Material 3 [DropdownMenu] with the enter animation Shizuku uses for its preference
 * dropdowns (`rikka.preference.simplemenu.SimpleMenuPopupWindow`, the fork of
 * takisoft/preferencex `SimpleMenuPopupWindow`).
 *
 * Everything except the animation is byte-for-byte the Material 3 implementation: the same
 * [Popup] + [Surface] + `Column(padding(vertical = 8.dp).width(IntrinsicSize.Max)
 * .verticalScroll(...))` chain, so the menu keeps exactly the size, position, colours and
 * scrolling behaviour it had before. Only the window transition (M3's scale + fade) is replaced
 * by:
 *
 *  - a clip rectangle that starts as a 56dp wide, 40% of a row high bar anchored on the start
 *    edge at the vertical centre of the first row, and unfolds into the full menu at 4096 px/s,
 *    i.e. `clamp(max(width, height) / 4096 * 1000, 150, 300)` ms with a decelerate curve;
 *  - per row, delayed by `30 ms * |row - selected row|`: alpha 0 -> 1 over 200 ms (accelerate)
 *    and translationY from 20% of the row height to 0 over 275 ms (decelerate).
 *
 * The values come from the library's bytecode, not from a guess: the clip animator is built in
 * `SimpleMenuPopupWindow.startChild` (`xu.R` in the obfuscated Shizuku 13.x dex), duration
 * `max(w,h)/4096f*1000f` clamped to `Math.max(150L)` / `Math.min(300L)`, the first row's half
 * height is `Math.round(itemHeight * 0.25d)`, and the per-row delays are `abs(selected - index) *
 * 30`.
 */
@Composable
fun ShizukuDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    offset: DpOffset = DpOffset(0.dp, 0.dp),
    scrollState: ScrollState = rememberScrollState(),
    properties: PopupProperties = PopupProperties(focusable = true),
    shape: Shape = MenuDefaults.shape,
    containerColor: Color = MenuDefaults.containerColor,
    tonalElevation: Dp = MenuDefaults.TonalElevation,
    shadowElevation: Dp = MenuDefaults.ShadowElevation,
    border: BorderStroke? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val popupPositionProvider = remember(offset, density, layoutDirection) {
        ShizukuMenuPositionProvider(offset, density, layoutDirection)
    }

    var visible by remember { mutableStateOf(expanded) }
    var menuSize by remember { mutableStateOf(IntSize.Zero) }

    // 0 -> 1 while the clip rectangle unfolds.
    val reveal = remember { Animatable(if (expanded) 0f else 1f) }
    // Milliseconds since the popup opened; drives the per-row alpha / translation.
    val rowClock = remember { Animatable(0f) }
    // 0 -> 1 while the popup closes.
    val exit = remember { Animatable(0f) }
    val rowScope = remember { ShizukuMenuRowScope { rowClock.value } }

    LaunchedEffect(expanded) {
        if (expanded) {
            visible = true
            exit.snapTo(0f)
            reveal.snapTo(0f)
            rowClock.snapTo(0f)
            launch {
                rowClock.animateTo(
                    ROW_CLOCK_MS,
                    tween(durationMillis = ROW_CLOCK_MS.toInt(), easing = LinearEasing),
                )
            }
            // Safety net: if the popup is never measured (for example when it is placed inside a
            // window that does not lay out), do not leave the menu clipped away.
            launch {
                delay(120)
                if (reveal.value == 0f) reveal.snapTo(1f)
            }
        } else if (visible) {
            exit.snapTo(0f)
            exit.animateTo(1f, tween(durationMillis = EXIT_MS, easing = LinearEasing))
            visible = false
            reveal.snapTo(1f)
            rowScope.reset()
        }
    }

    LaunchedEffect(expanded, menuSize) {
        if (!expanded || menuSize.width == 0 || menuSize.height == 0) return@LaunchedEffect
        val longest = max(menuSize.width, menuSize.height).toFloat()
        val duration = ((longest / REVEAL_SPEED) * 1000f).toInt().coerceIn(REVEAL_MIN_MS, REVEAL_MAX_MS)
        reveal.animateTo(1f, tween(durationMillis = duration, easing = DecelerateEasing))
    }

    if (!visible) return

    val rowHeightPx = with(density) { MenuRowHeight.toPx() }
    val unitPx = with(density) { RevealUnit.toPx() }
    val paddingPx = with(density) { MenuVerticalPadding.toPx() }
    val rtl = layoutDirection == LayoutDirection.Rtl
    val exitProgress = exit.value

    Popup(
        onDismissRequest = onDismissRequest,
        popupPositionProvider = popupPositionProvider,
        properties = properties,
    ) {
        Surface(
            modifier = Modifier
                .onSizeChanged { menuSize = it }
                .shizukuReveal(
                    progress = { reveal.value },
                    rowHeightPx = rowHeightPx,
                    unitPx = unitPx,
                    paddingPx = paddingPx,
                    rtl = rtl,
                )
                .graphicsLayer {
                    alpha = 1f - decelerate(exitProgress)
                    translationY = -EXIT_LIFT_PX * decelerate(exitProgress)
                },
            shape = shape,
            color = containerColor,
            tonalElevation = tonalElevation,
            shadowElevation = shadowElevation,
            border = border,
        ) {
            CompositionLocalProvider(LocalShizukuMenuRows provides rowScope) {
                Column(
                    modifier = modifier
                        .padding(vertical = MenuVerticalPadding)
                        .width(IntrinsicSize.Max)
                        .verticalScroll(scrollState),
                    content = content,
                )
            }
        }
    }
}

/** [DropdownMenuItem] that takes part in the per-row reveal of [ShizukuDropdownMenu]. */
@Composable
fun ShizukuMenuItem(
    text: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    enabled: Boolean = true,
    colors: MenuItemColors = MenuDefaults.itemColors(),
    contentPadding: PaddingValues = MenuDefaults.DropdownMenuItemContentPadding,
    interactionSource: MutableInteractionSource? = null,
) {
    DropdownMenuItem(
        text = text,
        onClick = onClick,
        modifier = modifier.shizukuRowReveal(),
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        enabled = enabled,
        colors = colors,
        contentPadding = contentPadding,
        interactionSource = interactionSource,
    )
}

private val MenuVerticalPadding = 8.dp
private val MenuRowHeight = 48.dp
private val RevealUnit = 56.dp

private const val REVEAL_SPEED = 4096f
private const val REVEAL_MIN_MS = 150
private const val REVEAL_MAX_MS = 300

private const val ROW_CLOCK_MS = 620f
private const val ROW_ALPHA_MS = 200f
private const val ROW_TRANSLATE_MS = 275f
private const val ROW_STAGGER_MS = 30f
private const val ROW_TRANSLATE_FRACTION = 0.2f

private const val EXIT_MS = 160
private const val EXIT_LIFT_PX = 8f

/** Android's `DecelerateInterpolator`: `1 - (1 - t)^2`. */
private fun decelerate(t: Float): Float = 1f - (1f - t) * (1f - t)

/** Android's `AccelerateInterpolator`: `t^2`. */
private fun accelerate(t: Float): Float = t * t

private val DecelerateEasing = Easing(::decelerate)

/**
 * Clips the surface to the unfolding rectangle. Clipping happens while drawing, so it can never
 * affect measurement: the menu is laid out at its natural size from the first frame.
 */
private fun Modifier.shizukuReveal(
    progress: () -> Float,
    rowHeightPx: Float,
    unitPx: Float,
    paddingPx: Float,
    rtl: Boolean,
): Modifier = drawWithContent {
    val t = progress().coerceIn(0f, 1f)
    if (t >= 1f) {
        drawContent()
        return@drawWithContent
    }
    val fullWidth = size.width
    val fullHeight = size.height
    val firstRowCenter = paddingPx + rowHeightPx / 2f
    val halfRow = rowHeightPx * ROW_TRANSLATE_FRACTION
    val startLeft = if (rtl) fullWidth - unitPx else 0f
    val startRight = if (rtl) fullWidth else unitPx
    val left = startLeft + (0f - startLeft) * t
    val right = startRight + (fullWidth - startRight) * t
    val top = (firstRowCenter - halfRow) * (1f - t)
    val bottom = (firstRowCenter + halfRow) + (fullHeight - firstRowCenter - halfRow) * t
    clipRect(left = left, top = top, right = right, bottom = bottom) {
        this@drawWithContent.drawContent()
    }
}

/**
 * Per-row part of the animation: `30 ms * |index|` delay, alpha 0 -> 1 over 200 ms with
 * AccelerateInterpolator and translationY from 20% of the row height over 275 ms with
 * DecelerateInterpolator.
 */
private class ShizukuMenuRowScope internal constructor(
    private val elapsedMillis: () -> Float,
) {
    private var nextIndex = 0

    internal fun takeIndex(): Int = nextIndex++

    internal fun reset() {
        nextIndex = 0
    }

    private fun delayOf(index: Int): Float = ROW_STAGGER_MS * abs(index)

    internal fun alphaOf(index: Int): Float {
        val progress = ((elapsedMillis() - delayOf(index)) / ROW_ALPHA_MS).coerceIn(0f, 1f)
        return accelerate(progress)
    }

    internal fun translationOf(index: Int, rowHeightPx: Float): Float {
        val start = rowHeightPx * ROW_TRANSLATE_FRACTION
        val progress = ((elapsedMillis() - delayOf(index)) / ROW_TRANSLATE_MS).coerceIn(0f, 1f)
        return start * (1f - decelerate(progress))
    }
}

private val LocalShizukuMenuRows = staticCompositionLocalOf<ShizukuMenuRowScope?> { null }

@Composable
private fun Modifier.shizukuRowReveal(): Modifier {
    val scope = LocalShizukuMenuRows.current ?: return this
    val index = remember { scope.takeIndex() }
    val rowHeightPx = with(LocalDensity.current) { MenuRowHeight.toPx() }
    return this.graphicsLayer {
        alpha = scope.alphaOf(index)
        translationY = scope.translationOf(index, rowHeightPx)
    }
}

/**
 * Same placement rules as Material 3's `DropdownMenuPositionProvider`: start aligned with the
 * anchor, then end aligned, then clamped to the window; below the anchor, then above, then
 * vertically centred, then clamped to the window with a 48dp margin.
 */
private class ShizukuMenuPositionProvider(
    private val contentOffset: DpOffset,
    private val density: Density,
    private val layoutDirection: LayoutDirection,
) : PopupPositionProvider {

    private val offsetX = with(density) { contentOffset.x.roundToPx() }
    private val offsetY = with(density) { contentOffset.y.roundToPx() }
    private val margin = with(density) { MenuVerticalMargin.roundToPx() }

    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val menuWidth = popupContentSize.width
        val menuHeight = popupContentSize.height

        val alignStart = if (layoutDirection == LayoutDirection.Rtl) {
            anchorBounds.right - menuWidth - offsetX
        } else {
            anchorBounds.left + offsetX
        }
        val alignEnd = if (layoutDirection == LayoutDirection.Rtl) {
            anchorBounds.left + offsetX
        } else {
            anchorBounds.right - menuWidth - offsetX
        }
        val alignLeft = 0
        val alignRight = windowSize.width - menuWidth
        val xCandidates = intArrayOf(
            alignStart,
            alignEnd,
            if (anchorBounds.center.x < windowSize.width / 2) alignLeft else alignRight,
        )
        var x = 0
        for (index in xCandidates.indices) {
            val candidate = xCandidates[index]
            if (index == xCandidates.lastIndex ||
                (candidate >= 0 && candidate + menuWidth <= windowSize.width)
            ) {
                x = candidate
                break
            }
        }

        val belowAnchor = anchorBounds.bottom + offsetY
        val aboveAnchor = anchorBounds.top - menuHeight - offsetY
        val centreToAnchorTop = anchorBounds.top - menuHeight / 2 + offsetY
        val alignTop = margin
        val alignBottom = windowSize.height - margin - menuHeight
        val yCandidates = intArrayOf(
            belowAnchor,
            aboveAnchor,
            centreToAnchorTop,
            if (anchorBounds.center.y < windowSize.height / 2) alignTop else alignBottom,
        )
        var y = 0
        for (index in yCandidates.indices) {
            val candidate = yCandidates[index]
            if (index == yCandidates.lastIndex ||
                (candidate >= margin && candidate + menuHeight <= windowSize.height - margin)
            ) {
                y = candidate
                break
            }
        }

        return IntOffset(x, y)
    }

    private companion object {
        val MenuVerticalMargin = 48.dp
    }
}
