package com.techwin.statushd.ui.components

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun FlowDeckHeader(
    state: FlowDeckHeaderState,
    actionIcon: ImageVector?,
    onActionClick: () -> Unit,
    modifier: Modifier = Modifier,
    reducedMotion: Boolean = rememberFlowDeckReducedMotion()
) {
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val animDuration = FlowDeckMotion.resolveDuration(FlowDeckMotion.STANDARD_MS, reducedMotion)
    val density = LocalDensity.current
    val textSlidePx = with(density) { 12.dp.roundToPx() }

    val targetStart = when (state.tone) {
        FlowDeckTone.PRIMARY -> Color(0xFF0E5C36)
        FlowDeckTone.SECONDARY -> Color(0xFF154CA8)
        FlowDeckTone.TERTIARY -> Color(0xFF1F2B3D)
        FlowDeckTone.ERROR -> Color(0xFF7D1D29)
    }
    val targetEnd = when (state.tone) {
        FlowDeckTone.PRIMARY -> Color(0xFF10344F)
        FlowDeckTone.SECONDARY -> Color(0xFF125B63)
        FlowDeckTone.TERTIARY -> Color(0xFF143547)
        FlowDeckTone.ERROR -> Color(0xFF421924)
    }

    val startColor by animateColorAsState(
        targetValue = targetStart,
        animationSpec = tween(animDuration, easing = FastOutSlowInEasing),
        label = "FlowDeckHeaderGradientStart"
    )
    val endColor by animateColorAsState(
        targetValue = targetEnd,
        animationSpec = tween(animDuration, easing = FastOutSlowInEasing),
        label = "FlowDeckHeaderGradientEnd"
    )

    val cornerShape = RoundedCornerShape(26.dp)
    val minHeight = if (isLandscape) 172.dp else 212.dp

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .clip(cornerShape)
            .background(Color(0xFF0B111C))
            .background(Brush.linearGradient(colors = listOf(startColor, endColor)))
            .border(1.dp, Color.White.copy(alpha = 0.14f), cornerShape)
            .padding(horizontal = 20.dp, vertical = if (isLandscape) 16.dp else 20.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(if (isLandscape) 12.dp else 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TonalBadge(
                        text = state.label,
                        containerColor = Color.White.copy(alpha = 0.16f),
                        contentColor = Color.White
                    )

                    AnimatedContent(
                        targetState = state.title to state.supportingText,
                        transitionSpec = {
                            val enter = fadeIn(tween(animDuration)) + slideInVertically(
                                animationSpec = tween(animDuration, easing = FastOutSlowInEasing)
                            ) { if (reducedMotion) 0 else textSlidePx }
                            val exit = fadeOut(
                                tween(FlowDeckMotion.resolveDuration(FlowDeckMotion.QUICK_MS, reducedMotion))
                            ) + slideOutVertically(
                                animationSpec = tween(
                                    FlowDeckMotion.resolveDuration(FlowDeckMotion.QUICK_MS, reducedMotion)
                                )
                            ) { if (reducedMotion) 0 else -textSlidePx / 2 }
                            (enter togetherWith exit).using(SizeTransform(clip = false))
                        },
                        label = "FlowDeckHeaderTextTransition"
                    ) { (title, supportingText) ->
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = title,
                                style = if (isLandscape) {
                                    MaterialTheme.typography.headlineSmall
                                } else {
                                    MaterialTheme.typography.displayMedium
                                },
                                color = Color.White
                            )
                            Text(
                                text = supportingText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.88f)
                            )
                        }
                    }
                }

                FlowDeckArtwork(
                    artworkType = state.artworkType,
                    itemCountHint = state.itemCountHint,
                    reducedMotion = reducedMotion,
                    compact = isLandscape
                )
            }

            state.actionLabel?.let { label ->
                Button(
                    onClick = onActionClick,
                    enabled = !state.isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    shape = RoundedCornerShape(16.dp),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = Color(0xFF121824),
                        disabledContainerColor = Color.White.copy(alpha = 0.7f),
                        disabledContentColor = Color(0xFF121824).copy(alpha = 0.7f)
                    )
                ) {
                    if (state.isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = Color(0xFF121824)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                    } else if (actionIcon != null) {
                        Icon(
                            imageVector = actionIcon,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                    }
                    Text(
                        text = label,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}
