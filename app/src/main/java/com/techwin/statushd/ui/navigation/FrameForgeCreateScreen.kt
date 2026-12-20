package com.techwin.statushd.ui.navigation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.techwin.statushd.R
import com.techwin.statushd.ui.theme.studioTokens

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FrameForgeCreateScreen(
    paddingValues: PaddingValues,
    onOpenPhoto: () -> Unit,
    onOpenBatch: () -> Unit,
    onOpenVideo: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedWorkflow by rememberSaveable { mutableStateOf(CreateWorkflow.PHOTO) }

    val workflowSpec = when (selectedWorkflow) {
        CreateWorkflow.PHOTO -> CreateWorkflowSpec(
            title = "Photo",
            promise = "Crisp Status-ready images with balanced detail and size",
            actionLabel = "Open Photo",
            icon = Icons.Filled.Image,
            onClick = onOpenPhoto
        )
        CreateWorkflow.BATCH -> CreateWorkflowSpec(
            title = "Batch",
            promise = "Queue up to 10 photos with consistent quality settings",
            actionLabel = "Open Batch",
            icon = Icons.Filled.Collections,
            onClick = onOpenBatch
        )
        CreateWorkflow.VIDEO -> CreateWorkflowSpec(
            title = "Video",
            promise = "Trim, split, and prepare videos for crisp Status playback",
            actionLabel = "Open Video",
            icon = Icons.Filled.Movie,
            onClick = onOpenVideo
        )
    }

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
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.displayMedium,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                text = stringResource(R.string.brand_tagline),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.primary
            )
        }

        // Tactile segmented Photo / Batch / Video switcher
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier.fillMaxWidth()
        ) {
            val entries = listOf(
                CreateWorkflow.PHOTO to "Photo",
                CreateWorkflow.BATCH to "Batch",
                CreateWorkflow.VIDEO to "Video"
            )
            entries.forEachIndexed { index, (workflow, label) ->
                SegmentedButton(
                    selected = selectedWorkflow == workflow,
                    onClick = { selectedWorkflow = workflow },
                    shape = SegmentedButtonDefaults.itemShape(
                        index = index,
                        count = entries.size
                    ),
                    colors = SegmentedButtonDefaults.colors(
                        activeContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        activeContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        activeBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
                        inactiveContainerColor = MaterialTheme.colorScheme.surface,
                        inactiveContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        inactiveBorderColor = MaterialTheme.studioTokens.hairlineBorder
                    ),
                    label = {
                        Text(
                            text = label,
                            fontWeight = if (selectedWorkflow == workflow) FontWeight.SemiBold else FontWeight.Medium
                        )
                    }
                )
            }
        }

        // Tactile Pick/Open Media Stage
        Surface(
            onClick = workflowSpec.onClick,
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.studioTokens.hairlineBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = workflowSpec.icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(30.dp)
                    )
                }

                Text(
                    text = workflowSpec.title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = workflowSpec.promise,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(4.dp))

                Button(
                    onClick = workflowSpec.onClick,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Text(
                        text = workflowSpec.actionLabel,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // Quick-access secondary rows for the other two workflows
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CreateWorkflowCard(
                title = "Photo",
                subtitle = "Prepare and refine images",
                icon = Icons.Filled.Image,
                isActive = selectedWorkflow == CreateWorkflow.PHOTO,
                onClick = onOpenPhoto
            )
            CreateWorkflowCard(
                title = "Batch",
                subtitle = "Prepare multiple photos together",
                icon = Icons.Filled.Collections,
                isActive = selectedWorkflow == CreateWorkflow.BATCH,
                onClick = onOpenBatch
            )
            CreateWorkflowCard(
                title = "Video",
                subtitle = "Trim and prepare videos",
                icon = Icons.Filled.Movie,
                isActive = selectedWorkflow == CreateWorkflow.VIDEO,
                onClick = onOpenVideo
            )
        }
    }
}

private data class CreateWorkflowSpec(
    val title: String,
    val promise: String,
    val actionLabel: String,
    val icon: ImageVector,
    val onClick: () -> Unit
)

@Composable
private fun CreateWorkflowCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    isActive: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = if (isActive) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (isActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f) else MaterialTheme.studioTokens.hairlineBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(14.dp))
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
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = "Open $title",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
