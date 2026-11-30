package com.pastecamera.ui.components

// UI primitives: press springs, buttons, the glass shutter and the glass toast.

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pastecamera.R
import com.pastecamera.ui.theme.DesignMotion
import com.pastecamera.ui.theme.DesignRadii
import com.pastecamera.ui.theme.DesignType
import com.pastecamera.ui.theme.LocalReducedMotion
import com.pastecamera.ui.theme.MinTouchTarget
import com.pastecamera.ui.theme.PorcelainDarkColors
import com.pastecamera.ui.theme.PorcelainTheme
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

/** Colour/opacity transition (120ms, flipbook easing), or an instant change when the system has animations removed. */
@Composable
fun <T> controlSpec(durationMs: Int = DesignMotion.ControlMs): FiniteAnimationSpec<T> =
    if (LocalReducedMotion.current) snap() else tween(durationMs, easing = ControlEasing)

/** Springy motion for presses, slides and pops: a small overshoot that settles fast. */
@Composable
fun <T> pressSpring(bouncy: Boolean = false): FiniteAnimationSpec<T> = when {
    LocalReducedMotion.current -> snap()
    bouncy -> spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow)
    else -> spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium)
}

/** Labels and glyphs on glass: white with a soft shadow so they hold up over bright and busy scenes. */
val GlassContent = Color(0xFFF7F6F2)
val GlassTextShadow = Shadow(color = Color.Black.copy(alpha = 0.45f), offset = Offset(0f, 1f), blurRadius = 4f)
fun TextStyle.onGlass(): TextStyle = copy(color = GlassContent, shadow = GlassTextShadow)

/** Dark glass over the camera: enough tint that white labels stay legible on white paper. */
val CameraGlassTint = Color(0x40101214)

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
 * 2dp accent outline while the control has keyboard / D-pad / Switch Access focus (flipbook's :focus-visible).
 */
fun Modifier.focusRing(interactionSource: MutableInteractionSource, shape: Shape): Modifier = composed {
    val focused by interactionSource.collectIsFocusedAsState()
    // Like :focus-visible, only for keyboard / D-pad / switch navigation, never after a touch.
    val keyboard = LocalInputModeManager.current.inputMode == InputMode.Keyboard
    val colors = PorcelainTheme.colors
    if (focused && keyboard) this.border(2.dp, colors.accent, shape) else this
}

/** Fades and springs content up into place once, when it first appears. */
fun Modifier.entrance(delayMs: Int = 0): Modifier = composed {
    val reduced = LocalReducedMotion.current
    var shown by remember { mutableStateOf(reduced) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(delayMs.toLong())
        shown = true
    }
    val p by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = if (reduced) snap() else spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessLow),
        label = "entrance",
    )
    graphicsLayer {
        alpha = p.coerceIn(0f, 1f)
        val s = 0.92f + 0.08f * p
        scaleX = s
        scaleY = s
        translationY = (1f - p) * 12.dp.toPx()
    }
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
        animationSpec = pressSpring(),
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
                // Neutral buttons carry a 1px border; filled ones don't need it.
                if (variant == TactileButtonVariant.Primary) Modifier else Modifier.border(1.dp, colors.lineStrong, shape),
            )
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
 * [glyphTint] overrides the default ink colour, e.g. for glyphs sitting on glass.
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
    glyphTint: Color? = null,
) {
    val colors = PorcelainTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressed = isPressed && enabled

    val scale by animateFloatAsState(
        targetValue = if (pressed) DesignMotion.ScaleCompact else 1f,
        animationSpec = pressSpring(bouncy = true),
        label = "iconButtonScale",
    )

    val fill by animateColorAsState(
        targetValue = if (pressed) (glyphTint?.copy(alpha = 0.16f) ?: colors.hover) else Color.Transparent,
        animationSpec = controlSpec(),
        label = "iconButtonFill",
    )

    val glyphColor = when {
        active -> colors.accent
        destructive -> colors.neg
        else -> glyphTint ?: colors.ink2
    }
    val shape = if (label == null) CircleShape else RoundedCornerShape(DesignRadii.Control)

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

/**
 * Shutter: a white ring around a Print Ink core. Pressing springs it in; while a capture runs the core
 * shrinks and darkens, then springs back when the photo lands.
 */
@Composable
fun ShutterButton(
    isCapturing: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PorcelainTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressed = isPressed && !isCapturing

    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.9f else 1f,
        animationSpec = pressSpring(bouncy = true),
        label = "shutterScale",
    )
    val coreScale by animateFloatAsState(
        targetValue = if (isCapturing) 0.78f else 1f,
        animationSpec = pressSpring(bouncy = true),
        label = "shutterCore",
    )
    val coreDim by animateFloatAsState(
        targetValue = if (pressed || isCapturing) 0.22f else 0f,
        animationSpec = controlSpec(),
        label = "shutterDim",
    )
    val ringColor = if (colors.isDark) Color.White.copy(alpha = 0.92f) else colors.ink.copy(alpha = 0.85f)

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .size(72.dp)
            .clip(CircleShape)
            .focusRing(interactionSource, CircleShape)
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
            val stroke = 3.5.dp.toPx()
            drawCircle(color = ringColor, radius = size.minDimension / 2f - stroke / 2f, style = Stroke(stroke))
            val coreRadius = 27.dp.toPx() * coreScale
            drawCircle(
                brush = Brush.radialGradient(
                    0f to Color(0xFFDA8A52),
                    0.6f to colors.cta,
                    1f to Color(0xFF7D3F1C),
                    center = Offset(center.x - coreRadius * 0.3f, center.y - coreRadius * 0.4f),
                    radius = coreRadius * 1.6f,
                ),
                radius = coreRadius,
            )
            if (coreDim > 0f) drawCircle(Color.Black.copy(alpha = coreDim), radius = coreRadius)
            // Soft highlight across the top of the core.
            drawCircle(
                brush = Brush.verticalGradient(
                    0f to Color.White.copy(alpha = 0.32f),
                    0.5f to Color.Transparent,
                    startY = center.y - coreRadius,
                    endY = center.y + coreRadius,
                ),
                radius = coreRadius - 1.dp.toPx(),
            )
        }
    }
}

/** Formats zoom cleanly: whole numbers as `1x`, `2x`, `5x`; fractional values as `0.5x`, `2.4x`. */
fun formatZoomRatio(ratio: Float): String {
    val tenth = (ratio * 10f).roundToInt() / 10f
    val whole = tenth.roundToInt()
    return if (abs(tenth - whole) < 0.05f) "${whole}×" else "${"%.1f".format(tenth)}×"
}

/**
 * Glass toast with an optional action button and a dismiss ✕. With a [backdrop] the glass bends what's behind
 * it; without one (e.g. over a sheet) it is a darker tinted pane. Errors and actions get the longer read time;
 * the host clears [message] via [onDismiss].
 */
@Composable
fun GlassToast(
    message: ToastMessage?,
    onAction: (ToastAction) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    backdrop: GlassBackdrop? = null,
) {
    val reduced = LocalReducedMotion.current

    LaunchedEffect(message?.id) {
        val msg = message ?: return@LaunchedEffect
        kotlinx.coroutines.delay(if (msg.action != null) DesignMotion.ToastWithActionMs else DesignMotion.ToastPlainMs)
        onDismiss()
    }

    var lastMessage by remember { mutableStateOf(message) }
    if (message != null) lastMessage = message

    AnimatedVisibility(
        visible = message != null,
        enter = if (reduced) fadeIn(snap()) else fadeIn(tween(DesignMotion.ToastMs)) +
            scaleIn(
                spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow),
                initialScale = 0.86f,
                transformOrigin = TransformOrigin(0.5f, 1f),
            ) +
            slideInVertically(spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow)) { it / 2 },
        exit = if (reduced) fadeOut(snap()) else fadeOut(tween(DesignMotion.ToastMs)) +
            scaleOut(tween(DesignMotion.ToastMs), targetScale = 0.94f),
        modifier = modifier,
    ) {
        val msg = lastMessage ?: return@AnimatedVisibility
        val textColor = when (msg.tone) {
            ToastTone.Positive -> GlassContent
            ToastTone.Negative -> PorcelainDarkColors.neg
            ToastTone.Signal -> PorcelainDarkColors.ink2
        }
        val radius = MinTouchTarget / 2
        Row(
            modifier = Modifier
                .shadow(elevation = 10.dp, shape = RoundedCornerShape(radius), ambientColor = Color.Black.copy(alpha = 0.2f), spotColor = Color.Black.copy(alpha = 0.2f))
                .liquidGlass(
                    cornerRadius = radius,
                    tint = if (backdrop != null) CameraGlassTint else Color(0xD9181A1E),
                    backdrop = backdrop,
                )
                .heightIn(min = MinTouchTarget)
                .padding(start = 18.dp, end = 4.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = msg.text,
                style = DesignType.Label.onGlass().copy(color = textColor),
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
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(if (isPressed) 0.92f else 1f, pressSpring(bouncy = true), label = "toastButtonScale")
    val pill = RoundedCornerShape(50)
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
                .background(Color.White.copy(alpha = if (isPressed) 0.26f else if (label != null) 0.16f else 0f), pill)
                .padding(horizontal = 10.dp, vertical = 5.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (label != null) {
                Text(text = label, style = DesignType.Label.onGlass().copy(fontWeight = FontWeight.SemiBold))
            } else {
                Icon(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = null,
                    tint = GlassContent.copy(alpha = 0.85f),
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}
