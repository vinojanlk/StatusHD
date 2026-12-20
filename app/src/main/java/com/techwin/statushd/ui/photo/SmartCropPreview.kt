package com.techwin.statushd.ui.photo

import android.content.res.Configuration
import android.net.Uri
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

import com.techwin.statushd.CropAspectRatio
import com.techwin.statushd.CropDragHandle
import com.techwin.statushd.CropMoveDirection
import com.techwin.statushd.CropMovementAvailability
import com.techwin.statushd.CropPixelDimensions
import com.techwin.statushd.ProofPreviewBounds
import com.techwin.statushd.ProofPreviewResult
import com.techwin.statushd.R
import com.techwin.statushd.SmartCropGeometry
import com.techwin.statushd.SmartCropState
import com.techwin.statushd.SmartCropUiState
import kotlinx.coroutines.launch

private enum class SmartCropLoadStatus {
    LOADING,
    READY,
    UNAVAILABLE,
    DECODE_FAILED
}

private enum class CropTransitionTrigger {
    NONE,
    RATIO_CHANGE,
    RESET
}

@Composable
fun SmartCropPreview(
    smartCropState: SmartCropUiState,
    outputUri: Uri,
    loadPreview: suspend (maxLongEdgePx: Int) -> ProofPreviewResult,
    onClose: () -> Unit,
    onSelectRatio: (CropAspectRatio) -> Unit,
    onDragDelta: (deltaViewportXPx: Float, deltaViewportYPx: Float, fittedViewportWidthPx: Float, fittedViewportHeightPx: Float) -> Unit,
    onResizeHandle: (handle: CropDragHandle, deltaNormalizedX: Double, deltaNormalizedY: Double) -> Unit = { _, _, _ -> },
    onZoomFactor: (zoomFactor: Double) -> Unit = {},
    onMoveStep: (CropMoveDirection) -> Unit,
    onReset: () -> Unit,
    onPrepareCropped: () -> Unit,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier
) {
    val configuration = LocalConfiguration.current
    var previewBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var loadStatus by remember { mutableStateOf(SmartCropLoadStatus.LOADING) }
    var transitionTrigger by remember { mutableStateOf(CropTransitionTrigger.NONE) }

    DisposableEffect(outputUri) {
        onDispose {
            previewBitmap = null
        }
    }

    LaunchedEffect(outputUri, smartCropState.isOpen) {
        if (!smartCropState.isOpen) {
            return@LaunchedEffect
        }
        if (previewBitmap == null) {
            loadStatus = SmartCropLoadStatus.LOADING
        }
        when (val result = loadPreview(ProofPreviewBounds.DEFAULT_MAX_LONG_EDGE_PX)) {
            is ProofPreviewResult.Success -> {
                previewBitmap = result.bitmap.asImageBitmap()
                loadStatus = SmartCropLoadStatus.READY
            }
            is ProofPreviewResult.Unavailable -> {
                previewBitmap = null
                loadStatus = SmartCropLoadStatus.UNAVAILABLE
            }
            is ProofPreviewResult.DecodeFailed -> {
                previewBitmap = null
                loadStatus = SmartCropLoadStatus.DECODE_FAILED
            }
        }
    }

    val cropState = smartCropState.cropState
    val effectiveOutputAvailable = smartCropState.outputAvailable && loadStatus != SmartCropLoadStatus.UNAVAILABLE

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE ||
                (maxWidth > maxHeight && maxWidth >= 560.dp)

            if (cropState == null) {
                Column(modifier = Modifier.fillMaxSize()) {
                    SmartCropHeader(onClose = onClose)
                    SmartCropStatusPlaceholder(
                        message = stringResource(R.string.smart_crop_preview_unavailable),
                        isLoading = false
                    )
                }
            } else {
                val pixelDimensions = remember(cropState) {
                    SmartCropGeometry.calculatePixelDimensions(cropState)
                }
                val movementAvailability = remember(cropState) {
                    SmartCropGeometry.movementAvailability(cropState)
                }

                if (isLandscape) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SmartCropHeader(onClose = onClose)

                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            SmartCropViewport(
                                cropState = cropState,
                                pixelDimensions = pixelDimensions,
                                movementAvailability = movementAvailability,
                                previewBitmap = previewBitmap,
                                loadStatus = loadStatus,
                                outputAvailable = effectiveOutputAvailable,
                                transitionTrigger = transitionTrigger,
                                onTransitionConsumed = { transitionTrigger = CropTransitionTrigger.NONE },
                                onDragDelta = { dx, dy, vw, vh ->
                                    transitionTrigger = CropTransitionTrigger.NONE
                                    onDragDelta(dx, dy, vw, vh)
                                },
                                onResizeHandle = { handle, dx, dy ->
                                    transitionTrigger = CropTransitionTrigger.NONE
                                    onResizeHandle(handle, dx, dy)
                                },
                                onZoomFactor = { zoom ->
                                    transitionTrigger = CropTransitionTrigger.NONE
                                    onZoomFactor(zoom)
                                },
                                onMoveStep = { dir ->
                                    transitionTrigger = CropTransitionTrigger.NONE
                                    onMoveStep(dir)
                                },
                                onReset = {
                                    transitionTrigger = CropTransitionTrigger.RESET
                                    onReset()
                                },
                                reducedMotion = reducedMotion,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            )

                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                SmartCropControlsColumn(
                                    cropState = cropState,
                                    onSelectRatio = { ratio ->
                                        transitionTrigger = CropTransitionTrigger.RATIO_CHANGE
                                        onSelectRatio(ratio)
                                    },
                                    onReset = {
                                        transitionTrigger = CropTransitionTrigger.RESET
                                        onReset()
                                    },
                                    onPrepareCropped = onPrepareCropped
                                )
                            }
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SmartCropHeader(onClose = onClose)

                        SmartCropViewport(
                            cropState = cropState,
                            pixelDimensions = pixelDimensions,
                            movementAvailability = movementAvailability,
                            previewBitmap = previewBitmap,
                            loadStatus = loadStatus,
                            outputAvailable = effectiveOutputAvailable,
                            transitionTrigger = transitionTrigger,
                            onTransitionConsumed = { transitionTrigger = CropTransitionTrigger.NONE },
                            onDragDelta = { dx, dy, vw, vh ->
                                transitionTrigger = CropTransitionTrigger.NONE
                                onDragDelta(dx, dy, vw, vh)
                            },
                            onResizeHandle = { handle, dx, dy ->
                                transitionTrigger = CropTransitionTrigger.NONE
                                onResizeHandle(handle, dx, dy)
                            },
                            onZoomFactor = { zoom ->
                                transitionTrigger = CropTransitionTrigger.NONE
                                onZoomFactor(zoom)
                            },
                            onMoveStep = { dir ->
                                transitionTrigger = CropTransitionTrigger.NONE
                                onMoveStep(dir)
                            },
                            onReset = {
                                transitionTrigger = CropTransitionTrigger.RESET
                                onReset()
                            },
                            reducedMotion = reducedMotion,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        )

                        SmartCropControlsColumn(
                            cropState = cropState,
                            onSelectRatio = { ratio ->
                                transitionTrigger = CropTransitionTrigger.RATIO_CHANGE
                                onSelectRatio(ratio)
                            },
                            onReset = {
                                transitionTrigger = CropTransitionTrigger.RESET
                                onReset()
                            },
                            onPrepareCropped = onPrepareCropped
                        )

                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun SmartCropHeader(
    onClose: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = stringResource(R.string.smart_crop_title),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() }
        )

        IconButton(
            onClick = onClose,
            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = stringResource(R.string.smart_crop_close_cd)
            )
        }
    }
}

@Composable
private fun SmartCropViewport(
    cropState: SmartCropState,
    pixelDimensions: CropPixelDimensions,
    movementAvailability: CropMovementAvailability,
    previewBitmap: ImageBitmap?,
    loadStatus: SmartCropLoadStatus,
    outputAvailable: Boolean,
    transitionTrigger: CropTransitionTrigger,
    onTransitionConsumed: () -> Unit,
    onDragDelta: (Float, Float, Float, Float) -> Unit,
    onResizeHandle: (CropDragHandle, Double, Double) -> Unit,
    onZoomFactor: (Double) -> Unit,
    onMoveStep: (CropMoveDirection) -> Unit,
    onReset: () -> Unit,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier
) {
    val viewportCd = stringResource(R.string.smart_crop_viewport_cd)
    val ratioLabel = ratioDisplayLabel(cropState.selectedRatio)
    val viewportStateDesc = when {
        !outputAvailable -> stringResource(R.string.smart_crop_preview_unavailable)
        loadStatus == SmartCropLoadStatus.LOADING -> stringResource(R.string.smart_crop_loading_preview)
        loadStatus == SmartCropLoadStatus.DECODE_FAILED || previewBitmap == null -> {
            stringResource(R.string.smart_crop_preview_failure)
        }
        cropState.selectedRatio == CropAspectRatio.ORIGINAL -> {
            stringResource(R.string.smart_crop_original_full_selected)
        }
        else -> stringResource(
            R.string.smart_crop_state_desc,
            ratioLabel,
            pixelDimensions.width,
            pixelDimensions.height
        )
    }

    val moveLeftLabel = stringResource(R.string.smart_crop_move_left)
    val moveRightLabel = stringResource(R.string.smart_crop_move_right)
    val moveUpLabel = stringResource(R.string.smart_crop_move_up)
    val moveDownLabel = stringResource(R.string.smart_crop_move_down)
    val centerCropLabel = stringResource(R.string.smart_crop_center_crop)

    val haptic = LocalHapticFeedback.current
    var isGestureActive by remember { mutableStateOf(false) }
    var activeHandleType by remember { mutableStateOf(CropDragHandle.NONE) }

    val handleScale by animateFloatAsState(
        targetValue = if (isGestureActive && activeHandleType != CropDragHandle.NONE && activeHandleType != CropDragHandle.BODY) 1.35f else 1.0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "handleScale"
    )

    val haloScale by animateFloatAsState(
        targetValue = if (isGestureActive && activeHandleType != CropDragHandle.NONE) 1.0f else 0.0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "haloScale"
    )

    val haloAlpha by animateFloatAsState(
        targetValue = if (isGestureActive && activeHandleType != CropDragHandle.NONE) 0.85f else 0.0f,
        animationSpec = tween(150),
        label = "haloAlpha"
    )

    val activeBorderProgress by animateFloatAsState(
        targetValue = if (isGestureActive) 1.0f else 0.0f,
        animationSpec = tween(200),
        label = "activeBorderProgress"
    )

    val animLeft = remember { Animatable(cropState.normalizedCrop.left.toFloat()) }
    val animTop = remember { Animatable(cropState.normalizedCrop.top.toFloat()) }
    val animRight = remember { Animatable(cropState.normalizedCrop.right.toFloat()) }
    val animBottom = remember { Animatable(cropState.normalizedCrop.bottom.toFloat()) }

    val latestOnDragDelta by rememberUpdatedState(onDragDelta)
    val latestOnResizeHandle by rememberUpdatedState(onResizeHandle)
    val latestOnZoomFactor by rememberUpdatedState(onZoomFactor)
    val latestOnMoveStep by rememberUpdatedState(onMoveStep)
    val latestOnReset by rememberUpdatedState(onReset)
    val latestOnTransitionConsumed by rememberUpdatedState(onTransitionConsumed)

    LaunchedEffect(cropState.normalizedCrop, cropState.selectedRatio, isGestureActive, reducedMotion, transitionTrigger) {
        val targetLeft = cropState.normalizedCrop.left.toFloat()
        val targetTop = cropState.normalizedCrop.top.toFloat()
        val targetRight = cropState.normalizedCrop.right.toFloat()
        val targetBottom = cropState.normalizedCrop.bottom.toFloat()

        val durationMs = when {
            isGestureActive || reducedMotion -> 0
            transitionTrigger == CropTransitionTrigger.RATIO_CHANGE -> 200
            transitionTrigger == CropTransitionTrigger.RESET -> 180
            else -> 0
        }

        if (durationMs <= 0) {
            animLeft.snapTo(targetLeft)
            animTop.snapTo(targetTop)
            animRight.snapTo(targetRight)
            animBottom.snapTo(targetBottom)
        } else {
            val spec = tween<Float>(durationMillis = durationMs)
            val j1 = launch { animLeft.animateTo(targetLeft, spec) }
            val j2 = launch { animTop.animateTo(targetTop, spec) }
            val j3 = launch { animRight.animateTo(targetRight, spec) }
            val j4 = launch { animBottom.animateTo(targetBottom, spec) }
            j1.join()
            j2.join()
            j3.join()
            j4.join()
        }
        if (transitionTrigger != CropTransitionTrigger.NONE) {
            latestOnTransitionConsumed()
        }
    }

    val viewportSemanticsActions = remember(movementAvailability) {
        buildList {
            if (movementAvailability.canMoveLeft) {
                add(CustomAccessibilityAction(moveLeftLabel) {
                    latestOnMoveStep(CropMoveDirection.LEFT)
                    true
                })
            }
            if (movementAvailability.canMoveRight) {
                add(CustomAccessibilityAction(moveRightLabel) {
                    latestOnMoveStep(CropMoveDirection.RIGHT)
                    true
                })
            }
            if (movementAvailability.canMoveUp) {
                add(CustomAccessibilityAction(moveUpLabel) {
                    latestOnMoveStep(CropMoveDirection.UP)
                    true
                })
            }
            if (movementAvailability.canMoveDown) {
                add(CustomAccessibilityAction(moveDownLabel) {
                    latestOnMoveStep(CropMoveDirection.DOWN)
                    true
                })
            }
            if (movementAvailability.canCenter) {
                add(CustomAccessibilityAction(centerCropLabel) {
                    latestOnReset()
                    true
                })
            }
        }
    }

    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .semantics {
                contentDescription = viewportCd
                stateDescription = viewportStateDesc
                if (viewportSemanticsActions.isNotEmpty()) {
                    customActions = viewportSemanticsActions
                }
            },
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            when {
                !outputAvailable -> {
                    SmartCropStatusPlaceholder(
                        message = stringResource(R.string.smart_crop_preview_unavailable),
                        isLoading = false
                    )
                }
                loadStatus == SmartCropLoadStatus.LOADING -> {
                    SmartCropStatusPlaceholder(
                        message = null,
                        isLoading = true
                    )
                }
                loadStatus == SmartCropLoadStatus.DECODE_FAILED || previewBitmap == null -> {
                    SmartCropStatusPlaceholder(
                        message = stringResource(R.string.smart_crop_preview_failure),
                        isLoading = false
                    )
                }
                else -> {
                    val containerWidthPx = constraints.maxWidth.toFloat()
                    val containerHeightPx = constraints.maxHeight.toFloat()
                    val fittedImageRect = remember(
                        containerWidthPx,
                        containerHeightPx,
                        previewBitmap.width,
                        previewBitmap.height
                    ) {
                        SmartCropGeometry.calculateFittedImageRect(
                            containerWidthPx = containerWidthPx,
                            containerHeightPx = containerHeightPx,
                            imageWidth = previewBitmap.width,
                            imageHeight = previewBitmap.height
                        )
                    }
                    val fittedWidthPx = fittedImageRect.width.toFloat()
                    val fittedHeightPx = fittedImageRect.height.toFloat()
                    val canInteract = fittedWidthPx > 0f && fittedHeightPx > 0f

                    var lastTapTime by remember { mutableStateOf(0L) }
                    var lastTapPos by remember { mutableStateOf(Offset.Zero) }

                    val gestureModifier = if (canInteract) {
                        Modifier.pointerInput(
                            cropState.selectedRatio,
                            fittedWidthPx,
                            fittedHeightPx,
                            fittedImageRect,
                            cropState.normalizedCrop
                        ) {
                            val density = this
                            val hitRadius = with(density) { 40.dp.toPx() }

                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val touchPos = down.position
                                val now = System.currentTimeMillis()

                                // Double tap detection to reset crop
                                if (now - lastTapTime < 300L && (touchPos - lastTapPos).getDistance() < with(density) { 48.dp.toPx() }) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    latestOnReset()
                                    lastTapTime = 0L
                                    return@awaitEachGesture
                                }
                                lastTapTime = now
                                lastTapPos = touchPos

                                val imgLeft = fittedImageRect.left.toFloat()
                                val imgTop = fittedImageRect.top.toFloat()
                                val imgW = fittedWidthPx
                                val imgH = fittedHeightPx

                                val cLeft = imgLeft + cropState.normalizedCrop.left.toFloat() * imgW
                                val cTop = imgTop + cropState.normalizedCrop.top.toFloat() * imgH
                                val cRight = imgLeft + cropState.normalizedCrop.right.toFloat() * imgW
                                val cBottom = imgTop + cropState.normalizedCrop.bottom.toFloat() * imgH

                                val activeHandle = hitTestCropHandle(
                                    touchX = touchPos.x,
                                    touchY = touchPos.y,
                                    cropLeft = cLeft,
                                    cropTop = cTop,
                                    cropRight = cRight,
                                    cropBottom = cBottom,
                                    hitRadius = hitRadius
                                )

                                if (activeHandle != CropDragHandle.NONE) {
                                    isGestureActive = true
                                    activeHandleType = activeHandle
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }

                                var previousPointers = currentEvent.changes

                                do {
                                    val event = awaitPointerEvent()
                                    val pressedPointers = event.changes.filter { it.pressed }

                                    if (pressedPointers.size == 1 && activeHandle != CropDragHandle.NONE) {
                                        val change = pressedPointers.first()
                                        val dragAmount = change.position - change.previousPosition

                                        if (dragAmount != Offset.Zero) {
                                            change.consume()
                                            if (activeHandle == CropDragHandle.BODY) {
                                                latestOnDragDelta(
                                                    dragAmount.x,
                                                    dragAmount.y,
                                                    imgW,
                                                    imgH
                                                )
                                            } else {
                                                val normDx = (dragAmount.x / imgW).toDouble()
                                                val normDy = (dragAmount.y / imgH).toDouble()
                                                latestOnResizeHandle(activeHandle, normDx, normDy)
                                            }
                                        }
                                    } else if (pressedPointers.size >= 2) {
                                        val oldP1 = previousPointers.getOrNull(0)?.position
                                        val oldP2 = previousPointers.getOrNull(1)?.position
                                        val newP1 = pressedPointers.getOrNull(0)?.position
                                        val newP2 = pressedPointers.getOrNull(1)?.position

                                        if (oldP1 != null && oldP2 != null && newP1 != null && newP2 != null) {
                                            val oldDist = (oldP1 - oldP2).getDistance()
                                            val newDist = (newP1 - newP2).getDistance()
                                            if (oldDist > 10f && newDist > 10f) {
                                                val zoomFactor = (newDist / oldDist).toDouble()
                                                pressedPointers.forEach { it.consume() }
                                                latestOnZoomFactor(zoomFactor)
                                            }
                                        }
                                    }
                                    previousPointers = event.changes
                                } while (event.changes.any { it.pressed })

                                isGestureActive = false
                                activeHandleType = CropDragHandle.NONE
                            }
                        }
                    } else {
                        Modifier
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(gestureModifier)
                    ) {
                        Image(
                            bitmap = previewBitmap,
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            alignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxSize()
                                .clearAndSetSemantics {}
                        )

                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val imgLeft = fittedImageRect.left.toFloat()
                            val imgTop = fittedImageRect.top.toFloat()
                            val imgRight = fittedImageRect.right.toFloat()
                            val imgBottom = fittedImageRect.bottom.toFloat()
                            val imgW = (imgRight - imgLeft).coerceAtLeast(0f)
                            val imgH = (imgBottom - imgTop).coerceAtLeast(0f)

                            if (imgW <= 0f || imgH <= 0f) return@Canvas

                            val cropLeft = (imgLeft + animLeft.value * imgW).coerceIn(imgLeft, imgRight)
                            val cropTop = (imgTop + animTop.value * imgH).coerceIn(imgTop, imgBottom)
                            val cropRight = (imgLeft + animRight.value * imgW).coerceIn(cropLeft, imgRight)
                            val cropBottom = (imgTop + animBottom.value * imgH).coerceIn(cropTop, imgBottom)
                            val cropW = (cropRight - cropLeft).coerceAtLeast(0f)
                            val cropH = (cropBottom - cropTop).coerceAtLeast(0f)

                            val midX = (cropLeft + cropRight) / 2f
                            val midY = (cropTop + cropBottom) / 2f

                            val dimColor = Color.Black.copy(alpha = 0.58f)

                            // Top dimmed excluded band
                            if (cropTop > imgTop) {
                                drawRect(
                                    color = dimColor,
                                    topLeft = Offset(imgLeft, imgTop),
                                    size = Size(imgW, cropTop - imgTop)
                                )
                            }
                            // Bottom dimmed excluded band
                            if (imgBottom > cropBottom) {
                                drawRect(
                                    color = dimColor,
                                    topLeft = Offset(imgLeft, cropBottom),
                                    size = Size(imgW, imgBottom - cropBottom)
                                )
                            }
                            // Left dimmed excluded band
                            if (cropLeft > imgLeft && cropH > 0f) {
                                drawRect(
                                    color = dimColor,
                                    topLeft = Offset(imgLeft, cropTop),
                                    size = Size(cropLeft - imgLeft, cropH)
                                )
                            }
                            // Right dimmed excluded band
                            if (imgRight > cropRight && cropH > 0f) {
                                drawRect(
                                    color = dimColor,
                                    topLeft = Offset(cropRight, cropTop),
                                    size = Size(imgRight - cropRight, cropH)
                                )
                            }

                            // Alignment grid lines while interacting
                            if (isGestureActive && cropW > 0f && cropH > 0f) {
                                val gridColor = Color.White.copy(alpha = 0.45f)
                                val gridStroke = 1.dp.toPx()

                                val x1 = cropLeft + cropW / 3f
                                val x2 = cropLeft + 2f * cropW / 3f
                                val y1 = cropTop + cropH / 3f
                                val y2 = cropTop + 2f * cropH / 3f

                                drawLine(gridColor, Offset(x1, cropTop), Offset(x1, cropBottom), gridStroke)
                                drawLine(gridColor, Offset(x2, cropTop), Offset(x2, cropBottom), gridStroke)
                                drawLine(gridColor, Offset(cropLeft, y1), Offset(cropRight, y1), gridStroke)
                                drawLine(gridColor, Offset(cropLeft, y2), Offset(cropRight, y2), gridStroke)
                            }

                            // Touch Halo / Aura behind active handle
                            if (haloAlpha > 0.01f && activeHandleType != CropDragHandle.NONE) {
                                val activeHandleCenter = when (activeHandleType) {
                                    CropDragHandle.TOP_LEFT -> Offset(cropLeft, cropTop)
                                    CropDragHandle.TOP_RIGHT -> Offset(cropRight, cropTop)
                                    CropDragHandle.BOTTOM_LEFT -> Offset(cropLeft, cropBottom)
                                    CropDragHandle.BOTTOM_RIGHT -> Offset(cropRight, cropBottom)
                                    CropDragHandle.LEFT_EDGE -> Offset(cropLeft, midY)
                                    CropDragHandle.RIGHT_EDGE -> Offset(cropRight, midY)
                                    CropDragHandle.TOP_EDGE -> Offset(midX, cropTop)
                                    CropDragHandle.BOTTOM_EDGE -> Offset(midX, cropBottom)
                                    CropDragHandle.BODY, CropDragHandle.NONE -> Offset(midX, midY)
                                }

                                val auraRadius = 38.dp.toPx() * haloScale
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        colors = listOf(
                                            Color(0xFF26C6DA).copy(alpha = 0.9f * haloAlpha),
                                            Color(0xFF00897B).copy(alpha = 0.6f * haloAlpha),
                                            Color(0xFF7C4DFF).copy(alpha = 0.3f * haloAlpha),
                                            Color.Transparent
                                        ),
                                        center = activeHandleCenter,
                                        radius = auraRadius
                                    ),
                                    radius = auraRadius,
                                    center = activeHandleCenter
                                )
                            }

                            // Crop box border (dark outer halo + crisp inner white frame + active gradient frame)
                            if (cropW > 0f && cropH > 0f) {
                                drawRect(
                                    color = Color.Black.copy(alpha = 0.72f),
                                    topLeft = Offset(cropLeft, cropTop),
                                    size = Size(cropW, cropH),
                                    style = Stroke(width = 3.5.dp.toPx())
                                )
                                drawRect(
                                    color = Color.White.copy(alpha = (1f - activeBorderProgress).coerceIn(0f, 1f)),
                                    topLeft = Offset(cropLeft, cropTop),
                                    size = Size(cropW, cropH),
                                    style = Stroke(width = 2.dp.toPx())
                                )

                                if (activeBorderProgress > 0.01f) {
                                    val activeGradient = Brush.linearGradient(
                                        colors = listOf(
                                            Color(0xFF00897B),
                                            Color(0xFF26C6DA),
                                            Color(0xFFFFB300),
                                            Color(0xFF7C4DFF),
                                            Color(0xFF00897B)
                                        ),
                                        start = Offset(cropLeft, cropTop),
                                        end = Offset(cropRight, cropBottom)
                                    )
                                    drawRect(
                                        brush = activeGradient,
                                        topLeft = Offset(cropLeft, cropTop),
                                        size = Size(cropW, cropH),
                                        style = Stroke(width = 2.5.dp.toPx()),
                                        alpha = activeBorderProgress
                                    )
                                }

                                // Draggable Handles (Corners & Edges) when not ORIGINAL ratio
                                if (cropState.selectedRatio != CropAspectRatio.ORIGINAL) {
                                    val baseLen = 18.dp.toPx()
                                    val baseStroke = 4.dp.toPx()
                                    val handleColor = Color.White
                                    val shadowColor = Color.Black.copy(alpha = 0.7f)

                                    // Helper function for corner L-brackets
                                    fun drawCornerL(cx: Float, cy: Float, dx: Float, dy: Float, targetType: CropDragHandle) {
                                        val isTargeted = activeHandleType == targetType
                                        val scale = if (isTargeted) handleScale else 1.0f
                                        val handleLen = baseLen * scale
                                        val handleStroke = baseStroke * scale

                                        // Dark shadow
                                        drawLine(
                                            color = shadowColor,
                                            start = Offset(cx - dx * 2f, cy),
                                            end = Offset(cx + dx * handleLen, cy),
                                            strokeWidth = handleStroke + 2.dp.toPx()
                                        )
                                        drawLine(
                                            color = shadowColor,
                                            start = Offset(cx, cy - dy * 2f),
                                            end = Offset(cx, cy + dy * handleLen),
                                            strokeWidth = handleStroke + 2.dp.toPx()
                                        )
                                        // White foreground
                                        drawLine(
                                            color = handleColor,
                                            start = Offset(cx, cy),
                                            end = Offset(cx + dx * handleLen, cy),
                                            strokeWidth = handleStroke
                                        )
                                        drawLine(
                                            color = handleColor,
                                            start = Offset(cx, cy),
                                            end = Offset(cx, cy + dy * handleLen),
                                            strokeWidth = handleStroke
                                        )
                                        // Corner circle handle
                                        drawCircle(shadowColor, radius = 7.dp.toPx() * scale, center = Offset(cx, cy))
                                        drawCircle(handleColor, radius = 5.dp.toPx() * scale, center = Offset(cx, cy))
                                    }

                                    drawCornerL(cropLeft, cropTop, 1f, 1f, CropDragHandle.TOP_LEFT)
                                    drawCornerL(cropRight, cropTop, -1f, 1f, CropDragHandle.TOP_RIGHT)
                                    drawCornerL(cropLeft, cropBottom, 1f, -1f, CropDragHandle.BOTTOM_LEFT)
                                    drawCornerL(cropRight, cropBottom, -1f, -1f, CropDragHandle.BOTTOM_RIGHT)

                                    // Edge handles (centered pills on 4 edges)
                                    val pillLength = 22.dp.toPx()
                                    val pillThickness = 5.dp.toPx()

                                    // Left & Right edge pills
                                    if (cropH > pillLength * 1.5f) {
                                        val leftScale = if (activeHandleType == CropDragHandle.LEFT_EDGE) handleScale else 1f
                                        drawRoundRect(
                                            color = shadowColor,
                                            topLeft = Offset(cropLeft - (pillThickness * leftScale) / 2f - 1f, midY - (pillLength * leftScale) / 2f - 1f),
                                            size = Size(pillThickness * leftScale + 2f, pillLength * leftScale + 2f),
                                            cornerRadius = CornerRadius(4.dp.toPx())
                                        )
                                        drawRoundRect(
                                            color = handleColor,
                                            topLeft = Offset(cropLeft - (pillThickness * leftScale) / 2f, midY - (pillLength * leftScale) / 2f),
                                            size = Size(pillThickness * leftScale, pillLength * leftScale),
                                            cornerRadius = CornerRadius(4.dp.toPx())
                                        )

                                        val rightScale = if (activeHandleType == CropDragHandle.RIGHT_EDGE) handleScale else 1f
                                        drawRoundRect(
                                            color = shadowColor,
                                            topLeft = Offset(cropRight - (pillThickness * rightScale) / 2f - 1f, midY - (pillLength * rightScale) / 2f - 1f),
                                            size = Size(pillThickness * rightScale + 2f, pillLength * rightScale + 2f),
                                            cornerRadius = CornerRadius(4.dp.toPx())
                                        )
                                        drawRoundRect(
                                            color = handleColor,
                                            topLeft = Offset(cropRight - (pillThickness * rightScale) / 2f, midY - (pillLength * rightScale) / 2f),
                                            size = Size(pillThickness * rightScale, pillLength * rightScale),
                                            cornerRadius = CornerRadius(4.dp.toPx())
                                        )
                                    }

                                    // Top & Bottom edge pills
                                    if (cropW > pillLength * 1.5f) {
                                        val topScale = if (activeHandleType == CropDragHandle.TOP_EDGE) handleScale else 1f
                                        drawRoundRect(
                                            color = shadowColor,
                                            topLeft = Offset(midX - (pillLength * topScale) / 2f - 1f, cropTop - (pillThickness * topScale) / 2f - 1f),
                                            size = Size(pillLength * topScale + 2f, pillThickness * topScale + 2f),
                                            cornerRadius = CornerRadius(4.dp.toPx())
                                        )
                                        drawRoundRect(
                                            color = handleColor,
                                            topLeft = Offset(midX - (pillLength * topScale) / 2f, cropTop - (pillThickness * topScale) / 2f),
                                            size = Size(pillLength * topScale, pillThickness * topScale),
                                            cornerRadius = CornerRadius(4.dp.toPx())
                                        )

                                        val bottomScale = if (activeHandleType == CropDragHandle.BOTTOM_EDGE) handleScale else 1f
                                        drawRoundRect(
                                            color = shadowColor,
                                            topLeft = Offset(midX - (pillLength * bottomScale) / 2f - 1f, cropBottom - (pillThickness * bottomScale) / 2f - 1f),
                                            size = Size(pillLength * bottomScale + 2f, pillThickness * bottomScale + 2f),
                                            cornerRadius = CornerRadius(4.dp.toPx())
                                        )
                                        drawRoundRect(
                                            color = handleColor,
                                            topLeft = Offset(midX - (pillLength * bottomScale) / 2f, cropBottom - (pillThickness * bottomScale) / 2f),
                                            size = Size(pillLength * bottomScale, pillThickness * bottomScale),
                                            cornerRadius = CornerRadius(4.dp.toPx())
                                        )
                                    }
                                }
                            }
                        }

                        // Compact semi-transparent live dimensions pill overlaid in top corner
                        Surface(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(12.dp),
                            shape = RoundedCornerShape(12.dp),
                            color = Color.Black.copy(alpha = 0.65f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f))
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.smart_crop_dimensions_format,
                                    pixelDimensions.width,
                                    pixelDimensions.height
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun hitTestCropHandle(
    touchX: Float,
    touchY: Float,
    cropLeft: Float,
    cropTop: Float,
    cropRight: Float,
    cropBottom: Float,
    hitRadius: Float
): CropDragHandle {
    fun distSq(x1: Float, y1: Float, x2: Float, y2: Float): Float {
        val dx = x1 - x2
        val dy = y1 - y2
        return dx * dx + dy * dy
    }
    val rSq = hitRadius * hitRadius

    // 1. Corners (priority 1)
    if (distSq(touchX, touchY, cropLeft, cropTop) <= rSq) return CropDragHandle.TOP_LEFT
    if (distSq(touchX, touchY, cropRight, cropTop) <= rSq) return CropDragHandle.TOP_RIGHT
    if (distSq(touchX, touchY, cropLeft, cropBottom) <= rSq) return CropDragHandle.BOTTOM_LEFT
    if (distSq(touchX, touchY, cropRight, cropBottom) <= rSq) return CropDragHandle.BOTTOM_RIGHT

    // 2. Edges along entire boundary (priority 2)
    val inY = touchY in (cropTop - 16f)..(cropBottom + 16f)
    val inX = touchX in (cropLeft - 16f)..(cropRight + 16f)

    if (inY && kotlin.math.abs(touchX - cropLeft) <= hitRadius) return CropDragHandle.LEFT_EDGE
    if (inY && kotlin.math.abs(touchX - cropRight) <= hitRadius) return CropDragHandle.RIGHT_EDGE
    if (inX && kotlin.math.abs(touchY - cropTop) <= hitRadius) return CropDragHandle.TOP_EDGE
    if (inX && kotlin.math.abs(touchY - cropBottom) <= hitRadius) return CropDragHandle.BOTTOM_EDGE

    // 3. Inside crop box (priority 3 - panning)
    if (touchX in (cropLeft - 10f)..(cropRight + 10f) && touchY in (cropTop - 10f)..(cropBottom + 10f)) {
        return CropDragHandle.BODY
    }

    return CropDragHandle.NONE
}

@Composable
private fun SmartCropControlsColumn(
    cropState: SmartCropState,
    onSelectRatio: (CropAspectRatio) -> Unit,
    onReset: () -> Unit,
    onPrepareCropped: () -> Unit
) {
    Button(
        onClick = onPrepareCropped,
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
    ) {
        Text(
            text = stringResource(R.string.smart_crop_prepare_cropped_button),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold
        )
    }

    CropAspectRatioSelector(
        selectedRatio = cropState.selectedRatio,
        onSelectRatio = onSelectRatio
    )

    OutlinedButton(
        onClick = onReset,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
    ) {
        Icon(
            imageVector = Icons.Default.RestartAlt,
            contentDescription = null,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.smart_crop_reset_button),
            maxLines = 1
        )
    }
}

@Composable
private fun CropAspectRatioSelector(
    selectedRatio: CropAspectRatio,
    onSelectRatio: (CropAspectRatio) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val options = listOf(
        CropAspectRatio.ORIGINAL to stringResource(R.string.smart_crop_ratio_original),
        CropAspectRatio.PORTRAIT_9_16 to stringResource(R.string.smart_crop_ratio_9_16),
        CropAspectRatio.PORTRAIT_4_5 to stringResource(R.string.smart_crop_ratio_4_5),
        CropAspectRatio.SQUARE_1_1 to stringResource(R.string.smart_crop_ratio_1_1),
        CropAspectRatio.CUSTOM to stringResource(R.string.smart_crop_ratio_custom)
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        options.forEach { (ratio, label) ->
            val isSelected = selectedRatio == ratio
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .selectable(
                        selected = isSelected,
                        role = Role.Tab,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelectRatio(ratio)
                        }
                    ),
                shape = RoundedCornerShape(10.dp),
                color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                contentColor = if (isSelected) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                border = if (isSelected) {
                    BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                } else {
                    null
                }
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 2.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        textAlign = TextAlign.Center,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun SmartCropStatusPlaceholder(
    message: String?,
    isLoading: Boolean
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        if (isLoading) {
            CircularProgressIndicator()
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.BrokenImage,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(32.dp)
                )
                if (!message.isNullOrBlank()) {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
private fun ratioDisplayLabel(ratio: CropAspectRatio): String {
    return when (ratio) {
        CropAspectRatio.ORIGINAL -> stringResource(R.string.smart_crop_ratio_original)
        CropAspectRatio.PORTRAIT_9_16 -> stringResource(R.string.smart_crop_ratio_9_16)
        CropAspectRatio.PORTRAIT_4_5 -> stringResource(R.string.smart_crop_ratio_4_5)
        CropAspectRatio.SQUARE_1_1 -> stringResource(R.string.smart_crop_ratio_1_1)
        CropAspectRatio.CUSTOM -> stringResource(R.string.smart_crop_ratio_custom)
    }
}
