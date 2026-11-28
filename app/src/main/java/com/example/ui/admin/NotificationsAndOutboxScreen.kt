package com.example.ui.admin

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.format.DateUtils
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.rounded.MarkEmailRead
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.AermNotificationManager
import com.example.data.model.EmailOutboxRecord
import com.example.data.model.WorkspaceNotification
import com.example.ui.theme.LocalAermColors
import com.example.ui.workspace.UiState
import com.example.ui.workspace.WorkspaceTab
import com.example.ui.workspace.WorkspaceViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NotificationsAndOutboxScreen(
    viewModel: WorkspaceViewModel,
    onNavigateTab: (WorkspaceTab) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val notificationsState by viewModel.notificationsUiState.collectAsStateWithLifecycle()
    val emailOutbox by viewModel.emailOutbox.collectAsStateWithLifecycle()
    val tabIndexState = rememberSaveable { mutableIntStateOf(0) }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .align(Alignment.TopCenter)
                .widthIn(max = 680.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                listOf("In-App Alerts", "SMTP / AI Outbox").forEachIndexed { index, label ->
                    SegmentedButton(
                        selected = tabIndexState.intValue == index,
                        onClick = { tabIndexState.intValue = index },
                        shape = SegmentedButtonDefaults.itemShape(index, 2),
                        modifier = Modifier.testTag("notif_tab_$index")
                    ) {
                        Text(label)
                    }
                }
            }

            if (tabIndexState.intValue == 0) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = LocalAermColors.current.subtleSurface,
                    border = BorderStroke(1.dp, LocalAermColors.current.hairline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Closed-App Background Alerts",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "For instant notifications even when AERM is closed, set Battery to Unrestricted and allow High-Priority Alerts.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                            }
                                        } else {
                                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                                data = Uri.parse("package:${context.packageName}")
                                            }
                                        }
                                        context.startActivity(intent)
                                    }
                                },
                                modifier = Modifier.testTag("open_notif_settings_button")
                            ) {
                                Text("Alert Settings", style = MaterialTheme.typography.labelMedium)
                            }
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                        } else {
                                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                                data = Uri.parse("package:${context.packageName}")
                                            }
                                        }
                                        context.startActivity(intent)
                                    }
                                },
                                modifier = Modifier.testTag("open_battery_settings_button")
                            ) {
                                Text("Battery Unrestricted", style = MaterialTheme.typography.labelMedium)
                            }
                            TextButton(
                                onClick = {
                                    AermNotificationManager.ensureBackgroundNotificationSync(context)
                                    AermNotificationManager.triggerImmediateBackgroundCheck(context)
                                },
                                modifier = Modifier.testTag("sync_background_alerts_button")
                            ) {
                                Text("Sync Now", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
                when (val state = notificationsState) {
                    UiState.Loading -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                    is UiState.Error -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(state.message, color = MaterialTheme.colorScheme.error)
                        }
                    }
                    is UiState.Success -> {
                        if (state.data.isEmpty()) {
                            EmptyAlertsView(
                                icon = Icons.Outlined.Notifications,
                                title = "All caught up",
                                subtitle = "Task assignments, meetings, and announcements appear here. Tap any alert to open it."
                            )
                        } else {
                            val hasReadAlerts = state.data.any { it.isRead }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${state.data.size} alert(s) • Tap to open",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    if (hasReadAlerts) {
                                        TextButton(
                                            onClick = { viewModel.clearNotifications(onlyRead = true) },
                                            modifier = Modifier.testTag("clear_read_alerts_button")
                                        ) {
                                            Text("Clear Read")
                                        }
                                    }
                                    TextButton(
                                        onClick = { viewModel.clearNotifications(onlyRead = false) },
                                        modifier = Modifier.testTag("clear_all_alerts_button")
                                    ) {
                                        Text("Clear All", color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                            LazyColumn(
                                contentPadding = PaddingValues(bottom = 84.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(state.data, key = { it.id }) { notif ->
                                    NotificationCard(
                                        notification = notif,
                                        onOpen = { viewModel.openNotificationTarget(notif, onNavigateTab) },
                                        onDelete = { viewModel.deleteNotification(notif.id) }
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                if (emailOutbox.isEmpty()) {
                    EmptyAlertsView(
                        icon = Icons.Outlined.Email,
                        title = "No dispatched emails yet",
                        subtitle = "Gemini-drafted member invite, welcome, task assignment, and meeting emails sent via SMTP are logged here."
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(bottom = 84.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(emailOutbox, key = { it.id }) { record ->
                            OutboxRecordCard(
                                record = record,
                                onDelete = { viewModel.deleteOutboxRecord(record.id) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyAlertsView(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String
) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(44.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(title, style = MaterialTheme.typography.titleLarge)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun NotificationCard(
    notification: WorkspaceNotification,
    onOpen: () -> Unit,
    onDelete: () -> Unit
) {
    val aermColors = LocalAermColors.current
    val timeLabel = remember(notification.createdAt) {
        val ms = notification.createdAt?.toDate()?.time
        if (ms != null) {
            DateUtils.getRelativeTimeSpanString(ms, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()
        } else "Just now"
    }
    val actionHint = remember(notification.type) {
        when (notification.type) {
            "task" -> "Open Task"
            "meeting" -> "Open Meeting"
            "meeting_request" -> "Review Meeting Request"
            "announcement" -> "View Announcement"
            "member_request" -> "Review Request"
            "leave_request" -> "Review Leave Request"
            else -> "Open Profile"
        }
    }

    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = if (notification.isRead) MaterialTheme.colorScheme.surface else aermColors.workspaceContainer.copy(alpha = 0.4f)
        ),
        border = BorderStroke(1.dp, if (notification.isRead) aermColors.hairline else MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .testTag("notification_card_${notification.id}")
    ) {
        Column(modifier = Modifier.padding(start = 14.dp, top = 8.dp, end = 6.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = notification.type.replace('_', ' ').uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (notification.isRead) timeLabel else "Unread • $timeLabel",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.testTag("delete_notif_${notification.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Remove alert",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
            Text(notification.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(end = 8.dp))
            Text(
                notification.body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 8.dp)
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp, end = 8.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = actionHint,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp).padding(start = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun OutboxRecordCard(
    record: EmailOutboxRecord,
    onDelete: () -> Unit
) {
    val aermColors = LocalAermColors.current
    val (bg, fg, label) = when (record.deliveryStatus) {
        "sent" -> Triple(aermColors.successContainer, aermColors.success, "SMTP Sent")
        "failed" -> Triple(MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.error, "Delivery Failed")
        else -> Triple(aermColors.warningContainer, aermColors.warning, "AI Draft / Preview")
    }

    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, aermColors.hairline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.MarkEmailRead, contentDescription = null, modifier = Modifier.size(16.dp), tint = fg)
                    Text(record.category.uppercase(), style = MaterialTheme.typography.labelMedium)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Surface(color = bg, shape = MaterialTheme.shapes.small) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            color = fg,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.testTag("delete_outbox_${record.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = "Delete outbox record",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
            Text(record.subject, style = MaterialTheme.typography.titleMedium)
            if (record.recipientEmails.isNotEmpty()) {
                Text(
                    text = "To: ${record.recipientEmails.joinToString(", ")}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = record.body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!record.errorDetail.isNullOrBlank()) {
                Text(
                    text = record.errorDetail,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}
