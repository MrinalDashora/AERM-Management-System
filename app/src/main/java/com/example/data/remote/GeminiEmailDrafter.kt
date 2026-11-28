package com.example.data.remote

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

data class DraftedEmail(
    val subject: String,
    val body: String,
    val generatedByAi: Boolean,
    val aiNotice: String? = null
)

class GeminiEmailDrafter {
    private val emailSchema = Schema.obj(
        properties = mapOf(
            "subject" to Schema.string(description = "Professional, concise email subject line."),
            "body" to Schema.string(description = "Complete, cleanly formatted plain-text email with greeting, key details, action items, and closing.")
        )
    )

    private val liteEmailModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = emailSchema
            }
        )
    }

    private val flashEmailModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = emailSchema
            }
        )
    }

    private val liteTextModel by lazy {
        Firebase.ai.generativeModel(modelName = "gemini-3.5-flash-lite")
    }

    private val flashTextModel by lazy {
        Firebase.ai.generativeModel(modelName = "gemini-3.8-flash")
    }

    private val polishCache = LinkedHashMap<String, String>(24, 0.75f, true)

    suspend fun draftSlotInviteEmail(
        workspaceName: String,
        recipientEmail: String,
        memberIdDisplay: String,
        designation: String,
        teamName: String,
        roleLabel: String,
        appLink: String
    ): Result<DraftedEmail> = runDraft(
        prompt = """
            Write a crisp, welcoming official AERM onboarding invitation email to a newly provisioned team member.
            Details (must appear verbatim in the email body):
            - Assigned Email: $recipientEmail
            - AERM ID: $memberIdDisplay
            - Designation: $designation
            - Team: $teamName
            - Role: $roleLabel
            - Division: $workspaceName
            - App Link: $appLink
            Instructions for the recipient:
            1. Open the App Link above to launch/download AMS (powered by AERM).
            2. Sign in with Google using $recipientEmail.
            3. Enter your Email and AERM ID ($memberIdDisplay) — the app will verify your Designation ($designation), let you complete your profile details, and set your password.
            Keep the tone executive, welcoming, and clear.
        """.trimIndent()
    )

    suspend fun draftWelcomeEmail(
        workspaceName: String,
        memberName: String,
        memberIdDisplay: String,
        email: String,
        teamName: String,
        designation: String,
        appLink: String
    ): Result<DraftedEmail> = runDraft(
        prompt = """
            Write a warm, professional welcome email for an organization member who just activated their account in $workspaceName.
            Details:
            - Full Name: $memberName
            - AERM ID: $memberIdDisplay
            - Login Email: $email
            - Team: $teamName
            - Designation: $designation
            - App Link: $appLink
            Include:
            1. A clear thank-you for joining $workspaceName.
            2. Summary of their active AERM ID, Team, and Designation.
            3. Note that they can sign in anytime using their Email & Password, or quickly via Login with ID, and stay signed in seamlessly.
            Keep the tone crisp, executive, and helpful.
        """.trimIndent()
    )

    suspend fun draftTaskAssignmentEmail(
        workspaceName: String,
        teamName: String,
        taskTitle: String,
        taskDescription: String,
        deadlineFormatted: String,
        requiredHours: Long,
        assignedByName: String,
        checkpoints: List<String>
    ): Result<DraftedEmail> = runDraft(
        prompt = """
            Write a professional task assignment notification email for members of $teamName in $workspaceName.
            Details:
            - Task Title: $taskTitle
            - Description: $taskDescription
            - Assigned Team: $teamName
            - Deadline: $deadlineFormatted
            - Estimated Effort: $requiredHours hours
            - Assigned By: $assignedByName
            - Checkpoints: ${checkpoints.joinToString(", ")}
            Include a suitable subject line, professional greeting, clear task summary, deadline/effort details, checkpoint checklist expectations, and professional closing.
        """.trimIndent()
    )

    suspend fun draftMeetingInviteEmail(
        workspaceName: String,
        subjectTitle: String,
        description: String,
        platformLabel: String,
        meetingLink: String,
        dateTimeFormatted: String,
        organizerName: String,
        participatingTeamsLabel: String
    ): Result<DraftedEmail> = runDraft(
        prompt = """
            Write a professional meeting invitation email for $workspaceName.
            Details:
            - Meeting Subject: $subjectTitle
            - Description: ${description.ifBlank { "Team alignment session" }}
            - Platform: $platformLabel
            - Meeting Link: $meetingLink
            - Date & Time: $dateTimeFormatted
            - Organizer: $organizerName
            - Participating Team(s): $participatingTeamsLabel
            Include all logistics clearly so recipients can join with one click.
        """.trimIndent()
    )

    suspend fun draftOtpEmail(
        workspaceName: String,
        otpCode: String,
        purposeLabel: String
    ): Result<DraftedEmail> = runDraft(
        prompt = """
            Write a concise security verification email for $workspaceName ($purposeLabel).
            Include the 6-digit verification code clearly: $otpCode
            State that the code expires in 10 minutes and should never be shared with anyone.
        """.trimIndent()
    )

    suspend fun draftPasswordResetConfirmationEmail(
        workspaceName: String,
        memberName: String
    ): Result<DraftedEmail> = runDraft(
        prompt = """
            Write a concise security confirmation email notifying $memberName that their $workspaceName password has been successfully updated and synchronized across the database. Advise contacting the Owner or Tech Member immediately if they did not authorize this change.
        """.trimIndent()
    )

    suspend fun polishContentWithGemini(
        kind: String,
        titleHint: String,
        draftText: String
    ): Result<String> {
        val cacheKey = "${kind.trim()}|${titleHint.trim()}|${draftText.trim()}"
        synchronized(polishCache) {
            polishCache[cacheKey]?.let { return Result.success(it) }
        }
        val prompt = """
            You are an assistant inside AERM Workspace. Rewrite and polish the following $kind to be clear, concise, professional, and actionable. Return ONLY the polished plain text (no markdown headers, no bullet asterisks if unnecessary, max 450 characters).
            Context / Title: ${titleHint.ifBlank { "AERM Team Update" }}
            Draft input: ${draftText.ifBlank { titleHint.ifBlank { "Provide an executive update." } }}
        """.trimIndent()

        ensureFreshFirebaseTokens(forceRefresh = false)
        var lastError: Exception? = null
        val modelsToTry = listOf(
            "gemini-3.5-flash-lite" to liteTextModel,
            "gemini-3.8-flash" to flashTextModel
        )
        for ((modelName, candidate) in modelsToTry) {
            var attemptedForceRefresh = false
            while (true) {
                try {
                    val response = withTimeout(55_000L) {
                        candidate.generateContent(prompt)
                    }
                    val text = response.text?.trim()
                        ?: throw IllegalStateException("Gemini returned an empty response.")
                    synchronized(polishCache) {
                        if (polishCache.size >= 30) {
                            val oldest = polishCache.entries.firstOrNull()?.key
                            if (oldest != null) polishCache.remove(oldest)
                        }
                        polishCache[cacheKey] = text
                    }
                    return Result.success(text)
                } catch (e: TimeoutCancellationException) {
                    Log.e(TAG, "Gemini polish timed out on $modelName", e)
                    lastError = IllegalStateException("Gemini AI timed out. Check connection and try again.")
                    break
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Gemini polish failed on $modelName (forceRefreshed=$attemptedForceRefresh)", e)
                    if (!attemptedForceRefresh && isTokenExpiredOrAuthError(e)) {
                        attemptedForceRefresh = true
                        ensureFreshFirebaseTokens(forceRefresh = true)
                        continue
                    }
                    lastError = e
                    if (!isQuotaOrRetryableError(e)) {
                        return Result.failure(formatFriendlyAiError(lastError))
                    }
                    break
                }
            }
        }
        return Result.failure(formatFriendlyAiError(lastError))
    }

    private suspend fun runDraft(prompt: String): Result<DraftedEmail> {
        ensureFreshFirebaseTokens(forceRefresh = false)
        var lastError: Exception? = null
        val modelsToTry = listOf(
            "gemini-3.5-flash-lite" to liteEmailModel,
            "gemini-3.8-flash" to flashEmailModel
        )
        for ((modelName, candidate) in modelsToTry) {
            var attemptedForceRefresh = false
            while (true) {
                try {
                    val response = withTimeout(55_000L) {
                        candidate.generateContent(prompt)
                    }
                    val rawJson = response.text ?: throw IllegalStateException("Gemini returned an empty response.")
                    val json = JSONObject(rawJson)
                    val subject = json.getString("subject").trim()
                    val body = json.getString("body").trim()
                    return Result.success(DraftedEmail(subject = subject, body = body, generatedByAi = true))
                } catch (e: TimeoutCancellationException) {
                    Log.e(TAG, "Gemini email drafting timed out on $modelName", e)
                    lastError = IllegalStateException("Gemini email generation timed out.")
                    break
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Gemini email drafting failed on $modelName (forceRefreshed=$attemptedForceRefresh)", e)
                    if (!attemptedForceRefresh && isTokenExpiredOrAuthError(e)) {
                        attemptedForceRefresh = true
                        ensureFreshFirebaseTokens(forceRefresh = true)
                        continue
                    }
                    lastError = e
                    if (!isQuotaOrRetryableError(e)) {
                        return Result.failure(formatFriendlyAiError(lastError))
                    }
                    break
                }
            }
        }
        return Result.failure(formatFriendlyAiError(lastError))
    }

    private suspend fun ensureFreshFirebaseTokens(forceRefresh: Boolean) {
        withTimeoutOrNull(8_000L) {
            runCatching {
                Firebase.auth.currentUser?.getIdToken(forceRefresh)?.await()
            }.onFailure { err ->
                Log.w(TAG, "Auth ID token refresh warning (force=$forceRefresh): ${err.message}")
            }
        }
        withTimeoutOrNull(8_000L) {
            runCatching {
                val appCheck = FirebaseAppCheck.getInstance()
                appCheck.setTokenAutoRefreshEnabled(true)
                appCheck.getAppCheckToken(forceRefresh).await()
            }.onFailure { err ->
                Log.w(TAG, "App Check token refresh warning (force=$forceRefresh): ${err.message}")
            }
        }
    }

    private fun isTokenExpiredOrAuthError(e: Exception): Boolean {
        val msg = (e.localizedMessage ?: e.message ?: "").lowercase()
        val causeMsg = (e.cause?.localizedMessage ?: e.cause?.message ?: "").lowercase()
        val combined = "$msg $causeMsg"
        return combined.contains("token") ||
            combined.contains("expired") ||
            combined.contains("unauthenticated") ||
            combined.contains("app check") ||
            combined.contains("appcheck") ||
            combined.contains("401") ||
            combined.contains("403") ||
            combined.contains("credential") ||
            combined.contains("recaptcha") ||
            combined.contains("permission_denied")
    }

    private fun isQuotaOrRetryableError(e: Exception): Boolean {
        val msg = (e.localizedMessage ?: e.message ?: "").lowercase()
        return msg.contains("quota") ||
            msg.contains("limit") ||
            msg.contains("429") ||
            msg.contains("resource_exhausted") ||
            msg.contains("credit") ||
            msg.contains("overloaded") ||
            msg.contains("unavailable") ||
            msg.contains("not found") ||
            isTokenExpiredOrAuthError(e)
    }

    private fun formatFriendlyAiError(e: Exception?): Exception {
        val raw = e?.localizedMessage ?: e?.message ?: "Gemini AI could not process the request right now."
        val lower = raw.lowercase()
        return when {
            lower.contains("quota") || lower.contains("limit") || lower.contains("429") ||
                lower.contains("resource_exhausted") || lower.contains("credit") -> {
                IllegalStateException(
                    "Firebase AI free-tier quota reached. Wait a moment for quota reset, or link a Blaze billing account in Firebase Console for higher Gemini AI limits."
                )
            }
            lower.contains("token") || lower.contains("expired") || lower.contains("unauthenticated") ||
                lower.contains("app check") || lower.contains("appcheck") || lower.contains("recaptcha") -> {
                IllegalStateException(
                    "Session security token expired and automatic refresh failed. Check your internet connection or sign out and sign back in, then try Gemini AI again."
                )
            }
            else -> e ?: IllegalStateException(raw)
        }
    }

    private companion object {
        const val TAG = "GeminiEmailDrafter"
    }
}
