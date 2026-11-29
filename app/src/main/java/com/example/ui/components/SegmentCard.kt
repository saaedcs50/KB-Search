package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.ArabicNormalizer
import com.example.core.LocalAppStrings
import com.example.data.db.CollectionEntity
import com.example.data.kb.SearchResultSegment
import com.example.ui.theme.HighlightFillDark
import com.example.ui.theme.HighlightFillLight
import com.example.ui.theme.HighlightTextDark
import com.example.ui.theme.HighlightTextLight
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalTranscriptMetrics

@Composable
fun SegmentCard(
    segment: SearchResultSegment,
    parsedQuery: ArabicNormalizer.ParsedQuery?,
    showSeriesBadge: Boolean,
    isFavorite: Boolean,
    savedNote: String,
    showSimilarAction: Boolean,
    onOpenYoutube: () -> Unit,
    onCopyText: () -> Unit,
    onCopyLink: () -> Unit,
    onShare: () -> Unit,
    onToggleFavorite: () -> Unit,
    onOpenNoteDialog: () -> Unit,
    onOpenCollectionsDialog: () -> Unit,
    onAddToScript: () -> Unit,
    onFindSimilar: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val metrics = LocalTranscriptMetrics.current
    val cs = MaterialTheme.colorScheme

    val highlightFill = if (metrics.isDark) HighlightFillDark else HighlightFillLight
    val highlightText = if (metrics.isDark) HighlightTextDark else HighlightTextLight

    // Build highlighted AnnotatedString strictly over UNMODIFIED `segment.textOriginal`
    val annotatedBody = remember(segment.textOriginal, parsedQuery, metrics.isDark) {
        val ranges = if (parsedQuery != null) {
            ArabicNormalizer.findHighlightRanges(segment.textOriginal, parsedQuery)
        } else {
            emptyList()
        }
        buildAnnotatedString {
            append(segment.textOriginal)
            for (r in ranges) {
                val start = r.first.coerceIn(0, segment.textOriginal.length)
                val end = (r.last + 1).coerceIn(start, segment.textOriginal.length)
                if (start < end) {
                    addStyle(
                        style = SpanStyle(
                            background = highlightFill,
                            color = highlightText,
                            fontWeight = FontWeight.Bold
                        ),
                        start = start,
                        end = end
                    )
                }
            }
        }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("segment_card_${segment.segmentId}"),
        shape = RoundedCornerShape(16.dp),
        color = cs.surface,
        border = BorderStroke(1.dp, cs.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Header metadata: Series badge + Video Title + Start Timestamp pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    if (showSeriesBadge && segment.kbName.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = cs.secondaryContainer,
                            modifier = Modifier.padding(bottom = 6.dp)
                        ) {
                            Text(
                                text = segment.kbName,
                                style = MaterialTheme.typography.labelMedium,
                                color = cs.onSecondaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        text = segment.videoTitle.ifBlank { segment.segmentId },
                        style = MaterialTheme.typography.titleSmall,
                        color = cs.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Column(horizontalAlignment = Alignment.End) {
                    if (segment.startTimestampRaw.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = cs.primaryContainer,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(enabled = segment.youtubeUrl.isNotBlank()) { onOpenYoutube() }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.PlayCircle,
                                    contentDescription = strings.openYoutube,
                                    tint = cs.onPrimaryContainer,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = segment.startTimestampRaw,
                                    fontFamily = JetBrainsMonoFamily,
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = cs.onPrimaryContainer
                                )
                            }
                        }
                    }
                    if (segment.scoreBadge.isNotBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = segment.scoreBadge,
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant.copy(alpha = 0.75f)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Original Arabic transcript text (UNMODIFIED)
            Text(
                text = annotatedBody,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = metrics.bodyFontSize,
                    lineHeight = metrics.bodyLineHeight
                ),
                color = cs.onSurface
            )

            // Personal note callout if present
            if (savedNote.isNotBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(cs.surfaceVariant.copy(alpha = 0.75f))
                        .clickable { onOpenNoteDialog() }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = "${strings.note}: $savedNote",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.primary
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.7f))
            Spacer(modifier = Modifier.height(8.dp))

            // One-hand friendly horizontally scrollable action row with >=48dp touch height
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (segment.youtubeUrl.isNotBlank()) {
                    CardActionChip(
                        icon = Icons.Outlined.PlayCircle,
                        label = strings.openYoutube,
                        accent = true,
                        onClick = onOpenYoutube,
                        tag = "open_youtube_${segment.segmentId}"
                    )
                }
                CardActionChip(
                    icon = Icons.Outlined.ContentCopy,
                    label = strings.copyText,
                    onClick = onCopyText,
                    tag = "copy_text_${segment.segmentId}"
                )
                if (segment.youtubeUrl.isNotBlank()) {
                    CardActionChip(
                        icon = Icons.Outlined.Link,
                        label = strings.copyLink,
                        onClick = onCopyLink,
                        tag = "copy_link_${segment.segmentId}"
                    )
                }
                CardActionChip(
                    icon = Icons.Outlined.Share,
                    label = strings.share,
                    onClick = onShare,
                    tag = "share_${segment.segmentId}"
                )
                CardActionChip(
                    icon = if (isFavorite) Icons.Rounded.Bookmark else Icons.Outlined.BookmarkBorder,
                    label = strings.favorite,
                    highlighted = isFavorite,
                    onClick = onToggleFavorite,
                    tag = "favorite_${segment.segmentId}"
                )
                CardActionChip(
                    icon = Icons.Outlined.EditNote,
                    label = strings.note,
                    highlighted = savedNote.isNotBlank(),
                    onClick = onOpenNoteDialog,
                    tag = "note_${segment.segmentId}"
                )
                CardActionChip(
                    icon = Icons.Outlined.FolderCopy,
                    label = strings.collections,
                    onClick = onOpenCollectionsDialog,
                    tag = "collections_${segment.segmentId}"
                )
                CardActionChip(
                    icon = Icons.Outlined.NoteAdd,
                    label = strings.addToScript,
                    onClick = onAddToScript,
                    tag = "script_${segment.segmentId}"
                )
                if (showSimilarAction && !segment.chunkId.isNullOrBlank()) {
                    CardActionChip(
                        icon = Icons.Outlined.Hub,
                        label = strings.findSimilar,
                        onClick = onFindSimilar,
                        tag = "similar_${segment.segmentId}"
                    )
                }
            }
        }
    }
}

@Composable
private fun CardActionChip(
    icon: ImageVector,
    label: String,
    accent: Boolean = false,
    highlighted: Boolean = false,
    onClick: () -> Unit,
    tag: String
) {
    val cs = MaterialTheme.colorScheme
    val containerColor: Color = when {
        accent -> cs.primary
        highlighted -> cs.primaryContainer
        else -> cs.surfaceVariant
    }
    val contentColor: Color = when {
        accent -> cs.onPrimary
        highlighted -> cs.onPrimaryContainer
        else -> cs.onSurface
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = containerColor,
        modifier = Modifier
            .testTag(tag)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = contentColor,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = contentColor,
                maxLines = 1
            )
        }
    }
}

@Composable
fun NoteEditorDialog(
    initialNote: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    val strings = LocalAppStrings.current
    var text by remember(initialNote) { mutableStateOf(initialNote) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.editNote, style = MaterialTheme.typography.titleLarge) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text(strings.notePlaceholder) },
                minLines = 3,
                maxLines = 6,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("note_editor_input")
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(text) },
                modifier = Modifier.testTag("save_note_button")
            ) {
                Text(strings.save)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(strings.cancel) }
        }
    )
}

@Composable
fun CollectionAssignDialog(
    collections: List<CollectionEntity>,
    assignedIds: Set<Long>,
    onToggle: (Long, Boolean) -> Unit,
    onCreateNew: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    var newName by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.assignCollections, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (collections.isEmpty()) {
                    Text(
                        text = strings.noCollectionsYet,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    collections.forEach { col ->
                        val isChecked = col.id in assignedIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onToggle(col.id, isChecked) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = isChecked,
                                onCheckedChange = { onToggle(col.id, isChecked) }
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(col.name, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                HorizontalDivider()
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        placeholder = { Text(strings.collectionNameHint, maxLines = 1) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = {
                            if (newName.isNotBlank()) {
                                onCreateNew(newName)
                                newName = ""
                            }
                        }
                    ) {
                        Text(strings.create)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(strings.save) }
        }
    )
}
