package com.tiggy.bako.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tiggy.bako.diagnostics.DiagnosticsConsentStore
import com.tiggy.bako.diagnostics.DiagnosticsExporter
import com.tiggy.bako.diagnostics.DiagnosticsFeedbackPreview
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * One-time first-launch consent dialog asking whether the user allows uploading strictly redacted
 * error/crash diagnostics to `logs.bako.run`. Choosing decline keeps Bako 100% offline locally.
 */
@Composable
fun DiagnosticsConsentDialog(
    onAccept: () -> Unit,
    onDecline: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDecline,
        containerColor = OmniColors.Raised,
        title = { Text("Help improve Bako", color = OmniColors.Ink, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "When an error or crash occurs, may we automatically upload a redacted diagnostic report to logs.bako.run?",
                    color = OmniColors.Ink,
                    style = MaterialTheme.typography.bodyMedium
                )
                Surface(shape = RoundedCornerShape(10.dp), color = OmniColors.Field, border = BorderStroke(0.5.dp, OmniColors.Line), modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "• Includes only device model, chip, memory, backend, and error summary\n• Excludes chats, secrets, file paths, and serial numbers\n• You can turn this off anytime in Settings to stay offline",
                        color = OmniColors.Muted,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onAccept) { Text("Allow upload", color = OmniColors.Accent, fontWeight = FontWeight.Medium) }
        },
        dismissButton = {
            TextButton(onClick = onDecline) { Text("Keep diagnostics on this device", color = OmniColors.Muted) }
        }
    )
}

/**
 * Transparent, opt-in redacted diagnostics review sheet shown when the user chooses to report an
 * error or manually upload/export logs from Settings / Chat / Scan.
 */
@Composable
fun DiagnosticsFeedbackDialog(
    errorSummary: String,
    category: String = "runtime",
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val endpointUrl = remember(context) { DiagnosticsConsentStore.endpointUrl(context) }
    var preview by remember { mutableStateOf<DiagnosticsFeedbackPreview?>(null) }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var userNote by remember { mutableStateOf("") }
    var uploading by remember { mutableStateOf(false) }
    var uploadResult by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    LaunchedEffect(errorSummary, category) {
        preview = null; userNote = ""; loading = true; loadError = null; uploadResult = null
        runCatching {
            withContext(Dispatchers.IO) { DiagnosticsExporter.buildFeedbackPreview(context, errorSummary, category) }
        }.onSuccess { built ->
            preview = built; loading = false
        }.onFailure { err ->
            loadError = err.message ?: "Could not create a redacted diagnostic preview"; loading = false
        }
    }
    var alreadyUploaded by remember { mutableStateOf(false) }
    LaunchedEffect(preview, userNote, uploadResult) {
        val p = preview
        alreadyUploaded = if (p == null || (p.redactedError.isBlank() && userNote.isBlank())) {
            false
        } else {
            withContext(Dispatchers.IO) { DiagnosticsExporter.hasUploadedIdentical(context, p, userNote) }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!uploading) onDismiss() },
        containerColor = OmniColors.Raised,
        title = { Text("Upload / Export Redacted Diagnostics", color = OmniColors.Ink, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(shape = RoundedCornerShape(10.dp), color = OmniColors.Field, border = BorderStroke(0.5.dp, OmniColors.Line), modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "Secrets, paths, IP addresses, and chat content have been removed. Nothing is sent until you confirm.",
                        color = OmniColors.Muted,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(10.dp)
                    )
                }
                OmniTextField(
                    value = userNote,
                    onValueChange = { userNote = it.take(400); uploadResult = null },
                    label = "Additional note (optional)",
                    minLines = 2,
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                uploadResult?.let { (ok, msg) ->
                    Text(msg, color = if (ok) OmniColors.Success else OmniColors.Danger, style = MaterialTheme.typography.bodySmall)
                }
                when {
                    loading -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = OmniColors.Accent)
                        Text("Collecting environment details and redacting logs…", color = OmniColors.Muted, style = MaterialTheme.typography.bodySmall)
                    }
                    loadError != null -> Text(loadError.orEmpty(), color = OmniColors.Danger, style = MaterialTheme.typography.bodySmall)
                    preview != null -> {
                        Text("Preview of the redacted report (fingerprint ${preview!!.fingerprint})", color = OmniColors.Ink, style = MaterialTheme.typography.labelMedium)
                        Surface(shape = RoundedCornerShape(10.dp), color = OmniColors.Surface, border = BorderStroke(0.5.dp, OmniColors.Line), modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = preview!!.markdownSummary,
                                color = OmniColors.Muted,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            preview?.zipFile?.let { zip ->
                                TextButton(enabled = !uploading, onClick = {
                                    runCatching {
                                        context.startActivity(Intent.createChooser(DiagnosticsExporter.buildShareIntent(context, zip), zip.name))
                                    }.onFailure { err -> Toast.makeText(context, err.message ?: "Export failed", Toast.LENGTH_SHORT).show() }
                                }) { Text("Export .zip", color = OmniColors.Ink, style = MaterialTheme.typography.labelMedium) }
                            }
                            TextButton(enabled = !uploading, onClick = {
                                runCatching {
                                    context.startActivity(DiagnosticsExporter.buildGitHubIssueIntent(preview!!, userNote))
                                }.onFailure { err -> Toast.makeText(context, err.message ?: "Could not open browser", Toast.LENGTH_SHORT).show() }
                            }) { Text("Open GitHub", color = OmniColors.Muted, style = MaterialTheme.typography.labelMedium) }
                            TextButton(enabled = !uploading, onClick = {
                                runCatching {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("Bako Diagnostics", preview!!.markdownSummary))
                                    Toast.makeText(context, "Redacted summary copied", Toast.LENGTH_SHORT).show()
                                }
                            }) { Text("Copy", color = OmniColors.Muted, style = MaterialTheme.typography.labelMedium) }
                        }
                    }
                }
            }
        },
        confirmButton = {
            preview?.let { p ->
                val hasContent = p.redactedError.isNotBlank() || userNote.isNotBlank()
                TextButton(
                    enabled = !uploading && hasContent && !alreadyUploaded,
                    onClick = {
                        uploading = true; uploadResult = null
                        scope.launch {
                            val res = withContext(Dispatchers.IO) {
                                DiagnosticsExporter.submitToRelayEndpoint(endpointUrl, p, userNote = userNote, trigger = "manual", context = context)
                            }
                            uploading = false
                            res.onSuccess { body ->
                                if (body.startsWith("already_uploaded:")) {
                                    uploadResult = true to "This report was already uploaded (fingerprint ${p.fingerprint}). No need to submit it again."
                                } else {
                                    uploadResult = true to "Uploaded (fingerprint ${p.fingerprint}). You can track it under Feedback & Requests."
                                    Toast.makeText(context, "Redacted diagnostics uploaded", Toast.LENGTH_SHORT).show()
                                }
                            }.onFailure { err ->
                                uploadResult = false to "${err.message ?: "Upload failed"} (you can use Export .zip or Open GitHub instead)"
                            }
                        }
                    }
                ) {
                    if (uploading) {
                        CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = OmniColors.Accent)
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        when {
                            uploading -> "Uploading…"
                            alreadyUploaded -> "Uploaded"
                            !hasContent -> "Please add a note"
                            else -> "Upload report"
                        },
                        color = if (hasContent && !alreadyUploaded) OmniColors.Accent else OmniColors.Dim,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        },
        dismissButton = {
            TextButton(enabled = !uploading, onClick = onDismiss) { Text("Close", color = OmniColors.Muted) }
        }
    )
}
