package com.example.core

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.R
import com.example.data.model.WorkspaceNotification
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await

/**
 * Fires exact scheduled OS reminders (24h/12h task deadlines and 30m meeting reminders)
 * even when the app is completely closed.
 */
class ReminderNotificationWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val channelId = inputData.getString(KEY_CHANNEL_ID) ?: AermNotificationManager.CHANNEL_ALERTS
        val notifKey = inputData.getString(KEY_NOTIF_KEY) ?: "reminder_${System.currentTimeMillis()}"
        val title = inputData.getString(KEY_TITLE).orEmpty()
        val body = inputData.getString(KEY_BODY).orEmpty()
        if (title.isBlank() && body.isBlank()) return Result.success()

        AermNotificationManager.postSystemNotification(
            context = applicationContext,
            channelId = channelId,
            notificationKey = notifKey,
            title = title,
            body = body
        )
        return Result.success()
    }

    companion object {
        const val KEY_CHANNEL_ID = "channel_id"
        const val KEY_NOTIF_KEY = "notif_key"
        const val KEY_TITLE = "title"
        const val KEY_BODY = "body"
    }
}

/**
 * Periodically polls Firestore unread notifications for the signed-in user so new tasks,
 * announcements, meetings, and approvals trigger real Android system notifications with tone
 * even when the app is closed.
 */
class BackgroundNotificationSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val currentUid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull().orEmpty()
        if (currentUid.isBlank()) return Result.success()

        val prefs = SessionPreferences(applicationContext)
        val session = prefs.readSession()
        val workspaceId = session?.workspaceId?.ifBlank { "aerm_main" } ?: "aerm_main"

        return runCatching {
            val snap = FirebaseFirestore
                .getInstance(applicationContext.getString(R.string.firestore_database_id))
                .collection("workspaces")
                .document(workspaceId)
                .collection("notifications")
                .whereEqualTo("recipientUid", currentUid)
                .whereEqualTo("isRead", false)
                .limit(25)
                .get()
                .await()

            val unread = snap.documents
                .mapNotNull { it.toObject(WorkspaceNotification::class.java) }
                .sortedBy { it.createdAt?.toDate()?.time ?: 0L }

            if (unread.isEmpty()) return@runCatching Result.success()

            val delivered = prefs.getDeliveredNotificationIds()
            val unseen = unread.filter { it.id.isNotBlank() && it.id !in delivered }
            if (unseen.isNotEmpty()) {
                unseen.forEach { notif ->
                    val channelId = when (notif.type) {
                        "meeting", "meeting_request" -> AermNotificationManager.CHANNEL_MEETING_REMINDERS
                        else -> AermNotificationManager.CHANNEL_ALERTS
                    }
                    AermNotificationManager.postSystemNotification(
                        context = applicationContext,
                        channelId = channelId,
                        notificationKey = "ws_notif_${notif.id}",
                        title = notif.title,
                        body = notif.body
                    )
                }
                prefs.markNotificationsDelivered(unseen.map { it.id })
            }
            Result.success()
        }.getOrElse {
            Result.retry()
        }
    }
}
