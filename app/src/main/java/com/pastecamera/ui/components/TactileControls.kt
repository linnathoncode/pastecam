package com.pastecamera.ui.components

// Porcelain Design System UI primitives: paper grain, surface rim, engraved press buttons, shutter, signal and toast.

import android.graphics.BitmapFactory
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pastecamera.R
import com.pastecamera.ui.theme.DesignMotion
import com.pastecamera.ui.theme.DesignRadii
import com.pastecamera.ui.theme.DesignType
import com.pastecamera.ui.theme.LocalReducedMotion
import com.pastecamera.ui.theme.MinTouchTarget
import com.pastecamera.ui.theme.PorcelainDarkColors
import com.pastecamera.ui.theme.PorcelainLightColors
import com.pastecamera.ui.theme.PorcelainTheme
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Flipbook's --control-easing, point for point:
 * linear(0, 0.48 12.5%, 0.73 25%, 0.86 37.5%, 0.93 50%, 0.963 62.5%, 0.981 75%, 0.99 87.5%, 1).
 */
val ControlEasing = Easing { fraction ->
    val stops = ControlEasingStops
    val x = fraction.coerceIn(0f, 1f) * (stops.size - 1)
    val i = x.toInt().coerceAtMost(stops.size - 2)
    stops[i] + (stops[i + 1] - stops[i]) * (x - i)
}
private val ControlEasingStops = floatArrayOf(0f, 0.48f, 0.73f, 0.86f, 0.93f, 0.963f, 0.981f, 0.99f, 1f)

/** Control transition (120ms, flipbook easing), or an instant change when the system has animations removed. */
@Composable
fun <T> controlSpec(durationMs: Int = DesignMotion.ControlMs): FiniteAnimationSpec<T> =
    if (LocalReducedMotion.current) snap() else tween(durationMs, easing = ControlEasing)

enum class RimEdge { Top, Bottom }

enum class TactileButtonVariant { Primary, Neutral, Destructive }

enum class ToastTone { Positive, Negative, Signal }

/** What a toast's button does. The ViewModel decides what each one means. */
enum class ToastAction(val label: String) { Undo("Undo"), Retry("Try again") }

data class ToastMessage(
    val text: String,
    val tone: ToastTone = ToastTone.Positive,
    val action: ToastAction? = null,
    // Bumped for every message so repeating the same text still restarts the toast.
    val id: Long = 0,
)

/**
 * Paints the base surface color followed by 1:1 nearest-neighbour tiled paper grain.
 */
fun Modifier.porcelainSurface(backgroundColor: Color): Modifier = composed {
    val context = LocalContext.current
    val grainBrush = remember(context) {
        val options = BitmapFactory.Options().apply { inScaled = false }
        val bitmap = BitmapFactory.decodeResource(context.resources, R.drawable.surface_grain, options)
        bitmap?.asImageBitmap()?.let { imageBitmap ->
            ShaderBrush(ImageShader(imageBitmap, TileMode.Repeated, TileMode.Repeated))
        }
    }
    this.drawBehind {
        drawRect(color = backgroundColor)
        if (grainBrush != null) {
            drawRect(brush = grainBrush)
        }
    }
}

/**
 * Draws the 1px structural hairline and the 1px inset surface rim on the edge facing content.
 */
fun Modifier.surfaceEdge(edge: RimEdge): Modifier = composed {
    val colors = PorcelainTheme.colors
    this.drawWithContent {
        drawContent()
        val stroke = 1.dp.toPx()
        when (edge) {
            RimEdge.Bottom -> {
                drawLine(
                    color = colors.surfaceRim,
                    start = Offset(0f, size.height - stroke * 1.5f),
                    end = Offset(size.width, size.height - stroke * 1.5f),
                    strokeWidth = stroke,
                )
                drawLine(
                    color = colors.line,
                    start = Offset(0f, size.height - stroke * 0.5f),
                    end = Offset(size.width, size.height - stroke * 0.5f),
                    strokeWidth = stroke,
                )
            }
            RimEdge.Top -> {
                drawLine(
                    color = colors.line,
                    start = Offset(0f, stroke * 0.5f),
                    end = Offset(size.width, stroke * 0.5f),
                    strokeWidth = stroke,
                )
                drawLine(
                    color = colors.surfaceRim,
                    start = Offset(0f, stroke * 1.5f),
                    end = Offset(size.width, stroke * 1.5f),
                    strokeWidth = stroke,
                )
            }
        }
    }
}

/**
 * Draws two 1px inset polylines inside a rounded rect to create an engraved bevel while held.
 */
private fun DrawScope.drawBevel(
    cornerRadiusPx: Float,
    topLeftColor: Color,
    bottomRightColor: Color,
    insetPx: Float = 0.5.dp.toPx(),
    strokeWidthPx: Float = 1.dp.toPx(),
) {
    val left = insetPx
    val top = insetPx
    val right = size.width - insetPx
    val bottom = size.height - insetPx
    val r = cornerRadiusPx.coerceAtMost((right - left) / 2f).coerceAtMost((bottom - top) / 2f)

    val topLeftPath = Path().apply {
        moveTo(left, bottom - r)
        lineTo(left, top + r)
        arcTo(Rect(left, top, left + r * 2, top + r * 2), 180f, 90f, false)
        lineTo(right - r, top)
    }
    val bottomRightPath = Path().apply {
        moveTo(right, top + r)
        lineTo(right, bottom - r)
        arcTo(Rect(right - r * 2, bottom - r * 2, right, bottom), 0f, 90f, false)
        lineTo(left + r, bottom)
    }

    drawPath(topLeftPath, color = topLeftColor, style = Stroke(width = strokeWidthPx, cap = StrokeCap.Round))
    drawPath(bottomRightPath, color = bottomRightColor, style = Stroke(width = strokeWidthPx, cap = StrokeCap.Round))
}


/**
 * 2dp accent outline while the control has keyboard / D-pad / Switch Access focus (flipbook's :focus-visible).
 */
fun Modifier.focusRing(interactionSource: MutableInteractionSource, shape: Shape): Modifier = composed {
    val focused by interactionSource.collectIsFocusedAsState()
    // Like :focus-visible, only for keyboard / D-pad / switch navigation, never after a touch.
    val keyboard = LocalInputModeManager.current.inputMode == InputMode.Keyboard
    val colors = PorcelainTheme.colors
    if (focused && keyboard) this.border(2.dp, colors.accent, shape) else this
}

@Composable
fun TactileButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: TactileButtonVariant = TactileButtonVariant.Neutral,
    @DrawableRes iconRes: Int? = null,
    enabled: Boolean = true,
) {
    val colors = PorcelainTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) DesignMotion.ScaleButton else 1f,
        animationSpec = controlSpec(),
        label = "buttonScale",
    )

    val containerColor by animateColorAsState(
        targetValue = when (variant) {
            TactileButtonVariant.Primary -> if (isPressed) colors.ctaPress else colors.cta
            TactileButtonVariant.Neutral, TactileButtonVariant.Destructive ->
                if (isPressed) colors.hover else colors.bg
        },
        animationSpec = controlSpec(),
        label = "buttonFill",
    )

    val contentColor = when (variant) {
        TactileButtonVariant.Primary -> colors.onCta
        TactileButtonVariant.Neutral -> colors.ink
        TactileButtonVariant.Destructive -> colors.neg
    }

    val shape = RoundedCornerShape(DesignRadii.Control)

    Row(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.4f
            }
            .heightIn(min = MinTouchTarget)
            .clip(shape)
            .background(containerColor, shape)
            .then(
                // Neutral buttons carry flipbook's 1px rule-strong border; filled ones don't need it.
                if (variant == TactileButtonVariant.Primary) Modifier else Modifier.border(1.dp, colors.lineStrong, shape),
            )
            .drawWithContent {
                drawContent()
                if (isPressed && enabled) {
                    val isFilled = variant == TactileButtonVariant.Primary
                    drawBevel(
                        cornerRadiusPx = DesignRadii.Control.toPx(),
                        topLeftColor = if (isFilled) colors.pressCtaBevelTopLeft else colors.pressBevelTopLeft,
                        bottomRightColor = if (isFilled) colors.pressCtaBevelBottomRight else colors.pressBevelBottomRight,
                    )
                }
            }
            .focusRing(interactionSource, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (iconRes != null) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(7.dp))
        }
        Text(
            text = text,
            color = contentColor,
            style = DesignType.Label,
        )
    }
}

/**
 * Borderless icon control. [toggled] makes it a switch for accessibility (announced on/off);
 * [label] puts a caption under the glyph for actions whose icon alone is ambiguous.
 */
@Composable
fun TactileIconButton(
    @DrawableRes iconRes: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    destructive: Boolean = false,
    enabled: Boolean = true,
    toggled: Boolean? = null,
    label: String? = null,
    size: Dp = MinTouchTarget,
    iconSize: Dp = 22.dp,
) {
    val colors = PorcelainTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressed = isPressed && enabled

    val scale by animateFloatAsState(
        targetValue = if (pressed) DesignMotion.ScaleCompact else 1f,
        animationSpec = controlSpec(),
        label = "iconButtonScale",
    )

    val fill by animateColorAsState(
        targetValue = if (pressed) colors.hover else Color.Transparent,
        animationSpec = controlSpec(),
        label = "iconButtonFill",
    )

    val glyphColor = when {
        active -> colors.accent
        destructive -> colors.neg
        else -> colors.ink2
    }
    val shape = RoundedCornerShape(DesignRadii.Control)

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .heightIn(min = size.coerceAtLeast(MinTouchTarget))
            .widthIn(min = size.coerceAtLeast(MinTouchTarget))
            .alpha(if (enabled) 1f else 0.32f)
            .clip(shape)
            .background(fill, shape)
            .drawWithContent {
                drawContent()
                if (pressed) {
                    drawBevel(
                        cornerRadiusPx = DesignRadii.Control.toPx(),
                        topLeftColor = colors.pressBevelTopLeft,
                        bottomRightColor = colors.pressBevelBottomRight,
                    )
                }
            }
            .focusRing(interactionSource, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = if (toggled != null) Role.Switch else Role.Button,
                onClick = onClick,
            )
            .semantics(mergeDescendants = true) {
                this.contentDescription = contentDescription
                if (toggled != null) toggleableState = ToggleableState(toggled)
                if (!enabled) disabled()
            },
        contentAlignment = Alignment.Center,
    ) {
        if (label == null) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = glyphColor,
                modifier = Modifier.size(iconSize),
            )
        } else {
            Column(
                modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = glyphColor,
                    modifier = Modifier.size(iconSize),
                )
                Text(
                    text = label,
                    color = if (destructive) colors.neg else colors.ink2,
                    style = DesignType.Meta,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

/** Captures shorter than this show no busy state at all; the shutter just stays put. */
private const val SignalDelayMs = 400L

/**
 * Print Ink shutter button echoing icons/apps/pastecam.svg: 3-arc dashed ring + engraved Print Ink core.
 * The core stays filled while capturing; a slow capture (over 400ms) shows the flipbook signal inside it.
 */
@Composable
fun PrintInkShutterButton(
    isCapturing: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PorcelainTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressed = isPressed && !isCapturing

    var showSignal by remember { mutableStateOf(false) }
    LaunchedEffect(isCapturing) {
        showSignal = false
        if (isCapturing) {
            delay(SignalDelayMs)
            showSignal = true
        }
    }

    val scale by animateFloatAsState(
        targetValue = if (pressed) DesignMotion.ScaleButton else 1f,
        animationSpec = controlSpec(),
        label = "shutterScale",
    )

    val coreColor by animateColorAsState(
        targetValue = if (pressed || isCapturing) colors.ctaPress else colors.cta,
        animationSpec = controlSpec(),
        label = "shutterFill",
    )

    val dotAlpha by animateFloatAsState(
        targetValue = if (isCapturing) 0f else 0.92f,
        animationSpec = controlSpec(),
        label = "shutterDot",
    )

    val shape = CircleShape
    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .size(72.dp)
            .clip(shape)
            .focusRing(interactionSource, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = !isCapturing,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = if (isCapturing) "Taking photo" else "Take photo and copy it" },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(72.dp)) {
            val strokePx = 3.5.dp.toPx()
            val inset = strokePx / 2f + 1.dp.toPx()
            val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
            val topLeft = Offset(inset, inset)
            val ringBrush = Brush.linearGradient(
                colors = listOf(
                    colors.printInkStopStart,
                    colors.printInkStopMid,
                    colors.printInkStopEnd,
                ),
                start = Offset(0f, 0f),
                end = Offset(size.width, size.height),
            )
            for (angle in listOf(-70f, 50f, 170f)) {
                drawArc(
                    brush = ringBrush,
                    startAngle = angle,
                    sweepAngle = 78f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
            }
        }

        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(CircleShape)
                .background(coreColor, CircleShape)
                .drawWithContent {
                    drawContent()
                    if (pressed) {
                        val stroke = 1.5.dp.toPx()
                        val inset = stroke / 2f
                        val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
                        drawArc(
                            color = colors.pressCtaBevelTopLeft,
                            startAngle = 135f,
                            sweepAngle = 180f,
                            useCenter = false,
                            topLeft = Offset(inset, inset),
                            size = arcSize,
                            style = Stroke(width = stroke),
                        )
                        drawArc(
                            color = colors.pressCtaBevelBottomRight,
                            startAngle = -45f,
                            sweepAngle = 180f,
                            useCenter = false,
                            topLeft = Offset(inset, inset),
                            size = arcSize,
                            style = Stroke(width = stroke),
                        )
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .alpha(dotAlpha)
                    .clip(CircleShape)
                    .background(colors.onCta),
            )
            if (showSignal) Signal(color = colors.onCta, compact = true)
        }
    }
}

private val SignalMarks = listOf('.', '+', '.', '*', '.', '+', '.', '*', '.', '+', '.')
private const val SignalPeriodMs = 1_800L
private const val SignalStaggerMs = 72L

/**
 * Flipbook's Signal: a row of `.+.*` marks, each pulsing from 20% to full opacity in a slow stepped wave
 * (1.8s, 5 steps, 72ms stagger). Static at full opacity when animations are removed.
 */
@Composable
fun Signal(
    modifier: Modifier = Modifier,
    color: Color = PorcelainTheme.colors.signal,
    compact: Boolean = false,
) {
    val reduced = LocalReducedMotion.current
    val marks = if (compact) SignalMarks.take(4) else SignalMarks
    var elapsed by remember { mutableLongStateOf(0L) }
    if (!reduced) {
        LaunchedEffect(Unit) {
            // Ticks at the stagger interval only; nothing redraws between steps.
            while (true) {
                delay(SignalStaggerMs)
                elapsed += SignalStaggerMs
            }
        }
    }
    Row(modifier = modifier) {
        marks.forEachIndexed { index, mark ->
            Text(
                text = mark.toString(),
                color = color,
                style = DesignType.Mono,
                modifier = Modifier
                    .width(9.dp)
                    .alpha(if (reduced) 1f else signalOpacity(elapsed - index * SignalStaggerMs)),
            )
        }
    }
}

/** keyframes signal-wave { 0%, 35%, 100% { 0.2 } 17% { 1 } } sampled with steps(5, end). */
private fun signalOpacity(t: Long): Float {
    if (t < 0) return 0.2f
    val step = ((t % SignalPeriodMs) * 5 / SignalPeriodMs).toInt() // 0..4
    val p = step / 5f
    return when {
        p <= 0.17f -> 0.2f + 0.8f * (p / 0.17f)
        p <= 0.35f -> 1f - 0.8f * ((p - 0.17f) / 0.18f)
        else -> 0.2f
    }
}

/** Formats zoom cleanly: whole numbers as `1x`, `2x`, `5x`; fractional values as `0.5x`, `2.4x`. */
fun formatZoomRatio(ratio: Float): String {
    val tenth = (ratio * 10f).roundToInt() / 10f
    val whole = tenth.roundToInt()
    return if (abs(tenth - whole) < 0.05f) "${whole}×" else "${"%.1f".format(tenth)}×"
}


/**
 * Flipbook's toast: inverted ink chip with an optional action button and a dismiss ✕.
 * Errors and actions get the longer read time; the host clears [message] via [onDismiss].
 */
@Composable
fun PorcelainToast(
    message: ToastMessage?,
    onAction: (ToastAction) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PorcelainTheme.colors
    // The toast sits on the opposite surface, so it reads over bright paper and dark scenes alike.
    val inverse = if (colors.isDark) PorcelainLightColors else PorcelainDarkColors
    val reduced = LocalReducedMotion.current

    LaunchedEffect(message?.id) {
        val msg = message ?: return@LaunchedEffect
        delay(if (msg.action != null) DesignMotion.ToastWithActionMs else DesignMotion.ToastPlainMs)
        onDismiss()
    }

    var lastMessage by remember { mutableStateOf(message) }
    if (message != null) lastMessage = message

    AnimatedVisibility(
        visible = message != null,
        enter = if (reduced) fadeIn(snap()) else fadeIn(tween(DesignMotion.ToastMs, easing = ControlEasing)) +
            slideInVertically(tween(DesignMotion.ToastMs, easing = ControlEasing)) { it / 4 },
        exit = if (reduced) fadeOut(snap()) else fadeOut(tween(DesignMotion.ToastMs, easing = ControlEasing)),
        modifier = modifier,
    ) {
        val msg = lastMessage ?: return@AnimatedVisibility
        val textColor = when (msg.tone) {
            ToastTone.Positive -> colors.bg
            ToastTone.Negative -> inverse.neg
            ToastTone.Signal -> inverse.ink2
        }
        val shape = RoundedCornerShape(DesignRadii.Control)
        Row(
            modifier = Modifier
                .shadow(
                    elevation = 8.dp,
                    shape = shape,
                    ambientColor = Color.Black.copy(alpha = 0.16f),
                    spotColor = Color.Black.copy(alpha = 0.16f),
                )
                .clip(shape)
                .background(colors.ink, shape)
                .heightIn(min = MinTouchTarget)
                .padding(start = 14.dp, end = 2.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = msg.text,
                color = textColor,
                style = DesignType.Label,
                modifier = Modifier.weight(1f, fill = false).padding(vertical = 8.dp),
            )
            Spacer(Modifier.width(6.dp))
            msg.action?.let { action ->
                ToastButton(label = action.label, onClick = { onDismiss(); onAction(action) })
            }
            ToastButton(label = null, onClick = onDismiss)
        }
    }
}

@Composable
private fun ToastButton(label: String?, onClick: () -> Unit) {
    val colors = PorcelainTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(if (isPressed) 0.98f else 1f, controlSpec(), label = "toastButtonScale")
    val pill = RoundedCornerShape(DesignRadii.Control)
    Box(
        modifier = Modifier
            .height(MinTouchTarget)
            .widthIn(min = MinTouchTarget)
            .focusRing(interactionSource, pill)
            .clickable(interactionSource = interactionSource, indication = null, role = Role.Button, onClick = onClick)
            .semantics { if (label == null) contentDescription = "Dismiss" },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .clip(pill)
                .background(colors.bg.copy(alpha = if (isPressed) 0.26f else if (label != null) 0.16f else 0f), pill)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (label != null) {
                Text(text = label, color = colors.bg, style = DesignType.Label.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold))
            } else {
                Icon(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = null,
                    tint = colors.bg.copy(alpha = 0.8f),
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}
