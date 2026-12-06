package com.techwin.statushd.ui.components

import android.content.ActivityNotFoundException
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.techwin.statushd.R
import com.techwin.statushd.feature.privacy.PrivacySafeShareCopy
import com.techwin.statushd.feature.privacy.PrivacySafeShareIntents
import com.techwin.statushd.feature.privacy.PrivacySafeShareState
import com.techwin.statushd.feature.privacy.PrivacySafeShareStorage
import com.techwin.statushd.feature.privacy.PrivacySafeShareViewModel

@Composable
fun PrivacySafeShareHost(
    viewModel: PrivacySafeShareViewModel
) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    val noShareAppMsg = stringResource(R.string.privacy_safe_share_no_app)

    LaunchedEffect(state) {
        val ready = state as? PrivacySafeShareState.Ready ?: return@LaunchedEffect
        val authority = PrivacySafeShareStorage.authorityFor(context)
        val chooser = PrivacySafeShareIntents.createShareChooser(
            temporaryUriString = ready.temporaryUriString,
            mimeType = ready.request.mimeType,
            expectedAuthority = authority
        )
        val tempFile = viewModel.markLaunched()
        if (chooser != null) {
            try {
                context.startActivity(chooser)
            } catch (_: ActivityNotFoundException) {
                viewModel.cleanupUnlaunchedFile(tempFile)
                Toast.makeText(context, noShareAppMsg, Toast.LENGTH_SHORT).show()
            } catch (_: SecurityException) {
                viewModel.cleanupUnlaunchedFile(tempFile)
                Toast.makeText(context, PrivacySafeShareCopy.ERROR_PREPARATION_FAILED, Toast.LENGTH_SHORT).show()
            }
        } else {
            viewModel.cleanupUnlaunchedFile(tempFile)
            Toast.makeText(context, PrivacySafeShareCopy.ERROR_PREPARATION_FAILED, Toast.LENGTH_SHORT).show()
        }
    }

    PrivacySafeShareDialog(
        state = state,
        onPrepareAndShare = { viewModel.startPreparation() },
        onCancel = { viewModel.cancel() },
        onDismiss = { viewModel.dismiss() }
    )
}

@Composable
fun PrivacySafeShareDialog(
    state: PrivacySafeShareState,
    onPrepareAndShare: () -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit
) {
    val isVisible = state is PrivacySafeShareState.Prompt ||
        state is PrivacySafeShareState.Preparing ||
        state is PrivacySafeShareState.Failed
    if (!isVisible) return

    val isPreparing = state is PrivacySafeShareState.Preparing
    val failedMessage = (state as? PrivacySafeShareState.Failed)?.message

    AlertDialog(
        onDismissRequest = {
            if (isPreparing) {
                onCancel()
            } else {
                onDismiss()
            }
        },
        title = {
            Text(
                text = stringResource(R.string.privacy_safe_share_title),
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.privacy_safe_share_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (isPreparing) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { liveRegion = LiveRegionMode.Polite },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.5.dp
                        )
                        Text(
                            text = stringResource(R.string.privacy_safe_share_preparing),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                if (!failedMessage.isNullOrBlank()) {
                    Text(
                        text = failedMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    )
                }
            }
        },
        confirmButton = {
            if (!isPreparing) {
                Button(
                    onClick = onPrepareAndShare,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(
                        text = if (failedMessage != null) {
                            stringResource(R.string.privacy_safe_share_retry_action)
                        } else {
                            stringResource(R.string.privacy_safe_share_prepare_action)
                        }
                    )
                }
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = if (isPreparing) onCancel else onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(text = stringResource(R.string.privacy_safe_share_cancel_action))
            }
        },
        containerColor = MaterialTheme.colorScheme.surface,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant
    )
}
