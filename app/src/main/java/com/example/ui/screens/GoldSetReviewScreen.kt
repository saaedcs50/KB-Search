package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.LocalAppStrings
import com.example.data.db.GoldSetRowEntity
import com.example.ui.components.AndroidIntentHelpers
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalTranscriptMetrics
import com.example.ui.theme.StatusApprove
import com.example.ui.theme.StatusReject
import com.example.ui.theme.StatusWarn
import com.example.viewmodel.ReviewViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GoldSetReviewScreen(
    reviewVm: ReviewViewModel,
    onOpenDrawer: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val strings = LocalAppStrings.current
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val sessions by reviewVm.goldSetSessions.collectAsStateWithLifecycle()
    val activeSessionId by reviewVm.activeGoldSetSessionId.collectAsStateWithLifecycle()
    val rows by reviewVm.goldSetRows.collectAsStateWithLifecycle()

    var showOnlyUnrated by remember { mutableStateOf(false) }
    var pendingCsv by remember { mutableStateOf<String?>(null) }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            reviewVm.importGoldSetCsv(uri) { res ->
                res.onSuccess { count -> onShowMessage("$count") }
                    .onFailure { err -> onShowMessage(err.message ?: "CSV import failed") }
            }
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        val data = pendingCsv
        pendingCsv = null
        if (uri != null && data != null) {
            if (AndroidIntentHelpers.writeUtf8ToUri(context, uri, data)) {
                onShowMessage(strings.exportedMsg)
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            colors = TopAppBarDefaults.topAppBarColors(containerColor = cs.background),
            navigationIcon = {
                IconButton(onClick = onOpenDrawer) {
                    Icon(Icons.Outlined.Menu, contentDescription = strings.goldSetTitle)
                }
            },
            title = { Text(strings.goldSetTitle, style = MaterialTheme.typography.titleLarge) },
            actions = {
                IconButton(
                    onClick = { importLauncher.launch(arrayOf("*/*")) },
                    modifier = Modifier.testTag("import_goldset_icon")
                ) {
                    Icon(Icons.Outlined.FileUpload, contentDescription = strings.importGoldSetCsv, tint = cs.primary)
                }
                if (rows.isNotEmpty()) {
                    IconButton(
                        onClick = {
                            scope.launch {
                                val csv = reviewVm.exportGoldSetCsv()
                                if (csv != null) {
                                    pendingCsv = csv
                                    exportLauncher.launch("gold_set_review_completed.csv")
                                }
                            }
                        },
                        modifier = Modifier.testTag("export_goldset_button")
                    ) {
                        Icon(Icons.Outlined.Download, contentDescription = strings.exportGoldSetCsv, tint = cs.primary)
                    }
                }
            }
        )

        if (sessions.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                sessions.forEach { s ->
                    FilterChip(
                        selected = s.id == activeSessionId,
                        onClick = { reviewVm.selectGoldSetSession(s.id) },
                        label = { Text(s.fileName) }
                    )
                }
            }
        }

        if (rows.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(strings.noGoldSetImported, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = { importLauncher.launch(arrayOf("*/*")) },
                        modifier = Modifier.testTag("import_goldset_button")
                    ) {
                        Icon(Icons.Outlined.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(strings.importGoldSetCsv)
                    }
                }
            }
        } else {
            val ratedCount = rows.count { it.score.isNotBlank() }
            val visibleRows = remember(rows, showOnlyUnrated) {
                if (showOnlyUnrated) rows.filter { it.score.isBlank() } else rows
            }

            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !showOnlyUnrated,
                            onClick = { showOnlyUnrated = false },
                            label = { Text("${strings.filterAll} (${rows.size})") }
                        )
                        FilterChip(
                            selected = showOnlyUnrated,
                            onClick = { showOnlyUnrated = true },
                            label = { Text("${strings.filterUnrated} (${rows.size - ratedCount})") }
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val csv = reviewVm.exportGoldSetCsv()
                                if (csv != null) {
                                    pendingCsv = csv
                                    exportLauncher.launch("gold_set_review_completed.csv")
                                }
                            }
                        }
                    ) {
                        Text(strings.exportGoldSetCsv)
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = strings.reviewedProgress(ratedCount, rows.size),
                    style = MaterialTheme.typography.labelMedium,
                    color = cs.primary
                )
                Spacer(modifier = Modifier.height(4.dp))
                LinearProgressIndicator(
                    progress = { if (rows.isEmpty()) 0f else ratedCount.toFloat() / rows.size },
                    modifier = Modifier.fillMaxWidth(),
                    color = cs.primary
                )
            }

            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(visibleRows, key = { it.id }) { row ->
                    GoldSetRowCard(
                        row = row,
                        onOpenYoutube = { url ->
                            if (url.isBlank()) onShowMessage(strings.noYoutubeLinkMsg)
                            else if (!AndroidIntentHelpers.openExternalUrl(context, url)) onShowMessage(strings.cannotOpenLinkMsg)
                        },
                        onRate = { score -> reviewVm.rateGoldSetRow(row.id, score) }
                    )
                }
            }
        }
    }
}

@Composable
private fun GoldSetRowCard(
    row: GoldSetRowEntity,
    onOpenYoutube: (String) -> Unit,
    onRate: (String) -> Unit
) {
    val strings = LocalAppStrings.current
    val cs = MaterialTheme.colorScheme
    val metrics = LocalTranscriptMetrics.current

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = cs.surface,
        border = BorderStroke(1.dp, cs.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = cs.primaryContainer.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Text(strings.questionLabel, style = MaterialTheme.typography.labelSmall, color = cs.primary)
                    Text(row.question, style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = row.videoTitle.ifBlank { row.segmentId },
                    style = MaterialTheme.typography.labelMedium,
                    color = cs.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                if (row.startTimestamp.isNotBlank() || row.youtubeUrl.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = cs.surfaceVariant,
                        modifier = Modifier.clickable { onOpenYoutube(row.youtubeUrl) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Outlined.PlayCircle, contentDescription = null, modifier = Modifier.size(16.dp), tint = cs.primary)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = row.startTimestamp.ifBlank { strings.openYoutube },
                                fontFamily = JetBrainsMonoFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.primary
                            )
                        }
                    }
                }
            }

            Text(
                text = row.segmentText,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = metrics.bodyFontSize,
                    lineHeight = metrics.bodyLineHeight
                ),
                color = cs.onSurface
            )

            // 2 / 1 / 0 Rating Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GradeButton(
                    label = strings.grade2Label,
                    selected = row.score == "2",
                    activeColor = StatusApprove,
                    onClick = { onRate("2") },
                    modifier = Modifier.weight(1f)
                )
                GradeButton(
                    label = strings.grade1Label,
                    selected = row.score == "1",
                    activeColor = StatusWarn,
                    onClick = { onRate("1") },
                    modifier = Modifier.weight(1f)
                )
                GradeButton(
                    label = strings.grade0Label,
                    selected = row.score == "0",
                    activeColor = StatusReject,
                    onClick = { onRate("0") },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun GradeButton(
    label: String,
    selected: Boolean,
    activeColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Button(
        onClick = onClick,
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (selected) activeColor else MaterialTheme.colorScheme.surfaceVariant,
            contentColor = if (selected) Color.Black else MaterialTheme.colorScheme.onSurface
        )
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}
