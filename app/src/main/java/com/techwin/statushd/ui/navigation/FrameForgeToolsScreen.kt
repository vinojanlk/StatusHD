package com.techwin.statushd.ui.navigation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.ViewCarousel
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.techwin.statushd.ui.theme.studioTokens

@Composable
fun FrameForgeToolsScreen(
    paddingValues: PaddingValues,
    availabilityContext: ToolAvailabilityContext,
    onToolSelected: (FrameForgeTool, ToolRouteDecision) -> Unit,
    modifier: Modifier = Modifier
) {
    val mediaCraftTools = listOf(
        Triple(FrameForgeTool.SMART_CROP, "Smart Crop", "Adjust photo framing"),
        Triple(FrameForgeTool.VIDEO_TRIM, "Video Maker", "Add custom audio, mute & speed (0.5x–2x)"),
        Triple(FrameForgeTool.SEQUENCE_DECK, "Sequence Deck", "Order, caption & post step-by-step")
    )
    val safetyTools = listOf(
        Triple(FrameForgeTool.PRIVACY_SAFE_SHARE, "Privacy-Safe Share", "Share a metadata-stripped copy"),
        Triple(FrameForgeTool.PRIVATE_MESSAGE_PREVIEW, "Private Message Preview", "View available WhatsApp notifications privately")
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(
                top = paddingValues.calculateTopPadding() + 16.dp,
                start = 20.dp,
                end = 20.dp,
                bottom = paddingValues.calculateBottomPadding() + 24.dp
            ),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "Tools",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                text = "Context-aware media utilities",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ToolsSectionLabel(text = "MEDIA CRAFT")
            mediaCraftTools.forEach { (tool, title, subtitle) ->
                val decision = FrameForgeNavigationPolicy.resolveToolRoute(tool, availabilityContext)
                val icon = when (tool) {
                    FrameForgeTool.SMART_CROP -> Icons.Filled.Crop
                    FrameForgeTool.VIDEO_TRIM -> Icons.Filled.ContentCut
                    FrameForgeTool.SEQUENCE_DECK -> Icons.Filled.ViewCarousel
                    FrameForgeTool.PRIVACY_SAFE_SHARE -> Icons.Filled.Security
                    FrameForgeTool.PRIVATE_MESSAGE_PREVIEW -> Icons.Filled.NotificationsActive
                }
                ToolCard(
                    title = title,
                    subtitle = subtitle,
                    icon = icon,
                    iconContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                    iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                    onClick = { onToolSelected(tool, decision) }
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ToolsSectionLabel(text = "STORAGE & SAFETY")
            safetyTools.forEach { (tool, title, subtitle) ->
                val decision = FrameForgeNavigationPolicy.resolveToolRoute(tool, availabilityContext)
                val icon = if (tool == FrameForgeTool.PRIVATE_MESSAGE_PREVIEW) {
                    Icons.Filled.NotificationsActive
                } else {
                    Icons.Filled.Security
                }
                ToolCard(
                    title = title,
                    subtitle = subtitle,
                    icon = icon,
                    iconContainerColor = MaterialTheme.studioTokens.privacyContainer,
                    iconTint = MaterialTheme.studioTokens.privacyAccent,
                    onClick = { onToolSelected(tool, decision) }
                )
            }
        }
    }
}

@Composable
private fun ToolsSectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .padding(start = 4.dp)
            .semantics { heading() }
    )
}

@Composable
private fun ToolCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    iconContainerColor: Color,
    iconTint: Color,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.studioTokens.hairlineBorder),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 78.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = iconContainerColor,
                modifier = Modifier.size(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(16.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = "Open $title",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
