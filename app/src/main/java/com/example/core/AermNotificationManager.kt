package com.example.core

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.example.MainActivity
import com.example.R
import com.example.data.model.TaskStatus
import com.example.data.model.WorkspaceMeeting
import com.example.data.model.WorkspaceTask
import java.util.concurrent.TimeUnit

object AermNotificationManager {
    const val CHANNEL_ALERTS = "aerm_alerts"
    const val CHANNEL_PRIORITY_NOTICES = "aerm_priority_notices"
    const val CHANNEL_TASK_DEADLINES = "aerm_task_deadlines"
    const val CHANNEL_MEETING_REMINDERS = "aerm_meeting_reminders"

    const val EXTRA_NOTIF_TYPE = "aerm_extra_notif_type"
    const val EXTRA_REFERENCE_ID = "aerm_extra_reference_id"

    private const val TAG_TASK_REMINDER = "aerm_task_deadline_reminder"
    private const val TAG_MEETING_REMINDER = "aerm_meeting_reminder"
    private const val UNIQUE_BG_SYNC = "aerm_bg_notif_sync"
    private const val UNIQUE_BG_IMMEDIATE = "aerm_bg_notif_immediate"

    private const val HOURS_24_MS = 24L * 60L * 60L * 1000L
    private const val HOURS_12_MS = 12L * 60L * 60L * 1000L
    private const val MINS_30_MS = 30L * 60L * 1000L

    fun channelForNotificationType(type: String): String = when (type.trim().lowercase()) {
        "notice" -> CHANNEL_PRIORITY_NOTICES
        "meeting", "meeting_request" -> CHANNEL_MEETING_REMINDERS
        "task_deadline" -> CHANNEL_TASK_DEADLINES
        else -> CHANNEL_ALERTS
    }

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val audioAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val channels = listOf(
            NotificationChannel(
                CHANNEL_ALERTS,
                "Workspace Alerts & Assignments",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Instant push alerts for tasks, announcements, approvals, and meetings."
                enableVibration(true)
                vibrationPattern = longArrayOf(0L, 220L, 120L, 220L)
                setSound(soundUri, audioAttrs)
                lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
            },
            NotificationChannel(
                CHANNEL_PRIORITY_NOTICES,
                "Priority Notices",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Urgent org-wide, department, and individual priority notices."
                enableVibration(true)
                vibrationPattern = longArrayOf(0L, 320L, 120L, 320L, 120L, 320L)
                setSound(soundUri, audioAttrs)
                lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
            },
            NotificationChannel(
                CHANNEL_TASK_DEADLINES,
                "Task Deadline Reminders",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "24-hour and 12-hour deadline reminders for active tasks."
                enableVibration(true)
                vibrationPattern = longArrayOf(0L, 250L, 140L, 250L)
                setSound(soundUri, audioAttrs)
                lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
            },
            NotificationChannel(
                CHANNEL_MEETING_REMINDERS,
                "Meeting Reminders",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "30-minute advance reminders before scheduled meetings."
                enableVibration(true)
                vibrationPattern = longArrayOf(0L, 280L, 120L, 280L)
                setSound(soundUri, audioAttrs)
                lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
            }
        )

        channels.forEach { nm.createNotificationChannel(it) }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun postSystemNotification(
        context: Context,
        channelId: String,
        notificationKey: String,
        title: String,
        body: String,
        notifType: String = "",
        referenceId: String = ""
    ) {
        ensureChannels(context)
        if (!hasNotificationPermission(context)) return

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            if (notifType.isNotBlank()) putExtra(EXTRA_NOTIF_TYPE, notifType.trim())
            if (referenceId.isNotBlank()) putExtra(EXTRA_REFERENCE_ID, referenceId.trim())
        }
        val pendingFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationKey.hashCode(),
            launchIntent,
            pendingFlags
        )

        val categoryLabel = when (notifType.trim().lowercase()) {
            "task", "task_deadline" -> "Tasks"
            "meeting", "meeting_request" -> "Meetings"
            "notice" -> "Priority Notice"
            "announcement" -> "Announcement"
            "leave_request" -> "Leave"
            "member_request" -> "Admin"
            else -> "AMS"
        }

        val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val safeTitle = title.ifBlank { "AMS Update" }
        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setColor(0xFF1A56DB.toInt())
            .setSubText(categoryLabel)
            .setContentTitle(safeTitle)
            .setContentText(body)
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .setBigContentTitle(safeTitle)
                    .bigText(body)
                    .setSummaryText("AMS • $categoryLabel")
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(
                when (notifType.trim().lowercase()) {
                    "meeting", "meeting_request" -> NotificationCompat.CATEGORY_EVENT
                    "task_deadline" -> NotificationCompat.CATEGORY_REMINDER
                    else -> NotificationCompat.CATEGORY_MESSAGE
                }
            )
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setSound(soundUri)
            .setVibrate(longArrayOf(0L, 220L, 120L, 220L))
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(notificationKey.hashCode(), notification)
        }
    }

    /**
     * Schedules 24h and 12h task deadline reminders.
     * When [includeAllTasksForOwner] is true, the Organization Owner receives deadline reminders
     * for EVERY active task across all departments — not just tasks explicitly assigned to them.
     */
    fun syncTaskDeadlineReminders(
        context: Context,
        tasks: List<WorkspaceTask>,
        currentUid: String,
        includeAllTasksForOwner: Boolean = false
    ) {
        if (currentUid.isBlank()) return
        val wm = WorkManager.getInstance(context)
        val now = System.currentTimeMillis()

        tasks.forEach { task ->
            val shouldRemind = task.statusEnum() != TaskStatus.COMPLETED &&
                task.deadlineEpochMs > now &&
                (includeAllTasksForOwner || task.isAssignedToUser(currentUid))
            if (shouldRemind) {
                val assigneesNote = if (includeAllTasksForOwner && task.assigneeNames.isNotEmpty()) {
                    " • Assigned: ${task.assigneeNames.joinToString(", ")}"
                } else {
                    ""
                }
                val priorityTag = if (task.isPriority) "[PRIORITY] " else ""
                val trigger24h = task.deadlineEpochMs - HOURS_24_MS
                if (trigger24h > now) {
                    scheduleReminderWork(
                        workManager = wm,
                        uniqueName = "task_24h_${task.id}",
                        tag = TAG_TASK_REMINDER,
                        delayMs = trigger24h - now,
                        channelId = CHANNEL_TASK_DEADLINES,
                        notifKey = "task_24h_${task.id}",
                        title = if (includeAllTasksForOwner) "Task due in 24h (${task.teamName})" else "24 hours left to submit task",
                        body = "$priorityTag${task.title} (${task.teamName}) is due in 24 hours$assigneesNote.",
                        notifType = "task",
                        referenceId = task.id
                    )
                } else {
                    wm.cancelUniqueWork("task_24h_${task.id}")
                }

                val trigger12h = task.deadlineEpochMs - HOURS_12_MS
                if (trigger12h > now) {
                    scheduleReminderWork(
                        workManager = wm,
                        uniqueName = "task_12h_${task.id}",
                        tag = TAG_TASK_REMINDER,
                        delayMs = trigger12h - now,
                        channelId = CHANNEL_TASK_DEADLINES,
                        notifKey = "task_12h_${task.id}",
                        title = if (includeAllTasksForOwner) "Task due in 12h (${task.teamName})" else "12 hours left to submit task",
                        body = "$priorityTag${task.title} (${task.teamName}) is due in 12 hours$assigneesNote.",
                        notifType = "task",
                        referenceId = task.id
                    )
                } else {
                    wm.cancelUniqueWork("task_12h_${task.id}")
                }
            } else {
                wm.cancelUniqueWork("task_24h_${task.id}")
                wm.cancelUniqueWork("task_12h_${task.id}")
            }
        }
    }

    fun syncMeetingReminders(
        context: Context,
        meetings: List<WorkspaceMeeting>,
        currentUid: String,
        includeAllMeetingsForOwner: Boolean = false
    ) {
        if (currentUid.isBlank()) return
        val wm = WorkManager.getInstance(context)
        val now = System.currentTimeMillis()

        meetings.forEach { meeting ->
            val shouldRemind = !meeting.isDeleted &&
                !meeting.isCompleted() &&
                meeting.scheduledAtEpochMs > now &&
                (includeAllMeetingsForOwner ||
                    meeting.targetTeamId == "all" ||
                    currentUid in meeting.allowedViewerUids ||
                    currentUid in meeting.invitedMemberUids ||
                    meeting.organizerUid == currentUid)
            val trigger30m = meeting.scheduledAtEpochMs - MINS_30_MS
            if (shouldRemind && trigger30m > now) {
                scheduleReminderWork(
                    workManager = wm,
                    uniqueName = "meeting_30m_${meeting.id}",
                    tag = TAG_MEETING_REMINDER,
                    delayMs = trigger30m - now,
                    channelId = CHANNEL_MEETING_REMINDERS,
                    notifKey = "meeting_30m_${meeting.id}",
                    title = "Meeting in 30 minutes",
                    body = "${meeting.subject} (${meeting.audienceSummary()}) starts in 30 minutes.",
                    notifType = "meeting",
                    referenceId = meeting.id
                )
            } else {
                wm.cancelUniqueWork("meeting_30m_${meeting.id}")
            }
        }
    }

    fun ensureBackgroundNotificationSync(context: Context) {
        ensureChannels(context)
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        // FCM delivers instant closed-app notifications at zero Firestore reads;
        // keep periodic WorkManager fallback lightweight (6h) to protect Spark quota.
        val request = PeriodicWorkRequestBuilder<BackgroundNotificationSyncWorker>(
            6L, TimeUnit.HOURS
        )
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            UNIQUE_BG_SYNC,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    fun triggerImmediateBackgroundCheck(context: Context) {
        ensureChannels(context)
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val immediate = OneTimeWorkRequestBuilder<BackgroundNotificationSyncWorker>()
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            UNIQUE_BG_IMMEDIATE,
            ExistingWorkPolicy.KEEP,
            immediate
        )
    }

    fun cancelAllBackgroundWork(context: Context) {
        val wm = WorkManager.getInstance(context)
        wm.cancelUniqueWork(UNIQUE_BG_SYNC)
        wm.cancelUniqueWork(UNIQUE_BG_IMMEDIATE)
        wm.cancelAllWorkByTag(TAG_TASK_REMINDER)
        wm.cancelAllWorkByTag(TAG_MEETING_REMINDER)
    }

    private fun scheduleReminderWork(
        workManager: WorkManager,
        uniqueName: String,
        tag: String,
        delayMs: Long,
        channelId: String,
        notifKey: String,
        title: String,
        body: String,
        notifType: String = "",
        referenceId: String = ""
    ) {
        val input = Data.Builder()
            .putString(ReminderNotificationWorker.KEY_CHANNEL_ID, channelId)
            .putString(ReminderNotificationWorker.KEY_NOTIF_KEY, notifKey)
            .putString(ReminderNotificationWorker.KEY_TITLE, title)
            .putString(ReminderNotificationWorker.KEY_BODY, body)
            .putString(ReminderNotificationWorker.KEY_NOTIF_TYPE, notifType)
            .putString(ReminderNotificationWorker.KEY_REFERENCE_ID, referenceId)
            .build()

        val request = OneTimeWorkRequestBuilder<ReminderNotificationWorker>()
            .setInitialDelay(delayMs.coerceAtLeast(1_000L), TimeUnit.MILLISECONDS)
            .setInputData(input)
            .addTag(tag)
            .build()

        workManager.enqueueUniqueWork(
            uniqueName,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }
}
