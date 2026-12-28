package com.tiggy.bako.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiggy.bako.diagnostics.DiagnosticsSubmissionStore
import com.tiggy.bako.diagnostics.TrackedSubmission
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class FeedbackHubTab(val label: String) {
    MySubmissions("My submissions"),
    WishWall("Submit a request")
}

private data class WishCategoryOption(val key: String, val label: String)

private val WISH_CATEGORIES = listOf(
    WishCategoryOption("feature", "Feature request"),
    WishCategoryOption("model", "Model support"),
    WishCategoryOption("performance", "Performance"),
    WishCategoryOption("ui", "UI & UX")
)

/**
 * Private per-device tracker for logs & wishes uploaded from THIS phone, plus the in-app Wish Wall
 * composer. Syncs ONLY items matched by this phone's local `receipt_token` from `logs.bako.run`.
 */
@Composable
fun DiagnosticsTrackingSheet(
    initialTabWish: Boolean = false,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val submissions by DiagnosticsSubmissionStore.items.collectAsStateWithLifecycle()
    var tab by remember { mutableStateOf(if (initialTabWish) FeedbackHubTab.WishWall else FeedbackHubTab.MySubmissions) }
    var syncing by remember { mutableStateOf(false) }
    var syncNotice by remember { mutableStateOf<String?>(null) }

    var wishCategory by remember { mutableStateOf(WISH_CATEGORIES.first().key) }
    var wishTitle by remember { mutableStateOf("") }
    var wishDetail by remember { mutableStateOf("") }
    var submittingWish by remember { mutableStateOf(false) }
    var wishResult by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    fun triggerSync(silent: Boolean = false) {
        if (syncing) return
        syncing = true
        if (!silent) syncNotice = null
        scope.launch {
            val res = withContext(Dispatchers.IO) { DiagnosticsSubmissionStore.syncStatuses(context) }
            syncing = false
            res.onSuccess { changed ->
                withContext(Dispatchers.IO) { DiagnosticsSubmissionStore.markAllRead(context) }
                if (!silent) {
                    syncNotice = if (changed > 0) "Synced $changed latest status updates" else "Everything is up to date"
                }
            }.onFailure { err ->
                if (!silent) syncNotice = err.message ?: "Sync failed. Check your network connection."
            }
        }
    }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { DiagnosticsSubmissionStore.ensureLoaded(context) }
        if (DiagnosticsSubmissionStore.current(context).isNotEmpty()) {
            triggerSync(silent = true)
        }
    }
    LaunchedEffect(tab) {
        if (tab == FeedbackHubTab.MySubmissions) {
            withContext(Dispatchers.IO) { DiagnosticsSubmissionStore.markAllRead(context) }
        }
    }

    OmniSheet(title = "Feedback & requests", onDismiss = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth().heightIn(max = 560.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FeedbackHubTab.entries.forEach { item ->
                    val selected = tab == item
                    Surface(
                        onClick = { tab = item; syncNotice = null; wishResult = null },
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) OmniColors.AccentSoft else OmniColors.Field,
                        border = BorderStroke(0.5.dp, if (selected) OmniColors.Accent.copy(alpha = 0.4f) else OmniColors.Line),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(Modifier.padding(vertical = 9.dp), contentAlignment = Alignment.Center) {
                            Text(
                                item.label,
                                color = if (selected) OmniColors.Accent else OmniColors.Muted,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                            )
                        }
                    }
                }
                IconButton(
                    onClick = {
                        runCatching {
                            val origin = DiagnosticsSubmissionStore.relayBaseOrigin(com.tiggy.bako.diagnostics.DiagnosticsConsentStore.endpointUrl(context))
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(origin)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }.onFailure { Toast.makeText(context, "Could not open browser", Toast.LENGTH_SHORT).show() }
                    },
                    modifier = Modifier.size(38.dp)
                ) {
                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, "Open the logs.bako.run public status page", tint = OmniColors.Muted, modifier = Modifier.size(18.dp))
                }
            }

            when (tab) {
                FeedbackHubTab.MySubmissions -> {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = OmniColors.Field,
                        border = BorderStroke(0.5.dp, OmniColors.Line),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                "Only submissions from this device are shown here. See logs.bako.run for the public status board.",
                                color = OmniColors.Muted,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { triggerSync(silent = false) },
                                enabled = !syncing && submissions.isNotEmpty(),
                                modifier = Modifier.size(34.dp)
                            ) {
                                if (syncing) {
                                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = OmniColors.Accent)
                                } else {
                                    Icon(Icons.Outlined.Refresh, "Refresh status", tint = OmniColors.Accent, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                    syncNotice?.let { notice ->
                        Text(notice, color = OmniColors.Muted, style = MaterialTheme.typography.labelSmall)
                    }
                    if (submissions.isEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = OmniColors.Surface,
                            border = BorderStroke(0.5.dp, OmniColors.Line),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("No submissions yet", color = OmniColors.Ink, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text(
                                    "After uploading a log or submitting a request, you can track its status and replies here.",
                                    color = OmniColors.Dim,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(submissions, key = { "${it.kind}:${it.id}" }) { item ->
                                TrackedSubmissionCard(item)
                            }
                        }
                    }
                }

                FeedbackHubTab.WishWall -> {
                    Column(
                        modifier = Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = OmniColors.Field,
                        border = BorderStroke(0.5.dp, OmniColors.Line),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "Content is automatically redacted. You can submit up to 2 requests every 24 hours.",
                            color = OmniColors.Muted,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        WISH_CATEGORIES.forEach { cat ->
                            val selected = wishCategory == cat.key
                            Surface(
                                onClick = { wishCategory = cat.key },
                                shape = RoundedCornerShape(8.dp),
                                color = if (selected) OmniColors.AccentSoft else OmniColors.Field,
                                border = BorderStroke(0.5.dp, if (selected) OmniColors.Accent.copy(alpha = 0.45f) else OmniColors.Line),
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(Modifier.padding(vertical = 7.dp), contentAlignment = Alignment.Center) {
                                    Text(
                                        cat.label,
                                        color = if (selected) OmniColors.Accent else OmniColors.Muted,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                    OmniTextField(
                        value = wishTitle,
                        onValueChange = { wishTitle = it.take(80); wishResult = null },
                        label = "Title (4–80 characters)",
                        minLines = 1,
                        maxLines = 1,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OmniTextField(
                        value = wishDetail,
                        onValueChange = { wishDetail = it.take(600); wishResult = null },
                        label = "Details (optional)",
                        minLines = 3,
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth()
                    )
                    wishResult?.let { (ok, msg) ->
                        Text(msg, color = if (ok) OmniColors.Success else OmniColors.Danger, style = MaterialTheme.typography.bodySmall)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        Button(
                            enabled = !submittingWish && wishTitle.trim().length >= 4,
                            onClick = {
                                submittingWish = true
                                wishResult = null
                                scope.launch {
                                    val res = withContext(Dispatchers.IO) {
                                        DiagnosticsSubmissionStore.submitWish(context, wishCategory, wishTitle, wishDetail)
                                    }
                                    submittingWish = false
                                    res.onSuccess {
                                        wishTitle = ""
                                        wishDetail = ""
                                        wishResult = null
                                        syncNotice = "Request received! It has been added to My submissions so you can track review and scheduling."
                                        tab = FeedbackHubTab.MySubmissions
                                    }.onFailure { err ->
                                        wishResult = false to (err.message ?: "Submission failed. Please try again later.")
                                    }
                                }
                            }
                        ) {
                            if (submittingWish) {
                                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = OmniColors.OnAccent)
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(if (submittingWish) "Validating and submitting…" else "Submit a request")
                        }
                    }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackedSubmissionCard(item: TrackedSubmission) {
    val (sevLabel, sevColor) = severityBadgeStyle(item.severity, item.kind)
    val (stLabel, stColor) = statusBadgeStyle(item.status)
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = OmniColors.Raised,
        border = BorderStroke(0.5.dp, OmniColors.Line),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusPill(sevLabel, sevColor)
                StatusPill(stLabel, stColor)
                if (item.fixedVersion.isNotBlank()) {
                    StatusPill("Version ${item.fixedVersion}", OmniColors.Accent)
                }
            }
            Text(
                item.title.ifBlank { if (item.kind == "wish") "Feature request" else "Diagnostic report #${item.fingerprint}" },
                color = OmniColors.Ink,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (item.reply.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = OmniColors.Field,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(9.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Developer response", color = OmniColors.Accent, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                        Text(item.reply, color = OmniColors.Ink, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            Text(
                buildString {
                    append(if (item.kind == "wish") "Request" else "Log")
                    if (item.fingerprint.isNotBlank()) append(" · Fingerprint ${item.fingerprint}")
                    if (item.submittedAtIso.isNotBlank()) append(" · ${item.submittedAtIso.take(10)}")
                },
                color = OmniColors.Dim,
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

@Composable
private fun StatusPill(label: String, tint: Color) {
    Box(
        modifier = Modifier
            .background(tint.copy(alpha = 0.14f), RoundedCornerShape(6.dp))
            .padding(horizontal = 7.dp, vertical = 2.dp)
    ) {
        Text(label, color = tint, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun severityBadgeStyle(severity: String, kind: String): Pair<String, Color> {
    if (kind == "wish") return "Request" to OmniColors.Accent
    return when (severity.lowercase()) {
        "p0" -> "P0 Critical" to OmniColors.Danger
        "p1" -> "P1 High" to OmniColors.Warning
        "p2" -> "P2 Medium" to OmniColors.Accent
        "p3", "env" -> "P3 Environment/Low" to OmniColors.Muted
        else -> "Unclassified" to OmniColors.Muted
    }
}

@Composable
private fun statusBadgeStyle(status: String): Pair<String, Color> = when (status.lowercase()) {
    "fixed" -> "Fixed" to OmniColors.Success
    "fixing" -> "In progress" to OmniColors.Accent
    "triaging" -> "Investigating" to OmniColors.Warning
    "env_or_usage" -> "Usage/environment issue" to OmniColors.Muted
    "wontfix" -> "Won't fix" to OmniColors.Dim
    "pending_review" -> "Pending review" to OmniColors.Muted
    "evaluating" -> "Under evaluation" to OmniColors.Warning
    "planned" -> "Accepted" to OmniColors.Accent
    "shipped" -> "Shipped" to OmniColors.Success
    "declined" -> "Not planned" to OmniColors.Dim
    else -> "Recorded" to OmniColors.Muted
}
