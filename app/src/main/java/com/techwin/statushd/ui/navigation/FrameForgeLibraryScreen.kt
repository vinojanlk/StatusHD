package com.techwin.statushd.ui.navigation

import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.techwin.statushd.feature.status.SavedStatusViewModel
import com.techwin.statushd.ui.recent.RecentCreationsScreen
import com.techwin.statushd.ui.saved.SavedStatusScreenContent

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FrameForgeLibraryScreen(
    selectedSection: LibrarySection,
    onSelectSection: (LibrarySection) -> Unit,
    paddingValues: PaddingValues,
    savedStatusViewModel: SavedStatusViewModel,
    onBackToCreate: () -> Unit,
    onNavigateToPhoto: (Uri) -> Unit,
    onNavigateToVideo: (Uri, Long, Int, Int, Int) -> Unit,
    modifier: Modifier = Modifier,
    pendingToolRequest: PendingToolRequest? = null,
    onClearPendingToolRequest: () -> Unit = {},
    onCancelPendingToolRequest: () -> Unit = {}
) {
    Column(
        modifier = modifier.fillMaxSize()
    ) {
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    top = paddingValues.calculateTopPadding() + 8.dp,
                    start = 16.dp,
                    end = 16.dp,
                    bottom = 8.dp
                )
        ) {
            LibrarySection.entries.forEachIndexed { index, section ->
                SegmentedButton(
                    selected = selectedSection == section,
                    onClick = { onSelectSection(section) },
                    shape = SegmentedButtonDefaults.itemShape(
                        index = index,
                        count = LibrarySection.entries.size
                    ),
                    label = { Text(text = section.label) }
                )
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (selectedSection) {
                LibrarySection.RECENT_CREATIONS -> RecentCreationsScreen(
                    onBack = onBackToCreate,
                    pendingToolRequest = pendingToolRequest,
                    onClearPendingToolRequest = onClearPendingToolRequest,
                    onCancelPendingToolRequest = onCancelPendingToolRequest
                )
                LibrarySection.SAVED_STATUSES -> SavedStatusScreenContent(
                    viewModel = savedStatusViewModel,
                    paddingValues = PaddingValues(bottom = paddingValues.calculateBottomPadding()),
                    onNavigateToPhoto = onNavigateToPhoto,
                    onNavigateToVideo = onNavigateToVideo
                )
            }
        }
    }
}
