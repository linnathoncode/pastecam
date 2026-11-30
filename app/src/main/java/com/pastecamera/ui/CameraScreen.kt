package com.pastecamera.ui

// Main camera screen: Porcelain chrome bars, gesture-driven viewfinder with zoom chips, capture sheet and toasts.

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.ViewGroup
import android.widget.ImageView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.ImageCapture
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pastecamera.R
import com.pastecamera.camera.CameraViewModel
import com.pastecamera.camera.CameraZoomState
import com.pastecamera.ui.components.PorcelainToast
import com.pastecamera.ui.components.PrintInkShutterButton
import com.pastecamera.ui.components.RimEdge
import com.pastecamera.ui.components.TactileButton
import com.pastecamera.ui.components.TactileButtonVariant
import com.pastecamera.ui.components.TactileIconButton
import com.pastecamera.ui.components.controlSpec
import com.pastecamera.ui.components.focusRing
import com.pastecamera.ui.components.formatZoomRatio
import com.pastecamera.ui.components.porcelainSurface
import com.pastecamera.ui.components.surfaceEdge
import com.pastecamera.ui.theme.DesignMotion
import com.pastecamera.ui.theme.DesignRadii
import com.pastecamera.ui.theme.DesignType
import com.pastecamera.ui.theme.MinTouchTarget
import com.pastecamera.ui.theme.PorcelainTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CameraScreen(viewModel: CameraViewModel) {
    val context = LocalContext.current
    val colors = PorcelainTheme.colors
    val state by viewModel.state.collectAsStateWithLifecycle()
    val zoom by viewModel.zoomState.collectAsStateWithLifecycle()

    var hasPermission by remember { mutableStateOf(context.hasCameraPermission()) }
    // Set after a denial the system will no longer prompt for ("Don't ask again" or two denials).
    var permanentlyDenied by remember { mutableStateOf(false) }
    var focusPoint by remember { mutableStateOf<Offset?>(null) }
    var focusTick by remember { mutableLongStateOf(0L) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasPermission = granted
        permanentlyDenied = !granted &&
            context.findActivity()?.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA) == false
    }

    // Coming back from Settings re-checks the permission.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) hasPermission = context.hasCameraPermission()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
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
        PermissionScreen(
            permanentlyDenied = permanentlyDenied,
            onRequest = { permissionLauncher.launch(Manifest.permission.CAMERA) },
            onOpenSettings = {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                )
            },
        )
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
                onOpenRecent = viewModel::openPreview,
            )

            // Live viewfinder with pinch-to-zoom, one-handed vertical drag zoom and tap-to-focus.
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

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // While the sheet is up, its own copy of the toast shows above the scrim instead.
                    PorcelainToast(
                        message = if (state.showPreview) null else state.toast,
                        onAction = viewModel::onToastAction,
                        onDismiss = viewModel::dismissToast,
                    )
                    if (zoom.maxZoomRatio > zoom.minZoomRatio + 0.05f) {
                        ZoomBar(zoom = zoom, onSelectRatio = viewModel::setZoomRatio)
                    }
                }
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
            toast = {
                PorcelainToast(
                    message = state.toast,
                    onAction = viewModel::onToastAction,
                    onDismiss = viewModel::dismissToast,
                )
            },
            onCopy = viewModel::copyAgain,
            onDraw = viewModel::openDoodle,
            onSave = viewModel::save,
            onShare = viewModel::share,
            onDelete = viewModel::delete,
            onDismiss = viewModel::closePreview,
        )
    }
}

private fun Context.hasCameraPermission() =
    ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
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
            .heightIn(min = 56.dp)
            .padding(start = 16.dp, end = 8.dp),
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

        // Only the last photo is reachable from here, so there's no button until one exists.
        if (lastCapture != null) LatestCaptureControl(uri = lastCapture, onClick = onOpenRecent)
    }
}

@Composable
private fun LatestCaptureControl(
    uri: Uri,
    onClick: () -> Unit,
) {
    val colors = PorcelainTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) DesignMotion.ScaleCompact else 1f,
        animationSpec = controlSpec(),
        label = "thumbPreviewScale",
    )
    val shape = RoundedCornerShape(DesignRadii.Control)

    // 48dp touch target around a 36dp thumbnail.
    Box(
        modifier = Modifier
            .size(MinTouchTarget)
            .focusRing(interactionSource, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = "Open last photo" },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .size(36.dp)
                .clip(shape)
                .border(1.dp, colors.lineStrong, shape),
        ) {
            UriImage(uri = uri, modifier = Modifier.fillMaxSize())
        }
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
                        // No double-tap gesture here, so focus fires on finger-up instead of waiting out the
                        // 300ms double-tap window.
                        override fun onSingleTapUp(e: MotionEvent): Boolean {
                            if (pinchActive) return false
                            viewModel.controller.focusAndMeter(e.x, e.y, this@apply)
                            onFocusTap(Offset(e.x, e.y))
                            return true
                        }

                        // One-handed vertical drag zooms in octaves: 120dp of drag doubles (or halves) the zoom.
                        override fun onScroll(
                            e1: MotionEvent?,
                            e2: MotionEvent,
                            distanceX: Float,
                            distanceY: Float,
                        ): Boolean {
                            if (pinchActive || e2.pointerCount > 1) return false
                            if (abs(distanceY) <= abs(distanceX)) return false
                            val dpPerOctave = 120f * resources.displayMetrics.density
                            viewModel.controller.adjustZoomByOctaves(distanceY / dpPerOctave)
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

// Dark enough under the labels to keep 7:1 even over white paper and whiteboards.
private val ZoomBarFill = Color(0xBF131518)
private val ZoomLabel = Color(0xFFF0EFEA)

/**
 * Zoom presets (0.5x, 1x, 2x, 5x) floating over the viewfinder. Each chip always shows the ratio it goes to;
 * between presets the chip below the live ratio stays lit and a readout above the bar shows the exact value.
 */
@Composable
private fun ZoomBar(
    zoom: CameraZoomState,
    onSelectRatio: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val presets = remember(zoom.minZoomRatio, zoom.maxZoomRatio) {
        buildZoomPresets(zoom.minZoomRatio, zoom.maxZoomRatio)
    }
    val activePreset = presets.lastOrNull { it <= zoom.zoomRatio + 0.05f } ?: presets.first()
    val atPreset = presets.any { abs(it - zoom.zoomRatio) < 0.05f }
    val barShape = RoundedCornerShape(DesignRadii.Panel)

    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        AnimatedVisibility(visible = !atPreset, enter = fadeIn(controlSpec()), exit = fadeOut(controlSpec())) {
            Text(
                text = formatZoomRatio(zoom.zoomRatio),
                color = ZoomLabel,
                style = DesignType.Mono,
                modifier = Modifier
                    .padding(bottom = 4.dp)
                    .clip(barShape)
                    .background(ZoomBarFill, barShape)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
        Row(
            modifier = Modifier
                .clip(barShape)
                .background(ZoomBarFill, barShape)
                .padding(horizontal = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (preset in presets) {
                ZoomChip(
                    label = formatZoomRatio(preset),
                    active = activePreset == preset,
                    onClick = { onSelectRatio(preset) },
                )
            }
        }
    }
}

@Composable
private fun ZoomChip(label: String, active: Boolean, onClick: () -> Unit) {
    val colors = PorcelainTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) DesignMotion.ScaleCompact else 1f,
        animationSpec = controlSpec(),
        label = "zoomChipScale",
    )
    val chipFill by animateColorAsState(
        targetValue = when {
            active -> colors.cta
            isPressed -> Color(0x40FFFFFF)
            else -> Color.Transparent
        },
        animationSpec = controlSpec(),
        label = "zoomChipFill",
    )
    val chipShape = RoundedCornerShape(DesignRadii.Control)

    // 48dp touch target; the visible chip is a fixed-width 28dp pill so the bar never shifts.
    Box(
        modifier = Modifier
            .size(width = 50.dp, height = MinTouchTarget)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics {
                contentDescription = "Zoom $label"
                selected = active
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .size(width = 46.dp, height = 28.dp)
                .clip(chipShape)
                .background(chipFill, chipShape)
                .focusRing(interactionSource, chipShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                color = if (active) colors.onCta else ZoomLabel,
                style = DesignType.Mono,
            )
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
            contentDescription = "Flash",
            active = flashOn,
            toggled = flashOn,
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
            contentDescription = "Switch camera",
            onClick = onFlip,
            size = 48.dp,
            iconSize = 26.dp,
        )
    }
}

@Composable
private fun PermissionScreen(
    permanentlyDenied: Boolean,
    onRequest: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val colors = PorcelainTheme.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .porcelainSurface(colors.bg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 28.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.weight(1f))
        Image(
            painter = painterResource(R.drawable.ic_launcher),
            contentDescription = null,
            modifier = Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(16.dp)),
        )
        Spacer(Modifier.height(18.dp))
        Text(
            text = "pastecam needs the camera",
            color = colors.ink,
            style = DesignType.Title,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = if (permanentlyDenied) {
                "Camera access is turned off. Turn it on in Settings, under Permissions, then come back."
            } else {
                "Photos go straight to your clipboard and stay in private app storage. " +
                    "Nothing reaches your gallery unless you tap Save."
            },
            color = colors.ink2,
            style = DesignType.Body,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 360.dp),
        )
        Spacer(Modifier.height(20.dp))
        TactileButton(
            text = if (permanentlyDenied) "Open settings" else "Allow camera",
            variant = TactileButtonVariant.Primary,
            onClick = if (permanentlyDenied) onOpenSettings else onRequest,
            modifier = Modifier.widthIn(min = 200.dp),
        )
        Spacer(Modifier.weight(1f))
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun CaptureSheet(
    uri: Uri,
    toast: @Composable () -> Unit,
    onCopy: () -> Unit,
    onDraw: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = PorcelainTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    // Slide the sheet away first, then act, so leaving it is always animated.
    fun hideThen(action: () -> Unit) {
        scope.launch { sheetState.hide() }.invokeOnCompletion { action() }
    }
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    val previewHeight = (screenHeight * 0.45f).coerceIn(160.dp, 340.dp)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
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
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
        ) {
            val previewShape = RoundedCornerShape(DesignRadii.Panel)
            Box(contentAlignment = Alignment.BottomCenter) {
                // The whole photo, letterboxed, so you see exactly what will paste.
                UriImage(
                    uri = uri,
                    fit = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(previewHeight)
                        .clip(previewShape)
                        .background(Color(0xFF0E1013), previewShape)
                        .border(1.dp, colors.line, previewShape)
                        .clickable(onClickLabel = "Draw on photo", onClick = { hideThen(onDraw) }),
                )
                Box(Modifier.padding(10.dp)) { toast() }
            }
            Spacer(Modifier.height(14.dp))
            HorizontalDivider(thickness = 1.dp, color = colors.line)
            Spacer(Modifier.height(8.dp))
            // One row normally; wraps to two when large text makes the labels wider than the sheet.
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                TactileIconButton(
                    iconRes = R.drawable.ic_copy,
                    contentDescription = "Copy again",
                    label = "Copy",
                    onClick = onCopy,
                    modifier = Modifier.weight(1f),
                )
                TactileIconButton(
                    iconRes = R.drawable.ic_draw,
                    contentDescription = "Draw on photo",
                    label = "Draw",
                    onClick = { hideThen(onDraw) },
                    modifier = Modifier.weight(1f),
                )
                TactileIconButton(
                    iconRes = R.drawable.ic_export,
                    contentDescription = "Save to gallery",
                    label = "Save",
                    onClick = onSave,
                    modifier = Modifier.weight(1f),
                )
                TactileIconButton(
                    iconRes = R.drawable.ic_share,
                    contentDescription = "Share",
                    label = "Share",
                    onClick = onShare,
                    modifier = Modifier.weight(1f),
                )
                TactileIconButton(
                    iconRes = R.drawable.ic_delete,
                    contentDescription = "Delete",
                    label = "Delete",
                    destructive = true,
                    onClick = { hideThen(onDelete) },
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun UriImage(uri: Uri, modifier: Modifier = Modifier, fit: Boolean = false) {
    AndroidView(
        modifier = modifier,
        factory = { context ->
            ImageView(context).apply {
                scaleType = if (fit) ImageView.ScaleType.FIT_CENTER else ImageView.ScaleType.CENTER_CROP
            }
        },
        update = { it.setImageURI(uri) },
    )
}
