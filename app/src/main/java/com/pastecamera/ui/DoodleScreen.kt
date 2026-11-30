package com.pastecamera.ui

// Full-screen freehand doodle editor over the captured image with undo (including Clear), swatches and brush sizes.

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pastecamera.R
import com.pastecamera.storage.DoodleRenderer
import com.pastecamera.storage.DoodleStroke
import com.pastecamera.ui.components.TactileButton
import com.pastecamera.ui.components.TactileButtonVariant
import com.pastecamera.ui.components.focusRing
import com.pastecamera.ui.components.TactileIconButton
import com.pastecamera.ui.theme.DesignRadii
import com.pastecamera.ui.theme.DesignType
import com.pastecamera.ui.theme.MinTouchTarget
import com.pastecamera.ui.theme.PorcelainTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private data class Swatch(val name: String, val color: Color)

private val DoodlePalette = listOf(
    Swatch("Copper", Color(0xFFB86532)),
    Swatch("Red", Color(0xFFDF4B43)),
    Swatch("Amber", Color(0xFFE5A030)),
    Swatch("White", Color(0xFFFCFBF9)),
    Swatch("Black", Color(0xFF181A1F)),
)

private data class BrushSize(val name: String, val widthFraction: Float, val dot: androidx.compose.ui.unit.Dp)

private val StrokeWidthOptions = listOf(
    BrushSize("Thin", 0.007f, 6.dp),
    BrushSize("Medium", 0.014f, 10.dp),
    BrushSize("Thick", 0.025f, 15.dp),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DoodleScreen(
    uri: Uri,
    onDone: (List<DoodleStroke>) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val colors = PorcelainTheme.colors

    var imageBitmap by remember(uri) { mutableStateOf<ImageBitmap?>(null) }
    var selectedColor by remember { mutableStateOf(DoodlePalette.first().color) }
    var selectedWidth by remember { mutableFloatStateOf(StrokeWidthOptions[1].widthFraction) }
    val strokes = remember { mutableStateListOf<DoodleStroke>() }
    // Every edit pushes the previous stroke list, so Undo also brings back a Clear.
    val history = remember { mutableStateListOf<List<DoodleStroke>>() }
    var confirmDiscard by remember { mutableStateOf(false) }

    fun commit(change: () -> Unit) {
        history += strokes.toList()
        change()
    }
    fun undo() {
        val previous = history.removeLastOrNull() ?: return
        strokes.clear()
        strokes.addAll(previous)
    }
    val requestClose = { if (strokes.isEmpty()) onDismiss() else confirmDiscard = true }

    BackHandler(onBack = requestClose)

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            containerColor = colors.bg,
            shape = RoundedCornerShape(DesignRadii.Window),
            title = {
                Text(
                    "Discard your drawing?",
                    style = DesignType.Section,
                    color = colors.ink,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            text = {
                Text(
                    "The photo stays as it was.",
                    style = DesignType.Body,
                    color = colors.ink2,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            // Both buttons in one equal-width row; AlertDialog's own slots right-align them.
            confirmButton = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TactileButton(
                        text = "Keep drawing",
                        onClick = { confirmDiscard = false },
                        modifier = Modifier.weight(1f),
                    )
                    TactileButton(
                        text = "Discard",
                        variant = TactileButtonVariant.Destructive,
                        onClick = {
                            confirmDiscard = false
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            },
        )
    }
    var activePoints by remember { mutableStateOf<List<Pair<Float, Float>>>(emptyList()) }
    var imageRect by remember { mutableStateOf(Rect.Zero) }

    LaunchedEffect(uri) {
        imageBitmap = withContext(Dispatchers.IO) {
            runCatching { DoodleRenderer.decodeSoftwareBitmap(context, uri).asImageBitmap() }.getOrNull()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg),
    ) {
        // Top bar: Close | Undo + Clear | Done
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.sub)
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            TactileIconButton(
                iconRes = R.drawable.ic_close,
                contentDescription = "Close",
                onClick = requestClose,
                iconSize = 22.dp,
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TactileIconButton(
                    iconRes = R.drawable.ic_undo,
                    contentDescription = "Undo",
                    enabled = history.isNotEmpty(),
                    onClick = ::undo,
                    iconSize = 22.dp,
                )
                TactileIconButton(
                    iconRes = R.drawable.ic_delete,
                    contentDescription = "Clear drawing",
                    destructive = true,
                    enabled = strokes.isNotEmpty(),
                    onClick = { commit { strokes.clear() } },
                    iconSize = 22.dp,
                )
            }

            TactileIconButton(
                iconRes = R.drawable.ic_check,
                contentDescription = "Apply doodle",
                active = true,
                onClick = {
                    if (strokes.isEmpty()) onDismiss() else onDone(strokes.toList())
                },
                iconSize = 24.dp,
            )
        }

        // Interactive drawing canvas over the fitted captured image
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(Color.Black),
        ) {
            val bitmap = imageBitmap
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(selectedColor, selectedWidth) {
                        detectTapGestures { offset ->
                            val rect = imageRect
                            if (rect.width <= 0f || rect.height <= 0f) return@detectTapGestures
                            if (!rect.contains(offset)) return@detectTapGestures
                            val nx = ((offset.x - rect.left) / rect.width).coerceIn(0f, 1f)
                            val ny = ((offset.y - rect.top) / rect.height).coerceIn(0f, 1f)
                            commit {
                                strokes += DoodleStroke(
                                    points = listOf(nx to ny),
                                    colorArgb = selectedColor.toArgb(),
                                    widthFraction = selectedWidth,
                                )
                            }
                        }
                    }
                    .pointerInput(selectedColor, selectedWidth) {
                        detectDragGestures(
                            onDragStart = { offset ->
                                val rect = imageRect
                                if (rect.width <= 0f || rect.height <= 0f) return@detectDragGestures
                                val nx = ((offset.x - rect.left) / rect.width).coerceIn(0f, 1f)
                                val ny = ((offset.y - rect.top) / rect.height).coerceIn(0f, 1f)
                                activePoints = listOf(nx to ny)
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                val rect = imageRect
                                if (rect.width <= 0f || rect.height <= 0f) return@detectDragGestures
                                val nx = ((change.position.x - rect.left) / rect.width).coerceIn(0f, 1f)
                                val ny = ((change.position.y - rect.top) / rect.height).coerceIn(0f, 1f)
                                activePoints = activePoints + (nx to ny)
                            },
                            onDragEnd = {
                                if (activePoints.isNotEmpty()) {
                                    val finished = DoodleStroke(
                                        points = activePoints,
                                        colorArgb = selectedColor.toArgb(),
                                        widthFraction = selectedWidth,
                                    )
                                    commit { strokes += finished }
                                    activePoints = emptyList()
                                }
                            },
                            onDragCancel = { activePoints = emptyList() },
                        )
                    },
            ) {
                if (bitmap == null) return@Canvas

                val bmpW = bitmap.width.toFloat()
                val bmpH = bitmap.height.toFloat()
                val scale = minOf(size.width / bmpW, size.height / bmpH)
                val drawW = bmpW * scale
                val drawH = bmpH * scale
                val left = (size.width - drawW) / 2f
                val top = (size.height - drawH) / 2f
                val rect = Rect(left, top, left + drawW, top + drawH)
                imageRect = rect

                drawImage(
                    image = bitmap,
                    dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
                    dstSize = IntSize(drawW.roundToInt(), drawH.roundToInt()),
                )

                val minDim = minOf(drawW, drawH)

                fun drawStroke(stroke: DoodleStroke) {
                    if (stroke.points.isEmpty()) return
                    val color = Color(stroke.colorArgb)
                    val widthPx = (stroke.widthFraction * minDim).coerceAtLeast(2f)
                    if (stroke.points.size == 1) {
                        val (nx, ny) = stroke.points[0]
                        drawCircle(
                            color = color,
                            radius = widthPx / 2f,
                            center = Offset(rect.left + nx * rect.width, rect.top + ny * rect.height),
                        )
                        return
                    }
                    val path = Path().apply {
                        val (fx, fy) = stroke.points[0]
                        moveTo(rect.left + fx * rect.width, rect.top + fy * rect.height)
                        for (i in 1 until stroke.points.size) {
                            val (px, py) = stroke.points[i - 1]
                            val (cx, cy) = stroke.points[i]
                            val mx = rect.left + (px + cx) * 0.5f * rect.width
                            val my = rect.top + (py + cy) * 0.5f * rect.height
                            quadraticTo(
                                rect.left + px * rect.width,
                                rect.top + py * rect.height,
                                mx,
                                my,
                            )
                        }
                        val (lx, ly) = stroke.points.last()
                        lineTo(rect.left + lx * rect.width, rect.top + ly * rect.height)
                    }
                    drawPath(
                        path = path,
                        color = color,
                        style = Stroke(
                            width = widthPx,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                    )
                }

                for (stroke in strokes) drawStroke(stroke)
                if (activePoints.isNotEmpty()) {
                    drawStroke(
                        DoodleStroke(
                            points = activePoints,
                            colorArgb = selectedColor.toArgb(),
                            widthFraction = selectedWidth,
                        ),
                    )
                }
            }
        }

        // Bottom tool bar: Color swatches | Brush sizes. Eight 48dp targets need 384dp, so narrow
        // phones put the brushes on a second line instead of clipping them.
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.sub)
                .navigationBarsPadding()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                for (swatch in DoodlePalette) {
                    val isSelected = swatch.color == selectedColor
                    val interaction = remember { MutableInteractionSource() }
                    // 48dp touch target around a 30dp swatch.
                    Box(
                        modifier = Modifier
                            .size(MinTouchTarget)
                            .clickable(
                                interactionSource = interaction,
                                indication = null,
                                role = Role.RadioButton,
                                onClick = { selectedColor = swatch.color },
                            )
                            .semantics {
                                contentDescription = "${swatch.name} ink"
                                selected = isSelected
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .focusRing(interaction, CircleShape)
                                .then(if (isSelected) Modifier.border(2.dp, colors.ink, CircleShape) else Modifier)
                                .padding(4.dp)
                                .clip(CircleShape)
                                .background(swatch.color, CircleShape)
                                // Outline every swatch so white reads on the light bar and black on the dark one.
                                .border(1.dp, colors.ink2.copy(alpha = 0.7f), CircleShape),
                        )
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                for (brush in StrokeWidthOptions) {
                    val isSelected = selectedWidth == brush.widthFraction
                    val interaction = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .size(MinTouchTarget)
                            .clip(CircleShape)
                            .focusRing(interaction, CircleShape)
                            .clickable(
                                interactionSource = interaction,
                                indication = null,
                                role = Role.RadioButton,
                                onClick = { selectedWidth = brush.widthFraction },
                            )
                            .semantics {
                                contentDescription = "${brush.name} brush"
                                selected = isSelected
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(brush.dot)
                                .clip(CircleShape)
                                .background(if (isSelected) colors.accent else colors.ink2),
                        )
                    }
                }
            }
        }
    }
}
