package com.techwin.statushd.ui.photo

import android.text.format.Formatter
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.techwin.statushd.BatchResultSummary
import com.techwin.statushd.R
import com.techwin.statushd.ui.components.FlowDeckMotion
import com.techwin.statushd.ui.components.rememberFlowDeckReducedMotion

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BatchResultSummaryCard(
    summary: BatchResultSummary,
    modifier: Modifier = Modifier,
    onShareAll: () -> Unit,
    onRetryFailed: () -> Unit,
    onViewCreations: () -> Unit,
    onPrepareAnother: () -> Unit
) {
    val context = LocalContext.current
    var visible by remember { mutableStateOf(false) }
    val reducedMotion = rememberFlowDeckReducedMotion()

    LaunchedEffect(Unit) {
        visible = true
    }

    val stateTransitionMs = if (reducedMotion) 0 else 220
    val initialY = if (reducedMotion) 0 else 8

    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(stateTransitionMs)
    )
    val offsetY by animateDpAsState(
        targetValue = if (visible) 0.dp else initialY.dp,
        animationSpec = tween(stateTransitionMs)
    )

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        ),
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                this.alpha = alpha
                this.translationY = offsetY.toPx()
            }
    ) {
        BoxWithConstraints {
            val useLandscapeSplit = maxWidth > 520.dp
            if (useLandscapeSplit) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Column(
                        modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        SummaryAndFailures(summary)
                    }
                    Column(
                        modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Totals(summary)
                        Actions(summary, onShareAll, onRetryFailed, onViewCreations, onPrepareAnother)
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    SummaryAndFailures(summary)
                    Totals(summary)
                    Actions(summary, onShareAll, onRetryFailed, onViewCreations, onPrepareAnother)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SummaryAndFailures(summary: BatchResultSummary) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val hasIssues = summary.failedCount > 0 || summary.skippedCount > 0
        Icon(
            imageVector = if (hasIssues) Icons.Default.Error else Icons.Default.CheckCircle,
            contentDescription = null,
            tint = if (hasIssues) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp)
        )
        Text(
            text = stringResource(
                if (hasIssues) R.string.batch_result_title_issues
                else R.string.batch_result_title_complete
            ),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
    }

    val countsDesc = stringResource(
        R.string.batch_result_summary_counts_cd,
        summary.preparedCount,
        summary.failedCount,
        summary.skippedCount
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.semantics(mergeDescendants = true) {
            contentDescription = countsDesc
        }
    ) {
        MetricText("Prepared: ${summary.preparedCount}")
        if (summary.failedCount > 0) MetricText("Failed: ${summary.failedCount}")
        if (summary.skippedCount > 0) MetricText("Skipped: ${summary.skippedCount}")
    }

    if (summary.failures.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                "Failed items",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )
            summary.failures.forEach { f ->
                Text(
                    "Photo ${f.itemIndex}: ${f.safeReason}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun Totals(summary: BatchResultSummary) {
    val context = LocalContext.current
    Column(
        modifier = Modifier.semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (summary.originalBytes != null) {
            val origStr = Formatter.formatShortFileSize(context, summary.originalBytes)
            Text("Original size: $origStr", style = MaterialTheme.typography.bodyMedium)
        } else {
            Text(stringResource(R.string.batch_result_unknown_original_size), style = MaterialTheme.typography.bodyMedium)
        }

        if (summary.preparedBytes != null) {
            val prepStr = Formatter.formatShortFileSize(context, summary.preparedBytes)
            Text(stringResource(R.string.batch_result_prepared_size, prepStr), style = MaterialTheme.typography.bodyMedium)

            if (summary.differencePercent != null) {
                val dirText = if (summary.outputLarger) {
                    stringResource(R.string.proof_output_larger, summary.differencePercent)
                } else {
                    stringResource(R.string.proof_output_smaller, summary.differencePercent)
                }
                Text(dirText, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Actions(
    summary: BatchResultSummary,
    onShareAll: () -> Unit,
    onRetryFailed: () -> Unit,
    onViewCreations: () -> Unit,
    onPrepareAnother: () -> Unit
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        if (summary.preparedCount > 0) {
            val shareLabel = if (summary.uniqueOutputCount == 1) {
                stringResource(R.string.batch_share_single)
            } else {
                stringResource(R.string.batch_share_all, summary.uniqueOutputCount)
            }
            val shareContentDescription = if (summary.uniqueOutputCount == 1) {
                stringResource(R.string.batch_share_single_cd)
            } else {
                stringResource(R.string.batch_share_all_cd, summary.uniqueOutputCount)
            }
            Button(
                onClick = onShareAll,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .semantics { contentDescription = shareContentDescription }
            ) {
                Text(shareLabel)
            }
        }
        if (summary.failedCount > 0) {
            Button(
                onClick = onRetryFailed,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(stringResource(R.string.batch_result_action_retry, summary.failedCount))
            }
        }
        OutlinedButton(
            onClick = onViewCreations,
            modifier = Modifier.heightIn(min = 48.dp)
        ) {
            Text(stringResource(R.string.batch_result_action_view_creations))
        }
        OutlinedButton(
            onClick = onPrepareAnother,
            modifier = Modifier.heightIn(min = 48.dp)
        ) {
            Text(stringResource(R.string.batch_result_action_prepare_another))
        }
    }
}

@Composable
private fun MetricText(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium)
}
