package com.pastecamera.ui

// Main camera screen: Porcelain chrome bars, gesture-driven viewfinder with transparent zoom chips, and capture sheets.

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.ViewGroup
import android.widget.ImageView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.ImageCapture
import androidx.camera.view.PreviewView
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pastecamera.R
import com.pastecamera.camera.CameraViewModel
import com.pastecamera.camera.CameraZoomState
import com.pastecamera.ui.components.ControlEasing
import com.pastecamera.ui.components.PorcelainToast
import com.pastecamera.ui.components.PrintInkShutterButton
import com.pastecamera.ui.components.RimEdge
import com.pastecamera.ui.components.TactileButton
import com.pastecamera.ui.components.TactileButtonVariant
import com.pastecamera.ui.components.TactileIconButton
import com.pastecamera.ui.components.formatZoomRatio
import com.pastecamera.ui.components.porcelainSurface
import com.pastecamera.ui.components.surfaceEdge
import com.pastecamera.ui.theme.DesignMotion
import com.pastecamera.ui.theme.DesignRadii
import com.pastecamera.ui.theme.DesignType
import com.pastecamera.ui.theme.PorcelainTheme
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CameraScreen(viewModel: CameraViewModel) {
    val context = LocalContext.current
    val colors = PorcelainTheme.colors
    val state by viewModel.state.collectAsStateWithLifecycle()
    val zoom by viewModel.zoomState.collectAsStateWithLifecycle()

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var activeToast by remember { mutableStateOf<String?>(null) }
    var showEmptyRecent by remember { mutableStateOf(false) }
    var focusPoint by remember { mutableStateOf<Offset?>(null) }
    var focusTick by remember { mutableLongStateOf(0L) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { hasPermission = it }

    LaunchedEffect(state.messageId) {
        val msg = state.message
        activeToast = msg
        if (msg != null) {
            delay(2_000)
            activeToast = null
        }
    }

    LaunchedEffect(focusTick) {
        if (focusPoint != null) {
            delay(850)
            focusPoint = null
        }
    }

    LaunchedEffect(Unit) {
        if (!hasPermission) permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    if (!hasPermission) {
        PermissionScreen { permissionLauncher.launch(Manifest.permission.CAMERA) }
        return
    }

    val lastCapture = state.lastCapture

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .porcelainSurface(colors.bg),
        ) {
            TopChromeBar(
                lastCapture = lastCapture,
                onOpenRecent = {
                    if (lastCapture != null) viewModel.openPreview() else showEmptyRecent = true
                },
            )

            // Live viewfinder with pinch-to-zoom, one-handed vertical drag zoom, double-tap zoom, and tap-to-focus.
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(Color(0xFF0E1013)),
            ) {
                CameraPreview(
                    viewModel = viewModel,
                    onFocusTap = { point ->
                        focusPoint = point
                        focusTick += 1
                    },
                    modifier = Modifier.fillMaxSize(),
                )

                focusPoint?.let { point ->
                    FocusReticle(point = point)
                }

                // Simple transparent zoom controls floating over the bottom of the viewfinder
                if (zoom.maxZoomRatio > zoom.minZoomRatio + 0.05f) {
                    TransparentZoomBar(
                        zoom = zoom,
                        onSelectRatio = viewModel::setZoomRatio,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 16.dp),
                    )
                }

                PorcelainToast(
                    message = activeToast,
                    tone = state.messageTone,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 12.dp, start = 16.dp, end = 16.dp),
                )
            }

            BottomControlDeck(
                flashMode = state.flashMode,
                isCapturing = state.isCapturing,
                onFlash = viewModel::cycleFlash,
                onFlip = viewModel::flipCamera,
                onCapture = viewModel::capture,
            )
        }

        if (state.showDoodle && lastCapture != null) {
            DoodleScreen(
                uri = lastCapture,
                onDone = viewModel::applyDoodle,
                onDismiss = viewModel::closeDoodle,
            )
        }
    }

    if (state.showPreview && lastCapture != null) {
        CaptureSheet(
            uri = lastCapture,
            onCopy = viewModel::copyAgain,
            onDraw = viewModel::openDoodle,
            onSave = viewModel::save,
            onShare = viewModel::share,
            onDelete = viewModel::delete,
            onDismiss = viewModel::closePreview,
        )
    }

    if (showEmptyRecent) {
        EmptyRecentSheet { showEmptyRecent = false }
    }
}

@Composable
private fun TopChromeBar(
    lastCapture: Uri?,
    onOpenRecent: () -> Unit,
) {
    val colors = PorcelainTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .porcelainSurface(colors.sub)
            .surfaceEdge(RimEdge.Bottom)
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Image(
                painter = painterResource(R.drawable.ic_launcher),
                contentDescription = null,
                modifier = Modifier
                    .size(26.dp)
                    .clip(RoundedCornerShape(7.dp)),
            )
            Text(
                text = "pastecam",
                color = colors.ink,
                style = DesignType.Section,
            )
        }

        LatestCaptureControl(uri = lastCapture, onClick = onOpenRecent)
    }
}

@Composable
private fun LatestCaptureControl(
    uri: Uri?,
    onClick: () -> Unit,
) {
    val colors = PorcelainTheme.colors
    if (uri == null) {
        TactileIconButton(
            iconRes = R.drawable.ic_file,
            contentDescription = "Open recent captures",
            onClick = onClick,
            size = 38.dp,
            iconSize = 21.dp,
        )
        return
    }

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) DesignMotion.ScaleCompact else 1f,
        animationSpec = tween(DesignMotion.ControlMs, easing = ControlEasing),
        label = "thumbPreviewScale",
    )
    val shape = RoundedCornerShape(DesignRadii.Control)

    Box(
        modifier = Modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .size(36.dp)
            .clip(shape)
            .border(1.dp, colors.lineStrong, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = "Open recent capture" },
    ) {
        UriImage(uri = uri, modifier = Modifier.fillMaxSize())
    }
}

@Composable
private fun CameraPreview(
    viewModel: CameraViewModel,
    onFocusTap: (Offset) -> Unit,
    modifier: Modifier = Modifier,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    AndroidView(
        modifier = modifier,
        factory = { context ->
            PreviewView(context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                scaleType = PreviewView.ScaleType.FILL_CENTER
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                viewModel.controller.bind(lifecycleOwner, this)

                var pinchActive = false

                val scaleDetector = ScaleGestureDetector(
                    context,
                    object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                        override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                            pinchActive = true
                            return true
                        }

                        override fun onScale(detector: ScaleGestureDetector): Boolean {
                            viewModel.controller.adjustZoomByScale(detector.scaleFactor)
                            return true
                        }

                        override fun onScaleEnd(detector: ScaleGestureDetector) {
                            pinchActive = false
                        }
                    },
                )

                val gestureDetector = GestureDetector(
                    context,
                    object : GestureDetector.SimpleOnGestureListener() {
                        override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                            if (pinchActive) return false
                            viewModel.controller.focusAndMeter(e.x, e.y, this@apply)
                            onFocusTap(Offset(e.x, e.y))
                            return true
                        }

                        override fun onDoubleTap(e: MotionEvent): Boolean {
                            viewModel.toggleQuickZoom()
                            return true
                        }

                        // One-handed vertical drag on the viewfinder adjusts linear zoom smoothly.
                        override fun onScroll(
                            e1: MotionEvent?,
                            e2: MotionEvent,
                            distanceX: Float,
                            distanceY: Float,
                        ): Boolean {
                            if (pinchActive || e2.pointerCount > 1) return false
                            if (abs(distanceY) <= abs(distanceX)) return false
                            val viewHeight = height.coerceAtLeast(1).toFloat()
                            val delta = distanceY / (viewHeight * 0.65f)
                            viewModel.controller.adjustZoomByLinearDelta(delta)
                            return true
                        }
                    },
                )

                setOnTouchListener { _, event ->
                    scaleDetector.onTouchEvent(event)
                    if (!scaleDetector.isInProgress) {
                        gestureDetector.onTouchEvent(event)
                    }
                    true
                }
            }
        },
    )
}

@Composable
private fun FocusReticle(point: Offset) {
    val colors = PorcelainTheme.colors
    val sizePx = with(LocalDensity.current) { 56.dp.toPx() }
    Box(
        modifier = Modifier
            .offset {
                IntOffset(
                    x = (point.x - sizePx / 2f).roundToInt(),
                    y = (point.y - sizePx / 2f).roundToInt(),
                )
            }
            .size(56.dp)
            .border(
                width = 2.dp,
                color = colors.accent,
                shape = RoundedCornerShape(DesignRadii.Control),
            ),
    )
}

/**
 * Simple translucent zoom pills (0.5x, 1x, 2x, 5x) floating over the viewfinder.
 * Displays the live ratio on the nearest chip during pinch/drag gestures.
 */
@Composable
private fun TransparentZoomBar(
    zoom: CameraZoomState,
    onSelectRatio: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PorcelainTheme.colors
    val presets = remember(zoom.minZoomRatio, zoom.maxZoomRatio) {
        buildZoomPresets(zoom.minZoomRatio, zoom.maxZoomRatio)
    }
    val activePreset = presets.minByOrNull { abs(it - zoom.zoomRatio) }
    val barShape = RoundedCornerShape(DesignRadii.Panel)

    Row(
        modifier = modifier
            .clip(barShape)
            .background(Color(0x66131518), barShape)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (preset in presets) {
            val isActive = activePreset == preset
            val label = if (isActive) formatZoomRatio(zoom.zoomRatio) else formatZoomRatio(preset)
            val interactionSource = remember { MutableInteractionSource() }
            val isPressed by interactionSource.collectIsPressedAsState()
            val scale by animateFloatAsState(
                targetValue = if (isPressed) DesignMotion.ScaleCompact else 1f,
                animationSpec = tween(DesignMotion.ControlMs, easing = ControlEasing),
                label = "zoomChipScale",
            )
            val chipFill by animateColorAsState(
                targetValue = when {
                    isActive -> colors.cta.copy(alpha = 0.88f)
                    isPressed -> Color(0x40FFFFFF)
                    else -> Color.Transparent
                },
                animationSpec = tween(DesignMotion.ControlMs, easing = ControlEasing),
                label = "zoomChipFill",
            )
            val chipShape = RoundedCornerShape(DesignRadii.Control)

            Box(
                modifier = Modifier
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                    .widthIn(min = 42.dp)
                    .height(28.dp)
                    .clip(chipShape)
                    .background(chipFill, chipShape)
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        role = Role.Button,
                        onClick = { onSelectRatio(preset) },
                    )
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = if (isActive) colors.onCta else Color(0xDCF0EFEA),
                    style = DesignType.Mono,
                )
            }
        }
    }
}

private fun buildZoomPresets(minRatio: Float, maxRatio: Float): List<Float> {
    val result = mutableListOf<Float>()
    if (minRatio <= 0.75f) result += (minRatio * 10f).roundToInt() / 10f
    result += 1f.coerceIn(minRatio, maxRatio)
    if (maxRatio >= 2f) result += 2f
    if (maxRatio >= 5f) {
        result += 5f
    } else if (maxRatio >= 3f) {
        result += 3f
    }
    return result.distinct()
}

@Composable
private fun BottomControlDeck(
    flashMode: Int,
    isCapturing: Boolean,
    onFlash: () -> Unit,
    onFlip: () -> Unit,
    onCapture: () -> Unit,
) {
    val colors = PorcelainTheme.colors

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .porcelainSurface(colors.sub)
            .surfaceEdge(RimEdge.Top)
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        val flashOn = flashMode == ImageCapture.FLASH_MODE_ON
        TactileIconButton(
            iconRes = if (flashOn) R.drawable.ic_flash_on else R.drawable.ic_flash_off,
            contentDescription = if (flashOn) "Flash on" else "Flash off",
            active = flashOn,
            onClick = onFlash,
            size = 48.dp,
            iconSize = 26.dp,
        )

        PrintInkShutterButton(
            isCapturing = isCapturing,
            onClick = onCapture,
        )

        TactileIconButton(
            iconRes = R.drawable.ic_flip_camera,
            contentDescription = "Flip camera",
            onClick = onFlip,
            size = 48.dp,
            iconSize = 26.dp,
        )
    }
}

@Composable
private fun PermissionScreen(onRequest: () -> Unit) {
    val colors = PorcelainTheme.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .porcelainSurface(colors.bg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            painter = painterResource(R.drawable.ic_launcher),
            contentDescription = null,
            modifier = Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(16.dp)),
        )
        Spacer(Modifier.height(18.dp))
        Text(
            text = "Camera access required",
            color = colors.ink,
            style = DesignType.Title,
        )
        Spacer(Modifier.height(20.dp))
        TactileButton(
            text = "Allow camera",
            variant = TactileButtonVariant.Primary,
            onClick = onRequest,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CaptureSheet(
    uri: Uri,
    onCopy: () -> Unit,
    onDraw: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = PorcelainTheme.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.bg,
        contentColor = colors.ink,
        shape = RoundedCornerShape(topStart = DesignRadii.Window, topEnd = DesignRadii.Window),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(colors.lineStrong),
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
        ) {
            val previewShape = RoundedCornerShape(DesignRadii.Panel)
            UriImage(
                uri = uri,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(290.dp)
                    .clip(previewShape)
                    .border(1.dp, colors.line, previewShape)
                    .clickable(onClick = onDraw),
            )
            Spacer(Modifier.height(14.dp))
            HorizontalDivider(thickness = 1.dp, color = colors.line)
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TactileIconButton(
                    iconRes = R.drawable.ic_copy,
                    contentDescription = "Copy",
                    active = true,
                    onClick = onCopy,
                    size = 46.dp,
                    iconSize = 24.dp,
                    modifier = Modifier.weight(1f),
                )
                TactileIconButton(
                    iconRes = R.drawable.ic_draw,
                    contentDescription = "Doodle",
                    onClick = onDraw,
                    size = 46.dp,
                    iconSize = 24.dp,
                    modifier = Modifier.weight(1f),
                )
                TactileIconButton(
                    iconRes = R.drawable.ic_export,
                    contentDescription = "Save",
                    onClick = onSave,
                    size = 46.dp,
                    iconSize = 24.dp,
                    modifier = Modifier.weight(1f),
                )
                TactileIconButton(
                    iconRes = R.drawable.ic_share,
                    contentDescription = "Share",
                    onClick = onShare,
                    size = 46.dp,
                    iconSize = 24.dp,
                    modifier = Modifier.weight(1f),
                )
                TactileIconButton(
                    iconRes = R.drawable.ic_delete,
                    contentDescription = "Delete",
                    destructive = true,
                    onClick = {
                        onDelete()
                        onDismiss()
                    },
                    size = 46.dp,
                    iconSize = 24.dp,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(14.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EmptyRecentSheet(onDismiss: () -> Unit) {
    val colors = PorcelainTheme.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.bg,
        contentColor = colors.ink,
        shape = RoundedCornerShape(topStart = DesignRadii.Window, topEnd = DesignRadii.Window),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(colors.lineStrong),
            )
        },
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "No recent capture",
                color = colors.ink2,
                style = DesignType.Body,
            )
        }
    }
}

@Composable
private fun UriImage(uri: Uri, modifier: Modifier = Modifier) {
    AndroidView(
        modifier = modifier,
        factory = { context ->
            ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        },
        update = { it.setImageURI(uri) },
    )
}
