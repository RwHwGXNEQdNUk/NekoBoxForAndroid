package io.nekohasekai.sagernet.ui.compose.material3

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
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
import kotlin.math.abs
import kotlin.math.max

/**
 * Dropdown menu whose enter animation is a port of the one Shizuku uses for its preference
 * dropdowns: `dev.rikka.rikkax.preference:simplemenu-preference:1.0.3`
 * (`rikka.preference.simplemenu.SimpleMenuAnimation` + `SimpleMenuPopupWindow`), which is the same
 * math as Takisoft `preferencex-simplemenu` 1.1.0.
 *
 * Reproduced parameters (source: the library's official sources.jar):
 *  - start rect: 56dp (`unit`) wide x 0.4 * 48dp tall, anchored at the popup's start edge on the
 *    vertical center of the first row (`listPadding 8dp + itemHeight/2 = 32dp`);
 *  - rect grows to the full bounds at 4096px/s, i.e. `clamp(max(w, h) / 4096 * 1000, 150, 300)` ms
 *    with Android's `DecelerateInterpolator`;
 *  - every row fades in 0 -> 1 over 200 ms (accelerating) and slides 20% of a row height over 275 ms
 *    (decelerating), delayed by `30ms * |selectedIndex - rowIndex|` (selected index defaults to 0);
 *  - exit is the library's window exit animation: translate up 8px / 220ms + fade out / 350ms,
 *    which is not the reverse of the enter animation.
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
    val positionProvider = remember(offset, density, layoutDirection) {
        ShizukuMenuPositionProvider(offset, density, layoutDirection)
    }

    var visible by remember { mutableStateOf(expanded) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }

    // 0 -> 1 while the rect unfolds; 1 once settled.
    val reveal = remember { Animatable(1f) }
    // 0 -> 1 over the exit animation length; drives fade + lift.
    val exit = remember { Animatable(0f) }
    // Clock for the per-row animation, in milliseconds since the popup opened.
    val rowClock = remember { Animatable(0f) }
    val revealScope = remember { ShizukuMenuRevealScope { rowClock.value } }

    LaunchedEffect(expanded) {
        if (expanded) {
            visible = true
            exit.snapTo(0f)
            reveal.snapTo(0f)
            rowClock.snapTo(0f)
            rowClock.animateTo(
                ROW_CLOCK_LENGTH,
                tween(durationMillis = ROW_CLOCK_LENGTH.toInt(), easing = LinearEasing),
            )
        } else if (visible) {
            exit.snapTo(0f)
            exit.animateTo(1f, tween(durationMillis = EXIT_FADE_MS, easing = LinearEasing))
            visible = false
        }
    }

    LaunchedEffect(expanded, containerSize) {
        if (!expanded || containerSize.width == 0 || containerSize.height == 0) return@LaunchedEffect
        val longest = max(containerSize.width, containerSize.height)
        val duration = ((longest / REVEAL_SPEED) * 1000f).toInt().coerceIn(REVEAL_MIN_MS, REVEAL_MAX_MS)
        reveal.animateTo(1f, tween(durationMillis = duration, easing = decelerateEasing))
    }

    if (!visible) return

    Popup(
        onDismissRequest = onDismissRequest,
        popupPositionProvider = positionProvider,
        properties = properties,
    ) {
        val width = containerSize.width.toFloat()
        val height = containerSize.height.toFloat()
        val rowHeightPx = with(density) { itemHeightDp.toPx() }
        val unitPx = with(density) { menuUnitDp.toPx() }
        val listPaddingPx = with(density) { listVerticalPaddingDp.toPx() }
        val firstRowCenter = listPaddingPx + rowHeightPx / 2f
        val startTop = firstRowCenter - rowHeightPx * 0.2f
        val startBottom = firstRowCenter + rowHeightPx * 0.2f
        val startRect = if (layoutDirection == LayoutDirection.Rtl) {
            Rect(width - unitPx, startTop, width, startBottom)
        } else {
            Rect(0f, startTop, unitPx, startBottom)
        }
        val fullRect = Rect(0f, 0f, width, height)
        val t = reveal.value.coerceIn(0f, 1f)
        val clipRect = Rect(
            startRect.left + (fullRect.left - startRect.left) * t,
            startRect.top + (fullRect.top - startRect.top) * t,
            startRect.right + (fullRect.right - startRect.right) * t,
            startRect.bottom + (fullRect.bottom - startRect.bottom) * t,
        )

        val exitFade = 1f - easeCubicDecelerate(exit.value)
        val exitLift = -8f * easeQuintDecelerate(exit.value)

        Surface(
            modifier = modifier
                .onSizeChanged { containerSize = it }
                .graphicsLayer {
                    alpha = exitFade
                    translationY = exitLift
                }
                .clip(RectClipShape(clipRect)),
            shape = shape,
            color = containerColor,
            tonalElevation = tonalElevation,
            shadowElevation = shadowElevation,
            border = border,
        ) {
            CompositionLocalProvider(LocalShizukuMenuReveal provides revealScope) {
                Column(
                    modifier = Modifier
                        .heightIn(max = maxMenuHeightDp)
                        .verticalScroll(scrollState),
                    content = content,
                )
            }
        }
    }
}

/**
 * [DropdownMenuItem] that participates in the [ShizukuDropdownMenu] row animation. Outside of a
 * [ShizukuDropdownMenu] it behaves exactly like the Material 3 item.
 */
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
        modifier = modifier.shizukuMenuRow(),
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        enabled = enabled,
        colors = colors,
        contentPadding = contentPadding,
        interactionSource = interactionSource,
    )
}

private val itemHeightDp = 48.dp
private val menuUnitDp = 56.dp
private val listVerticalPaddingDp = 8.dp
private val maxMenuHeightDp = 400.dp

private const val REVEAL_SPEED = 4096f
private const val REVEAL_MIN_MS = 150
private const val REVEAL_MAX_MS = 300
private const val ROW_CLOCK_LENGTH = 600f
private const val ROW_ALPHA_MS = 200f
private const val ROW_TRANSLATE_MS = 275f
private const val ROW_STAGGER_MS = 30f
private const val EXIT_FADE_MS = 350

private val decelerateEasing = Easing { t -> 1f - (1f - t) * (1f - t) }
private fun easeCubicDecelerate(t: Float): Float = 1f - (1f - t) * (1f - t) * (1f - t)
private fun easeQuintDecelerate(t: Float): Float {
    val u = 1f - t
    return 1f - u * u * u * u * u
}

/**
 * Per-row part of `SimpleMenuAnimation.startChild`: delay `30ms * |selectedIndex - index|`,
 * alpha 0 -> 1 over 200 ms with Android's AccelerateInterpolator, translationY from 20% of a row
 * height back to 0 over 275 ms with Android's DecelerateInterpolator.
 *
 * The menus in this app are action menus without a selected row, and the library clamps a missing
 * selection to index 0, so rows unfold downwards from the first row.
 */
class ShizukuMenuRevealScope internal constructor(
    private val elapsedMillis: () -> Float,
) {
    private var nextIndex = 0

    internal fun takeIndex(): Int = nextIndex++

    private fun delayOf(index: Int): Float = ROW_STAGGER_MS * abs(index)

    internal fun alphaOf(index: Int): Float {
        val t = ((elapsedMillis() - delayOf(index)) / ROW_ALPHA_MS).coerceIn(0f, 1f)
        return t * t
    }

    internal fun translationOf(index: Int, rowHeightPx: Float): Float {
        val start = rowHeightPx * 0.2f
        val u = ((elapsedMillis() - delayOf(index)) / ROW_TRANSLATE_MS).coerceIn(0f, 1f)
        val eased = 1f - (1f - u) * (1f - u)
        return start * (1f - eased)
    }
}

private val LocalShizukuMenuReveal = staticCompositionLocalOf<ShizukuMenuRevealScope?> { null }

@Composable
private fun Modifier.shizukuMenuRow(): Modifier {
    val scope = LocalShizukuMenuReveal.current ?: return this
    val index = remember { scope.takeIndex() }
    val rowHeightPx = with(LocalDensity.current) { itemHeightDp.toPx() }
    return this.graphicsLayer {
        alpha = scope.alphaOf(index)
        translationY = scope.translationOf(index, rowHeightPx)
    }
}

private class RectClipShape(private val rect: Rect) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline = Outline.Rectangle(rect)
}

/**
 * Same placement rules as Material 3's own dropdown menu: align the menu's start with the anchor's
 * start, flip to the other side when it does not fit, and keep [VERTICAL_MARGIN] away from the
 * window edges.
 */
private class ShizukuMenuPositionProvider(
    private val contentOffset: DpOffset,
    private val density: Density,
    private val layoutDirection: LayoutDirection,
) : PopupPositionProvider {

    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val offsetX = with(density) { contentOffset.x.roundToPx() }
        val offsetY = with(density) { contentOffset.y.roundToPx() }
        val marginPx = with(density) { VERTICAL_MARGIN.roundToPx() }

        val spaceBelow = windowSize.height - anchorBounds.bottom - marginPx
        val spaceAbove = anchorBounds.top - marginPx
        val menuHeight = popupContentSize.height
        val openBelow = menuHeight <= spaceBelow || spaceBelow >= spaceAbove

        var y = if (openBelow) {
            anchorBounds.bottom + offsetY
        } else {
            anchorBounds.top - menuHeight - offsetY
        }
        y = y.coerceIn(marginPx, (windowSize.height - menuHeight - marginPx).coerceAtLeast(marginPx))

        val alignedStart = if (this.layoutDirection == LayoutDirection.Rtl) {
            anchorBounds.right - popupContentSize.width - offsetX
        } else {
            anchorBounds.left + offsetX
        }
        var x = alignedStart
        if (x + popupContentSize.width > windowSize.width) {
            x = windowSize.width - popupContentSize.width
        }
        if (x < 0) x = 0

        return IntOffset(x, y)
    }

    companion object {
        val VERTICAL_MARGIN = 48.dp
    }
}
