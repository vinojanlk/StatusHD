package com.techwin.statushd.ui.photo

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.techwin.statushd.ProofRevealPolicy
import com.techwin.statushd.R
import kotlin.math.roundToInt

@Composable
fun ProofRevealDivider(
    dividerFraction: Float,
    onFractionChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val clampedFraction = ProofRevealPolicy.clampFraction(dividerFraction)
    val latestFraction by rememberUpdatedState(clampedFraction)
    val latestOnChange by rememberUpdatedState(onFractionChange)

    val dividerCd = stringResource(R.string.proof_divider_cd)
    val stateDesc = stringResource(
        R.string.proof_divider_state_desc,
        ProofRevealPolicy.percentageInt(clampedFraction)
    )
    val showOriginalAction = stringResource(R.string.proof_action_show_original)
    val centerDividerAction = stringResource(R.string.proof_action_center_divider)
    val showPreparedAction = stringResource(R.string.proof_action_show_prepared)

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val widthPx = with(density) { maxWidth.toPx() }
        val handleSizePx = with(density) { 48.dp.toPx() }
        val lineWidthPx = with(density) { 2.dp.toPx() }
        val dividerX = (widthPx * clampedFraction).roundToInt()

        // Vertical divider line
        Box(
            modifier = Modifier
                .offset { IntOffset(dividerX - (lineWidthPx / 2f).roundToInt(), 0) }
                .width(2.dp)
                .fillMaxHeight()
                .background(Color.White.copy(alpha = 0.92f))
        )

        // Draggable 48dp handle centered on the divider
        Surface(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .offset { IntOffset(dividerX - (handleSizePx / 2f).roundToInt(), 0) }
                .size(48.dp)
                .pointerInput(widthPx) {
                    if (widthPx <= 0f) return@pointerInput
                    detectHorizontalDragGestures { change, dragAmount ->
                        change.consume()
                        val delta = dragAmount / widthPx
                        latestOnChange(ProofRevealPolicy.clampFraction(latestFraction + delta))
                    }
                }
                .semantics {
                    contentDescription = dividerCd
                    stateDescription = stateDesc
                    progressBarRangeInfo = ProgressBarRangeInfo(
                        current = clampedFraction,
                        range = ProofRevealPolicy.MIN_DIVIDER_FRACTION..ProofRevealPolicy.MAX_DIVIDER_FRACTION,
                        steps = 0
                    )
                    setProgress { targetValue ->
                        val updated = ProofRevealPolicy.clampFraction(targetValue)
                        latestOnChange(updated)
                        true
                    }
                    customActions = listOf(
                        CustomAccessibilityAction(showOriginalAction) {
                            latestOnChange(ProofRevealPolicy.MAX_DIVIDER_FRACTION)
                            true
                        },
                        CustomAccessibilityAction(centerDividerAction) {
                            latestOnChange(ProofRevealPolicy.DEFAULT_DIVIDER_FRACTION)
                            true
                        },
                        CustomAccessibilityAction(showPreparedAction) {
                            latestOnChange(ProofRevealPolicy.MIN_DIVIDER_FRACTION)
                            true
                        }
                    )
                },
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
            shadowElevation = 6.dp
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.CompareArrows,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}
