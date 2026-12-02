package com.example.data.remote

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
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

sealed interface SmtpDeliveryResult {
    data object Sent : SmtpDeliveryResult
    data class Unconfigured(val reason: String) : SmtpDeliveryResult
    data class Failed(val error: String) : SmtpDeliveryResult
}

/**
 * Secure server-delegated email client.
 * Never holds or reads SMTP credentials inside the Android APK — all outbound mail is sent
 * through the authenticated backend endpoint (/api/send-email) using the caller's Firebase ID token.
 */
class SmtpMailer(
    private val apiBaseUrlProvider: () -> String = { DEFAULT_BACKEND_BASE_URL }
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    fun isConfigured(): Boolean = resolveEndpointUrl().startsWith("https://")

    fun configuredSenderEmail(): String = "AERM Server Mailer"

    private fun resolveEndpointUrl(): String {
        val raw = apiBaseUrlProvider().trim().trimEnd('/').ifBlank { DEFAULT_BACKEND_BASE_URL }
        if (!raw.startsWith("https://")) return ""
        val base = raw
            .removeSuffix("/api/send-push")
            .removeSuffix("/api/send-email")
            .trimEnd('/')
        return "$base/api/send-email"
    }

    suspend fun sendEmail(
        recipients: List<String>,
        subject: String,
        body: String
    ): SmtpDeliveryResult = withContext(Dispatchers.IO) {
        val endpoint = resolveEndpointUrl()
        if (endpoint.isBlank()) {
            return@withContext SmtpDeliveryResult.Unconfigured(
                "Backend email server URL is not configured."
            )
        }
        val cleanRecipients = recipients
            .map { it.trim().lowercase() }
            .filter { it.contains("@") && !it.contains("\r") && !it.contains("\n") }
            .distinct()
            .take(100)
        if (cleanRecipients.isEmpty()) {
            return@withContext SmtpDeliveryResult.Failed("No valid recipient email addresses.")
        }

        val idToken = runCatching {
            Firebase.auth.currentUser?.getIdToken(false)?.await()?.token.orEmpty()
        }.getOrDefault("")
        if (idToken.isBlank()) {
            return@withContext SmtpDeliveryResult.Failed("Sign in required before dispatching email.")
        }

        val payload = JSONObject().apply {
            put("recipients", JSONArray(cleanRecipients))
            put("subject", subject.replace("\r", " ").replace("\n", " ").trim().take(180))
            put("body", body.trim().take(8000))
        }

        try {
            val request = Request.Builder()
                .url(endpoint)
                .addHeader("Authorization", "Bearer $idToken")
                .addHeader("Content-Type", "application/json")
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()

            httpClient.newCall(request).execute().use { resp ->
                val respText = resp.body?.string().orEmpty()
                when {
                    resp.isSuccessful -> SmtpDeliveryResult.Sent
                    resp.code == 503 -> SmtpDeliveryResult.Unconfigured(
                        "Server SMTP credentials are not yet configured on the Vercel backend (SMTP_EMAIL & SMTP_APP_PASSWORD)."
                    )
                    else -> {
                        val errMsg = runCatching { JSONObject(respText).optString("error") }
                            .getOrNull()
                            ?.takeIf { it.isNotBlank() }
                            ?: "Email server responded HTTP ${resp.code}"
                        SmtpDeliveryResult.Failed(errMsg)
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Server email delivery failed", e)
            SmtpDeliveryResult.Failed(e.localizedMessage ?: "Email service connection error")
        }
    }

    private companion object {
        const val TAG = "SmtpMailer"
        const val DEFAULT_BACKEND_BASE_URL = "https://aerm-management-system-ten.vercel.app"
    }
}
