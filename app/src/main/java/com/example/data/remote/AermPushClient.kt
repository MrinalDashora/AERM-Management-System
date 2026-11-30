package com.example.data.remote

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Authenticated HTTP client that calls the Vercel Serverless Push API (/api/send-push)
 * with the caller's live Firebase Auth ID token so high-priority FCM pushes are dispatched
 * immediately to Android and iOS Web PWA recipients.
 */
object AermPushClient {
    private const val TAG = "AermPushClient"
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    suspend fun dispatchPush(
        auth: FirebaseAuth,
        pushApiBaseUrl: String,
        recipientUids: List<String>,
        title: String,
        body: String,
        type: String,
        referenceId: String,
        notificationId: String = ""
    ) {
        val cleanBase = pushApiBaseUrl.trim().trimEnd('/')
        if (!cleanBase.startsWith("https://")) return
        val cleanRecipients = recipientUids.map { it.trim() }.filter { it.isNotBlank() }.distinct().take(450)
        if (cleanRecipients.isEmpty()) return

        val idToken = runCatching {
            auth.currentUser?.getIdToken(false)?.await()?.token.orEmpty()
        }.getOrDefault("")
        if (idToken.isBlank()) return

        val endpoint = if (cleanBase.endsWith("/api/send-push")) {
            cleanBase
        } else {
            "$cleanBase/api/send-push"
        }

        val payload = JSONObject().apply {
            put("recipientUids", JSONArray(cleanRecipients))
            put("title", title.trim().ifBlank { "AERM Alert" }.take(140))
            put("body", body.trim().take(600))
            put("type", type.trim().ifBlank { "system" }.take(40))
            put("referenceId", referenceId.trim().take(128))
            if (notificationId.isNotBlank()) {
                put("notificationId", notificationId.trim().take(128))
            }
        }

        withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder()
                    .url(endpoint)
                    .addHeader("Authorization", "Bearer $idToken")
                    .addHeader("Content-Type", "application/json")
                    .post(payload.toString().toRequestBody(jsonMediaType))
                    .build()
                httpClient.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        Log.w(TAG, "Push API responded HTTP ${resp.code}")
                    }
                }
            }.onFailure { err ->
                Log.w(TAG, "Push dispatch skipped: ${err.localizedMessage}")
            }
        }
    }
}
