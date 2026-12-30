package com.pastecamera.ui

// Main camera screen: 3:4 viewfinder (= the photo) with liquid glass zoom, toast and shutter deck, capture sheet.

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
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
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
import com.pastecamera.screenshot.ScreenshotSetupActivity
import com.pastecamera.ui.components.TactileButton
import com.pastecamera.ui.components.TactileButtonVariant
import com.pastecamera.ui.components.TactileIconButton
import com.pastecamera.ui.components.controlSpec
import com.pastecamera.ui.components.focusRing
import com.pastecamera.ui.components.formatZoomRatio
import com.pastecamera.ui.theme.DesignMotion
import com.pastecamera.ui.theme.DesignRadii
import com.pastecamera.ui.theme.DesignType
import com.pastecamera.ui.theme.MinTouchTarget
import com.pastecamera.ui.theme.PorcelainTheme
import com.pastecamera.update.AndroidPhone
import com.pastecamera.update.UpdatePress
import com.pastecamera.update.UpdateState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.draw.shadow
import com.pastecamera.ui.components.CameraGlassTint
import com.pastecamera.ui.components.GlassBackdrop
import com.pastecamera.ui.components.GlassContent
import com.pastecamera.ui.components.GlassToast
import com.pastecamera.ui.components.ShutterButton
import com.pastecamera.ui.components.entrance
import com.pastecamera.ui.components.glassBackdropSource
import com.pastecamera.ui.components.liquidGlass
import com.pastecamera.ui.components.onGlass
import com.pastecamera.ui.components.pressSpring
import com.pastecamera.ui.components.rememberGlassBackdrop
import com.pastecamera.ui.theme.LocalReducedMotion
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

    // The way to set up prompt-free screenshots shows only while there is something to turn on.
    var canSetUpScreenshots by remember { mutableStateOf(ScreenshotSetupActivity.canTurnOn(context)) }

    // Coming back from Settings re-checks both.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasPermission = context.hasCameraPermission()
                canSetUpScreenshots = ScreenshotSetupActivity.canTurnOn(context)
            }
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

    val updater = remember { AndroidPhone.updater(context) }
    val update by updater.state.collectAsStateWithLifecycle()
    var showUpdate by remember { mutableStateOf(false) }
    // A step the person is waiting for, or a failure, belongs in view. Once: a panel they closed stays closed.
    LaunchedEffect(update.phase, update.error) {
        if (update.phase != UpdateState.Phase.Idle || update.error != null) showUpdate = true
    }

    val backdrop = rememberGlassBackdrop()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            TopChromeBar(
                lastCapture = lastCapture,
                updateReady = update.available != null,
                onVersion = { showUpdate = !showUpdate },
                onOpenRecent = viewModel::openPreview,
                onSetUpScreenshots = if (canSetUpScreenshots) {
                    { context.startActivity(ScreenshotSetupActivity.intent(context)) }
                } else {
                    null
                },
            )

            BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                // The viewfinder is the photo's own 3:4 frame (both camera streams are 4:3), so what you see is
                // exactly what gets copied. The deck below always keeps room for the shutter.
                val frameHeight = minOf(maxWidth * 4f / 3f, maxHeight - DeckMinHeight)
                val frameWidth = frameHeight * 3f / 4f
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxSize()) {
                    // Live viewfinder with pinch-to-zoom, one-handed vertical drag zoom and tap-to-focus.
                    Box(
                        modifier = Modifier
                            .size(frameWidth, frameHeight)
                            .clipToBounds()
                            .background(Color.Black),
                    ) {
                        CameraPreview(
                            viewModel = viewModel,
                            onFocusTap = { point ->
                                focusPoint = point
                                focusTick += 1
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .glassBackdropSource(backdrop),
                        )

                        CaptureFlash(isCapturing = state.isCapturing)

                        focusPoint?.let { point ->
                            FocusReticle(point = point)
                        }

                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            // While the sheet is up, its own copy of the toast shows above the scrim instead.
                            GlassToast(
                                message = if (state.showPreview) null else state.toast,
                                onAction = viewModel::onToastAction,
                                onDismiss = viewModel::dismissToast,
                                backdrop = backdrop,
                            )
                            if (zoom.maxZoomRatio > zoom.minZoomRatio + 0.05f) {
                                ZoomBar(
                                    zoom = zoom,
                                    onSelectRatio = viewModel::setZoomRatio,
                                    backdrop = backdrop,
                                    modifier = Modifier.entrance(delayMs = 120),
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .navigationBarsPadding(),
                        contentAlignment = Alignment.Center,
                    ) {
                        BottomControlDeck(
                            flashMode = state.flashMode,
                            isCapturing = state.isCapturing,
                            onFlash = viewModel::cycleFlash,
                            onFlip = viewModel::flipCamera,
                            onCapture = viewModel::capture,
                            modifier = Modifier.entrance(delayMs = 60),
                        )
                    }
                }
            }
        }

        if (showUpdate) {
            BackHandler { showUpdate = false }
            // A tap anywhere else closes it.
            Box(
                Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClickLabel = "Close",
                        onClick = { showUpdate = false },
                    ),
            )
            UpdatePanel(
                state = update,
                onPress = { press ->
                    if (press == UpdatePress.OpenPermission) context.startActivity(AndroidPhone.permissionPage(context))
                    updater.press(press)
                },
                modifier = Modifier
                    .statusBarsPadding()
                    .padding(start = 12.dp, end = 12.dp, top = 62.dp)
                    // Taps on the panel itself stay in it.
                    .pointerInput(Unit) { detectTapGestures {} },
            )
        }

        if (state.showDoodle && lastCapture != null) {
            DoodleScreen(
                uri = lastCapture,
                onDone = viewModel::applyDoodle,
                onDismiss = viewModel::closeDoodle,
            )
        }

        if (state.showJoin) {
            JoinScreen(
                candidates = state.joinCandidates,
                olderCandidates = state.joinOlder,
                isJoining = state.isJoining,
                onJoin = viewModel::applyJoin,
                onDismiss = viewModel::closeJoin,
            )
        }
    }

    if (state.showPreview && lastCapture != null) {
        CaptureSheet(
            uri = lastCapture,
            toast = {
                GlassToast(
                    message = state.toast,
                    onAction = viewModel::onToastAction,
                    onDismiss = viewModel::dismissToast,
                )
            },
            onCopy = viewModel::copyAgain,
            onDraw = viewModel::openDoodle,
            onJoin = viewModel::openJoin,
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
    updateReady: Boolean,
    onVersion: () -> Unit,
    onOpenRecent: () -> Unit,
    onSetUpScreenshots: (() -> Unit)?,
) {
    val colors = PorcelainTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .heightIn(min = 56.dp)
            .padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        // The logo opens the version and the app's own update; a dot on it is the only sign of a new one.
        val interactionSource = remember { MutableInteractionSource() }
        Row(
            modifier = Modifier
                .heightIn(min = MinTouchTarget)
                .focusRing(interactionSource, RoundedCornerShape(DesignRadii.Control))
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClickLabel = if (updateReady) "See the update" else "See the version",
                    role = Role.Button,
                    onClick = onVersion,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box {
                Image(
                    painter = painterResource(R.drawable.pastecam_logo),
                    contentDescription = null,
                    modifier = Modifier
                        .size(26.dp)
                        .clip(RoundedCornerShape(7.dp)),
                )
                if (updateReady) {
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 4.dp, y = (-4).dp)
                            .size(11.dp)
                            .background(colors.bg, CircleShape)
                            .padding(2.dp)
                            .background(UpdateYellow, CircleShape),
                    )
                }
            }
            Text(
                text = "pastecam",
                color = colors.ink,
                style = DesignType.Section,
            )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            if (onSetUpScreenshots != null) {
                TactileIconButton(
                    iconRes = R.drawable.ic_screenshot,
                    contentDescription = "Set up screenshots",
                    onClick = onSetUpScreenshots,
                )
            }
            // Only the last photo is reachable from here, so there's no button until one exists.
            if (lastCapture != null) LatestCaptureControl(uri = lastCapture, onClick = onOpenRecent)
        }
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
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) DesignMotion.ScaleCompact else 1f,
        animationSpec = pressSpring(bouncy = true),
        label = "thumbPreviewScale",
    )
    // Each new photo pops in from small with a bouncy spring.
    val reduced = LocalReducedMotion.current
    val pop = remember { Animatable(1f) }
    LaunchedEffect(uri) {
        if (reduced) return@LaunchedEffect
        pop.snapTo(0.4f)
        pop.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow))
    }
    val scale = pressScale * pop.value
    val shape = CircleShape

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
                .border(1.5.dp, colors.ink.copy(alpha = 0.7f), shape),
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
                // Startup isn't done until the camera shows a frame; this marks it for startup metrics.
                previewStreamState.observe(lifecycleOwner) { streamState ->
                    if (streamState == PreviewView.StreamState.STREAMING) context.findActivity()?.reportFullyDrawn()
                }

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

private val UpdateYellow = Color(0xFFFFC400)

private val ZoomChipWidth = 46.dp
private val ZoomChipHeight = 28.dp
private val ZoomChipMargin = 2.dp
private val ZoomBarGap = 4.dp
private val ZoomBarHeight = ZoomChipHeight + ZoomBarGap * 2
private val ZoomLensFill = Color(0xEDFFF1E4)
private val ZoomLensInk = Color(0xFF3A1D0C)

/** Room the deck below the viewfinder always keeps, so the shutter never gets squeezed off screen. */
private val DeckMinHeight = 128.dp

/**
 * Zoom presets (1x, 2x, 3x) on a glass pill floating over the viewfinder. A light lens slides to the active
 * stop; between presets the stop below the live ratio stays lit and a small glass readout shows the exact value.
 */
@Composable
private fun ZoomBar(
    zoom: CameraZoomState,
    onSelectRatio: (Float) -> Unit,
    backdrop: GlassBackdrop,
    modifier: Modifier = Modifier,
) {
    val presets = remember(zoom.minZoomRatio, zoom.maxZoomRatio) {
        buildZoomPresets(zoom.minZoomRatio, zoom.maxZoomRatio)
    }
    val activePreset = presets.lastOrNull { it <= zoom.zoomRatio + 0.05f } ?: presets.first()
    val atPreset = presets.any { abs(it - zoom.zoomRatio) < 0.05f }
    val slot = ZoomChipWidth + ZoomChipMargin * 2
    val lensX by animateDpAsState(
        targetValue = ZoomBarGap + slot * presets.indexOf(activePreset),
        animationSpec = pressSpring(bouncy = true),
        label = "zoomLens",
    )

    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        AnimatedVisibility(visible = !atPreset, enter = fadeIn(controlSpec()), exit = fadeOut(controlSpec())) {
            Text(
                text = formatZoomRatio(zoom.zoomRatio),
                style = DesignType.Mono.onGlass(),
                modifier = Modifier
                    .padding(bottom = 4.dp)
                    .liquidGlass(cornerRadius = 12.dp, tint = CameraGlassTint, backdrop = backdrop, bezel = 6.dp, refraction = 4.dp)
                    .padding(horizontal = 9.dp, vertical = 4.dp),
            )
        }
        Box {
            // Glass only behind the visible 36dp band; the chips keep full 48dp touch targets.
            Box(
                Modifier
                    .matchParentSize()
                    .padding(vertical = (MinTouchTarget - ZoomBarHeight) / 2)
                    .liquidGlass(cornerRadius = ZoomBarHeight / 2, tint = CameraGlassTint, backdrop = backdrop, bezel = 16.dp, refraction = 13.dp),
            )
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .offset(x = lensX)
                    .size(ZoomChipWidth, ZoomChipHeight)
                    .shadow(3.dp, CircleShape)
                    .background(ZoomLensFill, CircleShape),
            )
            Row(
                modifier = Modifier.padding(horizontal = ZoomBarGap - ZoomChipMargin),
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
}

@Composable
private fun ZoomChip(label: String, active: Boolean, onClick: () -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) DesignMotion.ScaleCompact else 1f,
        animationSpec = pressSpring(bouncy = true),
        label = "zoomChipScale",
    )
    val labelColor by animateColorAsState(
        targetValue = if (active) ZoomLensInk else GlassContent,
        animationSpec = controlSpec(),
        label = "zoomChipLabel",
    )

    Box(
        modifier = Modifier
            .size(width = ZoomChipWidth + ZoomChipMargin * 2, height = MinTouchTarget)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .focusRing(interactionSource, CircleShape)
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
        // The lit stop sits on the light lens, so it drops the glass text shadow.
        Text(
            text = label,
            style = (if (active) DesignType.Mono else DesignType.Mono.onGlass()).copy(color = labelColor),
        )
    }
}

private fun buildZoomPresets(minRatio: Float, maxRatio: Float): List<Float> {
    val result = mutableListOf<Float>()
    if (minRatio <= 0.75f) result += (minRatio * 10f).roundToInt() / 10f
    result += 1f.coerceIn(minRatio, maxRatio)
    // Same stops stock camera apps show (1x, 2x, 3x). Pinch and drag still reach the full range.
    if (maxRatio >= 2f) result += 2f
    if (maxRatio >= 3f) result += 3f
    return result.distinct()
}

@Composable
private fun BottomControlDeck(
    flashMode: Int,
    isCapturing: Boolean,
    onFlash: () -> Unit,
    onFlip: () -> Unit,
    onCapture: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PorcelainTheme.colors
    val glyph = if (colors.isDark) GlassContent else colors.ink
    val shape = RoundedCornerShape(44.dp)

    Row(
        modifier = modifier
            .padding(horizontal = 20.dp)
            .fillMaxWidth()
            .height(88.dp)
            .shadow(18.dp, shape, ambientColor = Color.Black.copy(alpha = 0.3f), spotColor = Color.Black.copy(alpha = 0.3f))
            .liquidGlass(
                cornerRadius = 44.dp,
                tint = if (colors.isDark) Color(0x17FFFFFF) else Color(0xA6FFFFFF),
                rimLight = if (colors.isDark) 0.45f else 0.9f,
            )
            .padding(horizontal = 14.dp),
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
            size = 52.dp,
            iconSize = 24.dp,
            glyphTint = glyph,
        )

        ShutterButton(
            isCapturing = isCapturing,
            onClick = onCapture,
        )

        TactileIconButton(
            iconRes = R.drawable.ic_flip_camera,
            contentDescription = "Switch camera",
            onClick = onFlip,
            size = 52.dp,
            iconSize = 24.dp,
            glyphTint = glyph,
        )
    }
}

/** A quick dip to dark over the viewfinder when the shutter fires, like a real shutter blinking. */
@Composable
private fun CaptureFlash(isCapturing: Boolean) {
    val reduced = LocalReducedMotion.current
    val dim = remember { Animatable(0f) }
    LaunchedEffect(isCapturing) {
        if (isCapturing && !reduced) {
            dim.snapTo(0.6f)
            dim.animateTo(0f, tween(durationMillis = 280))
        }
    }
    Box(
        Modifier
            .fillMaxSize()
            .drawBehind { if (dim.value > 0f) drawRect(Color.Black, alpha = dim.value) },
    )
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
            .background(colors.bg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 28.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.weight(1f))
        Image(
            painter = painterResource(R.drawable.pastecam_logo),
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
    onJoin: () -> Unit,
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
                        .background(Color.Black, previewShape)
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
                    iconRes = R.drawable.ic_join,
                    contentDescription = "Join with other photos",
                    label = "Join",
                    onClick = { hideThen(onJoin) },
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
