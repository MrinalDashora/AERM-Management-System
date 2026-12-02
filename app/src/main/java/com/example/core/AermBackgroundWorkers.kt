package com.example.core

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.R
import com.example.data.model.WorkspaceNotification
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await

/**
 * Fires exact scheduled OS reminders (24h/12h task deadlines and 30m meeting reminders)
 * even when the app is completely closed, while respecting Suspended account policy.
 */
class ReminderNotificationWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val currentUid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull().orEmpty()
        if (currentUid.isBlank()) return Result.success()

        val channelId = inputData.getString(KEY_CHANNEL_ID) ?: AermNotificationManager.CHANNEL_ALERTS
        val notifKey = inputData.getString(KEY_NOTIF_KEY) ?: "reminder_${System.currentTimeMillis()}"
        val title = inputData.getString(KEY_TITLE).orEmpty()
        val body = inputData.getString(KEY_BODY).orEmpty()
        val notifType = inputData.getString(KEY_NOTIF_TYPE).orEmpty()
        val referenceId = inputData.getString(KEY_REFERENCE_ID).orEmpty()
        if (title.isBlank() && body.isBlank()) return Result.success()

        // Verify account is not suspended before displaying reminder
        val isSuspended = runCatching {
            val db = FirebaseFirestore.getInstance(
                applicationContext.getString(R.string.firestore_database_id)
            )
            val snap = db.collection("workspaces")
                .document("aerm_main")
                .collection("memberships")
                .document(currentUid)
                .get()
                .await()
            snap.getString("accountStatus")?.trim()?.lowercase() == "suspended"
        }.getOrDefault(false)

        if (isSuspended) {
            AermNotificationManager.cancelAllBackgroundWork(applicationContext)
            return Result.success()
        }

        AermNotificationManager.postSystemNotification(
            context = applicationContext,
            channelId = channelId,
            notificationKey = notifKey,
            title = title,
            body = body,
            notifType = notifType,
            referenceId = referenceId
        )
        return Result.success()
    }

    companion object {
        const val KEY_CHANNEL_ID = "channel_id"
        const val KEY_NOTIF_KEY = "notif_key"
        const val KEY_TITLE = "title"
        const val KEY_BODY = "body"
        const val KEY_NOTIF_TYPE = "notif_type"
        const val KEY_REFERENCE_ID = "reference_id"
    }
}

/**
 * Zero-composite-index background fallback sync worker.
 * Queries notifications using a single-field filter (recipientUid == currentUid) and filters
 * unread items client-side so it NEVER fails with Firestore FAILED_PRECONDITION.
 * Primary instant closed-app delivery is handled via Firebase Cloud Messaging (FCM).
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
            val db = FirebaseFirestore.getInstance(
                applicationContext.getString(R.string.firestore_database_id)
            )
            // Respect Suspended account status: suspended users receive NO notifications at all.
            // Inactive users DO continue to receive notifications per organization policy.
            val memberSnap = runCatching {
                db.collection("workspaces")
                    .document(workspaceId)
                    .collection("memberships")
                    .document(currentUid)
                    .get()
                    .await()
            }.getOrNull()
            val accountStatus = memberSnap?.getString("accountStatus")?.trim()?.lowercase().orEmpty()
            if (accountStatus == "suspended") {
                AermNotificationManager.cancelAllBackgroundWork(applicationContext)
                AermFirebaseMessagingService.unregisterCurrentFcmToken(applicationContext)
                return@runCatching Result.success()
            }

            // Single-field query ONLY — capped at 15 docs to protect Spark daily read quota
            val snap = db.collection("workspaces")
                .document(workspaceId)
                .collection("notifications")
                .whereEqualTo("recipientUid", currentUid)
                .limit(15)
                .get()
                .await()

            val unread = snap.documents
                .mapNotNull { it.toObject(WorkspaceNotification::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .filter { !it.isRead && it.id.isNotBlank() }
                .sortedBy { it.createdAt?.toDate()?.time ?: 0L }

            if (unread.isNotEmpty()) {
                val delivered = prefs.getDeliveredNotificationIds()
                val cutoffMs = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
                val unseen = unread.filter { notif ->
                    notif.id !in delivered &&
                        (notif.createdAt?.toDate()?.time ?: System.currentTimeMillis()) >= cutoffMs &&
                        !OtaUpdateManager.isNotificationForInstalledOrOlderVersion(
                            type = notif.type,
                            referenceId = notif.referenceId,
                            title = notif.title,
                            body = notif.body
                        )
                }
                if (unseen.isNotEmpty()) {
                    unseen.forEach { notif ->
                        val channelId = AermNotificationManager.channelForNotificationType(notif.type)
                        AermNotificationManager.postSystemNotification(
                            context = applicationContext,
                            channelId = channelId,
                            notificationKey = "ws_notif_${notif.id}",
                            title = notif.title,
                            body = notif.body,
                            notifType = notif.type,
                            referenceId = notif.referenceId
                        )
                    }
                    prefs.markNotificationsDelivered(unseen.map { it.id })
                }
            }
            Result.success()
        }.getOrElse { err ->
            val msg = err.localizedMessage.orEmpty()
            Log.w("AermBgWorker", "Fallback sync deferred: $msg")
            if (msg.contains("RESOURCE_EXHAUSTED", ignoreCase = true) ||
                msg.contains("Quota exceeded", ignoreCase = true) ||
                msg.contains("PERMISSION_DENIED", ignoreCase = true)
            ) {
                // Never trigger exponential retry storms when quota is exhausted
                Result.success()
            } else {
                Result.retry()
            }
        }
    }
}
