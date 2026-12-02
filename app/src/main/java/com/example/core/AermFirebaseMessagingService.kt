package com.example.core

import android.content.Context
import android.os.Build
import android.util.Log
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.security.MessageDigest

/**
 * Receives high-priority Firebase Cloud Messaging (FCM) push notifications directly via
 * Google Play Services — waking Android instantly even when AERM is completely closed and
 * battery optimization stays at default (just like WhatsApp/Instagram).
 */
class AermFirebaseMessagingService : FirebaseMessagingService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        if (token.isBlank()) return
        val appCtx = applicationContext
        serviceScope.launch {
            registerTokenForSignedInUser(appCtx, token)
        }
    }

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)
        val data = remoteMessage.data
        val title = data["title"]?.trim()?.takeIf { it.isNotBlank() }
            ?: remoteMessage.notification?.title?.trim().orEmpty()
        val body = data["body"]?.trim()?.takeIf { it.isNotBlank() }
            ?: remoteMessage.notification?.body?.trim().orEmpty()
        if (title.isBlank() && body.isBlank()) return

        val type = data["type"]?.trim().orEmpty()
        val referenceId = data["referenceId"]?.trim().orEmpty()
        if (OtaUpdateManager.isNotificationForInstalledOrOlderVersion(type, referenceId, title, body)) {
            return
        }
        val notifId = data["notificationId"]?.trim()?.takeIf { it.isNotBlank() }
            ?: remoteMessage.messageId?.trim()?.takeIf { it.isNotBlank() }
            ?: "fcm_${System.currentTimeMillis()}"
        val channelId = AermNotificationManager.channelForNotificationType(type)

        val appCtx = applicationContext
        serviceScope.launch {
            val prefs = SessionPreferences(appCtx)
            val delivered = prefs.getDeliveredNotificationIds()
            if (notifId in delivered) return@launch

            AermNotificationManager.postSystemNotification(
                context = appCtx,
                channelId = channelId,
                notificationKey = "ws_notif_$notifId",
                title = title.ifBlank { "AMS Alert" },
                body = body,
                notifType = type,
                referenceId = referenceId
            )
            prefs.markNotificationsDelivered(listOf(notifId))
        }
    }

    companion object {
        private const val TAG = "AermFcmService"

        private fun tokenDocId(token: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(token.toByteArray(Charsets.UTF_8))
            val hex = digest.joinToString("") { "%02x".format(it) }
            return "and_${hex.take(24)}"
        }

        private fun deviceLabel(): String {
            val manufacturer = Build.MANUFACTURER.orEmpty().trim()
            val model = Build.MODEL.orEmpty().trim()
            val label = if (model.startsWith(manufacturer, ignoreCase = true)) {
                model
            } else {
                "$manufacturer $model".trim()
            }
            return label.ifBlank { "Android Device" }.take(120)
        }

        suspend fun syncCurrentFcmToken(context: Context): Boolean {
            return runCatching {
                val token = FirebaseMessaging.getInstance().token.await().trim()
                if (token.length < 16) return@runCatching false
                registerTokenForSignedInUser(context.applicationContext, token)
            }.onFailure { err ->
                Log.w(TAG, "FCM token sync deferred: ${err.localizedMessage}")
            }.getOrDefault(false)
        }

        suspend fun registerTokenForSignedInUser(context: Context, token: String): Boolean {
            val uid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull().orEmpty()
            val cleanToken = token.trim()
            if (uid.isBlank() || cleanToken.length < 16 || cleanToken.length > 512) return false
            return runCatching {
                val db = FirebaseFirestore.getInstance(
                    context.getString(R.string.firestore_database_id)
                )
                val docId = tokenDocId(cleanToken)
                val ref = db.collection("users")
                    .document(uid)
                    .collection("pushTokens")
                    .document(docId)
                val existing = ref.get().await()
                val createdAt: Any = existing.getTimestamp("createdAt") ?: FieldValue.serverTimestamp()
                ref.set(
                    mapOf(
                        "uid" to uid,
                        "token" to cleanToken,
                        "platform" to "android",
                        "deviceLabel" to deviceLabel(),
                        "createdAt" to createdAt,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                true
            }.onFailure { err ->
                Log.w(TAG, "Could not save FCM token: ${err.localizedMessage}")
            }.getOrDefault(false)
        }

        suspend fun unregisterCurrentFcmToken(context: Context) {
            val uid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull().orEmpty()
            if (uid.isBlank()) return
            runCatching {
                val token = FirebaseMessaging.getInstance().token.await().trim()
                if (token.length < 16) return@runCatching
                val db = FirebaseFirestore.getInstance(
                    context.getString(R.string.firestore_database_id)
                )
                val docId = tokenDocId(token)
                db.collection("users")
                    .document(uid)
                    .collection("pushTokens")
                    .document(docId)
                    .delete()
                    .await()
            }.onFailure { err ->
                Log.w(TAG, "Could not unregister FCM token: ${err.localizedMessage}")
            }
        }
    }
}
