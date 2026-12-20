package com.techwin.statushd.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

private data class RailItemBounds(
    val topPx: Float,
    val heightPx: Int
)

@Composable
fun <T> ModeSelectionRail(
    sectionTitle: String,
    options: List<FlowDeckModeOption<T>>,
    iconForOption: (T) -> ImageVector,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    reducedMotion: Boolean = rememberFlowDeckReducedMotion()
) {
    val density = LocalDensity.current
    val itemBounds = remember { mutableStateMapOf<Int, RailItemBounds>() }
    val selectedIndex = options.indexOfFirst { it.isSelected }.coerceAtLeast(0)
    val selectedBounds = itemBounds[selectedIndex]

    val animDuration = FlowDeckMotion.resolveDuration(FlowDeckMotion.QUICK_MS, reducedMotion)
    val targetIndicatorTop = with(density) { (selectedBounds?.topPx ?: 0f).toDp() }
    val targetIndicatorHeight = with(density) { ((selectedBounds?.heightPx ?: 0) * 0.62f).roundToInt().toDp() }
    val verticalCenterBias = with(density) { ((selectedBounds?.heightPx ?: 0) * 0.19f).roundToInt().toDp() }

    val indicatorTop by animateDpAsState(
        targetValue = targetIndicatorTop + verticalCenterBias,
        animationSpec = tween(durationMillis = animDuration, easing = FastOutSlowInEasing),
        label = "ModeRailIndicatorTop"
    )
    val indicatorHeight by animateDpAsState(
        targetValue = targetIndicatorHeight.coerceAtLeast(24.dp),
        animationSpec = tween(durationMillis = animDuration, easing = FastOutSlowInEasing),
        label = "ModeRailIndicatorHeight"
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = sectionTitle,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .clip(RoundedCornerShape(22.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.38f))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp))
                .padding(horizontal = 8.dp, vertical = 8.dp)
                .selectableGroup(),
            verticalAlignment = Alignment.Top
        ) {
            // Shared animated selection indicator gutter outside the cards
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .fillMaxHeight(),
                contentAlignment = Alignment.TopCenter
            ) {
                if (selectedBounds != null) {
                    Box(
                        modifier = Modifier
                            .offset(y = indicatorTop)
                            .width(4.dp)
                            .height(indicatorHeight)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                options.forEachIndexed { index, option ->
                    ModeRailOptionCard(
                        option = option,
                        icon = iconForOption(option.value),
                        animDuration = animDuration,
                        onClick = { onSelect(option.value) },
                        modifier = Modifier.onGloballyPositioned { coordinates ->
                            itemBounds[index] = RailItemBounds(
                                topPx = coordinates.positionInParent().y,
                                heightPx = coordinates.size.height
                            )
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun <T> ModeRailOptionCard(
    option: FlowDeckModeOption<T>,
    icon: ImageVector,
    animDuration: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isSelected = option.isSelected
    val containerColor by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        animationSpec = tween(animDuration),
        label = "ModeRailCardContainer"
    )
    val contentColor by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        animationSpec = tween(animDuration),
        label = "ModeRailCardContent"
    )
    val borderColor by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.outlineVariant
        },
        animationSpec = tween(animDuration),
        label = "ModeRailCardBorder"
    )
    val borderWidth by animateDpAsState(
        targetValue = if (isSelected) 2.dp else 1.dp,
        animationSpec = tween(animDuration),
        label = "ModeRailCardBorderWidth"
    )

    val secondaryContentColor = if (isSelected) {
        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.86f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val badgeContainerColor = if (isSelected) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val badgeContentColor = if (isSelected) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Card(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .semantics(mergeDescendants = true) {
                selected = isSelected
                if (option.contentDescription != null) {
                    contentDescription = option.contentDescription
                }
            },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = containerColor,
            contentColor = contentColor
        ),
        border = BorderStroke(borderWidth, borderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(22.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = option.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = contentColor
                )
                TonalBadge(
                    text = option.badgeText,
                    containerColor = badgeContainerColor,
                    contentColor = badgeContentColor
                )
                Text(
                    text = option.primaryBenefit,
                    style = MaterialTheme.typography.bodyMedium,
                    color = contentColor
                )
                if (option.detailText.isNotEmpty()) {
                    Text(
                        text = option.detailText,
                        style = MaterialTheme.typography.bodySmall,
                        color = secondaryContentColor
                    )
                }
                if (option.estimateText.isNotEmpty()) {
                    Text(
                        text = option.estimateText,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .then(
                        if (isSelected) {
                            Modifier.background(MaterialTheme.colorScheme.primary)
                        } else {
                            Modifier.border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape)
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Selected",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }
    }
}
