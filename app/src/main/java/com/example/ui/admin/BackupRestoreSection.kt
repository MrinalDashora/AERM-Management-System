package com.example.ui.admin

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.example.core.AermBackupManager
import com.example.core.BackupExportResult
import com.example.core.BackupRestorePreview
import com.example.core.BackupRestoreReport
import com.example.core.BackupSummary
import com.example.ui.theme.LocalAermColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun BackupRestoreCard(
    isExporting: Boolean,
    isRestoring: Boolean,
    progressLabel: String?,
    onExportClick: () -> Unit,
    onPickRestoreFile: () -> Unit,
    modifier: Modifier = Modifier
) {
    val aermColors = LocalAermColors.current
    val busy = isExporting || isRestoring

    Card(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, aermColors.hairline)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.CloudDownload,
                    contentDescription = "Complete Data Backup and Restore",
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Complete Data Backup & Restore",
                    style = MaterialTheme.typography.titleLarge
                )
            }

            Text(
                text = "Export a complete lossless JSON backup of all AERM Firestore collections: members & private profiles, invite slots, departments, tasks, meetings, MOM documents, attendance, leave requests, announcements, feed posts, document metadata, and Google Drive links.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Surface(
                color = aermColors.success.copy(alpha = 0.10f),
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, aermColors.success.copy(alpha = 0.25f))
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.VerifiedUser,
                        contentDescription = "Safe non-destructive guarantee",
                        tint = aermColors.success,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Non-destructive guarantee: Backup is read-only, and Restore only recreates missing records without modifying or deleting any existing data.",
                        style = MaterialTheme.typography.labelMedium,
                        color = aermColors.success
                    )
                }
            }

            if (busy) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text(
                        text = progressLabel ?: if (isExporting) "Preparing full backup..." else "Restoring missing records...",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Button(
                onClick = onExportClick,
                enabled = !busy,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("export_backup_button")
            ) {
                if (isExporting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Icon(Icons.Outlined.Download, contentDescription = null)
                }
                Spacer(Modifier.width(8.dp))
                Text(if (isExporting) "Exporting Complete Backup..." else "Create Full Backup (.json)")
            }

            OutlinedButton(
                onClick = onPickRestoreFile,
                enabled = !busy,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("restore_backup_button")
            ) {
                Icon(Icons.Outlined.Restore, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Restore from Backup File (.json)")
            }
        }
    }
}

@Composable
fun BackupRestoreDialogsHost(
    exportResult: BackupExportResult?,
    restorePreview: BackupRestorePreview?,
    isRestoring: Boolean,
    progressLabel: String?,
    restoreReport: BackupRestoreReport?,
    onSaveBackupToUri: (android.net.Uri) -> Unit,
    onPrepareShareFile: ((java.io.File) -> Unit) -> Unit,
    onDismissExport: () -> Unit,
    onConfirmRestore: () -> Unit,
    onDismissRestorePreview: () -> Unit,
    onDismissRestoreReport: () -> Unit
) {
    val context = LocalContext.current
    val aermColors = LocalAermColors.current

    val saveDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            onSaveBackupToUri(uri)
        }
    }

    // 1. Export Ready Dialog
    if (exportResult != null) {
        val dateText = remember(exportResult.summary.exportedAtEpochMs) {
            SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US)
                .format(Date(exportResult.summary.exportedAtEpochMs))
        }
        val sizeText = remember(exportResult.sizeBytes) {
            AermBackupManager.formatByteSize(exportResult.sizeBytes)
        }

        AlertDialog(
            onDismissRequest = onDismissExport,
            icon = {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Backup ready",
                    tint = aermColors.success
                )
            },
            title = { Text("Full Backup Ready") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "${exportResult.fileName} ($sizeText)",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Snapshot captured on $dateText • ${exportResult.summary.totalDocuments} total Firestore documents",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    HorizontalDivider(color = aermColors.hairline)
                    BackupSummaryBreakdown(summary = exportResult.summary)
                    if (exportResult.warnings.isNotEmpty()) {
                        HorizontalDivider(color = aermColors.hairline)
                        Text(
                            text = "Notes: ${exportResult.warnings.take(3).joinToString("; ")}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Button(
                        onClick = { saveDocumentLauncher.launch(exportResult.fileName) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("download_backup_file_button")
                    ) {
                        Icon(Icons.Outlined.Download, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Download Backup (.json)")
                    }
                    OutlinedButton(
                        onClick = {
                            onPrepareShareFile { cacheFile ->
                                val uri = FileProvider.getUriForFile(
                                    context,
                                    "${context.packageName}.fileprovider",
                                    cacheFile
                                )
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "application/json"
                                    putExtra(Intent.EXTRA_SUBJECT, exportResult.fileName)
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                runCatching {
                                    context.startActivity(
                                        Intent.createChooser(shareIntent, "Share AERM Full Backup (.json)")
                                    )
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("share_backup_file_button")
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Share Backup File")
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = onDismissExport,
                    modifier = Modifier.testTag("close_backup_ready_button")
                ) {
                    Text("Done")
                }
            }
        )
    }

    // 2. Restore Preview Confirmation Dialog
    if (restorePreview != null) {
        val dateText = remember(restorePreview.summary.exportedAtEpochMs) {
            if (restorePreview.summary.exportedAtEpochMs > 0L) {
                SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US)
                    .format(Date(restorePreview.summary.exportedAtEpochMs))
            } else {
                "Unknown timestamp"
            }
        }
        val sizeText = remember(restorePreview.sizeBytes) {
            AermBackupManager.formatByteSize(restorePreview.sizeBytes)
        }

        AlertDialog(
            onDismissRequest = { if (!isRestoring) onDismissRestorePreview() },
            icon = {
                Icon(
                    imageVector = Icons.Outlined.CloudUpload,
                    contentDescription = "Restore backup preview",
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = { Text("Confirm Safe Restore") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "${restorePreview.sourceFileName} ($sizeText)",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Backup date: $dateText • Workspace: ${restorePreview.summary.workspaceId}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        color = aermColors.success.copy(alpha = 0.10f),
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, aermColors.success.copy(alpha = 0.25f))
                    ) {
                        Text(
                            text = "Existing records in Firebase will NOT be modified or deleted. Only missing documents from this backup will be recreated.",
                            style = MaterialTheme.typography.labelMedium,
                            color = aermColors.success,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    HorizontalDivider(color = aermColors.hairline)
                    BackupSummaryBreakdown(summary = restorePreview.summary)
                    if (isRestoring) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text(
                            text = progressLabel ?: "Restoring missing records...",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = onConfirmRestore,
                    enabled = !isRestoring,
                    modifier = Modifier.testTag("confirm_restore_backup_button")
                ) {
                    Text(if (isRestoring) "Restoring..." else "Restore Missing Data")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismissRestorePreview,
                    enabled = !isRestoring
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    // 3. Restore Result Summary Dialog
    if (restoreReport != null) {
        AlertDialog(
            onDismissRequest = onDismissRestoreReport,
            icon = {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Restore completed",
                    tint = aermColors.success
                )
            },
            title = { Text("Restore Completed") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SummaryStatRow("Missing records restored", restoreReport.restoredCount.toString())
                    SummaryStatRow("Existing records preserved untouched", restoreReport.skippedExistingCount.toString())
                    if (restoreReport.failedCount > 0) {
                        SummaryStatRow("Skipped due to validation/rules", restoreReport.failedCount.toString())
                    }
                    if (restoreReport.perCollectionRestored.isNotEmpty()) {
                        HorizontalDivider(color = aermColors.hairline)
                        Text(
                            text = "Restored by Collection",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        restoreReport.perCollectionRestored.forEach { (col, count) ->
                            SummaryStatRow(col, "+$count")
                        }
                    }
                    if (restoreReport.sampleErrors.isNotEmpty()) {
                        HorizontalDivider(color = aermColors.hairline)
                        Text(
                            text = restoreReport.sampleErrors.joinToString("\n"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = onDismissRestoreReport,
                    modifier = Modifier.testTag("close_restore_report_button")
                ) {
                    Text("Done")
                }
            }
        )
    }
}

@Composable
private fun BackupSummaryBreakdown(summary: BackupSummary) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        SummaryStatRow("Members & Private Profiles", "${summary.membersCount} / ${summary.memberPiiCount} PII")
        SummaryStatRow("Invite Slots & Join Requests", "${summary.memberSlotsCount} / ${summary.memberRequestsCount}")
        SummaryStatRow("Departments", summary.departmentsCount.toString())
        SummaryStatRow("Tasks", summary.tasksCount.toString())
        SummaryStatRow("Meetings & Requests", "${summary.meetingsCount} / ${summary.meetingRequestsCount}")
        SummaryStatRow("MOM Documents & Chunks", summary.momDocumentsCount.toString())
        SummaryStatRow("Attendance Records", summary.attendanceCount.toString())
        SummaryStatRow("Leave Requests", summary.leaveRequestsCount.toString())
        SummaryStatRow("Announcements & Attachments", "${summary.announcementsCount} / ${summary.announcementAttachmentsCount}")
        SummaryStatRow("Feed Posts & Attachments", "${summary.feedPostsCount} / ${summary.feedAttachmentsCount}")
        SummaryStatRow("Uploaded File Refs & Drive Links", "${summary.uploadedFileReferencesCount} (${summary.driveLinksCount} Drive)")
        SummaryStatRow("Notifications & Email Logs", "${summary.notificationsCount} / ${summary.emailOutboxCount}")
    }
}

@Composable
private fun SummaryStatRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
