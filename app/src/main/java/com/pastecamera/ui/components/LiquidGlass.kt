package com.pastecamera.ui.components

// Liquid glass: controls that bend the live content behind them at their rim (AGSL lens shader), with a faint
// colour split and a specular edge. Android 13+ gets the lens; 12 gets frosted blur; older gets a plain tint.

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** What glass placed over a [glassBackdropSource] sees through: that content, recorded once per frame. */
@Stable
class GlassBackdrop {
    internal var layer: GraphicsLayer? by mutableStateOf(null)
    internal var positionInRoot: Offset by mutableStateOf(Offset.Zero)
}

@Composable
fun rememberGlassBackdrop(): GlassBackdrop = remember { GlassBackdrop() }

/**
 * Records this content into a layer that [liquidGlass] samples. Put it on the content only, never on a parent
 * of the glass itself, or the glass would sample its own drawing.
 */
fun Modifier.glassBackdropSource(backdrop: GlassBackdrop): Modifier = composed {
    val layer = rememberGraphicsLayer()
    DisposableEffect(backdrop, layer) {
        backdrop.layer = layer
        onDispose { if (backdrop.layer === layer) backdrop.layer = null }
    }
    this
        .onGloballyPositioned { backdrop.positionInRoot = it.positionInRoot() }
        .drawWithContent {
            layer.record { this@drawWithContent.drawContent() }
            drawLayer(layer)
        }
}

/**
 * A rounded glass surface. With a [backdrop] it shows that content through a lens that bends it inward over the
 * outer [bezel] (strongest right at the rim, untouched in the middle) and splits colour slightly there; without
 * one it is a tinted pane with the same specular rim. [tint] sits on top so labels stay readable.
 */
fun Modifier.liquidGlass(
    cornerRadius: Dp,
    tint: Color,
    backdrop: GlassBackdrop? = null,
    bezel: Dp = 20.dp,
    refraction: Dp = 16.dp,
    frost: Dp = 1.5.dp,
    rimLight: Float = 0.55f,
): Modifier = composed {
    val glassLayer = rememberGraphicsLayer()
    var position by remember { mutableStateOf(Offset.Zero) }
    val shader = remember { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) GlassShader() else null }

    this
        .onGloballyPositioned { position = it.positionInRoot() }
        .drawBehind {
            val radius = cornerRadius.toPx().coerceAtMost(size.minDimension / 2f)
            val outline = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(radius))) }

            val source = backdrop?.layer
            if (source != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val frostPx = frost.toPx()
                glassLayer.renderEffect = if (shader != null) {
                    shader.effect(size.width, size.height, radius, bezel.toPx(), refraction.toPx(), frostPx)
                } else {
                    RenderEffect.createBlurEffect(frostPx * 6f, frostPx * 6f, Shader.TileMode.CLAMP)
                }.asComposeRenderEffect()
                val offset = backdrop.positionInRoot - position
                glassLayer.record { translate(offset.x, offset.y) { drawLayer(source) } }
                clipPath(outline) { drawLayer(glassLayer) }
            }

            drawPath(outline, tint)
            // Specular rim: bright where light from the top-left hits, faint on the far edge.
            drawPath(
                outline,
                brush = Brush.linearGradient(
                    0f to Color.White.copy(alpha = rimLight),
                    0.45f to Color.White.copy(alpha = rimLight * 0.15f),
                    1f to Color.White.copy(alpha = rimLight * 0.45f),
                    start = Offset.Zero,
                    end = Offset(size.width, size.height),
                ),
                style = Stroke(width = 1.dp.toPx()),
            )
        }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class GlassShader {
    private val shader = RuntimeShader(GLASS_AGSL)

    fun effect(width: Float, height: Float, radius: Float, bezel: Float, refraction: Float, frost: Float): RenderEffect {
        shader.setFloatUniform("size", width, height)
        shader.setFloatUniform("radius", radius)
        shader.setFloatUniform("bezel", bezel.coerceAtMost(minOf(width, height) / 2f))
        shader.setFloatUniform("refraction", refraction)
        shader.setFloatUniform("chroma", 0.12f)
        val lens = RenderEffect.createRuntimeShaderEffect(shader, "content")
        if (frost <= 0f) return lens
        // Frost first, then bend: the lens works on the softened image like real glass with a slight haze.
        return RenderEffect.createChainEffect(lens, RenderEffect.createBlurEffect(frost, frost, Shader.TileMode.CLAMP))
    }
}

private const val GLASS_AGSL = """
uniform shader content;
uniform float2 size;
uniform float radius;
uniform float bezel;
uniform float refraction;
uniform float chroma;

float roundRectSdf(float2 p, float2 halfSize, float r) {
    float2 q = abs(p) - halfSize + r;
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float2 p = coord - halfSize;
    float d = roundRectSdf(p, halfSize, radius);
    float depth = -d;
    if (depth <= 0.0 || depth >= bezel) return content.eval(coord);

    // Circular lens profile: flat for most of the bezel, steep right at the rim.
    float t = 1.0 - depth / bezel;
    float bend = 1.0 - sqrt(1.0 - t * t);

    float e = 0.75;
    float2 n = float2(
        roundRectSdf(p + float2(e, 0.0), halfSize, radius) - roundRectSdf(p - float2(e, 0.0), halfSize, radius),
        roundRectSdf(p + float2(0.0, e), halfSize, radius) - roundRectSdf(p - float2(0.0, e), halfSize, radius));
    n = n / max(length(n), 0.0001);

    // Sample from further inside: content near the rim is pulled in, like looking through a convex edge.
    float2 offset = -n * bend * refraction;
    half4 r = content.eval(coord + offset * (1.0 + chroma));
    half4 g = content.eval(coord + offset);
    half4 b = content.eval(coord + offset * (1.0 - chroma));
    return half4(r.r, g.g, b.b, g.a);
}
"""
