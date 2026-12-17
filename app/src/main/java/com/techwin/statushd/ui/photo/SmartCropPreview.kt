package com.techwin.statushd.ui.photo

import android.content.res.Configuration
import android.net.Uri
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.techwin.statushd.CropAspectRatio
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
                                    pixelDimensions = pixelDimensions,
                                    movementAvailability = movementAvailability,
                                    onSelectRatio = { ratio ->
                                        transitionTrigger = CropTransitionTrigger.RATIO_CHANGE
                                        onSelectRatio(ratio)
                                    },
                                    onMoveStep = { dir ->
                                        transitionTrigger = CropTransitionTrigger.NONE
                                        onMoveStep(dir)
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
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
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
                                .fillMaxWidth()
                                .heightIn(min = 240.dp, max = 360.dp)
                        )

                        SmartCropControlsColumn(
                            cropState = cropState,
                            pixelDimensions = pixelDimensions,
                            movementAvailability = movementAvailability,
                            onSelectRatio = { ratio ->
                                transitionTrigger = CropTransitionTrigger.RATIO_CHANGE
                                onSelectRatio(ratio)
                            },
                            onMoveStep = { dir ->
                                transitionTrigger = CropTransitionTrigger.NONE
                                onMoveStep(dir)
                            },
                            onReset = {
                                transitionTrigger = CropTransitionTrigger.RESET
                                onReset()
                            },
                            onPrepareCropped = onPrepareCropped
                        )

                        Spacer(modifier = Modifier.height(16.dp))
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

    var isDragging by remember { mutableStateOf(false) }

    val animLeft = remember { Animatable(cropState.normalizedCrop.left.toFloat()) }
    val animTop = remember { Animatable(cropState.normalizedCrop.top.toFloat()) }
    val animRight = remember { Animatable(cropState.normalizedCrop.right.toFloat()) }
    val animBottom = remember { Animatable(cropState.normalizedCrop.bottom.toFloat()) }

    val latestOnDragDelta by rememberUpdatedState(onDragDelta)
    val latestOnMoveStep by rememberUpdatedState(onMoveStep)
    val latestOnReset by rememberUpdatedState(onReset)
    val latestOnTransitionConsumed by rememberUpdatedState(onTransitionConsumed)

    LaunchedEffect(cropState.normalizedCrop, cropState.selectedRatio, isDragging, reducedMotion, transitionTrigger) {
        val targetLeft = cropState.normalizedCrop.left.toFloat()
        val targetTop = cropState.normalizedCrop.top.toFloat()
        val targetRight = cropState.normalizedCrop.right.toFloat()
        val targetBottom = cropState.normalizedCrop.bottom.toFloat()

        val durationMs = when {
            isDragging || reducedMotion -> 0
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
                    val canDrag = cropState.selectedRatio != CropAspectRatio.ORIGINAL &&
                        fittedWidthPx > 0f &&
                        fittedHeightPx > 0f

                    val gestureModifier = if (canDrag) {
                        Modifier.pointerInput(cropState.selectedRatio, fittedWidthPx, fittedHeightPx) {
                            detectDragGestures(
                                onDragStart = {
                                    isDragging = true
                                },
                                onDragEnd = {
                                    isDragging = false
                                },
                                onDragCancel = {
                                    isDragging = false
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    latestOnDragDelta(
                                        dragAmount.x,
                                        dragAmount.y,
                                        fittedWidthPx,
                                        fittedHeightPx
                                    )
                                }
                            )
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

                            val dimColor = Color.Black.copy(alpha = 0.58f)

                            // Top dimmed excluded band inside fitted image
                            if (cropTop > imgTop) {
                                drawRect(
                                    color = dimColor,
                                    topLeft = Offset(imgLeft, imgTop),
                                    size = Size(imgW, cropTop - imgTop)
                                )
                            }
                            // Bottom dimmed excluded band inside fitted image
                            if (imgBottom > cropBottom) {
                                drawRect(
                                    color = dimColor,
                                    topLeft = Offset(imgLeft, cropBottom),
                                    size = Size(imgW, imgBottom - cropBottom)
                                )
                            }
                            // Left dimmed excluded band between top and bottom crop edges
                            if (cropLeft > imgLeft && cropH > 0f) {
                                drawRect(
                                    color = dimColor,
                                    topLeft = Offset(imgLeft, cropTop),
                                    size = Size(cropLeft - imgLeft, cropH)
                                )
                            }
                            // Right dimmed excluded band between top and bottom crop edges
                            if (imgRight > cropRight && cropH > 0f) {
                                drawRect(
                                    color = dimColor,
                                    topLeft = Offset(cropRight, cropTop),
                                    size = Size(imgRight - cropRight, cropH)
                                )
                            }

                            // Subtle center alignment guides only while actively dragging
                            if (isDragging && cropState.selectedRatio != CropAspectRatio.ORIGINAL && cropW > 0f && cropH > 0f) {
                                val guideColor = Color.White.copy(alpha = 0.55f)
                                val guideStroke = 1.dp.toPx()
                                val centerX = (cropLeft + cropRight) / 2f
                                val centerY = (cropTop + cropBottom) / 2f
                                drawLine(
                                    color = guideColor,
                                    start = Offset(centerX, cropTop),
                                    end = Offset(centerX, cropBottom),
                                    strokeWidth = guideStroke
                                )
                                drawLine(
                                    color = guideColor,
                                    start = Offset(cropLeft, centerY),
                                    end = Offset(cropRight, centerY),
                                    strokeWidth = guideStroke
                                )
                            }

                            // High-contrast crop border (outer dark contrast halo + crisp bright inner frame)
                            if (cropW > 0f && cropH > 0f) {
                                drawRect(
                                    color = Color.Black.copy(alpha = 0.72f),
                                    topLeft = Offset(cropLeft, cropTop),
                                    size = Size(cropW, cropH),
                                    style = Stroke(width = 3.dp.toPx())
                                )
                                drawRect(
                                    color = Color.White,
                                    topLeft = Offset(cropLeft, cropTop),
                                    size = Size(cropW, cropH),
                                    style = Stroke(width = 1.75.dp.toPx())
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SmartCropControlsColumn(
    cropState: SmartCropState,
    pixelDimensions: CropPixelDimensions,
    movementAvailability: CropMovementAvailability,
    onSelectRatio: (CropAspectRatio) -> Unit,
    onMoveStep: (CropMoveDirection) -> Unit,
    onReset: () -> Unit,
    onPrepareCropped: () -> Unit
) {
    androidx.compose.material3.Button(
        onClick = onPrepareCropped,
        modifier = Modifier.fillMaxWidth().height(56.dp)
    ) {
        Text(stringResource(R.string.smart_crop_prepare_cropped_button))
    }

    CropAspectRatioSelector(
        selectedRatio = cropState.selectedRatio,
        onSelectRatio = onSelectRatio
    )

    SmartCropFramingBanner()

    SmartCropDetailsCard(
        sourceWidth = cropState.sourceWidth,
        sourceHeight = cropState.sourceHeight,
        pixelDimensions = pixelDimensions
    )

    SmartCropAdjustControls(
        selectedRatio = cropState.selectedRatio,
        availability = movementAvailability,
        onMoveStep = onMoveStep,
        onCenter = onReset
    )

    OutlinedButton(
        onClick = onReset,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
    ) {
        Icon(
            imageVector = Icons.Default.RestartAlt,
            contentDescription = null,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.smart_crop_reset_button),
            maxLines = 2
        )
    }
}

@Composable
private fun CropAspectRatioSelector(
    selectedRatio: CropAspectRatio,
    onSelectRatio: (CropAspectRatio) -> Unit
) {
    val options = listOf(
        CropAspectRatio.ORIGINAL to stringResource(R.string.smart_crop_ratio_original),
        CropAspectRatio.PORTRAIT_9_16 to stringResource(R.string.smart_crop_ratio_9_16),
        CropAspectRatio.PORTRAIT_4_5 to stringResource(R.string.smart_crop_ratio_4_5),
        CropAspectRatio.SQUARE_1_1 to stringResource(R.string.smart_crop_ratio_1_1)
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
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .selectable(
                        selected = isSelected,
                        role = Role.Tab,
                        onClick = { onSelectRatio(ratio) }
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
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        textAlign = TextAlign.Center,
                        maxLines = 2
                    )
                }
            }
        }
    }
}

@Composable
private fun SmartCropFramingBanner() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = Icons.Default.Crop,
                contentDescription = null,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(20.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.smart_crop_framing_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = stringResource(R.string.smart_crop_framing_desc),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun SmartCropDetailsCard(
    sourceWidth: Int,
    sourceHeight: Int,
    pixelDimensions: CropPixelDimensions
) {
    val originalDims = stringResource(R.string.smart_crop_dimensions_format, sourceWidth, sourceHeight)
    val cropDims = stringResource(R.string.smart_crop_dimensions_format, pixelDimensions.width, pixelDimensions.height)

    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.smart_crop_details_heading),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.semantics { heading() }
            )

            SmartCropDetailRow(
                label = stringResource(R.string.smart_crop_original_label),
                value = originalDims
            )
            SmartCropDetailRow(
                label = stringResource(R.string.smart_crop_selected_label),
                value = cropDims,
                announceChanges = true
            )
        }
    }
}

@Composable
private fun SmartCropDetailRow(
    label: String,
    value: String,
    announceChanges: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                if (announceChanges) {
                    liveRegion = LiveRegionMode.Polite
                }
            },
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .weight(0.45f)
                .padding(end = 8.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(0.55f)
        )
    }
}

@Composable
private fun SmartCropAdjustControls(
    selectedRatio: CropAspectRatio,
    availability: CropMovementAvailability,
    onMoveStep: (CropMoveDirection) -> Unit,
    onCenter: () -> Unit
) {
    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.smart_crop_adjust_heading),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )

            if (selectedRatio == CropAspectRatio.ORIGINAL) {
                Text(
                    text = stringResource(R.string.smart_crop_original_full_selected),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics {
                        liveRegion = LiveRegionMode.Polite
                    }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalIconButton(
                    onClick = { onMoveStep(CropMoveDirection.LEFT) },
                    enabled = availability.canMoveLeft,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = stringResource(R.string.smart_crop_move_left)
                    )
                }

                FilledTonalIconButton(
                    onClick = { onMoveStep(CropMoveDirection.UP) },
                    enabled = availability.canMoveUp,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowUp,
                        contentDescription = stringResource(R.string.smart_crop_move_up)
                    )
                }

                FilledTonalIconButton(
                    onClick = onCenter,
                    enabled = availability.canCenter,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CenterFocusStrong,
                        contentDescription = stringResource(R.string.smart_crop_center_crop)
                    )
                }

                FilledTonalIconButton(
                    onClick = { onMoveStep(CropMoveDirection.DOWN) },
                    enabled = availability.canMoveDown,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = stringResource(R.string.smart_crop_move_down)
                    )
                }

                FilledTonalIconButton(
                    onClick = { onMoveStep(CropMoveDirection.RIGHT) },
                    enabled = availability.canMoveRight,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = stringResource(R.string.smart_crop_move_right)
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
    }
}
