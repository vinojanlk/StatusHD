package com.techwin.statushd.ui.photo

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.techwin.statushd.CaptionIdea
import com.techwin.statushd.CaptionIdeaCategory
import com.techwin.statushd.CaptionIdeasPolicy
import com.techwin.statushd.PhotoCaptionStyle

@Composable
fun CaptionIdeasPanel(
    currentCaption: String,
    currentStyle: PhotoCaptionStyle,
    onInsert: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedCategory by remember { mutableStateOf(CaptionIdeaCategory.MOMENTS) }
    var rotationOffset by remember { mutableIntStateOf(0) }
    var pendingInsertionText by remember { mutableStateOf<String?>(null) }

    val ideas = remember(selectedCategory, currentStyle, rotationOffset) {
        CaptionIdeasPolicy.getSuggestions(selectedCategory, currentStyle, rotationOffset)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "CAPTION IDEAS",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )

        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(CaptionIdeaCategory.entries) { category ->
                val name = category.name.lowercase().replaceFirstChar { it.uppercase() }
                FilterChip(
                    selected = selectedCategory == category,
                    onClick = {
                        selectedCategory = category
                        rotationOffset = 0
                    },
                    label = { Text(name) },
                    modifier = Modifier.semantics {
                        if (selectedCategory == category) {
                            contentDescription = "$name category, selected."
                        }
                    }
                )
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ideas.forEach { idea ->
                CaptionIdeaCard(
                    idea = idea,
                    onClick = {
                        if (currentCaption.isBlank()) {
                            onInsert(idea.text)
                        } else {
                            pendingInsertionText = idea.text
                        }
                    }
                )
            }
        }

        OutlinedButton(
            onClick = { rotationOffset += 6 },
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .semantics { contentDescription = "More offline caption ideas." }
        ) {
            Icon(Icons.Default.Refresh, contentDescription = null)
            Spacer(modifier = Modifier.padding(horizontal = 4.dp))
            Text("More ideas")
        }

        Text(
            text = "Offline caption ideas. Suggestions are not generated from your photo.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp)
        )
    }

    pendingInsertionText?.let { text ->
        AlertDialog(
            onDismissRequest = { pendingInsertionText = null },
            title = { Text("Replace current caption?") },
            text = { Text("Inserting this idea will replace your current text.") },
            confirmButton = {
                Button(onClick = {
                    onInsert(text)
                    pendingInsertionText = null
                }) {
                    Text("Replace")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingInsertionText = null }) {
                    Text("Keep editing")
                }
            }
        )
    }
}

@Composable
private fun CaptionIdeaCard(
    idea: CaptionIdea,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .semantics { contentDescription = "Insert caption: ${idea.text}" },
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = idea.text,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
        }
    }
}
