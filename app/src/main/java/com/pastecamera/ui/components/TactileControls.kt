package com.pastecamera.ui.components

// Porcelain Design System UI primitives: paper grain, surface rim, engraved press buttons, shutter, and status toast.

import android.graphics.BitmapFactory
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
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
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pastecamera.R
import com.pastecamera.ui.theme.DesignMotion
import com.pastecamera.ui.theme.DesignRadii
import com.pastecamera.ui.theme.DesignType
import com.pastecamera.ui.theme.PorcelainTheme
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

// Decelerating curve with zero overshoot matching Flipbook's --control-easing.
val ControlEasing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

enum class RimEdge { Top, Bottom }

enum class TactileButtonVariant { Primary, Neutral, Destructive }

enum class ToastTone { Positive, Negative, Signal }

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
        animationSpec = tween(DesignMotion.ControlMs, easing = ControlEasing),
        label = "buttonScale",
    )

    val containerColor by animateColorAsState(
        targetValue = when (variant) {
            TactileButtonVariant.Primary -> if (isPressed) colors.ctaPress else colors.cta
            TactileButtonVariant.Neutral, TactileButtonVariant.Destructive ->
                if (isPressed) colors.hover else colors.sub
        },
        animationSpec = tween(DesignMotion.ControlMs, easing = ControlEasing),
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
                alpha = if (enabled) 1f else 0.45f
            }
            .height(36.dp)
            .clip(shape)
            .background(containerColor, shape)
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
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp),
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
            maxLines = 1,
        )
    }
}

@Composable
fun TactileIconButton(
    @DrawableRes iconRes: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    destructive: Boolean = false,
    size: Dp = 44.dp,
    iconSize: Dp = 20.dp,
) {
    val colors = PorcelainTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (isPressed) DesignMotion.ScaleCompact else 1f,
        animationSpec = tween(DesignMotion.ControlMs, easing = ControlEasing),
        label = "iconButtonScale",
    )

    val fill by animateColorAsState(
        targetValue = if (isPressed) colors.hover else Color.Transparent,
        animationSpec = tween(DesignMotion.ControlMs, easing = ControlEasing),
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
            .height(size)
            .widthIn(min = size)
            .clip(shape)
            .background(fill, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = glyphColor,
            modifier = Modifier.size(iconSize),
        )
    }
}

/**
 * Print Ink shutter button echoing icons/apps/pastecam.svg: 3-arc dashed ring + engraved Print Ink core.
 * Shows a stepped Warm ASCII signal while capturing, then drops to 0% idle CPU/GPU.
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

    val scale by animateFloatAsState(
        targetValue = if (isPressed && !isCapturing) DesignMotion.ScaleButton else 1f,
        animationSpec = tween(DesignMotion.ControlMs, easing = ControlEasing),
        label = "shutterScale",
    )

    val coreColor by animateColorAsState(
        targetValue = when {
            isCapturing -> colors.sub
            isPressed -> colors.ctaPress
            else -> colors.cta
        },
        animationSpec = tween(DesignMotion.ControlMs, easing = ControlEasing),
        label = "shutterFill",
    )

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .size(72.dp)
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = !isCapturing,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = "Capture photo" },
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
                .then(
                    if (isCapturing) Modifier.border(1.dp, colors.lineStrong, CircleShape) else Modifier,
                )
                .drawWithContent {
                    drawContent()
                    if (isPressed && !isCapturing) {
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
            if (isCapturing) {
                WarmAsciiSignal()
            } else {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(colors.onCta.copy(alpha = 0.92f)),
                )
            }
        }
    }
}

/**
 * Stepped Warm ASCII waveform (`.`, `+`, `*`) shown only during active capture.
 */
@Composable
fun WarmAsciiSignal(modifier: Modifier = Modifier) {
    val colors = PorcelainTheme.colors
    val frames = remember { listOf(".+.", "+*+", ".*.", "+*+", "..+") }
    var index by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(125)
            index = (index + 1) % frames.size
        }
    }

    Text(
        text = frames[index],
        color = colors.signal,
        style = DesignType.Mono,
        modifier = modifier,
    )
}

/** Formats zoom cleanly: whole numbers as `1x`, `2x`, `5x`; fractional values as `0.5x`, `2.4x`. */
fun formatZoomRatio(ratio: Float): String {
    val tenth = (ratio * 10f).roundToInt() / 10f
    val whole = tenth.roundToInt()
    return if (abs(tenth - whole) < 0.05f) "${whole}×" else "${"%.1f".format(tenth)}×"
}

/**
 * Minimal Porcelain status toast (150ms glide, subtle shadow, no decorative status dots).
 */
@Composable
fun PorcelainToast(
    message: String?,
    tone: ToastTone,
    modifier: Modifier = Modifier,
) {
    val colors = PorcelainTheme.colors
    val textColor = when (tone) {
        ToastTone.Positive -> colors.ink
        ToastTone.Negative -> colors.neg
        ToastTone.Signal -> colors.ink2
    }

    AnimatedVisibility(
        visible = message != null,
        enter = fadeIn(tween(DesignMotion.ToastMs, easing = ControlEasing)) +
            slideInVertically(tween(DesignMotion.ToastMs, easing = ControlEasing)) { -10 },
        exit = fadeOut(tween(DesignMotion.ToastMs, easing = ControlEasing)) +
            slideOutVertically(tween(DesignMotion.ToastMs, easing = ControlEasing)) { -10 },
        modifier = modifier,
    ) {
        val text = message ?: return@AnimatedVisibility
        val shape = RoundedCornerShape(DesignRadii.Control)
        Box(
            modifier = Modifier
                .shadow(
                    elevation = 8.dp,
                    shape = shape,
                    ambientColor = Color.Black.copy(alpha = 0.14f),
                    spotColor = Color.Black.copy(alpha = 0.14f),
                )
                .clip(shape)
                .background(colors.bg, shape)
                .border(1.dp, colors.lineStrong, shape)
                .padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Text(
                text = text,
                color = textColor,
                style = DesignType.Label,
            )
        }
    }
}
