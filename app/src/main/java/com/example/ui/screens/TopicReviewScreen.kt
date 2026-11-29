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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import com.example.core.CsvJsonlUtils
import com.example.core.LocalAppStrings
import com.example.data.db.TopicReviewItemEntity
import com.example.data.kb.SearchResultSegment
import com.example.ui.components.AndroidIntentHelpers
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalTranscriptMetrics
import com.example.ui.theme.StatusApprove
import com.example.ui.theme.StatusReject
import com.example.ui.theme.StatusWarn
import com.example.viewmodel.ReviewViewModel
import kotlinx.coroutines.launch
import org.json.JSONArray
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TopicReviewScreen(
    reviewVm: ReviewViewModel,
    onOpenDrawer: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val strings = LocalAppStrings.current
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val sessions by reviewVm.topicSessions.collectAsStateWithLifecycle()
    val activeSessionId by reviewVm.activeTopicSessionId.collectAsStateWithLifecycle()
    val items by reviewVm.topicItems.collectAsStateWithLifecycle()
    val resolvedSegments by reviewVm.resolvedCitedSegments.collectAsStateWithLifecycle()

    var pendingCsv by remember { mutableStateOf<String?>(null) }
    var selectedScope by remember { mutableStateOf("seerah") }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            reviewVm.importTopicsFile(uri) { res ->
                res.onSuccess { count -> onShowMessage("$count") }
                    .onFailure { err -> onShowMessage(err.message ?: "Import failed") }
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
                    Icon(Icons.Outlined.Menu, contentDescription = strings.topicReviewTitle)
                }
            },
            title = { Text(strings.topicReviewTitle, style = MaterialTheme.typography.titleLarge) },
            actions = {
                IconButton(
                    onClick = { importLauncher.launch(arrayOf("*/*")) },
                    modifier = Modifier.testTag("import_topics_icon")
                ) {
                    Icon(Icons.Outlined.FileUpload, contentDescription = strings.importTopicsFile, tint = cs.primary)
                }
                if (items.isNotEmpty()) {
                    IconButton(
                        onClick = {
                            scope.launch {
                                val csv = reviewVm.exportTopicDecisionsCsv()
                                if (csv != null) {
                                    pendingCsv = csv
                                    exportLauncher.launch("topic_decisions.csv")
                                }
                            }
                        },
                        modifier = Modifier.testTag("export_topic_decisions_button")
                    ) {
                        Icon(Icons.Outlined.Download, contentDescription = strings.exportDecisionsCsv, tint = cs.primary)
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
                        onClick = { reviewVm.selectTopicSession(s.id) },
                        label = { Text(s.fileName) }
                    )
                }
            }
        }

        if (items.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(strings.noTopicsImported, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = { importLauncher.launch(arrayOf("*/*")) },
                        modifier = Modifier.testTag("import_topics_button")
                    ) {
                        Icon(Icons.Outlined.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(strings.importTopicsFile)
                    }
                }
            }
        } else {
            val hasSeerah = items.any { it.scope == "seerah" || it.scope.isBlank() }
            val hasPolitical = items.any { it.scope == "supplemental_political" }
            val effectiveScope = when {
                selectedScope == "seerah" && !hasSeerah && hasPolitical -> "supplemental_political"
                selectedScope == "supplemental_political" && hasSeerah && !hasPolitical -> "seerah"
                else -> selectedScope
            }
            val visibleItems = remember(items, effectiveScope) {
                when (effectiveScope) {
                    "seerah" -> items.filter { it.scope == "seerah" || it.scope.isBlank() }
                    "supplemental_political" -> items.filter { it.scope == "supplemental_political" }
                    else -> items
                }
            }
            val doneCount = visibleItems.count { it.decision.isNotBlank() }
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = effectiveScope == "seerah",
                        onClick = { selectedScope = "seerah" },
                        label = { Text("السيرة (" + items.count { it.scope == "seerah" || it.scope.isBlank() } + ")") }
                    )
                    FilterChip(
                        selected = effectiveScope == "supplemental_political",
                        onClick = { selectedScope = "supplemental_political" },
                        label = { Text("سياسي إضافي (" + items.count { it.scope == "supplemental_political" } + ")") }
                    )
                    FilterChip(
                        selected = effectiveScope == "all",
                        onClick = { selectedScope = "all" },
                        label = { Text("الكل (" + items.size + ")") }
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = strings.reviewedProgress(doneCount, visibleItems.size),
                        style = MaterialTheme.typography.labelLarge,
                        color = cs.primary
                    )
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val csv = reviewVm.exportTopicDecisionsCsv()
                                if (csv != null) {
                                    pendingCsv = csv
                                    exportLauncher.launch("topic_decisions.csv")
                                }
                            }
                        }
                    ) {
                        Text(strings.exportDecisionsCsv)
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { if (visibleItems.isEmpty()) 0f else doneCount.toFloat() / visibleItems.size },
                    modifier = Modifier.fillMaxWidth(),
                    color = cs.primary
                )
            }

            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (visibleItems.isEmpty()) {
                    item {
                        Text(
                            text = "لا توجد موضوعات في هذا التصنيف.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = cs.onSurfaceVariant
                        )
                    }
                }
                items(visibleItems, key = { it.id }) { topic ->
                    TopicReviewCard(
                        item = topic,
                        resolvedSegments = resolvedSegments,
                        onOpenYoutube = { url ->
                            if (url.isBlank()) onShowMessage(strings.noYoutubeLinkMsg)
                            else if (!AndroidIntentHelpers.openExternalUrl(context, url)) onShowMessage(strings.cannotOpenLinkMsg)
                        },
                        onUpdateDecision = { decision, note ->
                            reviewVm.updateTopicReviewDecision(topic.id, decision, note)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun TopicReviewCard(
    item: TopicReviewItemEntity,
    resolvedSegments: Map<String, SearchResultSegment>,
    onOpenYoutube: (String) -> Unit,
    onUpdateDecision: (String, String) -> Unit
) {
    val strings = LocalAppStrings.current
    val cs = MaterialTheme.colorScheme
    val metrics = LocalTranscriptMetrics.current

    var noteText by remember(item.id, item.reviewerNote) { mutableStateOf(item.reviewerNote) }

    val statusLower = item.sourceStatus.lowercase(Locale.US)
    val (badgeLabel, badgeColor) = when {
        statusLower.contains("ready") || statusLower.contains("approve") -> strings.statusReady to StatusApprove
        statusLower.contains("reject") -> strings.statusRejected to StatusReject
        statusLower.contains("needs_review") || statusLower.contains("needs review") -> strings.statusNeedsReview to StatusWarn
        else -> (item.sourceStatus.ifBlank { strings.statusNeedsReview }) to StatusWarn
    }

    val citedIds = remember(item.citedSegmentIdsJson) { CsvJsonlUtils.jsonToStringList(item.citedSegmentIdsJson) }
    val inlineFallback = remember(item.citedInlineJson) {
        if (item.citedInlineJson.isBlank()) emptyMap()
        else runCatching {
            val arr = JSONArray(item.citedInlineJson)
            buildMap<String, Triple<String, String, String>> {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val sid = o.optString("segment_id").ifBlank { o.optString("id") }
                    val txt = o.optString("text_original").ifBlank { o.optString("quote_original") }.ifBlank { o.optString("text") }
                    val ts = o.optString("timestamp").ifBlank { o.optString("start_timestamp") }.ifBlank { o.optString("start_seconds") }.ifBlank { o.optString("start_sec") }
                    val url = o.optString("youtube_timestamp_url").ifBlank { o.optString("youtube_url") }
                    if (sid.isNotBlank()) put(sid, Triple(txt, ts, url))
                }
            }
        }.getOrDefault(emptyMap())
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = cs.surface,
        border = BorderStroke(1.dp, cs.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (item.cluster >= 0) "${item.topicId} · C${item.cluster}" else item.topicId,
                        fontFamily = JetBrainsMonoFamily,
                        style = MaterialTheme.typography.labelMedium,
                        color = cs.onSurfaceVariant
                    )
                    Text(
                        text = if (item.scope == "supplemental_political") "سياسي إضافي" else "السيرة",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (item.scope == "supplemental_political") StatusWarn else cs.primary
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = badgeColor.copy(alpha = 0.18f),
                    border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.6f))
                ) {
                    Text(
                        text = badgeLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = badgeColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            if (item.statusReason.isNotBlank()) {
                Text(item.statusReason, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
            if (item.lowConfidence) {
                Text("تنبيه: موضوع منخفض الثقة — يحتاج مراجعة أوسع", style = MaterialTheme.typography.labelSmall, color = StatusWarn)
            }
            val duplicateIds = remember(item.possibleDuplicateWithJson) {
                CsvJsonlUtils.jsonToStringList(item.possibleDuplicateWithJson)
            }
            if (duplicateIds.isNotEmpty()) {
                Text("تشابه محتمل مع: " + duplicateIds.joinToString("، "), style = MaterialTheme.typography.bodySmall, color = StatusWarn)
            }
            if (item.title.isNotBlank()) {
                Text(item.title, style = MaterialTheme.typography.titleLarge, color = cs.onSurface)
            }
            if (item.coreQuestion.isNotBlank()) {
                TopicFieldBlock(strings.coreQuestionLabel, item.coreQuestion)
            }
            if (item.mainIdea.isNotBlank()) {
                TopicFieldBlock(strings.mainIdeaLabel, item.mainIdea)
            }
            if (item.hook.isNotBlank()) {
                TopicFieldBlock(strings.hookLabel, item.hook)
            }
            if (item.editorialAngle.isNotBlank()) {
                TopicFieldBlock("زاوية المعالجة", item.editorialAngle)
            }
            if (item.reelValue.isNotBlank()) {
                TopicFieldBlock("قيمة الريل", item.reelValue)
            }

            if (citedIds.isNotEmpty()) {
                HorizontalDivider(color = cs.outlineVariant)
                Text(strings.citedSegmentsLabel, style = MaterialTheme.typography.labelLarge, color = cs.primary)
                citedIds.forEach { sid ->
                    val seg = resolvedSegments[sid]
                    val inline = inlineFallback[sid]
                    val text = seg?.textOriginal ?: inline?.first.orEmpty()
                    val ts = seg?.startTimestampRaw ?: inline?.second.orEmpty()
                    val url = seg?.youtubeUrl ?: inline?.third.orEmpty()
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = cs.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = seg?.videoTitle?.ifBlank { sid } ?: sid,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = cs.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                                if (ts.isNotBlank() || url.isNotBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = cs.primaryContainer,
                                        modifier = Modifier.clickable { onOpenYoutube(url) }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(Icons.Outlined.PlayCircle, contentDescription = null, modifier = Modifier.size(14.dp), tint = cs.onPrimaryContainer)
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = ts.ifBlank { strings.openYoutube },
                                                fontFamily = JetBrainsMonoFamily,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = cs.onPrimaryContainer
                                            )
                                        }
                                    }
                                }
                            }
                            if (text.isNotBlank()) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = text,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = metrics.bodyFontSize * 0.9f,
                                        lineHeight = metrics.bodyLineHeight * 0.9f
                                    ),
                                    color = cs.onSurface
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = cs.outlineVariant)

            // Reviewer decision buttons (never edits model text)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DecisionButton(
                    label = strings.decisionApprove,
                    selected = item.decision == "approve",
                    activeColor = StatusApprove,
                    onClick = { onUpdateDecision("approve", noteText) },
                    modifier = Modifier.weight(1f)
                )
                DecisionButton(
                    label = strings.decisionNeedsEdit,
                    selected = item.decision == "needs_edit",
                    activeColor = StatusWarn,
                    onClick = { onUpdateDecision("needs_edit", noteText) },
                    modifier = Modifier.weight(1f)
                )
                DecisionButton(
                    label = strings.decisionReject,
                    selected = item.decision == "reject",
                    activeColor = StatusReject,
                    onClick = { onUpdateDecision("reject", noteText) },
                    modifier = Modifier.weight(1f)
                )
            }

            OutlinedTextField(
                value = noteText,
                onValueChange = {
                    noteText = it
                    onUpdateDecision(item.decision, it)
                },
                label = { Text(strings.reviewerNoteLabel) },
                minLines = 1,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun TopicFieldBlock(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun DecisionButton(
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
