package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.core.AermBackupManager
import com.example.core.BackupExportResult
import com.example.core.BackupRestoreReport
import com.example.core.CryptoUtils
import com.example.data.model.AttendanceRecord
import com.example.data.model.AttendanceStatus
import com.example.data.model.DepartmentInfo
import com.example.data.model.EmailOutboxRecord
import com.example.data.model.FeedAttachment
import com.example.data.model.FeedPost
import com.example.data.model.LeaveRequest
import com.example.data.model.LeaveRequestStatus
import com.example.data.model.MeetingPlatform
import com.example.data.model.MeetingRequest
import com.example.data.model.MemberJoinRequest
import com.example.data.model.MemberPrivatePii
import com.example.data.model.MemberRole
import com.example.data.model.MemberSlot
import com.example.data.model.OtpChallenge
import com.example.data.model.SystemConfig
import com.example.data.model.TaskStatus
import com.example.data.model.UserAccount
import com.example.data.model.WorkspaceAnnouncement
import com.example.data.model.WorkspaceId
import com.example.data.model.WorkspaceMeeting
import com.example.data.model.WorkspaceMembership
import com.example.data.model.WorkspaceMeta
import com.example.data.model.WorkspaceNotification
import com.example.data.model.WorkspaceTask
import com.example.data.remote.AermPushClient
import com.example.data.remote.OperationType
import com.example.data.remote.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class AermRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    companion object {
        const val DESIGNATED_OWNER_EMAIL = "tanujkumar2405@gmail.com"

        private val REQUIRED_USER_KEYS = setOf(
            "uid", "email", "displayName", "isGlobalOwner", "passcodeHash",
            "passcodeSalt", "passcodeVersion", "activeWorkspaceId", "createdAt", "updatedAt"
        )
        private val CANONICAL_USER_KEYS = REQUIRED_USER_KEYS + setOf("photoBase64")

        private val REQUIRED_MEMBERSHIP_KEYS = setOf(
            "uid", "workspaceId", "memberIdDisplay", "memberIdNormalized", "teamId", "teamName",
            "role", "isTechMember", "designation", "displayName", "email", "allowedViewerUids",
            "createdAt", "updatedAt"
        )
        private val CANONICAL_MEMBERSHIP_KEYS = REQUIRED_MEMBERSHIP_KEYS + setOf("teamIds", "teamNames", "teamRoles", "photoBase64")

        private val CANONICAL_PII_KEYS = setOf(
            "uid", "workspaceId", "fullName", "email", "phoneNumber", "aadhaarNumber",
            "dateOfBirth", "designation", "teamName", "createdAt", "updatedAt"
        )
    }

    @Volatile
    private var cachedOwnerUid: String = ""
    @Volatile
    private var cachedPushApiBaseUrl: String = ""
    @Volatile
    private var cachedSysConfigAtMs: Long = 0L

    private suspend fun resolveOwnerAndPushConfig(forceRefresh: Boolean = false): Pair<String, String> {
        val now = System.currentTimeMillis()
        if (!forceRefresh && cachedSysConfigAtMs > 0L && (now - cachedSysConfigAtMs) < 60_000L) {
            return cachedOwnerUid to cachedPushApiBaseUrl
        }
        return runCatching {
            val snap = db.collection("systemConfig").document("global").get().await()
            val ownerUid = snap.getString("ownerUid")?.trim().orEmpty()
            val pushUrl = snap.getString("pushApiBaseUrl")?.trim().orEmpty()
            cachedOwnerUid = ownerUid
            cachedPushApiBaseUrl = pushUrl
            cachedSysConfigAtMs = now
            ownerUid to pushUrl
        }.getOrElse {
            cachedOwnerUid to cachedPushApiBaseUrl
        }
    }

    private suspend fun dispatchInstantPush(
        recipientUids: List<String>,
        title: String,
        body: String,
        type: String,
        referenceId: String,
        notificationId: String = ""
    ) {
        val (_, pushUrl) = resolveOwnerAndPushConfig()
        if (pushUrl.isBlank() || recipientUids.isEmpty()) return
        AermPushClient.dispatchPush(
            auth = auth,
            pushApiBaseUrl = pushUrl,
            recipientUids = recipientUids,
            title = title,
            body = body,
            type = type,
            referenceId = referenceId,
            notificationId = notificationId
        )
    }

    /**
     * Owner-exclusive live activity audit alert: notifies ONLY the Organization Owner whenever
     * any member or admin performs workspace/member/team/status/profile/checkpoint activity,
     * always naming the exact person who performed the action.
     */
    private suspend fun notifyOwnerOfActivity(
        workspaceId: String,
        actorUid: String,
        title: String,
        body: String,
        teamId: String = "executive",
        referenceId: String = "",
        dedupeKey: String = ""
    ) {
        val (ownerUid, _) = resolveOwnerAndPushConfig()
        if (ownerUid.isBlank() || ownerUid == actorUid) return
        val safeTitle = title.trim().ifBlank { "Workspace Activity" }.take(140)
        val safeBody = body.trim().ifBlank { safeTitle }.take(600)
        val safeTeamId = teamId.trim().ifBlank { "executive" }.take(60)
        val safeRef = referenceId.trim().take(128)
        val notifId = (dedupeKey.takeIf { it.isNotBlank() } ?: "owner_act_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}").take(128)
        runCatching {
            db.collection("workspaces").document(workspaceId)
                .collection("notifications").document(notifId)
                .set(
                    mapOf(
                        "workspaceId" to workspaceId,
                        "recipientUid" to ownerUid,
                        "senderUid" to actorUid,
                        "teamId" to safeTeamId,
                        "type" to "system",
                        "title" to safeTitle,
                        "body" to safeBody,
                        "referenceId" to safeRef,
                        "isRead" to false,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            dispatchInstantPush(
                recipientUids = listOf(ownerUid),
                title = safeTitle,
                body = safeBody,
                type = "owner_audit",
                referenceId = safeRef,
                notificationId = notifId
            )
        }
    }

    private fun docNeedsCanonicalHeal(
        snap: DocumentSnapshot,
        requiredKeys: Set<String>,
        allowedKeys: Set<String>
    ): Boolean {
        val data = snap.data ?: return true
        if (!data.keys.containsAll(requiredKeys)) return true
        if (data.keys.any { it !in allowedKeys }) return true
        if (snap.getTimestamp("createdAt") == null) return true
        return false
    }

    private fun buildCanonicalUserPayload(
        uid: String,
        existingSnap: DocumentSnapshot?,
        fallbackEmail: String,
        displayNameOverride: String? = null,
        photoBase64Override: String? = null,
        passcodeHashOverride: String? = null,
        passcodeSaltOverride: String? = null,
        passcodeVersionOverride: Long? = null,
        forceGlobalOwner: Boolean? = null,
        overrideEmail: String? = null
    ): Map<String, Any> {
        val existingEmail = existingSnap?.getString("email")?.trim().orEmpty()
        val resolvedEmail = when {
            !overrideEmail.isNullOrBlank() && overrideEmail.trim().length >= 3 -> overrideEmail.trim()
            existingEmail.length >= 3 -> existingEmail
            fallbackEmail.trim().length >= 3 -> fallbackEmail.trim()
            else -> "member@aerm.local"
        }.take(120)

        val fallbackName = resolvedEmail.substringBefore("@").ifBlank { "AERM Member" }
        val resolvedName = (displayNameOverride?.trim()?.takeIf { it.isNotBlank() }
            ?: existingSnap?.getString("displayName")?.trim()?.takeIf { it.isNotBlank() }
            ?: fallbackName).take(100)

        val resolvedOwner = forceGlobalOwner ?: (existingSnap?.getBoolean("isGlobalOwner") ?: false)
        val resolvedHash = (passcodeHashOverride ?: existingSnap?.getString("passcodeHash").orEmpty()).take(256)
        val resolvedSalt = (passcodeSaltOverride ?: existingSnap?.getString("passcodeSalt").orEmpty()).take(128)
        val rawVersion = passcodeVersionOverride ?: (existingSnap?.getLong("passcodeVersion") ?: 1L)
        val resolvedVersion = rawVersion.coerceAtLeast(1L)
        val resolvedCreatedAt: Any = existingSnap?.getTimestamp("createdAt") ?: FieldValue.serverTimestamp()

        val payload = mutableMapOf<String, Any>(
            "uid" to uid,
            "email" to resolvedEmail,
            "displayName" to resolvedName,
            "isGlobalOwner" to resolvedOwner,
            "passcodeHash" to resolvedHash,
            "passcodeSalt" to resolvedSalt,
            "passcodeVersion" to resolvedVersion,
            "activeWorkspaceId" to WorkspaceId.AERM_MAIN.id,
            "createdAt" to resolvedCreatedAt,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        val resolvedPhoto = photoBase64Override ?: existingSnap?.getString("photoBase64")
        if (resolvedPhoto != null) {
            payload["photoBase64"] = resolvedPhoto.take(255_000)
        }
        return payload
    }

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        Firebase.auth
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    private fun handleCatch(error: Throwable, op: OperationType, path: String, expectedUid: String? = null) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && (expectedUid == null || auth.currentUser?.uid == expectedUid)) {
            handleFirestoreError(exceptionToLog, op, path, auth)
        }
    }

    private fun currentAuthEmail(fallback: String? = null): String {
        return auth.currentUser?.email?.takeIf { it.isNotBlank() }
            ?: auth.currentUser?.providerData?.firstNotNullOfOrNull { it.email?.takeIf(String::isNotBlank) }
            ?: fallback?.takeIf { it.isNotBlank() }
            ?: ""
    }

    private fun isOwnerIdentity(
        uid: String,
        configOwnerUid: String,
        membershipRole: String?,
        email: String?
    ): Boolean {
        return (uid.isNotBlank() && uid == configOwnerUid) ||
            membershipRole == MemberRole.OWNER.key ||
            email.orEmpty().trim().equals(DESIGNATED_OWNER_EMAIL, ignoreCase = true)
    }

    // -------------------------------------------------------------------------
    // System Config & Maintenance Mode
    // -------------------------------------------------------------------------
    fun observeSystemConfig(): Flow<SystemConfig?> = flow {
        val uid = requireUserId()
        val docRef = db.collection("systemConfig").document("global")
        emitAll(
            docRef.snapshots()
                .map { it.toObject(SystemConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { e ->
                    handleCatch(e, OperationType.GET, docRef.path, uid)
                    throw e
                }
        )
    }

    suspend fun getSystemConfig(): Result<SystemConfig?> {
        val path = "systemConfig/global"
        return try {
            requireUserId()
            val snap = db.document(path).get().await()
            Result.success(snap.toObject(SystemConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path, auth)
            Result.failure(e)
        }
    }

    suspend fun bootstrapAsOwner(
        email: String,
        displayName: String,
        initialPasscode: String,
        ownerMemberId: String = "AERM-OWN01"
    ): Result<Unit> {
        val uid = requireUserId()
        return try {
            val cleanEmail = email.trim().lowercase(java.util.Locale.ROOT).take(120)
            if (cleanEmail != DESIGNATED_OWNER_EMAIL) {
                return Result.failure(
                    IllegalStateException("Only $DESIGNATED_OWNER_EMAIL is authorized as Organization Owner.")
                )
            }
            val cleanDisplayName = displayName.trim().ifBlank { "Organization Owner" }.take(100)
            val cleanDisplayId = ownerMemberId.trim().take(40)
            val normalizedId = CryptoUtils.normalizeMemberId(cleanDisplayId)
            val salt = CryptoUtils.generateSaltHex()
            val hash = CryptoUtils.sha256WithSalt(initialPasscode, salt)
            val configRef = db.collection("systemConfig").document("global")
            val existingConfigSnap = configRef.get().await()
            if (!existingConfigSnap.exists()) {
                configRef.set(
                    mapOf(
                        "ownerUid" to uid,
                        "ownerEmail" to cleanEmail,
                        "maintenanceMode" to false,
                        "maintenanceMessage" to "",
                        "techMemberUids" to listOf(uid),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                val existingOwnerUid = existingConfigSnap.getString("ownerUid").orEmpty()
                val currentTech = (existingConfigSnap.get("techMemberUids") as? List<*>)
                    ?.filterIsInstance<String>()
                    .orEmpty()
                if (existingOwnerUid != uid || !currentTech.contains(uid)) {
                    configRef.update(
                        mapOf(
                            "ownerUid" to uid,
                            "ownerEmail" to cleanEmail,
                            "techMemberUids" to (listOf(uid) + currentTech).distinct().take(10),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }

            val userRef = db.collection("users").document(uid)
            val existingUserSnap = userRef.get().await()

            val batch = db.batch()
            val currentVersion = (existingUserSnap.getLong("passcodeVersion") ?: 0L).coerceAtLeast(0L)
            val ownerUserPayload = buildCanonicalUserPayload(
                uid = uid,
                existingSnap = existingUserSnap.takeIf { it.exists() },
                fallbackEmail = cleanEmail,
                displayNameOverride = cleanDisplayName,
                passcodeHashOverride = hash,
                passcodeSaltOverride = salt,
                passcodeVersionOverride = (currentVersion + 1L).coerceAtLeast(1L),
                forceGlobalOwner = true,
                overrideEmail = cleanEmail
            )
            batch.set(userRef, ownerUserPayload)

            val wsRef = db.collection("workspaces").document(WorkspaceId.AERM_MAIN.id)
            val wsSnap = wsRef.get().await()
            if (!wsSnap.exists()) {
                batch.set(
                    wsRef,
                    mapOf(
                        "workspaceId" to WorkspaceId.AERM_MAIN.id,
                        "name" to WorkspaceId.AERM_MAIN.displayName,
                        "teamIds" to emptyList<String>(),
                        "teamNames" to emptyList<String>(),
                        "adminUids" to listOf(uid),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else {
                val existingAdmins = (wsSnap.get("adminUids") as? List<*>)
                    ?.filterIsInstance<String>()
                    .orEmpty()
                batch.update(
                    wsRef,
                    mapOf(
                        "adminUids" to (listOf(uid) + existingAdmins).distinct().take(50),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            val memberRef = wsRef.collection("memberships").document(uid)
            val memberSnap = memberRef.get().await()
            val existingTeamIds = (memberSnap.get("teamIds") as? List<*>)?.filterIsInstance<String>().orEmpty()
            val existingTeamNames = (memberSnap.get("teamNames") as? List<*>)?.filterIsInstance<String>().orEmpty()
            val existingViewers = (memberSnap.get("allowedViewerUids") as? List<*>)?.filterIsInstance<String>().orEmpty()
            val ownerMemberPayload = mutableMapOf<String, Any>(
                "uid" to uid,
                "workspaceId" to WorkspaceId.AERM_MAIN.id,
                "memberIdDisplay" to cleanDisplayId,
                "memberIdNormalized" to normalizedId,
                "teamId" to (memberSnap.getString("teamId")?.takeIf { it.isNotBlank() } ?: "executive"),
                "teamName" to (memberSnap.getString("teamName")?.takeIf { it.isNotBlank() } ?: "Organization"),
                "teamIds" to existingTeamIds.take(10),
                "teamNames" to existingTeamNames.take(existingTeamIds.take(10).size),
                "role" to MemberRole.OWNER.key,
                "isTechMember" to true,
                "designation" to (memberSnap.getString("designation")?.takeIf { it.isNotBlank() } ?: "Founder & Owner"),
                "displayName" to (memberSnap.getString("displayName")?.takeIf { it.isNotBlank() } ?: cleanDisplayName),
                "email" to cleanEmail,
                "allowedViewerUids" to (listOf(uid) + existingViewers).distinct().take(200),
                "createdAt" to (memberSnap.getTimestamp("createdAt") ?: FieldValue.serverTimestamp()),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            memberSnap.getString("photoBase64")?.let { ownerMemberPayload["photoBase64"] = it }
            batch.set(memberRef, ownerMemberPayload)

            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "systemConfig/global", auth)
            Result.failure(e)
        }
    }

    suspend fun toggleMaintenanceMode(enabled: Boolean, message: String): Result<Unit> {
        val path = "systemConfig/global"
        return try {
            val callerUid = requireUserId()
            val sysSnap = db.document(path).get().await()
            val ownerUid = sysSnap.getString("ownerUid").orEmpty()
            val callerMembership = db.collection("workspaces")
                .document(WorkspaceId.AERM_MAIN.id)
                .collection("memberships")
                .document(callerUid)
                .get().await()
                .toObject(WorkspaceMembership::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            val callerEmail = currentAuthEmail(callerMembership?.email)
            val isOwner = isOwnerIdentity(callerUid, ownerUid, callerMembership?.role, callerEmail)
            val listedInTechUids = (sysSnap.get("techMemberUids") as? List<*>)
                ?.any { it?.toString() == callerUid } == true
            val isTechPersonnel = listedInTechUids || callerMembership?.isTechTeamMember() == true
            if (!isOwner && !isTechPersonnel) {
                return Result.failure(
                    IllegalStateException("Access denied: Only Tech Team members (and Owner) can toggle Maintenance Mode.")
                )
            }
            db.document(path).update(
                mapOf(
                    "maintenanceMode" to enabled,
                    "maintenanceMessage" to message.trim(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path, auth)
            Result.failure(e)
        }
    }

    suspend fun updateOtaConfig(
        otaManifestUrl: String,
        latestVersionName: String,
        latestVersionCode: Long,
        minSupportedVersionCode: Long,
        mandatoryUpdate: Boolean,
        releaseNotes: String,
        apkDownloadUrl: String,
        apkSha256: String
    ): Result<Unit> {
        val path = "systemConfig/global"
        return try {
            val callerUid = requireUserId()
            val sysSnap = db.document(path).get().await()
            val ownerUid = sysSnap.getString("ownerUid").orEmpty()
            val callerMembership = db.collection("workspaces")
                .document(WorkspaceId.AERM_MAIN.id)
                .collection("memberships")
                .document(callerUid)
                .get().await()
                .toObject(WorkspaceMembership::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            val callerEmail = currentAuthEmail(callerMembership?.email)
            val isOwner = isOwnerIdentity(callerUid, ownerUid, callerMembership?.role, callerEmail)
            val canPublishOta = isOwner || callerMembership?.isAdminOrOwner() == true
            if (!canPublishOta) {
                return Result.failure(
                    IllegalStateException("Access denied: Only the Organization Owner and Admins can manage OTA app updates.")
                )
            }
            db.document(path).update(
                mapOf(
                    "otaManifestUrl" to otaManifestUrl.trim().take(500),
                    "latestVersionName" to latestVersionName.trim().take(40),
                    "latestVersionCode" to latestVersionCode.coerceIn(0L, 1_000_000L),
                    "minSupportedVersionCode" to minSupportedVersionCode.coerceIn(0L, 1_000_000L),
                    "mandatoryUpdate" to mandatoryUpdate,
                    "releaseNotes" to releaseNotes.trim().take(2000),
                    "apkDownloadUrl" to apkDownloadUrl.trim().take(500),
                    "apkSha256" to apkSha256.trim().take(128),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path, auth)
            Result.failure(e)
        }
    }

    suspend fun updatePushApiBaseUrl(pushApiBaseUrl: String): Result<Unit> {
        val path = "systemConfig/global"
        return try {
            val callerUid = requireUserId()
            val sysSnap = db.document(path).get().await()
            val ownerUid = sysSnap.getString("ownerUid").orEmpty()
            val callerMembership = db.collection("workspaces")
                .document(WorkspaceId.AERM_MAIN.id)
                .collection("memberships")
                .document(callerUid)
                .get().await()
                .toObject(WorkspaceMembership::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            val callerEmail = currentAuthEmail(callerMembership?.email)
            val isOwner = isOwnerIdentity(callerUid, ownerUid, callerMembership?.role, callerEmail)
            if (!isOwner && callerMembership?.isAdminOrOwner() != true) {
                return Result.failure(
                    IllegalStateException("Access denied: Only Owner and Admins can configure the Push API / Web App URL.")
                )
            }
            val cleanUrl = pushApiBaseUrl.trim().trimEnd('/').take(500)
            require(cleanUrl.isEmpty() || cleanUrl.startsWith("https://")) {
                "Push API URL must start with https://"
            }
            db.document(path).update(
                mapOf(
                    "pushApiBaseUrl" to cleanUrl,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            cachedPushApiBaseUrl = cleanUrl
            cachedSysConfigAtMs = System.currentTimeMillis()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path, auth)
            Result.failure(e)
        }
    }

    suspend fun broadcastAppUpdateNotifications(
        workspaceId: String,
        recipientUids: List<String>,
        versionLabel: String,
        apkDownloadUrl: String,
        versionCode: Long = 0L
    ): Result<Int> {
        val senderUid = requireUserId()
        val (ownerUid, _) = resolveOwnerAndPushConfig()
        val cleanTargets = (recipientUids + listOfNotNull(ownerUid.takeIf { it.isNotBlank() }))
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
        if (cleanTargets.isEmpty()) return Result.success(0)
        return try {
            val col = db.collection("workspaces").document(workspaceId).collection("notifications")
            val title = "App Update Available ($versionLabel)".take(140)
            val body = "Please update AERM AMS to $versionLabel. Download link: ${apkDownloadUrl.trim()}".take(600)
            val otaRefId = if (versionCode > 0L) {
                "ota_code_${versionCode}_$versionLabel".take(128)
            } else {
                "ota_$versionLabel".take(128)
            }
            var sent = 0
            cleanTargets.forEach { targetUid ->
                runCatching {
                    col.document().set(
                        mapOf(
                            "workspaceId" to workspaceId,
                            "recipientUid" to targetUid,
                            "senderUid" to senderUid,
                            "teamId" to "all",
                            "type" to "system",
                            "title" to title,
                            "body" to body,
                            "referenceId" to otaRefId,
                            "isRead" to false,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                    sent++
                }
            }
            dispatchInstantPush(
                recipientUids = cleanTargets,
                title = title,
                body = body,
                type = "system",
                referenceId = otaRefId
            )
            Result.success(sent)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "workspaces/$workspaceId/notifications", auth)
            Result.failure(e)
        }
    }

    // Owner is permanently locked to tanujkumar2405@gmail.com by security rules & policy.


    // -------------------------------------------------------------------------
    // User Account & Passcode Synchronization
    // -------------------------------------------------------------------------
    suspend fun getUserAccount(uid: String): Result<UserAccount?> {
        val path = "users/$uid"
        return try {
            requireUserId()
            val snap = db.document(path).get().await()
            Result.success(snap.toObject(UserAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path, auth)
            Result.failure(e)
        }
    }

    suspend fun ensureUserAccount(email: String, displayName: String): Result<UserAccount> {
        val uid = requireUserId()
        val path = "users/$uid"
        return try {
            val docRef = db.document(path)
            val snap = docRef.get().await()
            val existing = snap.toObject(UserAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            if (snap.exists()) {
                val badWorkspace = snap.getString("activeWorkspaceId") != WorkspaceId.AERM_MAIN.id
                val badVersion = (snap.getLong("passcodeVersion") ?: 0L) < 1L
                val badEmail = snap.getString("email").orEmpty().trim().length < 3
                val badName = snap.getString("displayName").orEmpty().trim().isBlank()
                val needsHeal = docNeedsCanonicalHeal(snap, REQUIRED_USER_KEYS, CANONICAL_USER_KEYS) ||
                    badWorkspace || badVersion || badEmail || badName
                if (needsHeal) {
                    val healedPayload = buildCanonicalUserPayload(
                        uid = uid,
                        existingSnap = snap,
                        fallbackEmail = email.trim().ifBlank { "member@aerm.local" },
                        displayNameOverride = snap.getString("displayName")?.takeIf { it.isNotBlank() }
                            ?: displayName.trim().takeIf { it.isNotBlank() }
                    )
                    runCatching {
                        docRef.set(healedPayload).await()
                    }
                    val refreshed = runCatching {
                        docRef.get().await().toObject(UserAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    }.getOrNull()
                    if (refreshed != null) {
                        return Result.success(refreshed)
                    }
                }
                if (existing != null) {
                    return Result.success(existing.copy(activeWorkspaceId = WorkspaceId.AERM_MAIN.id))
                }
            }
            val cleanEmail = email.trim().ifBlank { "member@aerm.local" }.take(120)
            val fallbackName = cleanEmail.substringBefore("@").ifBlank { "AERM Member" }
            val cleanDisplayName = displayName.trim().ifBlank { fallbackName }.take(100)
            val payload = buildCanonicalUserPayload(
                uid = uid,
                existingSnap = null,
                fallbackEmail = cleanEmail,
                displayNameOverride = cleanDisplayName,
                passcodeHashOverride = "",
                passcodeSaltOverride = "",
                passcodeVersionOverride = 1L,
                forceGlobalOwner = false
            )
            docRef.set(payload).await()
            val created = docRef.get().await().toObject(UserAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: UserAccount(uid = uid, email = cleanEmail, displayName = cleanDisplayName)
            Result.success(created)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path, auth)
            Result.failure(e)
        }
    }

    suspend fun verifyWorkspacePasscode(uid: String, candidatePasscode: String): Result<Boolean> {
        val path = "users/$uid"
        return try {
            requireUserId()
            val snap = db.document(path).get().await()
            val user = snap.toObject(UserAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: return Result.success(false)
            if (user.passcodeHash.isBlank()) {
                return Result.success(false)
            }
            val candidate = candidatePasscode.trim()
            Result.success(CryptoUtils.verifySecret(candidate, user.passcodeSalt, user.passcodeHash))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path, auth)
            Result.failure(e)
        }
    }

    /**
     * Atomically replaces passcodeHash, passcodeSalt, and increments passcodeVersion
     * so old passwords are immediately invalidated in Firestore.
     */
    suspend fun updateWorkspacePasscode(uid: String, newPasscode: String): Result<Unit> {
        val path = "users/$uid"
        return try {
            requireUserId()
            val newSalt = CryptoUtils.generateSaltHex()
            val newHash = CryptoUtils.sha256WithSalt(newPasscode.trim(), newSalt)
            db.runTransaction { tx ->
                val docRef = db.document(path)
                val snap = tx.get(docRef)
                val currentVersion = (snap.getLong("passcodeVersion") ?: 0L).coerceAtLeast(0L)
                val canonical = buildCanonicalUserPayload(
                    uid = uid,
                    existingSnap = snap.takeIf { it.exists() },
                    fallbackEmail = auth.currentUser?.email.orEmpty().ifBlank { "member@aerm.local" },
                    passcodeHashOverride = newHash,
                    passcodeSaltOverride = newSalt,
                    passcodeVersionOverride = (currentVersion + 1L).coerceAtLeast(1L)
                )
                tx.set(docRef, canonical)
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path, auth)
            Result.failure(e)
        }
    }

    suspend fun updateActiveWorkspacePreference(uid: String, workspaceId: String): Result<Unit> {
        val path = "users/$uid"
        return try {
            requireUserId()
            val docRef = db.document(path)
            val snap = docRef.get().await()
            if (snap.exists()) {
                val canonical = buildCanonicalUserPayload(
                    uid = uid,
                    existingSnap = snap,
                    fallbackEmail = auth.currentUser?.email.orEmpty().ifBlank { "member@aerm.local" }
                )
                docRef.set(canonical).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path, auth)
            Result.failure(e)
        }
    }

    suspend fun updateMyProfile(
        workspaceId: String,
        fullName: String,
        phoneNumber: String,
        aadhaarNumber: String,
        photoBase64: String?,
        designation: String? = null,
        dateOfBirth: String? = null
    ): Result<Unit> {
        val uid = requireUserId()
        val userPath = "users/$uid"
        val membershipPath = "workspaces/$workspaceId/memberships/$uid"
        val piiPath = "$membershipPath/private/pii"
        return try {
            val cleanName = fullName.trim().take(100)
            require(cleanName.isNotBlank()) { "Full name cannot be blank." }
            val cleanPhone = phoneNumber.filter { it.isDigit() }
            if (cleanPhone.isNotEmpty() && cleanPhone.length !in 6..10) {
                return Result.failure(IllegalArgumentException("Phone number must be 6–10 digits (or leave empty)."))
            }
            val cleanAadhaar = aadhaarNumber.filter { it.isDigit() }
            if (cleanAadhaar.length > 12) {
                return Result.failure(IllegalArgumentException("Aadhaar number cannot exceed 12 digits."))
            }
            if (photoBase64 != null && photoBase64.length > 255_000) {
                return Result.failure(IllegalArgumentException("Profile image is too large."))
            }

            val userRef = db.document(userPath)
            val userSnap = userRef.get().await()
            val memberRef = db.document(membershipPath)
            val memberSnap = memberRef.get().await()
            val memberObj = memberSnap.toObject(WorkspaceMembership::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            val piiRef = db.document(piiPath)
            val piiSnap = piiRef.get().await()
            val sysSnap = runCatching { db.collection("systemConfig").document("global").get().await() }.getOrNull()
            val configOwnerUid = sysSnap?.getString("ownerUid").orEmpty()
            val callerEmail = currentAuthEmail(memberObj?.email ?: userSnap.getString("email"))
            val canEditDesignation = isOwnerIdentity(uid, configOwnerUid, memberObj?.role, callerEmail) ||
                memberObj?.isAdminOrOwner() == true
            val updatedDesignation = if (canEditDesignation) {
                designation?.trim()?.takeIf { it.isNotBlank() }?.take(100)
            } else null

            val batch = db.batch()
            if (userSnap.exists()) {
                val canonicalUser = buildCanonicalUserPayload(
                    uid = uid,
                    existingSnap = userSnap,
                    fallbackEmail = memberObj?.email?.takeIf { it.length >= 3 }
                        ?: callerEmail.ifBlank { "member@aerm.local" },
                    displayNameOverride = cleanName,
                    photoBase64Override = photoBase64
                )
                batch.set(userRef, canonicalUser)
            }

            if (memberSnap.exists()) {
                if (docNeedsCanonicalHeal(memberSnap, REQUIRED_MEMBERSHIP_KEYS, CANONICAL_MEMBERSHIP_KEYS)) {
                    val mTeamIds = (memberSnap.get("teamIds") as? List<*>)?.filterIsInstance<String>().orEmpty()
                    val mTeamNames = (memberSnap.get("teamNames") as? List<*>)?.filterIsInstance<String>().orEmpty()
                    val mViewers = (memberSnap.get("allowedViewerUids") as? List<*>)?.filterIsInstance<String>().orEmpty()
                    val canonicalMember = mutableMapOf<String, Any>(
                        "uid" to uid,
                        "workspaceId" to workspaceId,
                        "memberIdDisplay" to (memberSnap.getString("memberIdDisplay").orEmpty()),
                        "memberIdNormalized" to (memberSnap.getString("memberIdNormalized").orEmpty()),
                        "teamId" to (memberSnap.getString("teamId").orEmpty().ifBlank { "executive" }),
                        "teamName" to (memberSnap.getString("teamName").orEmpty().ifBlank { "Organization" }),
                        "teamIds" to mTeamIds.take(10),
                        "teamNames" to mTeamNames.take(mTeamIds.take(10).size),
                        "role" to (memberSnap.getString("role").orEmpty().ifBlank { MemberRole.MEMBER.key }),
                        "isTechMember" to (memberSnap.getBoolean("isTechMember") ?: false),
                        "designation" to (updatedDesignation ?: memberSnap.getString("designation").orEmpty().ifBlank { "Member" }),
                        "displayName" to cleanName,
                        "email" to (memberSnap.getString("email").orEmpty().takeIf { it.length >= 3 }
                            ?: callerEmail.ifBlank { "member@aerm.local" }),
                        "allowedViewerUids" to (listOf(uid) + mViewers).distinct().take(200),
                        "createdAt" to (memberSnap.getTimestamp("createdAt") ?: FieldValue.serverTimestamp()),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    val existingTeamRoles = (memberSnap.get("teamRoles") as? Map<*, *>)
                        ?.entries
                        ?.mapNotNull { (k, v) ->
                            val ks = k as? String
                            val vs = v as? String
                            if (!ks.isNullOrBlank() && !vs.isNullOrBlank()) ks to vs else null
                        }?.toMap().orEmpty()
                    if (existingTeamRoles.isNotEmpty()) {
                        canonicalMember["teamRoles"] = existingTeamRoles
                    }
                    val resolvedPhoto = photoBase64 ?: memberSnap.getString("photoBase64")
                    if (resolvedPhoto != null) {
                        canonicalMember["photoBase64"] = resolvedPhoto
                    }
                    batch.set(memberRef, canonicalMember)
                } else {
                    val mMap = mutableMapOf<String, Any>(
                        "displayName" to cleanName,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    if (photoBase64 != null) {
                        mMap["photoBase64"] = photoBase64
                    }
                    if (updatedDesignation != null) {
                        mMap["designation"] = updatedDesignation
                    }
                    batch.update(memberRef, mMap)
                }
            }

            val resolvedPiiEmail = piiSnap.getString("email")?.takeIf { it.length >= 3 }
                ?: memberObj?.email?.takeIf { it.length >= 3 }
                ?: userSnap.getString("email").orEmpty().takeIf { it.length >= 3 }
                ?: callerEmail.takeIf { it.length >= 3 }
                ?: "member@aerm.local"
            val resolvedPiiDesignation = updatedDesignation
                ?: piiSnap.getString("designation")?.takeIf { it.isNotBlank() }
                ?: memberObj?.designation?.takeIf { it.isNotBlank() }
                ?: "Member"
            val resolvedPiiTeamName = piiSnap.getString("teamName")?.takeIf { it.isNotBlank() }
                ?: memberObj?.primaryTeamDisplay()?.takeIf { it.isNotBlank() }
                ?: "Organization"
            val resolvedDob = (dateOfBirth?.trim()?.take(20) ?: piiSnap.getString("dateOfBirth").orEmpty().take(20))
            batch.set(
                piiRef,
                mapOf(
                    "uid" to uid,
                    "workspaceId" to workspaceId,
                    "fullName" to cleanName,
                    "email" to resolvedPiiEmail.take(120),
                    "phoneNumber" to cleanPhone,
                    "aadhaarNumber" to cleanAadhaar,
                    "dateOfBirth" to resolvedDob,
                    "designation" to resolvedPiiDesignation.take(100),
                    "teamName" to resolvedPiiTeamName.take(80),
                    "createdAt" to (piiSnap.getTimestamp("createdAt") ?: FieldValue.serverTimestamp()),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            batch.commit().await()
            notifyOwnerOfActivity(
                workspaceId = workspaceId,
                actorUid = uid,
                title = "Profile Updated: $cleanName",
                body = "$cleanName updated their personal profile details${if (resolvedDob.isNotBlank()) " (DOB: $resolvedDob)" else ""}.",
                teamId = memberObj?.teamId.orEmpty(),
                referenceId = uid
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, membershipPath, auth)
            Result.failure(e)
        }
    }

    // Single unified AERM workspace — no MIRA access toggle required.


    // -------------------------------------------------------------------------
    // OTP Challenges
    // -------------------------------------------------------------------------
    suspend fun createOtpChallenge(
        targetEmail: String,
        workspaceId: String,
        purpose: String
    ): Result<Pair<String, String>> {
        val uid = requireUserId()
        val challengeId = UUID.randomUUID().toString()
        val path = "otpChallenges/$challengeId"
        return try {
            val plainOtp = CryptoUtils.generateSixDigitOtp()
            val salt = CryptoUtils.generateSaltHex(8)
            val hash = CryptoUtils.sha256WithSalt(plainOtp, salt)
            val expiresAt = System.currentTimeMillis() + 10 * 60 * 1000L
            db.document(path).set(
                mapOf(
                    "ownerUid" to uid,
                    "targetEmail" to targetEmail.trim(),
                    "workspaceId" to workspaceId,
                    "purpose" to purpose,
                    "otpHash" to hash,
                    "otpSalt" to salt,
                    "attempts" to 0L,
                    "verified" to false,
                    "expiresAtEpochMs" to expiresAt,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(challengeId to plainOtp)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path, auth)
            Result.failure(e)
        }
    }

    suspend fun verifyOtpChallenge(challengeId: String, candidateOtp: String): Result<Boolean> {
        requireUserId()
        val path = "otpChallenges/$challengeId"
        return try {
            val docRef = db.document(path)
            val snap = docRef.get().await()
            val challenge = snap.toObject(OtpChallenge::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: return Result.failure(IllegalStateException("OTP challenge expired or not found."))
            val valid = CryptoUtils.verifySecret(candidateOtp.trim(), challenge.otpSalt, challenge.otpHash)
            if (challenge.verified && valid) {
                return Result.success(true)
            }
            if (System.currentTimeMillis() > challenge.expiresAtEpochMs) {
                return Result.failure(IllegalStateException("OTP has expired. Request a new code."))
            }
            if (challenge.attempts >= 5L) {
                return Result.failure(IllegalStateException("Too many failed attempts. Request a new OTP."))
            }
            docRef.update(
                mapOf(
                    "attempts" to (challenge.attempts + 1L),
                    "verified" to valid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(valid)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path, auth)
            Result.failure(e)
        }
    }

    // -------------------------------------------------------------------------
    // Workspace Metadata, Alphanumeric ID Slots & Memberships
    // -------------------------------------------------------------------------
    fun observeWorkspaceMeta(workspaceId: String): Flow<WorkspaceMeta?> = flow {
        val uid = requireUserId()
        val docRef = db.collection("workspaces").document(workspaceId)
        emitAll(
            docRef.snapshots()
                .map { it.toObject(WorkspaceMeta::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { e ->
                    handleCatch(e, OperationType.GET, docRef.path, uid)
                    throw e
                }
        )
    }

    suspend fun addTeamToWorkspace(workspaceId: String, teamName: String): Result<Unit> {
        requireUserId()
        val path = "workspaces/$workspaceId"
        return try {
            val cleanName = teamName.trim().take(80)
            val teamId = cleanName.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').take(60)
            require(teamId.isNotBlank() && cleanName.isNotBlank()) { "Team name cannot be empty." }
            db.runTransaction { tx ->
                val ref = db.document(path)
                val snap = tx.get(ref)
                val meta = snap.toObject(WorkspaceMeta::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?: throw IllegalStateException("Workspace $workspaceId not initialized.")
                if (meta.teamIds.size >= 30) {
                    throw IllegalStateException("Maximum 30 teams allowed per workspace.")
                }
                if (meta.teamIds.contains(teamId)) {
                    throw IllegalStateException("Team '$cleanName' already exists in this workspace.")
                }
                tx.update(
                    ref,
                    mapOf(
                        "teamIds" to (meta.teamIds + teamId),
                        "teamNames" to (meta.teamNames + cleanName),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path, auth)
            Result.failure(e)
        }
    }

    suspend fun deleteTeamFromWorkspace(workspaceId: String, teamId: String): Result<Unit> {
        requireUserId()
        val path = "workspaces/$workspaceId"
        return try {
            db.runTransaction { tx ->
                val ref = db.document(path)
                val snap = tx.get(ref)
                val meta = snap.toObject(WorkspaceMeta::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?: throw IllegalStateException("Workspace $workspaceId not initialized.")
                val idx = meta.teamIds.indexOf(teamId)
                if (idx < 0) {
                    throw IllegalStateException("Team not found in this workspace.")
                }
                val updatedIds = meta.teamIds.toMutableList().apply { removeAt(idx) }
                val updatedNames = meta.teamNames.toMutableList().apply {
                    if (idx < size) removeAt(idx)
                }
                tx.update(
                    ref,
                    mapOf(
                        "teamIds" to updatedIds,
                        "teamNames" to updatedNames,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path, auth)
            Result.failure(e)
        }
    }

    suspend fun renameTeamInWorkspace(
        workspaceId: String,
        teamId: String,
        newTeamName: String
    ): Result<Unit> {
        val callerUid = requireUserId()
        val path = "workspaces/$workspaceId"
        return try {
            val cleanName = newTeamName.trim().take(80)
            require(cleanName.isNotBlank()) { "Team name cannot be empty." }

            val sysSnap = db.collection("systemConfig").document("global").get().await()
            val ownerUid = sysSnap.getString("ownerUid").orEmpty()
            val wsRef = db.document(path)
            val callerMember = wsRef.collection("memberships").document(callerUid).get().await()
                .toObject(WorkspaceMembership::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            if (callerUid != ownerUid && callerMember?.isAdminOrOwner() != true) {
                return Result.failure(IllegalStateException("Only Admins or the Owner can rename teams."))
            }

            db.runTransaction { tx ->
                val snap = tx.get(wsRef)
                val meta = snap.toObject(WorkspaceMeta::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?: throw IllegalStateException("Workspace $workspaceId not initialized.")
                val idx = meta.teamIds.indexOf(teamId)
                if (idx < 0) {
                    throw IllegalStateException("Team not found.")
                }
                val dupName = meta.teamIds.indices.any { i ->
                    i != idx && meta.teamNames.getOrNull(i)?.equals(cleanName, ignoreCase = true) == true
                }
                if (dupName) {
                    throw IllegalStateException("Another team is already named '$cleanName'.")
                }
                val updatedNames = meta.teamNames.toMutableList()
                while (updatedNames.size < meta.teamIds.size) updatedNames.add("")
                updatedNames[idx] = cleanName
                tx.update(
                    wsRef,
                    mapOf(
                        "teamNames" to updatedNames,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()

            // Cascade display name across workspace subcollections cleanly
            val updates = mutableListOf<Pair<com.google.firebase.firestore.DocumentReference, Map<String, Any>>>()

            val deptRef = wsRef.collection("departments").document(teamId)
            if (deptRef.get().await().exists()) {
                updates.add(
                    deptRef to mapOf(
                        "teamName" to cleanName,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            val wsMetaAfter = wsRef.get().await().toObject(WorkspaceMeta::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            val nameById = wsMetaAfter?.teams()?.associate { it.id to it.name }.orEmpty()

            wsRef.collection("memberships").get().await().documents.forEach { doc ->
                val m = doc.toObject(WorkspaceMembership::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return@forEach
                if (m.belongsToTeam(teamId)) {
                    val mIds = m.allTeamIds()
                    val mNames = mIds.map { id -> if (id == teamId) cleanName else (nameById[id] ?: id) }
                    val primaryId = mIds.firstOrNull() ?: "executive"
                    val primaryName = if (primaryId == teamId) cleanName else (nameById[primaryId] ?: m.teamName)
                    updates.add(
                        doc.reference to mapOf(
                            "teamId" to primaryId,
                            "teamName" to primaryName,
                            "teamIds" to mIds,
                            "teamNames" to mNames,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }

            listOf("memberSlots", "tasks", "attendance", "memberRequests", "meetingRequests").forEach { col ->
                wsRef.collection(col).whereEqualTo("teamId", teamId).get().await().documents.forEach { doc ->
                    updates.add(doc.reference to mapOf("teamName" to cleanName, "updatedAt" to FieldValue.serverTimestamp()))
                }
            }
            listOf("meetings", "announcements").forEach { col ->
                wsRef.collection(col).whereEqualTo("targetTeamId", teamId).get().await().documents.forEach { doc ->
                    updates.add(doc.reference to mapOf("targetTeamName" to cleanName, "updatedAt" to FieldValue.serverTimestamp()))
                }
            }

            updates.chunked(400).forEach { chunk ->
                val b = db.batch()
                chunk.forEach { (ref, map) -> b.update(ref, map) }
                b.commit().await()
            }

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path, auth)
            Result.failure(e)
        }
    }

    /**
     * Looks up a pre-provisioned flexible alphanumeric ID within a specific workspace.
     * Case-insensitive via uppercase normalization. Never infers role or team from ID prefix.
     */
    suspend fun lookupMemberSlot(workspaceId: String, rawMemberId: String): Result<MemberSlot?> {
        requireUserId()
        if (!CryptoUtils.isValidFlexibleMemberId(rawMemberId)) {
            return Result.failure(IllegalArgumentException("ID can contain only letters, numbers, and hyphens (2-40 chars)."))
        }
        val normalizedId = CryptoUtils.normalizeMemberId(rawMemberId)
        val path = "workspaces/$workspaceId/memberSlots/$normalizedId"
        return try {
            val snap = db.document(path).get().await()
            Result.success(snap.toObject(MemberSlot::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path, auth)
            Result.failure(e)
        }
    }

    /**
     * Tries exact normalized ID first, then hyphen/space-cleaned variations so minor formatting
     * differences (e.g., "aerm 01" or "aerm_01" vs "AERM-01") still resolve smoothly.
     */
    suspend fun lookupMemberSlotFlexible(workspaceId: String, rawMemberId: String): Result<MemberSlot?> {
        requireUserId()
        val trimmed = rawMemberId.trim()
        val candidates = linkedSetOf<String>()
        if (CryptoUtils.isValidFlexibleMemberId(trimmed)) {
            candidates.add(CryptoUtils.normalizeMemberId(trimmed))
        }
        val hyphenated = trimmed.replace(Regex("[\\s_]+"), "-").replace(Regex("-+"), "-").trim('-')
        if (CryptoUtils.isValidFlexibleMemberId(hyphenated)) {
            candidates.add(CryptoUtils.normalizeMemberId(hyphenated))
        }
        val compact = trimmed.replace(Regex("[\\s_\\-]+"), "")
        if (CryptoUtils.isValidFlexibleMemberId(compact)) {
            candidates.add(CryptoUtils.normalizeMemberId(compact))
        }
        if (candidates.isEmpty()) {
            return Result.failure(IllegalArgumentException("ID can contain only letters, numbers, and hyphens (2-40 chars)."))
        }
        var lastError: Throwable? = null
        for (candidate in candidates) {
            val res = lookupMemberSlot(workspaceId, candidate)
            if (res.isSuccess) {
                val found = res.getOrNull()
                if (found != null) return Result.success(found)
            } else {
                lastError = res.exceptionOrNull()
            }
        }
        return if (lastError != null) Result.failure(lastError) else Result.success(null)
    }

    /**
     * Automatically discovers any Admin-provisioned invite slots assigned to the signed-in user's
     * email or already claimed by their UID.
     */
    suspend fun findMemberSlotsForUser(
        workspaceId: String,
        email: String,
        uid: String
    ): Result<List<MemberSlot>> {
        val authedUid = requireUserId()
        val targetUid = uid.ifBlank { authedUid }
        val colPath = "workspaces/$workspaceId/memberSlots"
        return try {
            val colRef = db.collection("workspaces").document(workspaceId).collection("memberSlots")
            val byId = linkedMapOf<String, MemberSlot>()

            val cleanEmail = email.trim().lowercase(java.util.Locale.ROOT)
            if (cleanEmail.contains("@") && cleanEmail.length >= 3) {
                val emailSnap = colRef.whereEqualTo("assignedEmail", cleanEmail).get().await()
                emailSnap.toObjects(MemberSlot::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .forEach { slot ->
                        if (slot.claimedByUid.isBlank() || slot.claimedByUid == targetUid) {
                            byId[slot.memberIdNormalized] = slot
                        }
                    }
            }

            val claimedSnap = colRef.whereEqualTo("claimedByUid", targetUid).get().await()
            claimedSnap.toObjects(MemberSlot::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .forEach { slot ->
                    byId[slot.memberIdNormalized] = slot
                }

            Result.success(byId.values.toList())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, colPath, auth)
            Result.failure(e)
        }
    }

    suspend fun lookupMemberSlotsAcrossWorkspaces(rawMemberId: String): Result<List<MemberSlot>> {
        val singleRes = lookupMemberSlotFlexible(WorkspaceId.AERM_MAIN.id, rawMemberId)
        return singleRes.map { slot -> listOfNotNull(slot) }
    }

    suspend fun getMembershipsAcrossWorkspaces(uid: String): Result<List<WorkspaceMembership>> {
        val singleRes = getMyWorkspaceMembership(WorkspaceId.AERM_MAIN.id, uid)
        return singleRes.map { m -> listOfNotNull(m) }
    }

    suspend fun getMyWorkspaceMembership(workspaceId: String, uid: String): Result<WorkspaceMembership?> {
        requireUserId()
        val path = "workspaces/$workspaceId/memberships/$uid"
        return try {
            val snap = db.document(path).get().await()
            Result.success(snap.toObject(WorkspaceMembership::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path, auth)
            Result.failure(e)
        }
    }

    fun observeMyMembership(workspaceId: String, uid: String): Flow<WorkspaceMembership?> = flow {
        val docRef = db.collection("workspaces").document(workspaceId).collection("memberships").document(uid)
        emitAll(
            docRef.snapshots()
                .map { it.toObject(WorkspaceMembership::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { e ->
                    handleCatch(e, OperationType.GET, docRef.path, uid)
                    throw e
                }
        )
    }

    fun observeWorkspaceMemberships(workspaceId: String, viewerUid: String): Flow<List<WorkspaceMembership>> = flow {
        val colPath = "workspaces/$workspaceId/memberships"
        emitAll(
            db.collection("workspaces").document(workspaceId).collection("memberships")
                .snapshots()
                .map { snap ->
                    snap.toObjects(WorkspaceMembership::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.displayName.lowercase() }
                }
                .catch { e ->
                    handleCatch(e, OperationType.LIST, colPath, viewerUid)
                    throw e
                }
        )
    }

    fun observeMemberSlots(
        workspaceId: String,
        adminUid: String,
        isAdminOrOwner: Boolean = true
    ): Flow<List<MemberSlot>> = flow {
        val colPath = "workspaces/$workspaceId/memberSlots"
        val query = if (isAdminOrOwner) {
            db.collection("workspaces").document(workspaceId).collection("memberSlots")
        } else {
            db.collection("workspaces").document(workspaceId).collection("memberSlots")
                .whereEqualTo("claimedByUid", adminUid)
        }
        emitAll(
            query.snapshots()
                .map { snap ->
                    snap.toObjects(MemberSlot::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.memberIdNormalized }
                }
                .catch { e ->
                    handleCatch(e, OperationType.LIST, colPath, adminUid)
                    throw e
                }
        )
    }

    suspend fun createMemberSlot(
        workspaceId: String,
        rawMemberId: String,
        teamId: String,
        teamName: String,
        role: MemberRole,
        designation: String,
        isTechMember: Boolean,
        assignedEmail: String? = null,
        requestedByName: String = "",
        approvedByName: String = ""
    ): Result<MemberSlot> {
        val adminUid = requireUserId()
        if (!CryptoUtils.isValidFlexibleMemberId(rawMemberId)) {
            return Result.failure(IllegalArgumentException("Member ID may contain letters, numbers, and hyphens only (2-40 chars)."))
        }
        val normalizedId = CryptoUtils.normalizeMemberId(rawMemberId)
        val displayId = rawMemberId.trim()
        val path = "workspaces/$workspaceId/memberSlots/$normalizedId"
        return try {
            val sysSnap = db.collection("systemConfig").document("global").get().await()
            val ownerUid = sysSnap.getString("ownerUid").orEmpty()
            val wsRef = db.collection("workspaces").document(workspaceId)
            val callerMembership = wsRef.collection("memberships").document(adminUid).get().await()
                .toObject(WorkspaceMembership::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            val isCallerAdminOrOwner = adminUid == ownerUid || callerMembership?.isAdminOrOwner() == true
            val isCallerCore = callerMembership?.isCore() == true

            if (!isCallerAdminOrOwner && !isCallerCore) {
                return Result.failure(IllegalStateException("Only Admin or Core members can invite new members directly."))
            }
            if (!isCallerAdminOrOwner && (role == MemberRole.CORE || role == MemberRole.ADMIN || role == MemberRole.OWNER)) {
                return Result.failure(IllegalStateException("Core members can only add Team Head, Team Leader, or Member roles."))
            }
            if (role == MemberRole.OWNER) {
                return Result.failure(IllegalStateException("Only $DESIGNATED_OWNER_EMAIL can hold the Owner role."))
            }
            val effectiveTechFlag = if (isCallerAdminOrOwner && adminUid == ownerUid) isTechMember else false

            val wsSnap = wsRef.get().await()
            val wsMeta = wsSnap.toObject(WorkspaceMeta::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: return Result.failure(IllegalStateException("Workspace $workspaceId is not initialized."))
            val availableTeams = wsMeta.teams()
            if (availableTeams.isEmpty()) {
                return Result.failure(IllegalStateException("Create at least one team in Departments before adding members."))
            }
            val matchedTeam = availableTeams.firstOrNull { it.id == teamId.trim() }
                ?: return Result.failure(IllegalStateException("Select a valid team created by Admin."))

            val slotRef = db.document(path)
            if (slotRef.get().await().exists()) {
                return Result.failure(IllegalStateException("ID '$displayId' is already assigned."))
            }

            val allMembers = wsRef.collection("memberships").get().await()
                .toObjects(WorkspaceMembership::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            if (allMembers.any { it.memberIdNormalized == normalizedId }) {
                return Result.failure(IllegalStateException("ID '$displayId' is already active on another member."))
            }

            val cleanEmail = assignedEmail?.trim()?.lowercase(java.util.Locale.ROOT)?.take(120)?.takeIf { it.isNotBlank() }
            if (cleanEmail != null) {
                if (allMembers.any { it.email.trim().equals(cleanEmail, ignoreCase = true) }) {
                    return Result.failure(IllegalStateException("Email '$cleanEmail' is already registered. Use 'Add Existing Member to Team' instead."))
                }
                val dupSlots = wsRef.collection("memberSlots")
                    .whereEqualTo("assignedEmail", cleanEmail)
                    .get()
                    .await()
                    .toObjects(MemberSlot::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                if (dupSlots.any { it.claimedByUid.isBlank() }) {
                    return Result.failure(IllegalStateException("An active invite slot already exists for $cleanEmail."))
                }
            }

            val adminUids = (wsSnap.get("adminUids") as? List<*>)?.filterIsInstance<String>()?.toMutableSet()
                ?: mutableSetOf()
            if (isCallerAdminOrOwner) {
                adminUids.add(adminUid)
            }

            val cleanDesignation = designation.trim().ifBlank { role.label }.take(100)
            val actorName = (callerMembership?.displayName ?: auth.currentUser?.displayName ?: "Admin").trim().ifBlank { "Admin" }.take(100)
            val cleanRequestedBy = requestedByName.trim().take(100)
            val cleanApprovedBy = approvedByName.trim().take(100)
            val payload = mutableMapOf<String, Any>(
                "workspaceId" to workspaceId,
                "memberIdDisplay" to displayId,
                "memberIdNormalized" to normalizedId,
                "teamId" to matchedTeam.id,
                "teamName" to matchedTeam.name,
                "role" to role.key,
                "designation" to cleanDesignation,
                "isTechMember" to effectiveTechFlag,
                "claimedByUid" to "",
                "createdByUid" to adminUid,
                "createdByName" to actorName,
                "workspaceAdminUids" to adminUids.toList().take(50),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (cleanEmail != null) {
                payload["assignedEmail"] = cleanEmail
            }
            if (cleanRequestedBy.isNotBlank()) {
                payload["requestedByName"] = cleanRequestedBy
            }
            if (cleanApprovedBy.isNotBlank()) {
                payload["approvedByName"] = cleanApprovedBy
            }
            slotRef.set(payload).await()
            val attributionNote = when {
                cleanRequestedBy.isNotBlank() && cleanApprovedBy.isNotBlank() ->
                    "$cleanApprovedBy approved & added $displayId (${role.label} • ${matchedTeam.name})${if (cleanEmail != null) " for $cleanEmail" else ""} — Requested by $cleanRequestedBy."
                else ->
                    "$actorName added member ID $displayId (${role.label} • ${matchedTeam.name})${if (cleanEmail != null) " for $cleanEmail" else ""}."
            }
            notifyOwnerOfActivity(
                workspaceId = workspaceId,
                actorUid = adminUid,
                title = if (cleanRequestedBy.isNotBlank()) "Member Approved: $displayId" else "Member Added: $displayId",
                body = attributionNote,
                teamId = matchedTeam.id,
                referenceId = normalizedId
            )
            val created = slotRef.get().await().toObject(MemberSlot::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: MemberSlot(
                    workspaceId = workspaceId,
                    memberIdDisplay = displayId,
                    memberIdNormalized = normalizedId,
                    teamId = matchedTeam.id,
                    teamName = matchedTeam.name,
                    role = role.key,
                    designation = cleanDesignation,
                    isTechMember = effectiveTechFlag,
                    assignedEmail = cleanEmail,
                    createdByName = actorName,
                    requestedByName = cleanRequestedBy,
                    approvedByName = cleanApprovedBy
                )
            Result.success(created)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path, auth)
            Result.failure(e)
        }
    }

    suspend fun completeMemberRegistration(
        workspaceId: String,
        slot: MemberSlot,
        fullName: String,
        email: String,
        phoneNumber: String,
        aadhaarNumber: String = "",
        dateOfBirth: String = "",
        password: String = ""
    ): Result<WorkspaceMembership> {
        val uid = requireUserId()
        val normalizedSlotId = CryptoUtils.normalizeMemberId(slot.memberIdNormalized.ifBlank { slot.memberIdDisplay })
        val slotPath = "workspaces/$workspaceId/memberSlots/$normalizedSlotId"
        val membershipPath = "workspaces/$workspaceId/memberships/$uid"
        val piiPath = "$membershipPath/private/pii"
        return try {
            // Re-fetch slot directly from Firestore so role, teamId, designation, and isTechMember match server rules byte-for-byte
            val slotRef = db.document(slotPath)
            val freshSlotSnap = slotRef.get().await()
            if (!freshSlotSnap.exists()) {
                return Result.failure(IllegalStateException("AERM ID '${slot.memberIdDisplay}' is no longer available. Ask your Admin to re-create your invite."))
            }

            val rawClaimedByUid = freshSlotSnap.getString("claimedByUid").orEmpty()
            if (rawClaimedByUid.isNotBlank() && rawClaimedByUid != uid) {
                return Result.failure(IllegalStateException("AERM ID '${slot.memberIdDisplay}' has already been activated by another account."))
            }

            val rawSlotNormId = freshSlotSnap.getString("memberIdNormalized")?.takeIf { it.isNotBlank() } ?: normalizedSlotId
            val rawSlotDisplayRaw = freshSlotSnap.getString("memberIdDisplay")?.takeIf { it.isNotBlank() } ?: rawSlotNormId
            val rawSlotDisplayId = if (CryptoUtils.isValidFlexibleMemberId(rawSlotDisplayRaw)) {
                rawSlotDisplayRaw.take(40)
            } else {
                rawSlotNormId.take(40)
            }
            val rawSlotRole = freshSlotSnap.getString("role")?.takeIf { it.isNotBlank() } ?: MemberRole.MEMBER.key
            if (rawSlotRole == MemberRole.OWNER.key) {
                return Result.failure(IllegalStateException("Only $DESIGNATED_OWNER_EMAIL can hold the Owner role."))
            }
            val rawSlotTeamId = freshSlotSnap.getString("teamId")?.takeIf { it.isNotBlank() }
                ?: return Result.failure(IllegalStateException("Your invite is missing a team assignment. Ask your Admin to update the invite."))
            val rawSlotTeamName = (freshSlotSnap.getString("teamName")?.takeIf { it.isNotBlank() } ?: rawSlotTeamId).take(80)
            val rawSlotDesignation = freshSlotSnap.getString("designation").orEmpty()
            val finalDesignation = if (rawSlotDesignation.isNotBlank()) {
                rawSlotDesignation.take(100)
            } else {
                MemberRole.fromKey(rawSlotRole).label.take(100)
            }
            val rawSlotIsTechMember = freshSlotSnap.getBoolean("isTechMember") ?: false
            val rawSlotAdminUids = (freshSlotSnap.get("workspaceAdminUids") as? List<*>)
                ?.filterIsInstance<String>()
                .orEmpty()
            val rawSlotAssignedEmail = freshSlotSnap.getString("assignedEmail")?.trim()

            val cleanFullName = fullName.trim().take(100)
            if (cleanFullName.isBlank()) {
                return Result.failure(IllegalArgumentException("Full Name is required."))
            }
            val cleanEmail = email.trim().takeIf { it.length >= 3 }
                ?: auth.currentUser?.email?.trim()?.takeIf { it.length >= 3 }
                ?: rawSlotAssignedEmail?.takeIf { it.length >= 3 }
                ?: "member@aerm.local"
            val boundedEmail = cleanEmail.take(120)
            if (!rawSlotAssignedEmail.isNullOrBlank() && !rawSlotAssignedEmail.equals(boundedEmail, ignoreCase = true)) {
                return Result.failure(
                    IllegalStateException("ID '$rawSlotDisplayId' is assigned to $rawSlotAssignedEmail, not $boundedEmail.")
                )
            }

            val cleanPhone = phoneNumber.filter { it.isDigit() }
            val cleanAadhaar = aadhaarNumber.filter { it.isDigit() }
            if (cleanPhone.length !in 6..10) {
                return Result.failure(IllegalArgumentException("Phone number must be 6–10 digits."))
            }
            if (cleanAadhaar.length > 12) {
                return Result.failure(IllegalArgumentException("Aadhaar number cannot exceed 12 digits."))
            }
            val dobClean = dateOfBirth.trim().take(20)
            val viewers = (listOf(uid) + rawSlotAdminUids).distinct().take(200)

            val userRef = db.collection("users").document(uid)
            val userSnap = userRef.get().await()
            val existingHash = userSnap.getString("passcodeHash").orEmpty()
            val cleanPassword = password.trim()
            if (existingHash.isBlank() && cleanPassword.length < 6) {
                return Result.failure(IllegalArgumentException("Please set a password of at least 6 characters."))
            }

            val membershipRef = db.document(membershipPath)
            val piiRef = db.document(piiPath)
            val existingMemberSnap = membershipRef.get().await()
            if (existingMemberSnap.exists()) {
                val existingNormId = existingMemberSnap.getString("memberIdNormalized").orEmpty()
                if (existingNormId.isNotBlank() && existingNormId != rawSlotNormId) {
                    val existingDisp = existingMemberSnap.getString("memberIdDisplay").orEmpty()
                    return Result.failure(
                        IllegalStateException("This account already uses AERM ID $existingDisp. Ask your Admin to add you to more teams instead.")
                    )
                }
            }
            val existingPiiSnap = piiRef.get().await()

            val batch = db.batch()
            // 1. Claim the alphanumeric ID slot (touches ONLY claimedByUid and updatedAt)
            batch.update(
                slotRef,
                mapOf(
                    "claimedByUid" to uid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            // 2. Write canonical membership (heals any legacy extra fields if doc previously existed)
            val membershipCreatedAt: Any = existingMemberSnap.getTimestamp("createdAt") ?: FieldValue.serverTimestamp()
            val initialTeamRoles = if (!MemberRole.fromKey(rawSlotRole).isOrgWide() && rawSlotTeamId != "executive") {
                mapOf(rawSlotTeamId to rawSlotRole)
            } else {
                emptyMap()
            }
            val slotRequestedBy = freshSlotSnap.getString("requestedByName").orEmpty().trim().take(100)
            val slotApprovedBy = freshSlotSnap.getString("approvedByName").orEmpty().trim().take(100)
            val slotCreatedBy = freshSlotSnap.getString("createdByName").orEmpty().trim().take(100)
            val membershipPayload = mutableMapOf<String, Any>(
                "uid" to uid,
                "workspaceId" to workspaceId,
                "memberIdDisplay" to rawSlotDisplayId,
                "memberIdNormalized" to rawSlotNormId,
                "teamId" to rawSlotTeamId,
                "teamName" to rawSlotTeamName,
                "teamIds" to listOf(rawSlotTeamId),
                "teamNames" to listOf(rawSlotTeamName),
                "teamRoles" to initialTeamRoles,
                "role" to rawSlotRole,
                "isTechMember" to rawSlotIsTechMember,
                "designation" to finalDesignation,
                "displayName" to cleanFullName,
                "email" to boundedEmail,
                "allowedViewerUids" to viewers,
                "createdAt" to membershipCreatedAt,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (slotRequestedBy.isNotBlank()) membershipPayload["requestedByName"] = slotRequestedBy
            if (slotApprovedBy.isNotBlank()) membershipPayload["approvedByName"] = slotApprovedBy
            if (slotCreatedBy.isNotBlank()) membershipPayload["addedByName"] = slotCreatedBy
            existingMemberSnap.getString("photoBase64")?.let { membershipPayload["photoBase64"] = it }
            batch.set(membershipRef, membershipPayload)

            // 3. Write canonical PII in isolated subdocument readable only by user or Owner
            val piiCreatedAt: Any = existingPiiSnap.getTimestamp("createdAt") ?: FieldValue.serverTimestamp()
            val piiDesignation = if (existingPiiSnap.exists()) {
                existingPiiSnap.getString("designation")?.takeIf { it.isNotBlank() } ?: finalDesignation
            } else {
                finalDesignation
            }
            batch.set(
                piiRef,
                mapOf(
                    "uid" to uid,
                    "workspaceId" to workspaceId,
                    "fullName" to cleanFullName,
                    "email" to boundedEmail,
                    "phoneNumber" to cleanPhone,
                    "aadhaarNumber" to cleanAadhaar,
                    "dateOfBirth" to dobClean,
                    "designation" to piiDesignation.take(100),
                    "teamName" to rawSlotTeamName,
                    "createdAt" to piiCreatedAt,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            // 4. Write canonical user account (persists password hash/salt and scrubs any legacy keys)
            val newSalt = if (existingHash.isBlank() && cleanPassword.length >= 6) CryptoUtils.generateSaltHex() else null
            val newHash = if (newSalt != null) CryptoUtils.sha256WithSalt(cleanPassword, newSalt) else null
            val currentVersion = (userSnap.getLong("passcodeVersion") ?: 0L).coerceAtLeast(0L)
            val nextVersion = if (newHash != null) (currentVersion + 1L).coerceAtLeast(1L) else currentVersion.coerceAtLeast(1L)
            val canonicalUserPayload = buildCanonicalUserPayload(
                uid = uid,
                existingSnap = userSnap.takeIf { it.exists() },
                fallbackEmail = boundedEmail,
                displayNameOverride = cleanFullName,
                passcodeHashOverride = newHash,
                passcodeSaltOverride = newSalt,
                passcodeVersionOverride = nextVersion
            )
            batch.set(userRef, canonicalUserPayload)

            batch.commit().await()
            val onboardingNote = when {
                slotRequestedBy.isNotBlank() && slotApprovedBy.isNotBlank() ->
                    " • Requested by $slotRequestedBy • Approved by $slotApprovedBy"
                slotApprovedBy.isNotBlank() ->
                    " • Approved by $slotApprovedBy"
                slotCreatedBy.isNotBlank() ->
                    " • Added by $slotCreatedBy"
                else -> ""
            }
            notifyOwnerOfActivity(
                workspaceId = workspaceId,
                actorUid = uid,
                title = "New Member Joined: $cleanFullName",
                body = "$cleanFullName ($rawSlotDisplayId) activated their account in $rawSlotTeamName$onboardingNote.",
                teamId = rawSlotTeamId,
                referenceId = uid
            )
            val membership = db.document(membershipPath).get().await()
                .toObject(WorkspaceMembership::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: throw IllegalStateException("Registration committed but membership unavailable.")
            Result.success(membership)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, membershipPath, auth)
            Result.failure(e)
        }
    }

    suspend fun addExistingMemberToTeam(
        workspaceId: String,
        targetUid: String,
        teamId: String,
        teamRole: MemberRole = MemberRole.MEMBER
    ): Result<Unit> {
        val callerUid = requireUserId()
        val membershipPath = "workspaces/$workspaceId/memberships/$targetUid"
        return try {
            val sysSnap = db.collection("systemConfig").document("global").get().await()
            val ownerUid = sysSnap.getString("ownerUid").orEmpty()
            val wsRef = db.collection("workspaces").document(workspaceId)
            val callerMembership = wsRef.collection("memberships").document(callerUid).get().await()
                .toObject(WorkspaceMembership::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            val isCallerAdminOrOwner = callerUid == ownerUid || callerMembership?.isAdminOrOwner() == true
            if (!isCallerAdminOrOwner) {
                return Result.failure(IllegalStateException("Only Admins or the Owner can add members across teams."))
            }

            val wsMeta = wsRef.get().await().toObject(WorkspaceMeta::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: return Result.failure(IllegalStateException("Workspace not initialized."))
            val targetTeam = wsMeta.teams().firstOrNull { it.id == teamId.trim() }
                ?: return Result.failure(IllegalStateException("Selected team does not exist."))

            val targetSnap = db.document(membershipPath).get().await()
            val target = targetSnap.toObject(WorkspaceMembership::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: return Result.failure(IllegalStateException("Selected member account not found."))

            if (target.belongsToTeam(targetTeam.id)) {
                return Result.failure(IllegalStateException("${target.displayName} is already assigned to ${targetTeam.name}."))
            }
            val currentTeamIds = target.allTeamIds()
            val currentTeamNames = target.allTeamNames()
            if (currentTeamIds.size >= 10) {
                return Result.failure(IllegalStateException("A member can belong to at most 10 teams."))
            }

            val newIds = (currentTeamIds + targetTeam.id).distinct().take(10)
            val newNames = (currentTeamNames + targetTeam.name).distinct().take(10)

            val isOrgWide = target.effectiveRole(ownerUid).isOrgWide()
            val scopedRoleForNewTeam = if (teamRole.isOrgWide()) MemberRole.MEMBER else teamRole
            val updatedTeamRoles: Map<String, String> = if (isOrgWide) {
                emptyMap()
            } else {
                val map = mutableMapOf<String, String>()
                currentTeamIds.forEach { existingTid ->
                    map[existingTid] = target.roleInTeam(existingTid, ownerUid).key
                }
                map[targetTeam.id] = scopedRoleForNewTeam.key
                map
            }
            val updatedSummaryRole = if (isOrgWide) {
                target.role
            } else {
                MemberRole.highestOf(updatedTeamRoles.values.map { MemberRole.fromKey(it) }).key
            }

            val batch = db.batch()
            val updateFields = mutableMapOf<String, Any>(
                "teamId" to newIds.first(),
                "teamName" to newNames.first(),
                "teamIds" to newIds,
                "teamNames" to newNames,
                "teamRoles" to updatedTeamRoles,
                "role" to updatedSummaryRole,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            batch.update(db.document(membershipPath), updateFields)
            val actorName = (callerMembership?.displayName ?: auth.currentUser?.displayName ?: "Admin").trim().ifBlank { "Admin" }
            val roleNote = if (isOrgWide) target.roleEnum().label else scopedRoleForNewTeam.label
            val notifId = "team_add_${targetTeam.id}_${System.currentTimeMillis()}"
            batch.set(
                wsRef.collection("notifications").document(notifId),
                mapOf(
                    "workspaceId" to workspaceId,
                    "recipientUid" to targetUid,
                    "senderUid" to callerUid,
                    "teamId" to targetTeam.id,
                    "type" to "system",
                    "title" to "Added to ${targetTeam.name}".take(140),
                    "body" to "$actorName allotted you to ${targetTeam.name} as $roleNote. Your role in each team stays isolated.".take(600),
                    "referenceId" to targetTeam.id,
                    "isRead" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            dispatchInstantPush(
                recipientUids = listOf(targetUid),
                title = "Added to ${targetTeam.name}",
                body = "$actorName allotted you to ${targetTeam.name} as $roleNote.",
                type = "system",
                referenceId = targetTeam.id,
                notificationId = notifId
            )
            notifyOwnerOfActivity(
                workspaceId = workspaceId,
                actorUid = callerUid,
                title = "Team Allotted: ${target.displayName}",
                body = "$actorName allotted ${target.displayName} to ${targetTeam.name} as $roleNote.",
                teamId = targetTeam.id,
                referenceId = targetUid
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, membershipPath, auth)
            Result.failure(e)
        }
    }

    suspend fun removeMemberFromTeam(
        workspaceId: String,
        targetUid: String,
        teamId: String
    ): Result<Unit> {
        val callerUid = requireUserId()
        val membershipPath = "workspaces/$workspaceId/memberships/$targetUid"
        return try {
            val sysSnap = db.collection("systemConfig").document("global").get().await()
            val ownerUid = sysSnap.getString("ownerUid").orEmpty()
            val wsRef = db.collection("workspaces").document(workspaceId)
            val callerMembership = wsRef.collection("memberships").document(callerUid).get().await()
                .toObject(WorkspaceMembership::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            val isCallerAdminOrOwner = callerUid == ownerUid || callerMembership?.isAdminOrOwner() == true
            if (!isCallerAdminOrOwner) {
                return Result.failure(IllegalStateException("Only Admins or the Owner can update team assignments."))
            }

            val wsMeta = wsRef.get().await().toObject(WorkspaceMeta::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            val teamNameMap = wsMeta?.teams()?.associate { it.id to it.name }.orEmpty()

            val target = db.document(membershipPath).get().await()
                .toObject(WorkspaceMembership::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: return Result.failure(IllegalStateException("Member not found."))

            val remainingIds = target.allTeamIds().filter { it != teamId }
            if (remainingIds.isEmpty() && target.role != MemberRole.OWNER.key) {
                return Result.failure(IllegalStateException("Member must belong to at least one team, or remove the member completely."))
            }
            val remainingNames = remainingIds.map { tid ->
                teamNameMap[tid] ?: tid.replace('_', ' ').replaceFirstChar { it.uppercase() }
            }
            val primaryId = remainingIds.firstOrNull() ?: "executive"
            val primaryName = remainingNames.firstOrNull() ?: "Organization"

            val isOrgWide = target.effectiveRole(ownerUid).isOrgWide()
            val remainingTeamRoles = if (isOrgWide) {
                emptyMap()
            } else {
                remainingIds.associateWith { tid -> target.roleInTeam(tid, ownerUid).key }
            }
            val recalculatedRole = if (isOrgWide) {
                target.role
            } else {
                MemberRole.highestOf(remainingTeamRoles.values.map { MemberRole.fromKey(it) }).key
            }

            db.document(membershipPath).update(
                mapOf(
                    "teamId" to primaryId,
                    "teamName" to primaryName,
                    "teamIds" to remainingIds,
                    "teamNames" to remainingNames,
                    "teamRoles" to remainingTeamRoles,
                    "role" to recalculatedRole,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            val actorName = (callerMembership?.displayName ?: auth.currentUser?.displayName ?: "Admin").trim().ifBlank { "Admin" }
            val removedTeamName = teamNameMap[teamId] ?: teamId
            notifyOwnerOfActivity(
                workspaceId = workspaceId,
                actorUid = callerUid,
                title = "Removed from Team: ${target.displayName}",
                body = "$actorName removed ${target.displayName} from $removedTeamName.",
                teamId = teamId,
                referenceId = targetUid
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, membershipPath, auth)
            Result.failure(e)
        }
    }

    suspend fun deleteMemberSlot(workspaceId: String, memberIdNormalized: String): Result<Unit> {
        requireUserId()
        val normalized = CryptoUtils.normalizeMemberId(memberIdNormalized)
        val path = "workspaces/$workspaceId/memberSlots/$normalized"
        return try {
            db.document(path).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path, auth)
            Result.failure(e)
        }
    }

    suspend fun deleteMemberFromWorkspace(
        workspaceId: String,
        targetUid: String,
        memberIdNormalized: String
    ): Result<Unit> {
        val currentUid = requireUserId()
        val membershipPath = "workspaces/$workspaceId/memberships/$targetUid"
        return try {
            val sysRef = db.collection("systemConfig").document("global")
            val sysSnap = sysRef.get().await()
            val ownerUid = sysSnap.getString("ownerUid").orEmpty()
            if (targetUid == ownerUid) {
                return Result.failure(IllegalStateException("Organization Owner ($DESIGNATED_OWNER_EMAIL) cannot be deleted."))
            }
            if (targetUid == currentUid) {
                return Result.failure(IllegalStateException("You cannot delete your own active admin account."))
            }

            val wsRef = db.collection("workspaces").document(workspaceId)
            val callerMembership = wsRef.collection("memberships").document(currentUid).get().await()
                .toObject(WorkspaceMembership::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            val targetSnap = db.document(membershipPath).get().await()
            val targetName = targetSnap.getString("displayName")?.trim()?.takeIf { it.isNotBlank() } ?: memberIdNormalized

            val batch = db.batch()
            val piiRef = db.document("$membershipPath/private/pii")
            batch.delete(piiRef)
            batch.delete(db.document(membershipPath))

            val normalized = memberIdNormalized.trim().uppercase(java.util.Locale.ROOT)
            if (CryptoUtils.isValidFlexibleMemberId(normalized)) {
                val slotRef = db.document("workspaces/$workspaceId/memberSlots/$normalized")
                batch.delete(slotRef)
            }

            val wsSnap = wsRef.get().await()
            val admins = (wsSnap.get("adminUids") as? List<*>)?.filterIsInstance<String>().orEmpty()
            if (admins.contains(targetUid)) {
                batch.update(
                    wsRef,
                    mapOf(
                        "adminUids" to admins.filter { it != targetUid },
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            if (currentUid == ownerUid) {
                val techUids = (sysSnap.get("techMemberUids") as? List<*>)?.filterIsInstance<String>().orEmpty()
                if (techUids.contains(targetUid)) {
                    batch.update(
                        sysRef,
                        mapOf(
                            "techMemberUids" to techUids.filter { it != targetUid },
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }

            batch.commit().await()
            val actorName = (callerMembership?.displayName ?: auth.currentUser?.displayName ?: "Admin").trim().ifBlank { "Admin" }
            notifyOwnerOfActivity(
                workspaceId = workspaceId,
                actorUid = currentUid,
                title = "Member Removed: $targetName",
                body = "$actorName removed $targetName ($normalized) from the AERM workspace.",
                referenceId = targetUid
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, membershipPath, auth)
            Result.failure(e)
        }
    }

    suspend fun promoteMemberRole(
        workspaceId: String,
        targetUid: String,
        newRole: MemberRole,
        isTechMember: Boolean
    ): Result<Unit> {
        val callerUid = requireUserId()
        val membershipPath = "workspaces/$workspaceId/memberships/$targetUid"
        return try {
            val sysRef = db.collection("systemConfig").document("global")
            val sysSnap = sysRef.get().await()
            val ownerUid = sysSnap.getString("ownerUid").orEmpty()
            val wsRef = db.collection("workspaces").document(workspaceId)
            val callerMembership = wsRef.collection("memberships").document(callerUid).get().await()
                .toObject(WorkspaceMembership::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            val callerEmail = currentAuthEmail(callerMembership?.email)
            val isCallerOwner = isOwnerIdentity(callerUid, ownerUid, callerMembership?.role, callerEmail)
            val isCallerAdmin = isCallerOwner || callerMembership?.isAdminOrOwner() == true
            if (!isCallerAdmin) {
                return Result.failure(IllegalStateException("Access denied: Only Admins or the Owner can edit member roles."))
            }
            if (!isCallerOwner && targetUid == callerUid) {
                return Result.failure(IllegalStateException("Access denied: You cannot edit your own Admin role."))
            }

            val allMembersSnap = wsRef.collection("memberships").get().await()
            val allMembers = allMembersSnap.toObjects(WorkspaceMembership::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            val targetSnap = allMembersSnap.documents.firstOrNull { it.id == targetUid }
            val targetMember = allMembers.firstOrNull { it.uid == targetUid }
                ?: return Result.failure(IllegalStateException("Member record not found."))
            val targetIsOwner = isOwnerIdentity(targetUid, ownerUid, targetMember.role, targetMember.email)
            if (targetIsOwner && newRole != MemberRole.OWNER) {
                return Result.failure(IllegalStateException("Access denied: Organization Owner role is permanent for $DESIGNATED_OWNER_EMAIL."))
            }
            if (newRole == MemberRole.OWNER && !targetIsOwner) {
                return Result.failure(IllegalStateException("Access denied: Only $DESIGNATED_OWNER_EMAIL can hold the Owner role."))
            }
            if (!isCallerOwner && targetIsOwner) {
                return Result.failure(IllegalStateException("Access denied: Only the Organization Owner can modify the Owner."))
            }

            val effectiveTechFlag = if (isCallerOwner) isTechMember else targetMember.isTechMember
            val wsSnap = wsRef.get().await()
            val admins = (wsSnap.get("adminUids") as? List<*>)?.filterIsInstance<String>()?.toMutableSet()
                ?: mutableSetOf()
            if (newRole == MemberRole.ADMIN || newRole == MemberRole.OWNER) {
                admins.add(targetUid)
            } else {
                admins.remove(targetUid)
            }
            val adminList = admins.toList().take(50)

            val safeDisplayId = targetMember.memberIdDisplay.trim().ifBlank { "AERM-${targetUid.take(6).uppercase()}" }.take(40)
            val safeNormId = CryptoUtils.normalizeMemberId(targetMember.memberIdNormalized.ifBlank { safeDisplayId })
            val safeTeamId = targetMember.teamId.trim().ifBlank { "executive" }.take(60)
            val safeTeamName = targetMember.teamName.trim().ifBlank { "Organization" }.take(80)
            val safeTeamIds = targetMember.allTeamIds().take(10)
            val safeTeamNames = targetMember.allTeamNames().take(safeTeamIds.size)
            val alignedTeamNames = safeTeamIds.mapIndexed { idx, tid -> safeTeamNames.getOrElse(idx) { tid } }
            val memCreatedAt: Any = targetSnap?.getTimestamp("createdAt") ?: FieldValue.serverTimestamp()

            val resolvedTeamRoles = if (newRole.isOrgWide()) {
                emptyMap()
            } else {
                safeTeamIds.associateWith { newRole.key }
            }
            val canonicalMembership = mutableMapOf<String, Any>(
                "uid" to targetUid,
                "workspaceId" to workspaceId,
                "memberIdDisplay" to safeDisplayId,
                "memberIdNormalized" to safeNormId,
                "teamId" to safeTeamId,
                "teamName" to safeTeamName,
                "teamIds" to safeTeamIds,
                "teamNames" to alignedTeamNames,
                "teamRoles" to resolvedTeamRoles,
                "role" to newRole.key,
                "isTechMember" to effectiveTechFlag,
                "accountStatus" to targetMember.accountStatusEnum().key,
                "designation" to targetMember.designation.trim().ifBlank { newRole.label }.take(100),
                "displayName" to targetMember.displayName.trim().ifBlank { "Member" }.take(100),
                "email" to targetMember.email.trim().ifBlank { "member@aerm.local" }.take(120),
                "allowedViewerUids" to (targetMember.allowedViewerUids + adminList + targetUid).distinct().take(200),
                "createdAt" to memCreatedAt,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val existingPhoto = targetMember.photoBase64?.takeIf { it.isNotBlank() && it.length <= 260000 }
            if (existingPhoto != null) {
                canonicalMembership["photoBase64"] = existingPhoto
            }
            val existingLastSeen = targetSnap?.getTimestamp("lastSeenAt") ?: targetMember.lastSeenAt
            if (existingLastSeen != null) {
                canonicalMembership["lastSeenAt"] = existingLastSeen
            }

            val batch = db.batch()
            batch.set(db.document(membershipPath), canonicalMembership)

            // Sync memberSlot role if a slot doc exists
            if (targetMember.role != MemberRole.OWNER.key && safeNormId.isNotBlank()) {
                val slotRef = wsRef.collection("memberSlots").document(safeNormId)
                val slotSnap = slotRef.get().await()
                if (slotSnap.exists()) {
                    val slotCreatedAt: Any = slotSnap.getTimestamp("createdAt") ?: memCreatedAt
                    val createdBy = slotSnap.getString("createdByUid").orEmpty().ifBlank { callerUid }
                    val slotPayload = mutableMapOf<String, Any>(
                        "workspaceId" to workspaceId,
                        "memberIdDisplay" to safeDisplayId,
                        "memberIdNormalized" to safeNormId,
                        "teamId" to safeTeamId,
                        "teamName" to safeTeamName,
                        "role" to newRole.key,
                        "designation" to targetMember.designation.trim().ifBlank { newRole.label }.take(100),
                        "isTechMember" to effectiveTechFlag,
                        "claimedByUid" to targetUid,
                        "createdByUid" to createdBy,
                        "workspaceAdminUids" to adminList,
                        "createdAt" to slotCreatedAt,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    val assignedEmail = (slotSnap.getString("assignedEmail") ?: targetMember.email).trim().take(120)
                    if (assignedEmail.isNotBlank()) slotPayload["assignedEmail"] = assignedEmail
                    batch.set(slotRef, slotPayload)
                }
            }

            batch.update(
                wsRef,
                mapOf(
                    "adminUids" to adminList,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            // Sync global techMemberUids only when Owner changes Tech Member flag
            if (isCallerOwner && effectiveTechFlag != targetMember.isTechMember) {
                val techUids = (sysSnap.get("techMemberUids") as? List<*>)?.filterIsInstance<String>()?.toMutableSet()
                    ?: mutableSetOf()
                if (effectiveTechFlag) {
                    if (!techUids.contains(targetUid) && techUids.size >= 10) {
                        return Result.failure(IllegalStateException("Maximum 10 Tech Members allowed."))
                    }
                    techUids.add(targetUid)
                } else if (targetUid != ownerUid) {
                    techUids.remove(targetUid)
                }
                batch.update(
                    sysRef,
                    mapOf(
                        "techMemberUids" to techUids.toList().take(10),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, membershipPath, auth)
            Result.failure(e)
        }
    }

    suspend fun ensureOwnerMembershipRoleSynced(workspaceId: String): Result<Unit> {
        val callerUid = requireUserId()
        val membershipPath = "workspaces/$workspaceId/memberships/$callerUid"
        return try {
            val sysRef = db.collection("systemConfig").document("global")
            val sysSnap = sysRef.get().await()
            val ownerUid = sysSnap.getString("ownerUid").orEmpty()
            val wsRef = db.collection("workspaces").document(workspaceId)
            val memRef = wsRef.collection("memberships").document(callerUid)
            val memSnap = memRef.get().await()
            val mem = memSnap.toObject(WorkspaceMembership::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: return Result.success(Unit)
            val callerEmail = currentAuthEmail(mem.email)
            if (!isOwnerIdentity(callerUid, ownerUid, mem.role, callerEmail)) {
                return Result.success(Unit)
            }
            if (mem.role == MemberRole.OWNER.key && ownerUid == callerUid) {
                return Result.success(Unit)
            }
            val wsMeta = wsRef.get().await().toObject(WorkspaceMeta::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            val admins = (wsMeta?.adminUids.orEmpty() + callerUid).distinct().take(50)
            val safeEmail = callerEmail.trim().ifBlank { DESIGNATED_OWNER_EMAIL }.take(120)
            val safeDisplayId = mem.memberIdDisplay.trim().ifBlank { "AERM-OWN01" }.take(40)
            val safeNormId = CryptoUtils.normalizeMemberId(safeDisplayId).ifBlank { "AERM-OWN01" }
            val createdAt: Any = memSnap.getTimestamp("createdAt") ?: FieldValue.serverTimestamp()
            val canonical = mutableMapOf<String, Any>(
                "uid" to callerUid,
                "workspaceId" to workspaceId,
                "memberIdDisplay" to safeDisplayId,
                "memberIdNormalized" to safeNormId,
                "teamId" to mem.teamId.ifBlank { "executive" },
                "teamName" to mem.teamName.ifBlank { "Organization" },
                "teamIds" to mem.allTeamIds().take(10),
                "teamNames" to mem.allTeamNames().take(10),
                "role" to MemberRole.OWNER.key,
                "isTechMember" to mem.isTechMember,
                "designation" to mem.designation.trim().ifBlank { "Founder & Owner" }.take(100),
                "displayName" to mem.displayName.trim().ifBlank { "Organization Owner" }.take(100),
                "email" to safeEmail,
                "allowedViewerUids" to (mem.allowedViewerUids + admins + callerUid).distinct().take(200),
                "createdAt" to createdAt,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            mem.photoBase64?.takeIf { it.isNotBlank() && it.length <= 260000 }?.let {
                canonical["photoBase64"] = it
            }

            val batch = db.batch()
            batch.set(memRef, canonical)
            if (wsMeta != null) {
                batch.update(wsRef, mapOf("adminUids" to admins, "updatedAt" to FieldValue.serverTimestamp()))
            }
            val userRef = db.collection("users").document(callerUid)
            val userSnap = userRef.get().await()
            if (userSnap.exists()) {
                batch.set(
                    userRef,
                    buildCanonicalUserPayload(
                        uid = callerUid,
                        existingSnap = userSnap,
                        fallbackEmail = safeEmail,
                        displayNameOverride = mem.displayName.trim().ifBlank { null },
                        forceGlobalOwner = true
                    )
                )
            }
            if (callerEmail.equals(DESIGNATED_OWNER_EMAIL, ignoreCase = true) && ownerUid != callerUid && sysSnap.exists()) {
                val techUids = (sysSnap.get("techMemberUids") as? List<*>)?.filterIsInstance<String>()?.toMutableSet()
                    ?: mutableSetOf()
                techUids.add(callerUid)
                batch.update(
                    sysRef,
                    mapOf(
                        "ownerUid" to callerUid,
                        "ownerEmail" to DESIGNATED_OWNER_EMAIL,
                        "techMemberUids" to techUids.toList().take(10),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, membershipPath, auth)
            Result.failure(e)
        }
    }

    suspend fun updateMemberByAdmin(
        workspaceId: String,
        targetUid: String,
        displayName: String,
        rawMemberId: String,
        designation: String,
        role: MemberRole,
        isTechMember: Boolean,
        teamIds: List<String>,
        teamRoles: Map<String, MemberRole> = emptyMap()
    ): Result<Unit> {
        val callerUid = requireUserId()
        val membershipPath = "workspaces/$workspaceId/memberships/$targetUid"
        return try {
            val cleanName = displayName.trim().take(100)
            require(cleanName.isNotBlank()) { "Member name cannot be blank." }
            if (!CryptoUtils.isValidFlexibleMemberId(rawMemberId)) {
                return Result.failure(IllegalArgumentException("AERM ID must be 2–40 chars (letters, numbers, hyphens)."))
            }
            val newDisplayId = rawMemberId.trim().take(40)
            val newNormId = CryptoUtils.normalizeMemberId(newDisplayId)
            val cleanDesig = designation.trim().ifBlank { role.label }.take(100)

            val sysRef = db.collection("systemConfig").document("global")
            val sysSnap = sysRef.get().await()
            val ownerUid = sysSnap.getString("ownerUid").orEmpty()
            val wsRef = db.collection("workspaces").document(workspaceId)
            val callerMembership = wsRef.collection("memberships").document(callerUid).get().await()
                .toObject(WorkspaceMembership::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            val callerEmail = currentAuthEmail(callerMembership?.email)
            val isCallerDesignatedOwnerEmail = callerEmail.equals(DESIGNATED_OWNER_EMAIL, ignoreCase = true)
            val isCallerOwner = isOwnerIdentity(callerUid, ownerUid, callerMembership?.role, callerEmail)
            val isCallerAdmin = isCallerOwner || callerMembership?.isAdminOrOwner() == true
            if (!isCallerAdmin) {
                return Result.failure(IllegalStateException("Access denied: Only Admins or the Owner can edit member details or roles."))
            }

            val allMembersSnap = wsRef.collection("memberships").get().await()
            val allMembers = allMembersSnap.toObjects(WorkspaceMembership::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            val targetSnap = allMembersSnap.documents.firstOrNull { it.id == targetUid }
            val target = allMembers.firstOrNull { it.uid == targetUid }
                ?: return Result.failure(IllegalStateException("Member record not found."))
            val targetIsOwner = isOwnerIdentity(targetUid, ownerUid, target.role, target.email)

            if (role == MemberRole.OWNER && !targetIsOwner) {
                return Result.failure(IllegalStateException("Access denied: Only $DESIGNATED_OWNER_EMAIL can hold the Owner role."))
            }
            val requestedBaseRole = when {
                targetIsOwner && isCallerOwner -> MemberRole.OWNER
                targetIsOwner && !isCallerOwner -> {
                    if (target.role == MemberRole.OWNER.key) MemberRole.OWNER else target.roleEnum()
                }
                !isCallerOwner && targetUid == callerUid -> target.roleEnum()
                else -> role
            }
            if (!isCallerOwner && targetUid == callerUid && role.key != target.role) {
                return Result.failure(IllegalStateException("Access denied: You cannot alter your own Admin role."))
            }

            val wsMeta = wsRef.get().await().toObject(WorkspaceMeta::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: return Result.failure(IllegalStateException("Workspace not initialized."))
            val metaTeams = wsMeta.teams().associateBy { it.id }

            val cleanTeamIds = teamIds.map { it.trim() }.filter { it.isNotBlank() && it != "executive" && metaTeams.containsKey(it) }
                .distinct().take(10)
            val requiresTeam = requestedBaseRole !in listOf(MemberRole.OWNER, MemberRole.ADMIN) && metaTeams.isNotEmpty()
            if (requiresTeam && cleanTeamIds.isEmpty()) {
                return Result.failure(IllegalStateException("Assign at least one department/team."))
            }
            val cleanTeamNames = cleanTeamIds.map { metaTeams[it]?.name ?: it }
            val primaryTeamId = cleanTeamIds.firstOrNull() ?: "executive"
            val primaryTeamName = cleanTeamNames.firstOrNull() ?: "Organization"

            val resolvedTeamRolesMap: Map<String, String> = if (requestedBaseRole.isOrgWide()) {
                emptyMap()
            } else {
                cleanTeamIds.associateWith { tid ->
                    val explicit = teamRoles[tid]
                    val chosen = when {
                        explicit != null && !explicit.isOrgWide() -> explicit
                        teamRoles.isEmpty() -> requestedBaseRole
                        target.belongsToTeam(tid) && !target.roleInTeam(tid, ownerUid).isOrgWide() -> target.roleInTeam(tid, ownerUid)
                        else -> MemberRole.MEMBER
                    }
                    chosen.key
                }
            }
            val effectiveRole = if (requestedBaseRole.isOrgWide() || resolvedTeamRolesMap.isEmpty()) {
                requestedBaseRole
            } else {
                MemberRole.highestOf(resolvedTeamRolesMap.values.map { MemberRole.fromKey(it) })
            }

            if (allMembers.any { it.uid != targetUid && it.memberIdNormalized == newNormId }) {
                return Result.failure(IllegalStateException("AERM ID '$newDisplayId' is already in use by another member."))
            }

            val oldSlotRef = target.memberIdNormalized.takeIf { it.isNotBlank() }?.let {
                wsRef.collection("memberSlots").document(it)
            }
            val newSlotRef = wsRef.collection("memberSlots").document(newNormId)
            val oldSlotSnap = oldSlotRef?.get()?.await()
            val newSlotSnap = if (target.memberIdNormalized == newNormId) oldSlotSnap else newSlotRef.get().await()

            if (target.memberIdNormalized != newNormId && newSlotSnap != null && newSlotSnap.exists()) {
                val existingClaimed = newSlotSnap.getString("claimedByUid").orEmpty()
                if (existingClaimed != targetUid) {
                    return Result.failure(IllegalStateException("AERM ID '$newDisplayId' already exists as an invite slot."))
                }
            }

            val effectiveTechFlag = if (isCallerOwner) isTechMember else target.isTechMember
            val admins = wsMeta.adminUids.toMutableSet()
            if (effectiveRole == MemberRole.ADMIN || effectiveRole == MemberRole.OWNER) admins.add(targetUid) else admins.remove(targetUid)
            val adminList = admins.toList().take(50)

            val memCreatedAt: Any = targetSnap?.getTimestamp("createdAt") ?: FieldValue.serverTimestamp()
            val safeEmail = target.email.trim().ifBlank { "member@aerm.local" }.take(120)
            val canonicalMembership = mutableMapOf<String, Any>(
                "uid" to targetUid,
                "workspaceId" to workspaceId,
                "memberIdDisplay" to newDisplayId,
                "memberIdNormalized" to newNormId,
                "teamId" to primaryTeamId,
                "teamName" to primaryTeamName,
                "teamIds" to cleanTeamIds,
                "teamNames" to cleanTeamNames,
                "teamRoles" to resolvedTeamRolesMap,
                "role" to effectiveRole.key,
                "isTechMember" to effectiveTechFlag,
                "accountStatus" to target.accountStatusEnum().key,
                "designation" to cleanDesig,
                "displayName" to cleanName,
                "email" to safeEmail,
                "allowedViewerUids" to (target.allowedViewerUids + adminList + targetUid).distinct().take(200),
                "createdAt" to memCreatedAt,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val existingPhoto = target.photoBase64?.takeIf { it.isNotBlank() && it.length <= 260000 }
            if (existingPhoto != null) {
                canonicalMembership["photoBase64"] = existingPhoto
            }
            val existingLastSeen = targetSnap?.getTimestamp("lastSeenAt") ?: target.lastSeenAt
            if (existingLastSeen != null) {
                canonicalMembership["lastSeenAt"] = existingLastSeen
            }
            target.requestedByName.trim().take(100).takeIf { it.isNotBlank() }?.let { canonicalMembership["requestedByName"] = it }
            target.approvedByName.trim().take(100).takeIf { it.isNotBlank() }?.let { canonicalMembership["approvedByName"] = it }
            target.addedByName.trim().take(100).takeIf { it.isNotBlank() }?.let { canonicalMembership["addedByName"] = it }

            val batch = db.batch()
            // Canonical set strips any legacy keys that could trigger PERMISSION_DENIED
            batch.set(db.document(membershipPath), canonicalMembership)

            // Sync slot when ID/role/team/designation updates using canonical set
            if (!targetIsOwner && target.role != MemberRole.OWNER.key) {
                val slotCreatedAt: Any = oldSlotSnap?.getTimestamp("createdAt")
                    ?: memCreatedAt
                val createdBy = oldSlotSnap?.getString("createdByUid").orEmpty().ifBlank { callerUid }
                val canonicalSlot = mutableMapOf<String, Any>(
                    "workspaceId" to workspaceId,
                    "memberIdDisplay" to newDisplayId,
                    "memberIdNormalized" to newNormId,
                    "teamId" to primaryTeamId,
                    "teamName" to primaryTeamName,
                    "role" to effectiveRole.key,
                    "designation" to cleanDesig,
                    "isTechMember" to effectiveTechFlag,
                    "claimedByUid" to targetUid,
                    "createdByUid" to createdBy,
                    "workspaceAdminUids" to adminList,
                    "createdAt" to slotCreatedAt,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                oldSlotSnap?.getString("createdByName")?.trim()?.take(100)?.takeIf { it.isNotBlank() }?.let { canonicalSlot["createdByName"] = it }
                oldSlotSnap?.getString("requestedByName")?.trim()?.take(100)?.takeIf { it.isNotBlank() }?.let { canonicalSlot["requestedByName"] = it }
                oldSlotSnap?.getString("approvedByName")?.trim()?.take(100)?.takeIf { it.isNotBlank() }?.let { canonicalSlot["approvedByName"] = it }
                val slotEmail = (oldSlotSnap?.getString("assignedEmail") ?: safeEmail).trim().take(120)
                if (slotEmail.isNotBlank()) canonicalSlot["assignedEmail"] = slotEmail

                if (target.memberIdNormalized != newNormId) {
                    batch.set(newSlotRef, canonicalSlot)
                    if (oldSlotSnap != null && oldSlotSnap.exists()) {
                        oldSlotRef?.let { batch.delete(it) }
                    }
                } else if (newSlotSnap != null && newSlotSnap.exists()) {
                    batch.set(newSlotRef, canonicalSlot)
                }
            }

            // Sync user account displayName using canonical self-healing payload
            if (isCallerOwner || targetUid == callerUid) {
                val userRef = db.collection("users").document(targetUid)
                val userSnap = userRef.get().await()
                if (userSnap.exists()) {
                    batch.set(
                        userRef,
                        buildCanonicalUserPayload(
                            uid = targetUid,
                            existingSnap = userSnap,
                            fallbackEmail = safeEmail,
                            displayNameOverride = cleanName,
                            forceGlobalOwner = if (targetIsOwner) true else null
                        )
                    )
                }
            }

            // Sync private/pii designation, fullName, and teamName when Admin/Owner edits or editing self
            if (isCallerAdmin || targetUid == callerUid) {
                val piiRef = wsRef.collection("memberships").document(targetUid)
                    .collection("private").document("pii")
                val piiSnap = piiRef.get().await()
                if (piiSnap.exists()) {
                    val piiCreatedAt: Any = piiSnap.getTimestamp("createdAt") ?: memCreatedAt
                    val rawPhone = piiSnap.getString("phoneNumber").orEmpty().filter(Char::isDigit)
                    val safePhone = if (rawPhone.length in 6..10) rawPhone else ""
                    val safeAadhaar = piiSnap.getString("aadhaarNumber").orEmpty().filter(Char::isDigit).take(12)
                    val safeDob = piiSnap.getString("dateOfBirth").orEmpty().take(20)
                    batch.set(
                        piiRef,
                        mapOf(
                            "uid" to targetUid,
                            "workspaceId" to workspaceId,
                            "fullName" to cleanName,
                            "email" to safeEmail,
                            "phoneNumber" to safePhone,
                            "aadhaarNumber" to safeAadhaar,
                            "dateOfBirth" to safeDob,
                            "designation" to cleanDesig,
                            "teamName" to primaryTeamName,
                            "createdAt" to piiCreatedAt,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }

            batch.update(
                wsRef,
                mapOf(
                    "adminUids" to adminList,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            // Self-heal systemConfig.ownerUid if the verified designated Owner edits while ownerUid was stale
            val shouldHealOwnerUid = isCallerDesignatedOwnerEmail && ownerUid != callerUid && sysSnap.exists()
            val shouldUpdateTech = isCallerOwner && effectiveTechFlag != target.isTechMember && sysSnap.exists()
            if (shouldHealOwnerUid || shouldUpdateTech) {
                val techUids = (sysSnap.get("techMemberUids") as? List<*>)?.filterIsInstance<String>()?.toMutableSet()
                    ?: mutableSetOf()
                if (shouldUpdateTech) {
                    if (effectiveTechFlag) {
                        if (!techUids.contains(targetUid) && techUids.size >= 10) {
                            return Result.failure(IllegalStateException("Maximum 10 Tech Members allowed."))
                        }
                        techUids.add(targetUid)
                    } else if (!targetIsOwner) {
                        techUids.remove(targetUid)
                    }
                }
                if (shouldHealOwnerUid) {
                    techUids.add(callerUid)
                }
                val sysPatch = mutableMapOf<String, Any>(
                    "techMemberUids" to techUids.toList().take(10),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (shouldHealOwnerUid) {
                    sysPatch["ownerUid"] = callerUid
                    sysPatch["ownerEmail"] = DESIGNATED_OWNER_EMAIL
                }
                batch.update(sysRef, sysPatch)
            }

            batch.commit().await()
            val actorName = (callerMembership?.displayName ?: auth.currentUser?.displayName ?: "Admin").trim().ifBlank { "Admin" }
            notifyOwnerOfActivity(
                workspaceId = workspaceId,
                actorUid = callerUid,
                title = "Member Updated: $cleanName",
                body = "$actorName updated $cleanName → ${cleanTeamNames.joinToString(", ")} (${effectiveRole.label}).",
                teamId = primaryTeamId,
                referenceId = targetUid
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, membershipPath, auth)
            Result.failure(e)
        }
    }

    suspend fun updateMemberSlot(
        workspaceId: String,
        oldNormalizedId: String,
        newRawMemberId: String,
        teamId: String,
        role: MemberRole,
        designation: String,
        isTechMember: Boolean,
        assignedEmail: String?
    ): Result<Unit> {
        val callerUid = requireUserId()
        val oldNorm = CryptoUtils.normalizeMemberId(oldNormalizedId)
        val oldPath = "workspaces/$workspaceId/memberSlots/$oldNorm"
        return try {
            if (!CryptoUtils.isValidFlexibleMemberId(newRawMemberId)) {
                return Result.failure(IllegalArgumentException("AERM ID must be 2–40 chars (letters, numbers, hyphens)."))
            }
            val newDisplayId = newRawMemberId.trim().take(40)
            val newNormId = CryptoUtils.normalizeMemberId(newDisplayId)

            val sysSnap = db.collection("systemConfig").document("global").get().await()
            val ownerUid = sysSnap.getString("ownerUid").orEmpty()
            val wsRef = db.collection("workspaces").document(workspaceId)
            val callerMembership = wsRef.collection("memberships").document(callerUid).get().await()
                .toObject(WorkspaceMembership::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            val isCallerAdmin = callerUid == ownerUid || callerMembership?.isAdminOrOwner() == true
            val isCallerCore = callerMembership?.isCore() == true
            if (!isCallerAdmin && !isCallerCore) {
                return Result.failure(IllegalStateException("Only Admin or Core can edit invites."))
            }
            if (!isCallerAdmin && role in listOf(MemberRole.CORE, MemberRole.ADMIN, MemberRole.OWNER)) {
                return Result.failure(IllegalStateException("Core can only assign Member, Team Leader, or Team Head roles."))
            }
            if (role == MemberRole.OWNER) {
                return Result.failure(IllegalStateException("Owner role is locked to $DESIGNATED_OWNER_EMAIL."))
            }

            val oldRef = db.document(oldPath)
            val oldSnap = oldRef.get().await()
            val oldSlot = oldSnap.toObject(MemberSlot::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: return Result.failure(IllegalStateException("Invite slot not found."))
            if (oldSlot.claimedByUid.isNotBlank()) {
                return Result.failure(IllegalStateException("This invite was already claimed. Edit the active member instead."))
            }
            if (!isCallerAdmin && oldSlot.createdByUid != callerUid) {
                return Result.failure(IllegalStateException("Core members can only edit pending invites they created."))
            }

            val wsMeta = wsRef.get().await().toObject(WorkspaceMeta::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: return Result.failure(IllegalStateException("Workspace not initialized."))
            val targetTeam = wsMeta.teams().firstOrNull { it.id == teamId.trim() }
                ?: return Result.failure(IllegalStateException("Select a valid team."))

            val allMembers = wsRef.collection("memberships").get().await()
                .toObjects(WorkspaceMembership::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            val allSlots = wsRef.collection("memberSlots").get().await()
                .toObjects(MemberSlot::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)

            if (newNormId != oldNorm) {
                if (allSlots.any { it.memberIdNormalized == newNormId } || allMembers.any { it.memberIdNormalized == newNormId }) {
                    return Result.failure(IllegalStateException("AERM ID '$newDisplayId' is already in use."))
                }
            }

            val cleanEmail = assignedEmail?.trim()?.lowercase(java.util.Locale.ROOT)?.take(120)?.takeIf { it.isNotBlank() }
            if (cleanEmail != null) {
                if (allMembers.any { it.email.trim().equals(cleanEmail, ignoreCase = true) }) {
                    return Result.failure(IllegalStateException("Email '$cleanEmail' is already registered."))
                }
                if (allSlots.any { it.memberIdNormalized != oldNorm && it.claimedByUid.isBlank() && it.assignedEmail?.equals(cleanEmail, ignoreCase = true) == true }) {
                    return Result.failure(IllegalStateException("Another active invite already exists for $cleanEmail."))
                }
            }

            val cleanDesig = designation.trim().ifBlank { role.label }.take(100)
            val callerIsOwnerForSlot = isOwnerIdentity(callerUid, ownerUid, callerMembership?.role, currentAuthEmail(callerMembership?.email))
            val effectiveTech = if (callerIsOwnerForSlot) isTechMember else false

            if (newNormId == oldNorm) {
                val updateMap = mutableMapOf<String, Any>(
                    "memberIdDisplay" to newDisplayId,
                    "teamId" to targetTeam.id,
                    "teamName" to targetTeam.name,
                    "role" to role.key,
                    "designation" to cleanDesig,
                    "isTechMember" to effectiveTech,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                updateMap["assignedEmail"] = cleanEmail ?: ""
                oldRef.update(updateMap).await()
            } else {
                val newRef = wsRef.collection("memberSlots").document(newNormId)
                val payload = mutableMapOf<String, Any>(
                    "workspaceId" to workspaceId,
                    "memberIdDisplay" to newDisplayId,
                    "memberIdNormalized" to newNormId,
                    "teamId" to targetTeam.id,
                    "teamName" to targetTeam.name,
                    "role" to role.key,
                    "designation" to cleanDesig,
                    "isTechMember" to effectiveTech,
                    "claimedByUid" to "",
                    "createdByUid" to oldSlot.createdByUid.ifBlank { callerUid },
                    "workspaceAdminUids" to oldSlot.workspaceAdminUids.ifEmpty { wsMeta.adminUids },
                    "createdAt" to (oldSnap.getTimestamp("createdAt") ?: FieldValue.serverTimestamp()),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (cleanEmail != null) {
                    payload["assignedEmail"] = cleanEmail
                }
                val batch = db.batch()
                batch.set(newRef, payload)
                batch.delete(oldRef)
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, oldPath, auth)
            Result.failure(e)
        }
    }

    suspend fun getMemberPrivatePii(workspaceId: String, memberUid: String): Result<MemberPrivatePii?> {
        requireUserId()
        val path = "workspaces/$workspaceId/memberships/$memberUid/private/pii"
        return try {
            val snap = db.document(path).get().await()
            Result.success(snap.toObject(MemberPrivatePii::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path, auth)
            Result.failure(e)
        }
    }

    // -------------------------------------------------------------------------
    // Tasks & Real-Time Checkpoints
    // -------------------------------------------------------------------------
    fun observeTasks(
        workspaceId: String,
        viewerUid: String,
        isAdminOrOwner: Boolean = false,
        teamIds: List<String> = emptyList()
    ): Flow<List<WorkspaceTask>> = flow {
        val colPath = "workspaces/$workspaceId/tasks"
        val baseRef = db.collection("workspaces").document(workspaceId).collection("tasks")
        val qTeams = teamIds.map { it.trim() }.filter { it.isNotBlank() && it != "executive" }.distinct().take(10)
        if (isAdminOrOwner) {
            emitAll(
                baseRef.snapshots()
                    .map { snap ->
                        snap.toObjects(WorkspaceTask::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            .sortedBy { if (it.deadlineEpochMs > 0L) it.deadlineEpochMs else Long.MAX_VALUE }
                    }
                    .catch { e ->
                        handleCatch(e, OperationType.LIST, colPath, viewerUid)
                        throw e
                    }
            )
            return@flow
        }
        val viewerFlow = baseRef.whereArrayContains("allowedViewerUids", viewerUid)
            .snapshots()
            .map { snap ->
                snap.toObjects(WorkspaceTask::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
            .catch { emit(emptyList()) }

        if (qTeams.isEmpty()) {
            emitAll(
                viewerFlow.map { list ->
                    list.sortedBy { if (it.deadlineEpochMs > 0L) it.deadlineEpochMs else Long.MAX_VALUE }
                }
            )
            return@flow
        }
        val teamQuery = if (qTeams.size == 1) {
            baseRef.whereEqualTo("teamId", qTeams.first())
        } else {
            baseRef.whereIn("teamId", qTeams)
        }
        val teamFlow = teamQuery.snapshots()
            .map { snap ->
                snap.toObjects(WorkspaceTask::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
            .catch { e ->
                handleCatch(e, OperationType.LIST, colPath, viewerUid)
                throw e
            }
        emitAll(
            kotlinx.coroutines.flow.combine(teamFlow, viewerFlow) { byTeam, byViewer ->
                (byTeam + byViewer)
                    .distinctBy { it.id }
                    .sortedBy { if (it.deadlineEpochMs > 0L) it.deadlineEpochMs else Long.MAX_VALUE }
            }
        )
    }

    suspend fun createTask(
        workspaceId: String,
        title: String,
        description: String,
        teamId: String,
        teamName: String,
        assigneeUids: List<String>,
        assigneeNames: List<String>,
        allowedViewerUids: List<String>,
        deadlineEpochMs: Long,
        requiredHours: Long,
        checkpointTitles: List<String>,
        createdByName: String,
        notifyTeamMembers: List<WorkspaceMembership>,
        isPriority: Boolean = false,
        teamIds: List<String> = emptyList(),
        teamNames: List<String> = emptyList()
    ): Result<String> {
        val uid = requireUserId()
        val taskId = UUID.randomUUID().toString()
        val taskPath = "workspaces/$workspaceId/tasks/$taskId"
        return try {
            val cleanTeamId = teamId.trim().take(60)
            require(cleanTeamId.isNotBlank() && cleanTeamId != "executive") {
                "Create or select a valid team before assigning a task."
            }
            val cleanTitle = title.trim().ifBlank { "Team Task" }.take(140)
            val cleanDescription = description.trim().take(2000)
            val cleanTeamIds = (teamIds.map { it.trim().take(60) }.filter { it.isNotBlank() && it != "executive" } + cleanTeamId).distinct().take(15)
            val cleanTeamNames = (teamNames.map { it.trim().take(80) }.filter { it.isNotBlank() } + teamName.trim().ifBlank { cleanTeamId }.take(80)).distinct().take(15)
            val cleanTeamName = if (cleanTeamNames.size > 1) cleanTeamNames.joinToString(", ").take(80) else cleanTeamNames.first()
            val cleanHours = requiredHours.coerceIn(0L, 5000L)
            val safeCreatedBy = createdByName.trim().ifBlank { "Member" }.take(100)
            val cleanCheckpoints = checkpointTitles.map { it.trim() }.filter { it.isNotBlank() }.take(30)
                .ifEmpty { listOf("Initial Draft", "Review", "Completed") }
            val cpIds = cleanCheckpoints.indices.map { "cp_${it + 1}" }
            val cpFlags = cleanCheckpoints.map { false }
            val cpClearedBy = cleanCheckpoints.map { "" }
            val cleanAssigneeUids = assigneeUids.distinct().take(50)
            val cleanAssigneeNames = assigneeNames.take(50)
            val viewers = (allowedViewerUids + cleanAssigneeUids + uid).distinct().take(200)
            val nowMs = System.currentTimeMillis()
            val initialAcceptedUids = if (isPriority) cleanAssigneeUids else emptyList()
            val initialAcceptedMap = if (isPriority) cleanAssigneeUids.associateWith { nowMs } else emptyMap()
            val initialStatus = if (isPriority) TaskStatus.ONGOING.key else TaskStatus.NOT_STARTED.key

            val batch = db.batch()
            batch.set(
                db.document(taskPath),
                mapOf(
                    "workspaceId" to workspaceId,
                    "title" to cleanTitle,
                    "description" to cleanDescription,
                    "teamId" to cleanTeamId,
                    "teamName" to cleanTeamName,
                    "teamIds" to cleanTeamIds,
                    "teamNames" to cleanTeamNames,
                    "assigneeUids" to cleanAssigneeUids,
                    "assigneeNames" to cleanAssigneeNames,
                    "allowedViewerUids" to viewers,
                    "deadlineEpochMs" to deadlineEpochMs.coerceAtLeast(0L),
                    "requiredHours" to cleanHours,
                    "status" to initialStatus,
                    "checkpointIds" to cpIds,
                    "checkpointTitles" to cleanCheckpoints,
                    "checkpointDoneFlags" to cpFlags,
                    "checkpointCompletedBy" to cpClearedBy,
                    "acceptedByUids" to initialAcceptedUids,
                    "acceptedAtByUid" to initialAcceptedMap,
                    "requiresAcceptance" to !isPriority,
                    "isPriority" to isPriority,
                    "createdByUid" to uid,
                    "createdByName" to safeCreatedBy,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            // Targeted in-app notifications strictly for that team's members (including multi-team members)
            val assigneeLabel = cleanAssigneeNames.takeIf { it.isNotEmpty() }?.joinToString(", ") ?: cleanTeamName
            val notifTitle = if (isPriority) {
                "PRIORITY Task ($cleanTeamName): $cleanTitle"
            } else {
                "New Task Request ($cleanTeamName): $cleanTitle"
            }
            val notifBody = if (isPriority) {
                "Priority task auto-accepted in Ongoing • Assigned to: $assigneeLabel • By $safeCreatedBy ($cleanHours hrs)."
            } else {
                "Assigned to: $assigneeLabel • By $safeCreatedBy ($cleanHours hrs). Tap to accept task."
            }
            val (ownerUid, _) = resolveOwnerAndPushConfig()
            val teamMemberUids = notifyTeamMembers
                .filter { it.canReceiveNotificationsAndEmails() && (it.belongsToTeam(cleanTeamId) || it.uid in cleanAssigneeUids) }
                .map { it.uid }
            val ownerMemberUids = notifyTeamMembers
                .filter { it.role == MemberRole.OWNER.key || it.email.equals(DESIGNATED_OWNER_EMAIL, ignoreCase = true) }
                .map { it.uid }
            val targetNotifyUids = (teamMemberUids + ownerMemberUids + listOfNotNull(ownerUid.takeIf { it.isNotBlank() }))
                .distinct()
                .take(450)
            targetNotifyUids.forEach { recipientUid ->
                val notifId = "task_${taskId}_${recipientUid}"
                val notifRef = db.collection("workspaces").document(workspaceId)
                    .collection("notifications").document(notifId)
                batch.set(
                    notifRef,
                    mapOf(
                        "workspaceId" to workspaceId,
                        "recipientUid" to recipientUid,
                        "senderUid" to uid,
                        "teamId" to cleanTeamId,
                        "type" to "task",
                        "title" to notifTitle.take(140),
                        "body" to notifBody.take(600),
                        "referenceId" to taskId,
                        "isRead" to false,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            batch.commit().await()
            dispatchInstantPush(
                recipientUids = targetNotifyUids,
                title = notifTitle,
                body = notifBody,
                type = "task",
                referenceId = taskId,
                notificationId = "task_$taskId"
            )
            Result.success(taskId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, taskPath, auth)
            Result.failure(e)
        }
    }

    suspend fun acceptTask(
        workspaceId: String,
        task: WorkspaceTask,
        accepterName: String
    ): Result<Unit> {
        val uid = requireUserId()
        val taskPath = "workspaces/$workspaceId/tasks/${task.id}"
        return try {
            val safeName = accepterName.trim().ifBlank { "Member" }.take(100)
            val nowMs = System.currentTimeMillis()
            db.runTransaction { tx ->
                val ref = db.document(taskPath)
                val snap = tx.get(ref)
                val current = snap.toObject(WorkspaceTask::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?: throw IllegalStateException("Task not found.")
                if (current.status == TaskStatus.COMPLETED.key) return@runTransaction
                val updatedAccepted = (current.acceptedByUids + uid).distinct().take(50)
                val updatedMap = current.acceptedAtByUid.toMutableMap().apply {
                    if (!containsKey(uid)) put(uid, nowMs)
                }
                val newStatus = if (current.status == TaskStatus.NOT_STARTED.key) TaskStatus.ONGOING.key else current.status
                tx.update(
                    ref,
                    mapOf(
                        "acceptedByUids" to updatedAccepted,
                        "acceptedAtByUid" to updatedMap,
                        "status" to newStatus,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()

            // Notify task creator AND Organization Owner when assignee accepts
            val (ownerUid, _) = resolveOwnerAndPushConfig()
            val acceptTargets = listOfNotNull(
                task.createdByUid.takeIf { it.isNotBlank() && it != uid },
                ownerUid.takeIf { it.isNotBlank() && it != uid }
            ).distinct()
            val accTitle = "Task Accepted: ${task.title}".take(140)
            val accBody = "$safeName accepted '${task.title}' (${task.teamName}).".take(600)
            acceptTargets.forEach { targetUid ->
                runCatching {
                    val notifId = "task_acc_${task.id}_${uid}_${targetUid.take(8)}".take(128)
                    db.collection("workspaces").document(workspaceId)
                        .collection("notifications").document(notifId)
                        .set(
                            mapOf(
                                "workspaceId" to workspaceId,
                                "recipientUid" to targetUid,
                                "senderUid" to uid,
                                "teamId" to task.teamId.ifBlank { "executive" }.take(60),
                                "type" to "task",
                                "title" to accTitle,
                                "body" to accBody,
                                "referenceId" to task.id,
                                "isRead" to false,
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                }
            }
            if (acceptTargets.isNotEmpty()) {
                dispatchInstantPush(
                    recipientUids = acceptTargets,
                    title = accTitle,
                    body = accBody,
                    type = "task",
                    referenceId = task.id
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, taskPath, auth)
            Result.failure(e)
        }
    }

    suspend fun toggleTaskCheckpoint(
        workspaceId: String,
        taskId: String,
        checkpointIndex: Int,
        isDone: Boolean,
        completedByName: String = ""
    ): Result<TaskStatus> {
        val actorUid = requireUserId()
        val taskPath = "workspaces/$workspaceId/tasks/$taskId"
        return try {
            val safeActor = completedByName.trim().take(100)
            var taskTitle = "Task"
            var taskTeamId = "executive"
            var cpTitle = "Checkpoint"
            val newStatus = db.runTransaction { tx ->
                val ref = db.document(taskPath)
                val snap = tx.get(ref)
                val task = snap.toObject(WorkspaceTask::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?: throw IllegalStateException("Task not found.")
                val flags = task.checkpointDoneFlags.toMutableList()
                require(checkpointIndex in flags.indices) { "Invalid checkpoint index." }
                flags[checkpointIndex] = isDone
                taskTitle = task.title
                taskTeamId = task.teamId
                cpTitle = task.checkpointTitles.getOrElse(checkpointIndex) { "Checkpoint ${checkpointIndex + 1}" }

                val clearedBy = MutableList(flags.size) { i ->
                    task.checkpointCompletedBy.getOrElse(i) { "" }
                }
                clearedBy[checkpointIndex] = if (isDone) safeActor else ""

                val doneCount = flags.count { it }
                val computedStatus = when {
                    doneCount == 0 -> TaskStatus.NOT_STARTED
                    doneCount == flags.size -> TaskStatus.COMPLETED
                    else -> TaskStatus.ONGOING
                }

                tx.update(
                    ref,
                    mapOf(
                        "checkpointDoneFlags" to flags,
                        "checkpointCompletedBy" to clearedBy,
                        "status" to computedStatus.key,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                computedStatus
            }.await()
            val verb = if (isDone) "cleared" else "reopened"
            val actorLabel = safeActor.ifBlank { "A member" }
            notifyOwnerOfActivity(
                workspaceId = workspaceId,
                actorUid = actorUid,
                title = "Checkpoint ${if (isDone) "Cleared" else "Updated"}: $taskTitle",
                body = "$actorLabel $verb '$cpTitle' on '$taskTitle' (${newStatus.label}).",
                teamId = taskTeamId,
                referenceId = taskId
            )
            Result.success(newStatus)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, taskPath, auth)
            Result.failure(e)
        }
    }

    suspend fun deleteTask(workspaceId: String, taskId: String): Result<Unit> {
        requireUserId()
        val taskPath = "workspaces/$workspaceId/tasks/$taskId"
        return try {
            db.document(taskPath).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, taskPath, auth)
            Result.failure(e)
        }
    }

    suspend fun updateTaskAssignees(
        workspaceId: String,
        task: WorkspaceTask,
        newAssigneeUids: List<String>,
        newAssigneeNames: List<String>,
        updatedByName: String
    ): Result<Unit> {
        val uid = requireUserId()
        val taskPath = "workspaces/$workspaceId/tasks/${task.id}"
        return try {
            val cleanUids = newAssigneeUids.distinct().take(50)
            val cleanNames = newAssigneeNames.take(50)
            val viewers = (task.allowedViewerUids + cleanUids + uid).distinct().take(200)
            val batch = db.batch()
            batch.update(
                db.document(taskPath),
                mapOf(
                    "assigneeUids" to cleanUids,
                    "assigneeNames" to cleanNames,
                    "allowedViewerUids" to viewers,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            val (ownerUid, _) = resolveOwnerAndPushConfig()
            val newlyAdded = cleanUids.filter { it !in task.assigneeUids }
            val assignNotifyTargets = (newlyAdded + listOfNotNull(ownerUid.takeIf { it.isNotBlank() && newlyAdded.isNotEmpty() }))
                .distinct()
                .take(50)
            val safeBy = updatedByName.trim().ifBlank { "Team Lead" }.take(100)
            val assignTitle = "Assigned to Task: ${task.title}".take(140)
            val assignBody = "$safeBy updated assignees on ${task.title} (${task.teamName}).".take(600)
            assignNotifyTargets.forEach { targetUid ->
                val notifId = "task_assign_${task.id}_${targetUid}_${System.currentTimeMillis()}".take(128)
                batch.set(
                    db.collection("workspaces").document(workspaceId).collection("notifications").document(notifId),
                    mapOf(
                        "workspaceId" to workspaceId,
                        "recipientUid" to targetUid,
                        "senderUid" to uid,
                        "teamId" to task.teamId,
                        "type" to "task",
                        "title" to assignTitle,
                        "body" to assignBody,
                        "referenceId" to task.id,
                        "isRead" to false,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            if (assignNotifyTargets.isNotEmpty()) {
                dispatchInstantPush(
                    recipientUids = assignNotifyTargets,
                    title = assignTitle,
                    body = assignBody,
                    type = "task",
                    referenceId = task.id
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, taskPath, auth)
            Result.failure(e)
        }
    }

    suspend fun updateTask(
        workspaceId: String,
        task: WorkspaceTask,
        title: String,
        description: String,
        teamId: String,
        teamName: String,
        assigneeUids: List<String>,
        assigneeNames: List<String>,
        allowedViewerUids: List<String>,
        deadlineEpochMs: Long,
        requiredHours: Long,
        checkpointTitles: List<String>
    ): Result<Unit> {
        val uid = requireUserId()
        val taskPath = "workspaces/$workspaceId/tasks/${task.id}"
        return try {
            val cleanTeamId = teamId.trim().take(60)
            require(cleanTeamId.isNotBlank() && cleanTeamId != "executive") { "Select a valid team." }
            val cleanTitle = title.trim().ifBlank { "Team Task" }.take(140)
            val cleanDescription = description.trim().take(2000)
            val cleanTeamName = teamName.trim().ifBlank { cleanTeamId }.take(80)
            val cleanHours = requiredHours.coerceIn(0L, 5000L)
            val cleanCheckpoints = checkpointTitles.map { it.trim() }.filter { it.isNotBlank() }.take(30)
                .ifEmpty { listOf("Initial Draft", "Review", "Completed") }

            // Preserve done state where existing checkpoint titles match
            val oldDoneByTitle = task.checkpoints().associate { it.title.trim().lowercase() to it.isDone }
            val cpIds = cleanCheckpoints.indices.map { "cp_${it + 1}" }
            val cpFlags = cleanCheckpoints.indices.map { idx ->
                val t = cleanCheckpoints[idx].lowercase()
                oldDoneByTitle[t] ?: task.checkpointDoneFlags.getOrElse(idx) { false }
            }
            val doneCount = cpFlags.count { it }
            val computedStatus = when {
                doneCount == 0 -> TaskStatus.NOT_STARTED
                doneCount == cpFlags.size -> TaskStatus.COMPLETED
                else -> TaskStatus.ONGOING
            }

            val cleanAssigneeUids = assigneeUids.distinct().take(50)
            val cleanAssigneeNames = assigneeNames.take(50)
            val viewers = (allowedViewerUids + cleanAssigneeUids + uid).distinct().take(200)

            db.document(taskPath).update(
                mapOf(
                    "title" to cleanTitle,
                    "description" to cleanDescription,
                    "teamId" to cleanTeamId,
                    "teamName" to cleanTeamName,
                    "assigneeUids" to cleanAssigneeUids,
                    "assigneeNames" to cleanAssigneeNames,
                    "allowedViewerUids" to viewers,
                    "deadlineEpochMs" to deadlineEpochMs.coerceAtLeast(0L),
                    "requiredHours" to cleanHours,
                    "status" to computedStatus.key,
                    "checkpointIds" to cpIds,
                    "checkpointTitles" to cleanCheckpoints,
                    "checkpointDoneFlags" to cpFlags,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, taskPath, auth)
            Result.failure(e)
        }
    }

    // -------------------------------------------------------------------------
    // X-Inspired Main Activity Feed
    // -------------------------------------------------------------------------
    fun observeFeedPosts(workspaceId: String, viewerUid: String): Flow<List<FeedPost>> = flow {
        val colPath = "workspaces/$workspaceId/feedPosts"
        emitAll(
            db.collection("workspaces").document(workspaceId).collection("feedPosts")
                .limit(60)
                .snapshots()
                .map { snap ->
                    snap.toObjects(FeedPost::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { e ->
                    handleCatch(e, OperationType.LIST, colPath, viewerUid)
                    throw e
                }
        )
    }

    suspend fun publishFeedPost(
        workspaceId: String,
        authorName: String,
        teamId: String,
        teamName: String,
        caption: String,
        linkedTaskId: String?,
        fileName: String,
        mimeType: String,
        sizeBytes: Long,
        driveFileId: String,
        driveWebUrl: String,
        storageOwnerEmail: String,
        workspaceMemberUids: List<String>
    ): Result<String> {
        val uid = requireUserId()
        val postId = UUID.randomUUID().toString()
        val path = "workspaces/$workspaceId/feedPosts/$postId"
        return try {
            val safeAuthorName = authorName.trim().ifBlank { "Member" }.take(100)
            val safeTeamId = teamId.trim().ifBlank { "executive" }.take(60)
            val safeTeamName = teamName.trim().ifBlank { "Organization" }.take(80)
            val safeCaption = caption.trim().ifBlank { "Work update" }.take(1000)
            val safeFileName = fileName.trim().ifBlank { "attachment" }.take(200)
            val safeMimeType = mimeType.trim().ifBlank { "application/octet-stream" }.take(120)
            val safeDriveFileId = driveFileId.trim().ifBlank { "file_$postId" }.take(200)
            val safeDriveWebUrl = driveWebUrl.trim().ifBlank { "https://drive.google.com" }.take(500)
            val safeOwnerEmail = storageOwnerEmail.trim().let { if (it.length >= 3) it else "member@aerm.local" }.take(120)
            val safeViewers = (workspaceMemberUids + uid).distinct().take(200)
            val safeLinkedTaskId = linkedTaskId?.trim()?.takeIf { it.isNotEmpty() }?.take(128)

            val payload = mutableMapOf<String, Any>(
                "workspaceId" to workspaceId,
                "authorUid" to uid,
                "authorName" to safeAuthorName,
                "teamId" to safeTeamId,
                "teamName" to safeTeamName,
                "caption" to safeCaption,
                "fileName" to safeFileName,
                "mimeType" to safeMimeType,
                "sizeBytes" to sizeBytes.coerceAtLeast(0L),
                "driveFileId" to safeDriveFileId,
                "driveWebUrl" to safeDriveWebUrl,
                "storageOwnerEmail" to safeOwnerEmail,
                "allowedViewerUids" to safeViewers,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (safeLinkedTaskId != null) {
                payload["linkedTaskId"] = safeLinkedTaskId
            }
            db.document(path).set(payload).await()
            Result.success(postId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path, auth)
            Result.failure(e)
        }
    }

    suspend fun publishFeedPostWithInlineAttachment(
        workspaceId: String,
        authorName: String,
        teamId: String,
        teamName: String,
        caption: String,
        linkedTaskId: String?,
        fileName: String,
        mimeType: String,
        sizeBytes: Long,
        dataBase64: String,
        storageOwnerEmail: String,
        workspaceMemberUids: List<String>
    ): Result<String> {
        val uid = requireUserId()
        val postId = UUID.randomUUID().toString()
        val postPath = "workspaces/$workspaceId/feedPosts/$postId"
        val attachmentPath = "$postPath/attachment/file"
        return try {
            val safeAuthorName = authorName.trim().ifBlank { "Member" }.take(100)
            val safeTeamId = teamId.trim().ifBlank { "executive" }.take(60)
            val safeTeamName = teamName.trim().ifBlank { "Organization" }.take(80)
            val safeCaption = caption.trim().ifBlank { "Work update" }.take(1000)
            val safeFileName = fileName.trim().ifBlank { "attachment" }.take(200)
            val safeMimeType = mimeType.trim().ifBlank { "application/octet-stream" }.take(120)
            val safeOwnerEmail = storageOwnerEmail.trim().let { if (it.length >= 3) it else "member@aerm.local" }.take(120)
            val safeViewers = (workspaceMemberUids + uid).distinct().take(200)
            val safeLinkedTaskId = linkedTaskId?.trim()?.takeIf { it.isNotEmpty() }?.take(128)
            val safeSize = sizeBytes.coerceIn(0L, 700_000L)

            val postPayload = mutableMapOf<String, Any>(
                "workspaceId" to workspaceId,
                "authorUid" to uid,
                "authorName" to safeAuthorName,
                "teamId" to safeTeamId,
                "teamName" to safeTeamName,
                "caption" to safeCaption,
                "fileName" to safeFileName,
                "mimeType" to safeMimeType,
                "sizeBytes" to safeSize,
                "driveFileId" to "inline_$postId",
                "driveWebUrl" to "aerm://attachment/$postId",
                "storageOwnerEmail" to safeOwnerEmail,
                "allowedViewerUids" to safeViewers,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (safeLinkedTaskId != null) {
                postPayload["linkedTaskId"] = safeLinkedTaskId
            }

            val attachmentPayload = mapOf(
                "workspaceId" to workspaceId,
                "postId" to postId,
                "authorUid" to uid,
                "fileName" to safeFileName,
                "mimeType" to safeMimeType,
                "sizeBytes" to safeSize,
                "dataBase64" to dataBase64,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )

            val batch = db.batch()
            batch.set(db.document(postPath), postPayload)
            batch.set(db.document(attachmentPath), attachmentPayload)
            batch.commit().await()
            Result.success(postId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, attachmentPath, auth)
            Result.failure(e)
        }
    }

    suspend fun getInlineAttachment(workspaceId: String, postId: String): Result<FeedAttachment?> {
        requireUserId()
        val path = "workspaces/$workspaceId/feedPosts/$postId/attachment/file"
        return try {
            val snap = db.document(path).get().await()
            Result.success(snap.toObject(FeedAttachment::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path, auth)
            Result.failure(e)
        }
    }

    suspend fun updateFeedPost(
        workspaceId: String,
        postId: String,
        caption: String,
        linkedTaskId: String?
    ): Result<Unit> {
        requireUserId()
        val path = "workspaces/$workspaceId/feedPosts/$postId"
        return try {
            val safeCaption = caption.trim().ifBlank { "Work update" }.take(1000)
            val safeLinked = linkedTaskId?.trim()?.take(128).orEmpty()
            db.document(path).update(
                mapOf(
                    "caption" to safeCaption,
                    "linkedTaskId" to safeLinked,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path, auth)
            Result.failure(e)
        }
    }

    suspend fun deleteFeedPost(
        workspaceId: String,
        postId: String,
        isInlineAttachment: Boolean
    ): Result<Unit> {
        requireUserId()
        val postPath = "workspaces/$workspaceId/feedPosts/$postId"
        return try {
            val batch = db.batch()
            if (isInlineAttachment) {
                val attachRef = db.document("$postPath/attachment/file")
                if (attachRef.get().await().exists()) {
                    batch.delete(attachRef)
                }
            }
            batch.delete(db.document(postPath))
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, postPath, auth)
            Result.failure(e)
        }
    }

    // -------------------------------------------------------------------------
    // Meetings & Calendar
    // -------------------------------------------------------------------------
    fun observeMeetings(
        workspaceId: String,
        viewerUid: String,
        isAdminOrOwner: Boolean = false,
        teamIds: List<String> = emptyList()
    ): Flow<List<WorkspaceMeeting>> = flow {
        val colPath = "workspaces/$workspaceId/meetings"
        val baseRef = db.collection("workspaces").document(workspaceId).collection("meetings")
        val qTeams = (listOf("all") + teamIds.map { it.trim() }.filter { it.isNotBlank() && it != "executive" })
            .distinct()
            .take(10)
        if (isAdminOrOwner) {
            emitAll(
                baseRef.snapshots()
                    .map { snap ->
                        snap.toObjects(WorkspaceMeeting::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            .sortedBy { it.scheduledAtEpochMs }
                    }
                    .catch { e ->
                        handleCatch(e, OperationType.LIST, colPath, viewerUid)
                        throw e
                    }
            )
        } else {
            val teamFlow = baseRef.whereIn("targetTeamId", qTeams).snapshots()
                .map { it.toObjects(WorkspaceMeeting::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            val invitedFlow = baseRef.whereArrayContains("allowedViewerUids", viewerUid).snapshots()
                .map { it.toObjects(WorkspaceMeeting::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            emitAll(
                combine(teamFlow, invitedFlow) { byTeam, byInvite ->
                    (byTeam + byInvite)
                        .distinctBy { it.id }
                        .sortedBy { it.scheduledAtEpochMs }
                }.catch { e ->
                    handleCatch(e, OperationType.LIST, colPath, viewerUid)
                    throw e
                }
            )
        }
    }

    suspend fun scheduleMeeting(
        workspaceId: String,
        subject: String,
        description: String,
        platform: MeetingPlatform,
        meetingLink: String,
        scheduledAtEpochMs: Long,
        organizerName: String,
        scope: String,
        targetTeamId: String,
        targetTeamName: String,
        recipients: List<WorkspaceMembership>,
        workspaceAdminUids: List<String>,
        targetTeamIds: List<String> = emptyList(),
        targetTeamNames: List<String> = emptyList(),
        invitedMemberUids: List<String> = emptyList(),
        invitedMemberNames: List<String> = emptyList(),
        organizerTeamIdFallback: String = "executive"
    ): Result<String> {
        val uid = requireUserId()
        val meetingId = UUID.randomUUID().toString()
        val meetingPath = "workspaces/$workspaceId/meetings/$meetingId"
        return try {
            val cleanInvitedUids = invitedMemberUids.map { it.trim() }.filter { it.isNotBlank() }.distinct().take(100)
            val cleanInvitedNames = invitedMemberNames.map { it.trim() }.filter { it.isNotBlank() }.take(100)
            val cleanMultiTeamIds = targetTeamIds.map { it.trim() }.filter { it.isNotBlank() && it != "all" && it != "executive" }.distinct().take(30)
            val cleanMultiTeamNames = targetTeamNames.map { it.trim() }.filter { it.isNotBlank() }.take(30)

            val safeScope = when (scope) {
                "all_teams" -> "all_teams"
                "multi_team" -> if (cleanMultiTeamIds.size > 1) "multi_team" else if (cleanMultiTeamIds.size == 1) "specific_team" else "individual"
                "individual" -> "individual"
                else -> "specific_team"
            }

            val safeTargetTeamId = when (safeScope) {
                "all_teams" -> "all"
                "multi_team" -> "multi"
                "individual" -> "individual"
                else -> (cleanMultiTeamIds.firstOrNull() ?: targetTeamId.trim()).take(60)
            }
            if (safeScope == "specific_team") {
                require(safeTargetTeamId.isNotBlank() && safeTargetTeamId != "all" && safeTargetTeamId != "executive") {
                    "Select a valid team for this meeting."
                }
            }
            if (safeScope == "multi_team") {
                require(cleanMultiTeamIds.isNotEmpty()) { "Select at least one team for this meeting." }
            }
            if (safeScope == "individual") {
                require(cleanInvitedUids.isNotEmpty()) { "Select at least one member for an individual meeting." }
            }

            val finalTeamIds = when (safeScope) {
                "multi_team" -> cleanMultiTeamIds
                "specific_team" -> listOf(safeTargetTeamId)
                else -> emptyList()
            }
            val finalTeamNames = when (safeScope) {
                "multi_team" -> cleanMultiTeamNames.ifEmpty { cleanMultiTeamIds }
                "specific_team" -> listOf(
                    (cleanMultiTeamNames.firstOrNull() ?: targetTeamName.trim()).ifBlank { safeTargetTeamId }.take(80)
                )
                else -> emptyList()
            }
            val safeTargetTeamName = when (safeScope) {
                "all_teams" -> "All Teams"
                "multi_team" -> finalTeamNames.joinToString(", ").ifBlank { "Multiple Teams" }.take(160)
                "individual" -> {
                    val label = if (cleanInvitedNames.size <= 2) cleanInvitedNames.joinToString(", ")
                    else "${cleanInvitedNames.take(2).joinToString(", ")} +${cleanInvitedNames.size - 2}"
                    "Direct: ${label.ifBlank { "Selected Members" }}".take(160)
                }
                else -> finalTeamNames.firstOrNull()?.take(160) ?: safeTargetTeamId
            }

            val safeSubject = subject.trim().ifBlank { "Team Meeting" }.take(140)
            val safeDesc = description.trim().take(1000)
            val safeLink = meetingLink.trim().ifBlank { "https://meet.google.com" }.take(500)
            val safeOrganizer = organizerName.trim().ifBlank { "Organizer" }.take(100)

            val targetMembers = when (safeScope) {
                "all_teams" -> recipients
                "multi_team" -> recipients.filter { m ->
                    finalTeamIds.any { m.belongsToTeam(it) } || m.uid in cleanInvitedUids
                }
                "individual" -> recipients.filter { it.uid in cleanInvitedUids }
                else -> recipients.filter { it.belongsToTeam(safeTargetTeamId) || it.uid in cleanInvitedUids }
            }.distinctBy { it.uid }

            val viewers = (targetMembers.map { it.uid } + cleanInvitedUids + workspaceAdminUids + uid).distinct().take(200)

            val batch = db.batch()
            batch.set(
                db.document(meetingPath),
                mapOf(
                    "workspaceId" to workspaceId,
                    "subject" to safeSubject,
                    "description" to safeDesc,
                    "platform" to platform.key,
                    "meetingLink" to safeLink,
                    "scheduledAtEpochMs" to scheduledAtEpochMs.coerceAtLeast(0L),
                    "organizerUid" to uid,
                    "organizerName" to safeOrganizer,
                    "scope" to safeScope,
                    "targetTeamId" to safeTargetTeamId,
                    "targetTeamName" to safeTargetTeamName,
                    "targetTeamIds" to finalTeamIds,
                    "targetTeamNames" to finalTeamNames,
                    "invitedMemberUids" to cleanInvitedUids,
                    "invitedMemberNames" to cleanInvitedNames,
                    "allowedViewerUids" to viewers,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            val audienceLabel = buildString {
                append(safeTargetTeamName)
                if (safeScope != "individual" && cleanInvitedNames.isNotEmpty()) {
                    append(" + ${cleanInvitedNames.size} invited")
                }
            }
            val (ownerUid, _) = resolveOwnerAndPushConfig()
            val ownerUidsFromList = recipients
                .filter { it.role == MemberRole.OWNER.key || it.email.equals(DESIGNATED_OWNER_EMAIL, ignoreCase = true) }
                .map { it.uid }
            val suspendedUids = recipients.filter { it.isSuspendedAccount() }.map { it.uid }.toSet()
            val notifRecipients = (targetMembers.map { it.uid } + cleanInvitedUids + ownerUidsFromList + listOfNotNull(ownerUid.takeIf { it.isNotBlank() }))
                .distinct()
                .filter { it !in suspendedUids }
                .take(450)
            val meetTitle = "Meeting: $safeSubject".take(140)
            val meetBody = "Scheduled by $safeOrganizer ($audienceLabel) on ${platform.label}.".take(600)
            notifRecipients.forEach { recipientUid ->
                val member = recipients.firstOrNull { it.uid == recipientUid }
                val notifId = "meet_${meetingId}_${recipientUid}"
                val notifRef = db.collection("workspaces").document(workspaceId)
                    .collection("notifications").document(notifId)
                val notifTeamId = when (safeScope) {
                    "specific_team" -> safeTargetTeamId
                    "multi_team" -> finalTeamIds.firstOrNull { member?.belongsToTeam(it) == true } ?: finalTeamIds.firstOrNull() ?: "all"
                    "individual" -> organizerTeamIdFallback.ifBlank { member?.teamId ?: "executive" }
                    else -> member?.teamId?.ifBlank { "all" } ?: "all"
                }.take(60)
                batch.set(
                    notifRef,
                    mapOf(
                        "workspaceId" to workspaceId,
                        "recipientUid" to recipientUid,
                        "senderUid" to uid,
                        "teamId" to notifTeamId,
                        "type" to "meeting",
                        "title" to meetTitle,
                        "body" to meetBody,
                        "referenceId" to meetingId,
                        "isRead" to false,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            batch.commit().await()
            dispatchInstantPush(
                recipientUids = notifRecipients,
                title = meetTitle,
                body = meetBody,
                type = "meeting",
                referenceId = meetingId,
                notificationId = "meet_$meetingId"
            )
            Result.success(meetingId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, meetingPath, auth)
            Result.failure(e)
        }
    }

    suspend fun deleteMeeting(workspaceId: String, meetingId: String): Result<Unit> {
        requireUserId()
        val meetingPath = "workspaces/$workspaceId/meetings/$meetingId"
        return try {
            db.document(meetingPath).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, meetingPath, auth)
            Result.failure(e)
        }
    }

    suspend fun softDeleteMeeting(
        workspaceId: String,
        meetingId: String,
        deletedByName: String
    ): Result<Unit> {
        val uid = requireUserId()
        val meetingPath = "workspaces/$workspaceId/meetings/$meetingId"
        return try {
            val cleanActor = deletedByName.trim().ifBlank { "Admin" }.take(100)
            db.document(meetingPath).update(
                mapOf(
                    "isDeleted" to true,
                    "deletedByUid" to uid,
                    "deletedByName" to cleanActor,
                    "deletedAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, meetingPath, auth)
            Result.failure(e)
        }
    }

    suspend fun deleteMeetingRequest(workspaceId: String, requestId: String): Result<Unit> {
        requireUserId()
        val path = "workspaces/$workspaceId/meetingRequests/$requestId"
        return try {
            db.document(path).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path, auth)
            Result.failure(e)
        }
    }

    data class MomAttachmentPayload(
        val fileName: String,
        val mimeType: String,
        val sizeBytes: Long,
        val base64Chunks: List<String>
    )

    suspend fun submitMeetingMomAndComplete(
        workspaceId: String,
        meeting: WorkspaceMeeting,
        momSummary: String,
        momFileName: String,
        momMimeType: String,
        momSizeBytes: Long,
        momBase64Chunks: List<String>,
        submittedByName: String
    ): Result<Unit> {
        val uid = requireUserId()
        val meetingPath = "workspaces/$workspaceId/meetings/${meeting.id}"
        return try {
            val cleanSummary = momSummary.trim().take(4000)
            val cleanChunks = momBase64Chunks.filter { it.isNotBlank() }
            val hasFile = cleanChunks.isNotEmpty() && momFileName.isNotBlank()
            require(cleanSummary.isNotBlank() || hasFile) {
                "Attach a MOM file or enter MOM notes before marking the meeting completed."
            }
            val cleanActor = submittedByName.trim().ifBlank { "Organizer" }.take(100)
            val cleanFileName = momFileName.trim().take(200)
            val cleanMimeType = momMimeType.trim().ifBlank { "application/octet-stream" }.take(120)
            val safeSize = if (hasFile) momSizeBytes.coerceIn(0L, 50_000_000L) else 0L
            val meetingRef = db.document(meetingPath)

            // Write additional chunks first (in groups of 5 to stay well under Firestore's 10 MiB batch cap)
            if (hasFile && cleanChunks.size > 1) {
                val extraIndices = (1 until cleanChunks.size).toList()
                extraIndices.chunked(5).forEach { group ->
                    val chunkBatch = db.batch()
                    group.forEach { idx ->
                        val chunkDocRef = meetingRef.collection("mom").document("chunk_$idx")
                        chunkBatch.set(
                            chunkDocRef,
                            mapOf(
                                "workspaceId" to workspaceId,
                                "postId" to meeting.id,
                                "authorUid" to uid,
                                "fileName" to cleanFileName,
                                "mimeType" to cleanMimeType,
                                "sizeBytes" to safeSize,
                                "dataBase64" to cleanChunks[idx],
                                "chunkCount" to cleanChunks.size,
                                "chunkIndex" to idx,
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                    chunkBatch.commit().await()
                }
            }

            val batch = db.batch()
            batch.update(
                meetingRef,
                mapOf(
                    "status" to "completed",
                    "momSummary" to cleanSummary,
                    "momFileName" to if (hasFile) cleanFileName else "",
                    "momMimeType" to if (hasFile) cleanMimeType else "",
                    "momSizeBytes" to safeSize,
                    "hasMomAttachment" to hasFile,
                    "momSubmittedByUid" to uid,
                    "momSubmittedByName" to cleanActor,
                    "momSubmittedAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            if (hasFile) {
                val momDocRef = meetingRef.collection("mom").document("file")
                batch.set(
                    momDocRef,
                    mapOf(
                        "workspaceId" to workspaceId,
                        "postId" to meeting.id,
                        "authorUid" to uid,
                        "fileName" to cleanFileName,
                        "mimeType" to cleanMimeType,
                        "sizeBytes" to safeSize,
                        "dataBase64" to cleanChunks.first(),
                        "chunkCount" to cleanChunks.size,
                        "chunkIndex" to 0,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, meetingPath, auth)
            Result.failure(e)
        }
    }

    suspend fun getMeetingMomAttachment(workspaceId: String, meetingId: String): Result<MomAttachmentPayload?> {
        requireUserId()
        val path = "workspaces/$workspaceId/meetings/$meetingId/mom/file"
        return try {
            val fileRef = db.document(path)
            val snap = fileRef.get().await()
            if (!snap.exists()) return Result.success(null)
            val firstChunk = snap.getString("dataBase64").orEmpty()
            if (firstChunk.isBlank()) return Result.success(null)
            val fileName = snap.getString("fileName").orEmpty()
            val mimeType = snap.getString("mimeType").orEmpty()
            val sizeBytes = snap.getLong("sizeBytes") ?: 0L
            val chunkCount = (snap.getLong("chunkCount") ?: 1L).toInt().coerceIn(1, 100)

            val chunks = mutableListOf(firstChunk)
            if (chunkCount > 1) {
                val momCol = db.collection("workspaces")
                    .document(workspaceId)
                    .collection("meetings")
                    .document(meetingId)
                    .collection("mom")
                for (idx in 1 until chunkCount) {
                    val chunkSnap = momCol.document("chunk_$idx").get().await()
                    val chunkData = chunkSnap.getString("dataBase64").orEmpty()
                    if (chunkData.isNotBlank()) {
                        chunks.add(chunkData)
                    }
                }
            }
            Result.success(
                MomAttachmentPayload(
                    fileName = fileName,
                    mimeType = mimeType,
                    sizeBytes = sizeBytes,
                    base64Chunks = chunks
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path, auth)
            Result.failure(e)
        }
    }

    suspend fun updateMeeting(
        workspaceId: String,
        meetingId: String,
        subject: String,
        description: String,
        platform: MeetingPlatform,
        meetingLink: String,
        scheduledAtEpochMs: Long,
        scope: String,
        targetTeamId: String,
        targetTeamName: String,
        recipients: List<WorkspaceMembership>,
        workspaceAdminUids: List<String>,
        targetTeamIds: List<String> = emptyList(),
        targetTeamNames: List<String> = emptyList(),
        invitedMemberUids: List<String> = emptyList(),
        invitedMemberNames: List<String> = emptyList()
    ): Result<Unit> {
        val uid = requireUserId()
        val meetingPath = "workspaces/$workspaceId/meetings/$meetingId"
        return try {
            val cleanInvitedUids = invitedMemberUids.map { it.trim() }.filter { it.isNotBlank() }.distinct().take(100)
            val cleanInvitedNames = invitedMemberNames.map { it.trim() }.filter { it.isNotBlank() }.take(100)
            val cleanMultiTeamIds = targetTeamIds.map { it.trim() }.filter { it.isNotBlank() && it != "all" && it != "executive" }.distinct().take(30)
            val cleanMultiTeamNames = targetTeamNames.map { it.trim() }.filter { it.isNotBlank() }.take(30)

            val safeScope = when (scope) {
                "all_teams" -> "all_teams"
                "multi_team" -> if (cleanMultiTeamIds.size > 1) "multi_team" else if (cleanMultiTeamIds.size == 1) "specific_team" else "individual"
                "individual" -> "individual"
                else -> "specific_team"
            }
            val safeTargetTeamId = when (safeScope) {
                "all_teams" -> "all"
                "multi_team" -> "multi"
                "individual" -> "individual"
                else -> (cleanMultiTeamIds.firstOrNull() ?: targetTeamId.trim()).take(60)
            }
            if (safeScope == "specific_team") {
                require(safeTargetTeamId.isNotBlank() && safeTargetTeamId != "all" && safeTargetTeamId != "executive") {
                    "Select a valid team for this meeting."
                }
            }
            if (safeScope == "multi_team") {
                require(cleanMultiTeamIds.isNotEmpty()) { "Select at least one team for this meeting." }
            }
            if (safeScope == "individual") {
                require(cleanInvitedUids.isNotEmpty()) { "Select at least one member for an individual meeting." }
            }

            val finalTeamIds = when (safeScope) {
                "multi_team" -> cleanMultiTeamIds
                "specific_team" -> listOf(safeTargetTeamId)
                else -> emptyList()
            }
            val finalTeamNames = when (safeScope) {
                "multi_team" -> cleanMultiTeamNames.ifEmpty { cleanMultiTeamIds }
                "specific_team" -> listOf(
                    (cleanMultiTeamNames.firstOrNull() ?: targetTeamName.trim()).ifBlank { safeTargetTeamId }.take(80)
                )
                else -> emptyList()
            }
            val safeTargetTeamName = when (safeScope) {
                "all_teams" -> "All Teams"
                "multi_team" -> finalTeamNames.joinToString(", ").ifBlank { "Multiple Teams" }.take(160)
                "individual" -> {
                    val label = if (cleanInvitedNames.size <= 2) cleanInvitedNames.joinToString(", ")
                    else "${cleanInvitedNames.take(2).joinToString(", ")} +${cleanInvitedNames.size - 2}"
                    "Direct: ${label.ifBlank { "Selected Members" }}".take(160)
                }
                else -> finalTeamNames.firstOrNull()?.take(160) ?: safeTargetTeamId
            }

            val safeSubject = subject.trim().ifBlank { "Team Meeting" }.take(140)
            val safeDesc = description.trim().take(1000)
            val safeLink = meetingLink.trim().ifBlank { "https://meet.google.com" }.take(500)
            val targetMembers = when (safeScope) {
                "all_teams" -> recipients
                "multi_team" -> recipients.filter { m ->
                    finalTeamIds.any { m.belongsToTeam(it) } || m.uid in cleanInvitedUids
                }
                "individual" -> recipients.filter { it.uid in cleanInvitedUids }
                else -> recipients.filter { it.belongsToTeam(safeTargetTeamId) || it.uid in cleanInvitedUids }
            }.distinctBy { it.uid }
            val viewers = (targetMembers.map { it.uid } + cleanInvitedUids + workspaceAdminUids + uid).distinct().take(200)

            db.document(meetingPath).update(
                mapOf(
                    "subject" to safeSubject,
                    "description" to safeDesc,
                    "platform" to platform.key,
                    "meetingLink" to safeLink,
                    "scheduledAtEpochMs" to scheduledAtEpochMs.coerceAtLeast(0L),
                    "scope" to safeScope,
                    "targetTeamId" to safeTargetTeamId,
                    "targetTeamName" to safeTargetTeamName,
                    "targetTeamIds" to finalTeamIds,
                    "targetTeamNames" to finalTeamNames,
                    "invitedMemberUids" to cleanInvitedUids,
                    "invitedMemberNames" to cleanInvitedNames,
                    "allowedViewerUids" to viewers,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, meetingPath, auth)
            Result.failure(e)
        }
    }

    // -------------------------------------------------------------------------
    // Meeting Requests (Team Leader requests -> Team Head / Admin approves)
    // -------------------------------------------------------------------------
    fun observeMeetingRequests(
        workspaceId: String,
        viewerUid: String,
        role: MemberRole,
        teamIds: List<String>
    ): Flow<List<MeetingRequest>> = flow {
        val colPath = "workspaces/$workspaceId/meetingRequests"
        val baseRef = db.collection("workspaces").document(workspaceId).collection("meetingRequests")
        val qTeams = teamIds.map { it.trim() }.filter { it.isNotBlank() && it != "executive" }.distinct().take(10)
        if (role == MemberRole.OWNER || role == MemberRole.ADMIN) {
            emitAll(
                baseRef.snapshots()
                    .map { snap ->
                        snap.toObjects(MeetingRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                    }
                    .catch { e ->
                        handleCatch(e, OperationType.LIST, colPath, viewerUid)
                        throw e
                    }
            )
        } else if (role == MemberRole.TEAM_HEAD && qTeams.isNotEmpty()) {
            val headQuery = if (qTeams.size == 1) baseRef.whereEqualTo("teamId", qTeams.first()) else baseRef.whereIn("teamId", qTeams)
            val ownQuery = baseRef.whereEqualTo("requestedByUid", viewerUid)
            emitAll(
                combine(
                    headQuery.snapshots().map { it.toObjects(MeetingRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) },
                    ownQuery.snapshots().map { it.toObjects(MeetingRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                ) { headReqs, ownReqs ->
                    (headReqs + ownReqs)
                        .distinctBy { it.id }
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }.catch { e ->
                    handleCatch(e, OperationType.LIST, colPath, viewerUid)
                    throw e
                }
            )
        } else {
            emitAll(
                baseRef.whereEqualTo("requestedByUid", viewerUid).snapshots()
                    .map { snap ->
                        snap.toObjects(MeetingRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                    }
                    .catch { e ->
                        handleCatch(e, OperationType.LIST, colPath, viewerUid)
                        throw e
                    }
            )
        }
    }

    suspend fun submitMeetingRequest(
        workspaceId: String,
        teamId: String,
        teamName: String,
        subject: String,
        description: String,
        platform: MeetingPlatform,
        meetingLink: String,
        scheduledAtEpochMs: Long,
        requestedByName: String,
        approvers: List<WorkspaceMembership>,
        invitedMemberUids: List<String> = emptyList(),
        invitedMemberNames: List<String> = emptyList()
    ): Result<String> {
        val uid = requireUserId()
        val requestId = UUID.randomUUID().toString()
        val path = "workspaces/$workspaceId/meetingRequests/$requestId"
        return try {
            val cleanTeamId = teamId.trim().take(60)
            require(cleanTeamId.isNotBlank() && cleanTeamId != "executive") {
                "Join a team before requesting a team meeting."
            }
            val cleanTeamName = teamName.trim().ifBlank { cleanTeamId }.take(80)
            val safeSubject = subject.trim().ifBlank { "Team Meeting Request" }.take(140)
            val safeDesc = description.trim().take(1000)
            val safeLink = meetingLink.trim().ifBlank { "https://meet.google.com" }.take(500)
            val safeRequester = requestedByName.trim().ifBlank { "Team Leader" }.take(100)
            val cleanInvitedUids = invitedMemberUids.map { it.trim() }.filter { it.isNotBlank() }.distinct().take(100)
            val cleanInvitedNames = invitedMemberNames.map { it.trim() }.filter { it.isNotBlank() }.take(100)

            val batch = db.batch()
            batch.set(
                db.document(path),
                mapOf(
                    "workspaceId" to workspaceId,
                    "requestedByUid" to uid,
                    "requestedByName" to safeRequester,
                    "teamId" to cleanTeamId,
                    "teamName" to cleanTeamName,
                    "subject" to safeSubject,
                    "description" to safeDesc,
                    "platform" to platform.key,
                    "meetingLink" to safeLink,
                    "scheduledAtEpochMs" to scheduledAtEpochMs.coerceAtLeast(0L),
                    "status" to "pending",
                    "reviewedByUid" to "",
                    "reviewedByName" to "",
                    "invitedMemberUids" to cleanInvitedUids,
                    "invitedMemberNames" to cleanInvitedNames,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            val (ownerUid, _) = resolveOwnerAndPushConfig()
            val approverUids = (approvers
                .filter { it.canReceiveNotificationsAndEmails() && (it.isAdminOrOwner() || it.isHeadOfTeam(cleanTeamId)) }
                .map { it.uid } + listOfNotNull(ownerUid.takeIf { it.isNotBlank() }))
                .distinct()
                .filter { it != uid || it == ownerUid }
                .take(50)
            val mreqTitle = "Meeting Request ($cleanTeamName): $safeSubject".take(140)
            val mreqBody = "$safeRequester requested a ${platform.label} meeting. Tap to review in Meets.".take(600)
            approverUids.forEach { approverUid ->
                val notifId = "mreq_${requestId}_${approverUid}"
                batch.set(
                    db.collection("workspaces").document(workspaceId).collection("notifications").document(notifId),
                    mapOf(
                        "workspaceId" to workspaceId,
                        "recipientUid" to approverUid,
                        "senderUid" to uid,
                        "teamId" to cleanTeamId,
                        "type" to "meeting_request",
                        "title" to mreqTitle,
                        "body" to mreqBody,
                        "referenceId" to requestId,
                        "isRead" to false,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            batch.commit().await()
            dispatchInstantPush(
                recipientUids = approverUids,
                title = mreqTitle,
                body = mreqBody,
                type = "meeting_request",
                referenceId = requestId
            )
            Result.success(requestId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path, auth)
            Result.failure(e)
        }
    }

    suspend fun resolveMeetingRequest(
        workspaceId: String,
        request: MeetingRequest,
        approve: Boolean,
        reviewerName: String,
        recipients: List<WorkspaceMembership>,
        workspaceAdminUids: List<String>
    ): Result<String?> {
        val reviewerUid = requireUserId()
        val path = "workspaces/$workspaceId/meetingRequests/${request.id}"
        return try {
            val cleanReviewer = reviewerName.trim().ifBlank { "Approver" }.take(100)
            var createdMeetingId: String? = null
            if (approve) {
                val schedRes = scheduleMeeting(
                    workspaceId = workspaceId,
                    subject = request.subject,
                    description = request.description,
                    platform = MeetingPlatform.fromKey(request.platform),
                    meetingLink = request.meetingLink,
                    scheduledAtEpochMs = request.scheduledAtEpochMs,
                    organizerName = request.requestedByName.ifBlank { cleanReviewer },
                    scope = "specific_team",
                    targetTeamId = request.teamId,
                    targetTeamName = request.teamName,
                    recipients = recipients,
                    workspaceAdminUids = workspaceAdminUids,
                    invitedMemberUids = request.invitedMemberUids,
                    invitedMemberNames = request.invitedMemberNames
                )
                if (schedRes.isFailure) {
                    return Result.failure(schedRes.exceptionOrNull() ?: IllegalStateException("Could not approve & schedule meeting."))
                }
                createdMeetingId = schedRes.getOrThrow()
            }

            val (ownerUid, _) = resolveOwnerAndPushConfig()
            val mreqDecTargets = listOfNotNull(
                request.requestedByUid.takeIf { it.isNotBlank() && it != reviewerUid },
                ownerUid.takeIf { it.isNotBlank() && it != reviewerUid }
            ).distinct()
            val mreqDecTitle = (if (approve) "Meeting Request Approved: ${request.subject}" else "Meeting Request Declined: ${request.subject}").take(140)
            val mreqDecBody = (if (approve) "$cleanReviewer approved & scheduled meeting for ${request.teamName}." else "$cleanReviewer declined meeting request for ${request.teamName}.").take(600)
            mreqDecTargets.forEach { targetUid ->
                val notifId = "mreq_dec_${request.id}_${targetUid.take(8)}".take(128)
                db.collection("workspaces").document(workspaceId)
                    .collection("notifications").document(notifId)
                    .set(
                        mapOf(
                            "workspaceId" to workspaceId,
                            "recipientUid" to targetUid,
                            "senderUid" to reviewerUid,
                            "teamId" to request.teamId,
                            "type" to "meeting_request",
                            "title" to mreqDecTitle,
                            "body" to mreqDecBody,
                            "referenceId" to (createdMeetingId ?: request.id),
                            "isRead" to false,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
            }
            if (mreqDecTargets.isNotEmpty()) {
                dispatchInstantPush(
                    recipientUids = mreqDecTargets,
                    title = mreqDecTitle,
                    body = mreqDecBody,
                    type = "meeting_request",
                    referenceId = createdMeetingId ?: request.id
                )
            }

            db.document(path).update(
                mapOf(
                    "status" to if (approve) "approved" else "rejected",
                    "reviewedByUid" to reviewerUid,
                    "reviewedByName" to cleanReviewer,
                    "reviewedAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(createdMeetingId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path, auth)
            Result.failure(e)
        }
    }

    // -------------------------------------------------------------------------
    // Notifications & Email Outbox
    // -------------------------------------------------------------------------
    fun observeNotifications(workspaceId: String, recipientUid: String): Flow<List<WorkspaceNotification>> = flow {
        val colPath = "workspaces/$workspaceId/notifications"
        emitAll(
            db.collection("workspaces").document(workspaceId).collection("notifications")
                .whereEqualTo("recipientUid", recipientUid)
                .limit(50)
                .snapshots()
                .map { snap ->
                    snap.toObjects(WorkspaceNotification::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { e ->
                    handleCatch(e, OperationType.LIST, colPath, recipientUid)
                    throw e
                }
        )
    }

    suspend fun markNotificationRead(workspaceId: String, notificationId: String): Result<Unit> {
        requireUserId()
        val path = "workspaces/$workspaceId/notifications/$notificationId"
        return try {
            db.document(path).update(
                mapOf(
                    "isRead" to true,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path, auth)
            Result.failure(e)
        }
    }

    suspend fun deleteNotification(workspaceId: String, notificationId: String): Result<Unit> {
        requireUserId()
        val path = "workspaces/$workspaceId/notifications/$notificationId"
        return try {
            db.document(path).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path, auth)
            Result.failure(e)
        }
    }

    suspend fun clearNotifications(workspaceId: String, notificationIds: List<String>): Result<Unit> {
        requireUserId()
        val distinctIds = notificationIds.distinct().filter { it.isNotBlank() }
        if (distinctIds.isEmpty()) return Result.success(Unit)
        val colRef = db.collection("workspaces").document(workspaceId).collection("notifications")
        return try {
            distinctIds.chunked(450).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { nid -> batch.delete(colRef.document(nid)) }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, colRef.path, auth)
            Result.failure(e)
        }
    }

    suspend fun deleteEmailOutboxRecord(emailId: String): Result<Unit> {
        requireUserId()
        val path = "emailOutbox/$emailId"
        return try {
            db.document(path).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path, auth)
            Result.failure(e)
        }
    }

    // -------------------------------------------------------------------------
    // Department Info & Guidelines (Admin = All, Head = Own Dept)
    // -------------------------------------------------------------------------
    fun observeDepartmentInfos(workspaceId: String, viewerUid: String): Flow<List<DepartmentInfo>> = flow {
        val colPath = "workspaces/$workspaceId/departments"
        emitAll(
            db.collection("workspaces").document(workspaceId).collection("departments")
                .snapshots()
                .map { snap ->
                    snap.toObjects(DepartmentInfo::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.teamName.lowercase() }
                }
                .catch { e ->
                    handleCatch(e, OperationType.LIST, colPath, viewerUid)
                    throw e
                }
        )
    }

    suspend fun upsertDepartmentInfo(
        workspaceId: String,
        teamId: String,
        teamName: String,
        description: String,
        guidelines: String,
        updatedByName: String
    ): Result<Unit> {
        val uid = requireUserId()
        val cleanTeamId = teamId.trim().take(60)
        val path = "workspaces/$workspaceId/departments/$cleanTeamId"
        return try {
            val docRef = db.document(path)
            val existing = docRef.get().await()
            val createdAt: Any = existing.getTimestamp("createdAt") ?: FieldValue.serverTimestamp()
            docRef.set(
                mapOf(
                    "workspaceId" to workspaceId,
                    "teamId" to cleanTeamId,
                    "teamName" to teamName.trim().ifBlank { cleanTeamId }.take(80),
                    "description" to description.trim().take(1000),
                    "guidelines" to guidelines.trim().take(2000),
                    "updatedByUid" to uid,
                    "updatedByName" to updatedByName.trim().ifBlank { "Team Head" }.take(100),
                    "createdAt" to createdAt,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path, auth)
            Result.failure(e)
        }
    }

    // -------------------------------------------------------------------------
    // Member Addition Requests (Head requests in own dept, Admin approves/rejects)
    // -------------------------------------------------------------------------
    fun observeMemberJoinRequests(
        workspaceId: String,
        viewerUid: String,
        isAdminOrOwner: Boolean
    ): Flow<List<MemberJoinRequest>> = flow {
        val colPath = "workspaces/$workspaceId/memberRequests"
        val baseRef = db.collection("workspaces").document(workspaceId).collection("memberRequests")
        val query = if (isAdminOrOwner) baseRef else baseRef.whereEqualTo("requestedByUid", viewerUid)
        emitAll(
            query.snapshots()
                .map { snap ->
                    snap.toObjects(MemberJoinRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { e ->
                    handleCatch(e, OperationType.LIST, colPath, viewerUid)
                    throw e
                }
        )
    }

    suspend fun submitMemberJoinRequest(
        workspaceId: String,
        teamId: String,
        teamName: String,
        rawMemberId: String,
        assignedEmail: String,
        designation: String,
        requestedRole: MemberRole,
        requestedByName: String,
        adminMembers: List<WorkspaceMembership>
    ): Result<String> {
        val uid = requireUserId()
        if (!CryptoUtils.isValidFlexibleMemberId(rawMemberId)) {
            return Result.failure(IllegalArgumentException("ID may contain letters, numbers, and hyphens only (2-40 chars)."))
        }
        val cleanEmail = assignedEmail.trim().lowercase(java.util.Locale.ROOT).take(120)
        if (cleanEmail.length < 3 || !cleanEmail.contains("@")) {
            return Result.failure(IllegalArgumentException("Enter a valid email address for the requested member."))
        }
        val safeRole = if (requestedRole == MemberRole.LEADER) MemberRole.LEADER else MemberRole.MEMBER
        val normalizedId = CryptoUtils.normalizeMemberId(rawMemberId)
        val displayId = rawMemberId.trim().take(40)
        val cleanTeamId = teamId.trim().take(60)
        val cleanTeamName = teamName.trim().ifBlank { "Department" }.take(80)
        val cleanDesig = designation.trim().ifBlank { safeRole.label }.take(100)
        val safeRequester = requestedByName.trim().ifBlank { "Department Head" }.take(100)

        val requestId = UUID.randomUUID().toString()
        val reqPath = "workspaces/$workspaceId/memberRequests/$requestId"
        return try {
            val batch = db.batch()
            batch.set(
                db.document(reqPath),
                mapOf(
                    "workspaceId" to workspaceId,
                    "requestedByUid" to uid,
                    "requestedByName" to safeRequester,
                    "teamId" to cleanTeamId,
                    "teamName" to cleanTeamName,
                    "memberIdDisplay" to displayId,
                    "memberIdNormalized" to normalizedId,
                    "assignedEmail" to cleanEmail,
                    "designation" to cleanDesig,
                    "requestedRole" to safeRole.key,
                    "status" to "pending",
                    "reviewedByUid" to "",
                    "reviewedByName" to "",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            val (ownerUid, _) = resolveOwnerAndPushConfig()
            val memberReqAdminUids = (adminMembers
                .filter { it.isAdminOrOwner() && it.canReceiveNotificationsAndEmails() }
                .map { it.uid } + listOfNotNull(ownerUid.takeIf { it.isNotBlank() }))
                .distinct()
                .filter { it != uid || it == ownerUid }
                .take(50)
            val memReqTitle = "Member Request ($cleanTeamName): $displayId".take(140)
            val memReqBody = "$safeRequester requested ${safeRole.label} access for $cleanEmail ($cleanDesig). Tap to review in Admin.".take(600)
            memberReqAdminUids.forEach { adminUid ->
                val notifId = "req_${requestId}_${adminUid}"
                val notifRef = db.collection("workspaces").document(workspaceId)
                    .collection("notifications").document(notifId)
                batch.set(
                    notifRef,
                    mapOf(
                        "workspaceId" to workspaceId,
                        "recipientUid" to adminUid,
                        "senderUid" to uid,
                        "teamId" to cleanTeamId,
                        "type" to "member_request",
                        "title" to memReqTitle,
                        "body" to memReqBody,
                        "referenceId" to requestId,
                        "isRead" to false,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            batch.commit().await()
            dispatchInstantPush(
                recipientUids = memberReqAdminUids,
                title = memReqTitle,
                body = memReqBody,
                type = "member_request",
                referenceId = requestId
            )
            Result.success(requestId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, reqPath, auth)
            Result.failure(e)
        }
    }

    suspend fun resolveMemberJoinRequest(
        workspaceId: String,
        request: MemberJoinRequest,
        approve: Boolean,
        reviewerName: String = "Admin"
    ): Result<MemberSlot?> {
        val reviewerUid = requireUserId()
        val reqPath = "workspaces/$workspaceId/memberRequests/${request.id}"
        return try {
            val cleanReviewer = reviewerName.trim().ifBlank { "Admin" }.take(100)
            var createdSlot: MemberSlot? = null
            if (approve) {
                val slotRes = createMemberSlot(
                    workspaceId = workspaceId,
                    rawMemberId = request.memberIdDisplay,
                    teamId = request.teamId,
                    teamName = request.teamName,
                    role = MemberRole.fromKey(request.requestedRole),
                    designation = request.designation,
                    isTechMember = false,
                    assignedEmail = request.assignedEmail,
                    requestedByName = request.requestedByName,
                    approvedByName = cleanReviewer
                )
                if (slotRes.isFailure) {
                    return Result.failure(slotRes.exceptionOrNull() ?: IllegalStateException("Could not approve member slot."))
                }
                createdSlot = slotRes.getOrThrow()
            }
            val batch = db.batch()
            batch.update(
                db.document(reqPath),
                mapOf(
                    "status" to if (approve) "approved" else "rejected",
                    "reviewedByUid" to reviewerUid,
                    "reviewedByName" to cleanReviewer,
                    "reviewedAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            val (ownerUid, _) = resolveOwnerAndPushConfig()
            val memDecTargets = listOfNotNull(
                request.requestedByUid.takeIf { it.isNotBlank() && it != reviewerUid },
                ownerUid.takeIf { it.isNotBlank() && it != reviewerUid }
            ).distinct()
            val reqBy = request.requestedByName.ifBlank { "Department Head" }
            val memDecTitle = (if (approve) "Member Approved: ${request.memberIdDisplay}" else "Member Request Declined: ${request.memberIdDisplay}").take(140)
            val memDecBody = (if (approve) "$cleanReviewer approved ${request.memberIdDisplay} (${request.teamName}) • Requested by $reqBy." else "$cleanReviewer declined ${request.memberIdDisplay} (${request.teamName}) • Requested by $reqBy.").take(600)
            memDecTargets.forEach { targetUid ->
                val notifId = "memreq_dec_${request.id}_${targetUid.take(8)}".take(128)
                batch.set(
                    db.collection("workspaces").document(workspaceId).collection("notifications").document(notifId),
                    mapOf(
                        "workspaceId" to workspaceId,
                        "recipientUid" to targetUid,
                        "senderUid" to reviewerUid,
                        "teamId" to request.teamId.ifBlank { "executive" }.take(60),
                        "type" to "member_request",
                        "title" to memDecTitle,
                        "body" to memDecBody,
                        "referenceId" to request.id,
                        "isRead" to false,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            if (memDecTargets.isNotEmpty()) {
                dispatchInstantPush(
                    recipientUids = memDecTargets,
                    title = memDecTitle,
                    body = memDecBody,
                    type = "member_request",
                    referenceId = request.id
                )
            }
            Result.success(createdSlot)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, reqPath, auth)
            Result.failure(e)
        }
    }

    // -------------------------------------------------------------------------
    // Attendance (Admin & Core = All, Head & Leader = Own dept/team, Member = Own)
    // -------------------------------------------------------------------------
    fun observeAttendance(
        workspaceId: String,
        viewerUid: String,
        role: MemberRole,
        teamIds: List<String>
    ): Flow<List<AttendanceRecord>> = flow {
        val colPath = "workspaces/$workspaceId/attendance"
        val baseRef = db.collection("workspaces").document(workspaceId).collection("attendance")
        val qTeams = teamIds.map { it.trim() }.filter { it.isNotBlank() && it != "executive" }.distinct().take(10)
        val query = when {
            role == MemberRole.OWNER || role == MemberRole.ADMIN || role == MemberRole.CORE -> baseRef
            (role == MemberRole.TEAM_HEAD || role == MemberRole.LEADER) && qTeams.isNotEmpty() ->
                if (qTeams.size == 1) baseRef.whereEqualTo("teamId", qTeams.first()) else baseRef.whereIn("teamId", qTeams)
            else -> baseRef.whereEqualTo("uid", viewerUid)
        }
        emitAll(
            query.limit(150).snapshots()
                .map { snap ->
                    snap.toObjects(AttendanceRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedWith(compareByDescending<AttendanceRecord> { it.dateKey }.thenBy { it.displayName.lowercase() })
                }
                .catch { e ->
                    handleCatch(e, OperationType.LIST, colPath, viewerUid)
                    throw e
                }
        )
    }

    suspend fun markAttendance(
        workspaceId: String,
        targetUid: String,
        targetName: String,
        teamId: String,
        teamName: String,
        dateKey: String,
        status: AttendanceStatus,
        note: String,
        markedByName: String
    ): Result<Unit> {
        val markerUid = requireUserId()
        val safeDateKey = dateKey.trim().replace(Regex("[^a-zA-Z0-9\\-_]"), "-").take(20)
        val docId = "${safeDateKey}_${targetUid}".take(128)
        val path = "workspaces/$workspaceId/attendance/$docId"
        return try {
            val docRef = db.document(path)
            val existing = docRef.get().await()
            val createdAt: Any = existing.getTimestamp("createdAt") ?: FieldValue.serverTimestamp()
            docRef.set(
                mapOf(
                    "workspaceId" to workspaceId,
                    "uid" to targetUid.take(128),
                    "displayName" to targetName.trim().ifBlank { "Member" }.take(100),
                    "teamId" to teamId.trim().ifBlank { "executive" }.take(60),
                    "teamName" to teamName.trim().ifBlank { "Organization" }.take(80),
                    "dateKey" to safeDateKey,
                    "status" to status.key,
                    "note" to note.trim().take(300),
                    "markedByUid" to markerUid,
                    "markedByName" to markedByName.trim().ifBlank { "Member" }.take(100),
                    "createdAt" to createdAt,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path, auth)
            Result.failure(e)
        }
    }

    // -------------------------------------------------------------------------
    // Leave Requests (Apply for Leave -> Notify Admin & Owner -> Approve/Decline)
    // -------------------------------------------------------------------------
    fun observeLeaveRequests(
        workspaceId: String,
        viewerUid: String,
        isAdminOrOwner: Boolean
    ): Flow<List<LeaveRequest>> = flow {
        val colPath = "workspaces/$workspaceId/leaveRequests"
        val baseRef = db.collection("workspaces").document(workspaceId).collection("leaveRequests")
        fun parseDocs(docs: List<DocumentSnapshot>): List<LeaveRequest> =
            docs.mapNotNull { doc ->
                runCatching {
                    doc.toObject(LeaveRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }.getOrNull()
            }
        if (isAdminOrOwner) {
            emitAll(
                baseRef.snapshots()
                    .map { snap ->
                        parseDocs(snap.documents)
                            .sortedWith(
                                compareBy<LeaveRequest> { if (it.statusEnum() == LeaveRequestStatus.PENDING) 0 else 1 }
                                    .thenByDescending { it.startDateKey }
                                    .thenByDescending { it.createdAt ?: Timestamp(0, 0) }
                            )
                    }
                    .catch { e ->
                        handleCatch(e, OperationType.LIST, colPath, viewerUid)
                        throw e
                    }
            )
        } else {
            val ownFlow = baseRef.whereEqualTo("uid", viewerUid).snapshots()
                .map { parseDocs(it.documents) }
            val approvedFlow = baseRef.whereEqualTo("status", LeaveRequestStatus.APPROVED.key).snapshots()
                .map { parseDocs(it.documents) }
            emitAll(
                combine(ownFlow, approvedFlow) { mine, approved ->
                    (mine + approved)
                        .distinctBy { it.id }
                        .sortedWith(
                            compareByDescending<LeaveRequest> { it.startDateKey }
                                .thenByDescending { it.createdAt ?: Timestamp(0, 0) }
                        )
                }.catch { e ->
                    handleCatch(e, OperationType.LIST, colPath, viewerUid)
                    throw e
                }
            )
        }
    }

    suspend fun getLeaveRequestById(workspaceId: String, requestId: String): Result<LeaveRequest?> {
        requireUserId()
        val cleanId = requestId.trim()
        if (cleanId.isBlank()) return Result.success(null)
        val path = "workspaces/$workspaceId/leaveRequests/$cleanId"
        return try {
            val snap = db.document(path).get().await()
            if (!snap.exists()) return Result.success(null)
            Result.success(
                runCatching {
                    snap.toObject(LeaveRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }.getOrNull()
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path, auth)
            Result.failure(e)
        }
    }

    suspend fun submitLeaveRequest(
        workspaceId: String,
        displayName: String,
        teamId: String,
        teamName: String,
        startDateKey: String,
        endDateKey: String,
        reason: String
    ): Result<String> {
        val applicantUid = requireUserId()
        val safeStart = startDateKey.trim().replace(Regex("[^0-9\\-]"), "").take(20)
        val safeEnd = endDateKey.trim().replace(Regex("[^0-9\\-]"), "").ifBlank { safeStart }.take(20)
        if (safeStart.length < 8 || safeEnd < safeStart) {
            return Result.failure(IllegalArgumentException("Please select a valid leave date range."))
        }
        val cleanName = displayName.trim().ifBlank { "Member" }.take(100)
        val cleanTeamId = teamId.trim().ifBlank { "executive" }.take(60)
        val cleanTeamName = teamName.trim().ifBlank { "Organization" }.take(80)
        val cleanReason = reason.trim().take(500)
        val requestId = "leave_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val path = "workspaces/$workspaceId/leaveRequests/$requestId"
        return try {
            val wsRef = db.collection("workspaces").document(workspaceId)
            val wsSnap = wsRef.get().await()
            val wsAdminUids = (wsSnap.get("adminUids") as? List<*>)?.filterIsInstance<String>()
                ?.map { it.trim() }?.filter { it.isNotBlank() }.orEmpty()
            val globalOwnerUid = runCatching {
                db.collection("systemConfig").document("global").get().await()
                    .getString("ownerUid")?.trim().orEmpty()
            }.getOrDefault("")
            val membershipAdminUids = runCatching {
                wsRef.collection("memberships")
                    .whereIn("role", listOf(MemberRole.OWNER.key, MemberRole.ADMIN.key))
                    .get().await()
                    .documents.map { it.id }
            }.getOrDefault(emptyList())
            val adminUids = (wsAdminUids + membershipAdminUids + listOfNotNull(globalOwnerUid.takeIf { it.isNotBlank() })).distinct()

            val batch = db.batch()
            batch.set(
                db.document(path),
                mapOf(
                    "workspaceId" to workspaceId,
                    "uid" to applicantUid,
                    "displayName" to cleanName,
                    "teamId" to cleanTeamId,
                    "teamName" to cleanTeamName,
                    "startDateKey" to safeStart,
                    "endDateKey" to safeEnd,
                    "reason" to cleanReason,
                    "status" to LeaveRequestStatus.PENDING.key,
                    "reviewedByUid" to "",
                    "reviewedByName" to "",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            val dateText = if (safeEnd == safeStart) safeStart else "$safeStart to $safeEnd"
            val notifBody = buildString {
                append("$cleanName ($cleanTeamName) applied for leave on $dateText.")
                if (cleanReason.isNotBlank()) append(" Reason: $cleanReason")
            }.take(600)

            // Notify all Admins & Owner (always include Owner)
            val targets = (adminUids.filter { it != applicantUid } + listOfNotNull(globalOwnerUid.takeIf { it.isNotBlank() }))
                .distinct()
                .ifEmpty { adminUids }
                .take(25)
            val leaveTitle = "Leave Request: $cleanName".take(140)
            targets.forEach { recipientUid ->
                val notifId = "notif_${UUID.randomUUID().toString().replace("-", "").take(16)}"
                batch.set(
                    wsRef.collection("notifications").document(notifId),
                    mapOf(
                        "workspaceId" to workspaceId,
                        "recipientUid" to recipientUid,
                        "senderUid" to applicantUid,
                        "teamId" to cleanTeamId,
                        "type" to "leave_request",
                        "title" to leaveTitle,
                        "body" to notifBody,
                        "referenceId" to requestId,
                        "isRead" to false,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            batch.commit().await()
            dispatchInstantPush(
                recipientUids = targets,
                title = leaveTitle,
                body = notifBody,
                type = "leave_request",
                referenceId = requestId
            )
            Result.success(requestId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path, auth)
            Result.failure(e)
        }
    }

    suspend fun resolveLeaveRequest(
        workspaceId: String,
        request: LeaveRequest,
        approve: Boolean,
        reviewerName: String
    ): Result<Unit> {
        val reviewerUid = requireUserId()
        val path = "workspaces/$workspaceId/leaveRequests/${request.id}"
        return try {
            val wsRef = db.collection("workspaces").document(workspaceId)
            val newStatus = if (approve) LeaveRequestStatus.APPROVED else LeaveRequestStatus.DECLINED
            val cleanReviewer = reviewerName.trim().ifBlank { "Admin" }.take(100)
            val reqSnap = db.document(path).get().await()
            val createdAt: Any = reqSnap.getTimestamp("createdAt") ?: request.createdAt ?: FieldValue.serverTimestamp()

            val batch = db.batch()
            batch.set(
                db.document(path),
                mapOf(
                    "workspaceId" to workspaceId,
                    "uid" to request.uid,
                    "displayName" to request.displayName.ifBlank { "Member" }.take(100),
                    "teamId" to request.teamId.ifBlank { "executive" }.take(60),
                    "teamName" to request.teamName.ifBlank { "Organization" }.take(80),
                    "startDateKey" to request.startDateKey,
                    "endDateKey" to request.endDateKey.ifBlank { request.startDateKey },
                    "reason" to request.reason.take(500),
                    "status" to newStatus.key,
                    "reviewedByUid" to reviewerUid,
                    "reviewedByName" to cleanReviewer,
                    "reviewedAt" to FieldValue.serverTimestamp(),
                    "createdAt" to createdAt,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            // Notify applicant (and Owner if another Admin reviewed)
            val (ownerUid, _) = resolveOwnerAndPushConfig()
            val leaveDecTargets = listOfNotNull(
                request.uid.takeIf { it.isNotBlank() },
                ownerUid.takeIf { it.isNotBlank() && it != reviewerUid }
            ).distinct()
            val decisionTitle = (if (approve) "Leave Approved" else "Leave Declined").take(140)
            val decisionBody = (if (approve) {
                "${request.displayName.ifBlank { "Member" }}'s leave request (${request.dateRangeLabel()}) was approved by $cleanReviewer."
            } else {
                "${request.displayName.ifBlank { "Member" }}'s leave request (${request.dateRangeLabel()}) was declined by $cleanReviewer."
            }).take(600)
            leaveDecTargets.forEach { targetUid ->
                val notifId = "notif_${UUID.randomUUID().toString().replace("-", "").take(16)}"
                batch.set(
                    wsRef.collection("notifications").document(notifId),
                    mapOf(
                        "workspaceId" to workspaceId,
                        "recipientUid" to targetUid,
                        "senderUid" to reviewerUid,
                        "teamId" to request.teamId.ifBlank { "executive" }.take(60),
                        "type" to "leave_request",
                        "title" to decisionTitle,
                        "body" to decisionBody,
                        "referenceId" to request.id,
                        "isRead" to false,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            batch.commit().await()
            dispatchInstantPush(
                recipientUids = leaveDecTargets,
                title = decisionTitle,
                body = decisionBody,
                type = "leave_request",
                referenceId = request.id
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path, auth)
            Result.failure(e)
        }
    }

    suspend fun cancelLeaveRequest(workspaceId: String, requestId: String): Result<Unit> {
        requireUserId()
        val path = "workspaces/$workspaceId/leaveRequests/$requestId"
        return try {
            db.document(path).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path, auth)
            Result.failure(e)
        }
    }

    suspend fun cancelApprovedLeaveRequest(
        workspaceId: String,
        request: LeaveRequest,
        cancellerName: String
    ): Result<Unit> {
        val cancellerUid = requireUserId()
        val path = "workspaces/$workspaceId/leaveRequests/${request.id}"
        return try {
            val wsRef = db.collection("workspaces").document(workspaceId)
            val cleanCanceller = cancellerName.trim().ifBlank { "Admin" }.take(100)
            val reqSnap = db.document(path).get().await()
            val createdAt: Any = reqSnap.getTimestamp("createdAt") ?: request.createdAt ?: FieldValue.serverTimestamp()
            val reviewedAt: Any? = reqSnap.getTimestamp("reviewedAt") ?: request.reviewedAt

            val payload = mutableMapOf<String, Any>(
                "workspaceId" to workspaceId,
                "uid" to request.uid,
                "displayName" to request.displayName.ifBlank { "Member" }.take(100),
                "teamId" to request.teamId.ifBlank { "executive" }.take(60),
                "teamName" to request.teamName.ifBlank { "Organization" }.take(80),
                "startDateKey" to request.startDateKey,
                "endDateKey" to request.endDateKey.ifBlank { request.startDateKey },
                "reason" to request.reason.take(500),
                "status" to LeaveRequestStatus.CANCELLED.key,
                "reviewedByUid" to request.reviewedByUid.take(128),
                "reviewedByName" to request.reviewedByName.take(100),
                "cancelledByUid" to cancellerUid,
                "cancelledByName" to cleanCanceller,
                "cancelledAt" to FieldValue.serverTimestamp(),
                "createdAt" to createdAt,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (reviewedAt != null) {
                payload["reviewedAt"] = reviewedAt
            }

            val batch = db.batch()
            batch.set(db.document(path), payload)

            val (ownerUid, _) = resolveOwnerAndPushConfig()
            val cancelTargets = listOfNotNull(
                request.uid.takeIf { it.isNotBlank() },
                ownerUid.takeIf { it.isNotBlank() && it != cancellerUid }
            ).distinct()
            val cancelTitle = "Leave Cancelled"
            val cancelBody = "${request.displayName.ifBlank { "Member" }}'s approved leave (${request.dateRangeLabel()}) was cancelled by $cleanCanceller.".take(600)
            cancelTargets.forEach { targetUid ->
                val notifId = "notif_${UUID.randomUUID().toString().replace("-", "").take(16)}"
                batch.set(
                    wsRef.collection("notifications").document(notifId),
                    mapOf(
                        "workspaceId" to workspaceId,
                        "recipientUid" to targetUid,
                        "senderUid" to cancellerUid,
                        "teamId" to request.teamId.ifBlank { "executive" }.take(60),
                        "type" to "leave_request",
                        "title" to cancelTitle,
                        "body" to cancelBody,
                        "referenceId" to request.id,
                        "isRead" to false,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            dispatchInstantPush(
                recipientUids = cancelTargets,
                title = cancelTitle,
                body = cancelBody,
                type = "leave_request",
                referenceId = request.id
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path, auth)
            Result.failure(e)
        }
    }

    suspend fun deleteMemberJoinRequest(workspaceId: String, requestId: String): Result<Unit> {
        requireUserId()
        val path = "workspaces/$workspaceId/memberRequests/$requestId"
        return try {
            db.document(path).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path, auth)
            Result.failure(e)
        }
    }

    // -------------------------------------------------------------------------
    // Member Account Status (Active / Inactive / Suspend) & Last Seen Heartbeat
    // -------------------------------------------------------------------------
    suspend fun updateMemberAccountStatus(
        workspaceId: String,
        targetUid: String,
        newStatus: com.example.data.model.AccountStatus
    ): Result<Unit> {
        val callerUid = requireUserId()
        val membershipPath = "workspaces/$workspaceId/memberships/$targetUid"
        return try {
            val sysSnap = db.collection("systemConfig").document("global").get().await()
            val ownerUid = sysSnap.getString("ownerUid").orEmpty()
            val wsRef = db.collection("workspaces").document(workspaceId)
            val callerMembership = wsRef.collection("memberships").document(callerUid).get().await()
                .toObject(WorkspaceMembership::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            val callerEmail = currentAuthEmail(callerMembership?.email)
            val isCallerOwner = isOwnerIdentity(callerUid, ownerUid, callerMembership?.role, callerEmail)
            val isCallerAdmin = isCallerOwner || callerMembership?.isAdminOrOwner() == true
            if (!isCallerAdmin) {
                return Result.failure(IllegalStateException("Access denied: Only Admins or the Owner can change account status."))
            }
            val targetSnap = wsRef.collection("memberships").document(targetUid).get().await()
            val targetMember = targetSnap.toObject(WorkspaceMembership::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: return Result.failure(IllegalStateException("Member record not found."))
            val targetIsOwner = isOwnerIdentity(targetUid, ownerUid, targetMember.role, targetMember.email)
            if (targetIsOwner) {
                return Result.failure(IllegalStateException("Organization Owner account is always Active."))
            }
            if (!isCallerOwner && targetUid == callerUid) {
                return Result.failure(IllegalStateException("You cannot deactivate your own account."))
            }
            if (!isCallerOwner && (newStatus == com.example.data.model.AccountStatus.SUSPENDED || targetMember.isSuspendedAccount())) {
                return Result.failure(IllegalStateException("Only the Organization Owner can suspend or unsuspend members."))
            }
            db.document(membershipPath).update(
                mapOf(
                    "accountStatus" to newStatus.key,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            val actorName = (callerMembership?.displayName ?: auth.currentUser?.displayName ?: "Admin").trim().ifBlank { "Admin" }
            val actionLabel = when (newStatus) {
                com.example.data.model.AccountStatus.ACTIVE -> "Activated"
                com.example.data.model.AccountStatus.INACTIVE -> "Inactivated"
                com.example.data.model.AccountStatus.SUSPENDED -> "Suspended"
            }
            notifyOwnerOfActivity(
                workspaceId = workspaceId,
                actorUid = callerUid,
                title = "Member $actionLabel: ${targetMember.displayName}",
                body = "$actorName marked ${targetMember.displayName} (${targetMember.memberIdDisplay}) as ${newStatus.label}.",
                teamId = targetMember.teamId,
                referenceId = targetUid
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, membershipPath, auth)
            Result.failure(e)
        }
    }

    suspend fun touchMemberLastSeen(workspaceId: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.success(Unit)
        val membershipPath = "workspaces/$workspaceId/memberships/$uid"
        return try {
            db.document(membershipPath).update(
                mapOf(
                    "lastSeenAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // -------------------------------------------------------------------------
    // Announcements & Priority Notices
    // -------------------------------------------------------------------------
    fun observeAnnouncements(
        workspaceId: String,
        viewerUid: String,
        role: MemberRole,
        teamIds: List<String>
    ): Flow<List<WorkspaceAnnouncement>> = flow {
        val colPath = "workspaces/$workspaceId/announcements"
        val baseRef = db.collection("workspaces").document(workspaceId).collection("announcements")
        val qTeams = (listOf("all") + teamIds.map { it.trim() }.filter { it.isNotBlank() && it != "executive" })
            .distinct()
            .take(10)

        val stream: Flow<List<WorkspaceAnnouncement>> = when {
            role == MemberRole.OWNER || role == MemberRole.ADMIN || role == MemberRole.CORE -> {
                baseRef.snapshots().map { snap ->
                    snap.toObjects(WorkspaceAnnouncement::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
            }
            role == MemberRole.LEADER -> {
                // Leaders do not see regular announcements, but DO receive Priority Notices targeted to them.
                baseRef.whereArrayContains("targetMemberUids", viewerUid).snapshots().map { snap ->
                    snap.toObjects(WorkspaceAnnouncement::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .filter { it.isPriorityNotice }
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
            }
            else -> {
                val teamFlow = baseRef.whereIn("targetTeamId", qTeams).snapshots().map { snap ->
                    snap.toObjects(WorkspaceAnnouncement::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                val directFlow = baseRef.whereArrayContains("targetMemberUids", viewerUid).snapshots().map { snap ->
                    snap.toObjects(WorkspaceAnnouncement::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                kotlinx.coroutines.flow.combine(teamFlow, directFlow) { teamList, directList ->
                    (teamList + directList)
                        .distinctBy { it.id }
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
            }
        }

        emitAll(
            stream.catch { e ->
                handleCatch(e, OperationType.LIST, colPath, viewerUid)
                throw e
            }
        )
    }

    suspend fun createAnnouncement(
        workspaceId: String,
        title: String,
        body: String,
        scope: String,
        targetTeamId: String,
        targetTeamName: String,
        authorName: String,
        authorRole: MemberRole,
        recipients: List<WorkspaceMembership>,
        isPriorityNotice: Boolean = false,
        targetMemberUids: List<String> = emptyList(),
        targetMemberNames: List<String> = emptyList(),
        attachmentFileName: String = "",
        attachmentMimeType: String = "",
        attachmentSizeBytes: Long = 0L,
        attachmentBase64: String = ""
    ): Result<String> {
        val uid = requireUserId()
        val announcementId = UUID.randomUUID().toString()
        val path = "workspaces/$workspaceId/announcements/$announcementId"
        val attachmentPath = "$path/attachment/file"
        return try {
            val safeScope = when (scope) {
                "all_teams" -> "all_teams"
                "individual" -> if (isPriorityNotice) "individual" else "specific_team"
                else -> "specific_team"
            }
            val safeTargetTeamId = when (safeScope) {
                "all_teams" -> "all"
                "individual" -> "individual"
                else -> targetTeamId.trim().take(60)
            }
            if (safeScope == "specific_team") {
                require(safeTargetTeamId.isNotBlank() && safeTargetTeamId != "all" && safeTargetTeamId != "executive" && safeTargetTeamId != "individual") {
                    "Select a valid target team."
                }
            }
            val cleanDirectUids = targetMemberUids.map { it.trim() }.filter { it.isNotBlank() }.distinct().take(200)
            if (safeScope == "individual") {
                require(cleanDirectUids.isNotEmpty()) {
                    "Select at least one member for an individual priority notice."
                }
            }
            val nonSuspendedRecipients = recipients.filter { it.canReceiveNotificationsAndEmails() }
            val resolvedNoticeTargets: List<WorkspaceMembership> = when (safeScope) {
                "all_teams" -> nonSuspendedRecipients
                "individual" -> nonSuspendedRecipients.filter { it.uid in cleanDirectUids }
                else -> nonSuspendedRecipients.filter { it.belongsToTeam(safeTargetTeamId) || it.isAdminOrOwner() }
            }.distinctBy { it.uid }

            val resolvedTargetMemberUids = if (isPriorityNotice) {
                when (safeScope) {
                    "individual" -> cleanDirectUids
                    else -> (resolvedNoticeTargets.map { it.uid } + uid).distinct().take(200)
                }
            } else {
                emptyList()
            }
            val resolvedTargetMemberNames = if (safeScope == "individual") {
                if (targetMemberNames.size == cleanDirectUids.size && targetMemberNames.isNotEmpty()) {
                    targetMemberNames.map { it.trim().take(80) }.take(200)
                } else {
                    cleanDirectUids.map { tid ->
                        recipients.firstOrNull { it.uid == tid }?.displayName?.ifBlank { "Member" } ?: "Member"
                    }
                }
            } else {
                emptyList()
            }

            val safeTargetTeamName = when (safeScope) {
                "all_teams" -> if (isPriorityNotice) "All Members" else "All Teams"
                "individual" -> resolvedTargetMemberNames.joinToString(", ").ifBlank { "Selected Member(s)" }.take(120)
                else -> targetTeamName.trim().ifBlank { safeTargetTeamId }.take(120)
            }
            val safeTitle = title.trim().ifBlank { if (isPriorityNotice) "Priority Notice" else "Announcement" }.take(140)
            val safeBody = body.trim().ifBlank { safeTitle }.take(2000)
            val safeAuthor = authorName.trim().ifBlank { "Member" }.take(100)
            val hasFile = attachmentBase64.isNotBlank() && attachmentFileName.isNotBlank()
            val safeFileName = if (hasFile) attachmentFileName.trim().take(200) else ""
            val safeMime = if (hasFile) attachmentMimeType.trim().ifBlank { "application/octet-stream" }.take(120) else ""
            val safeSize = if (hasFile) attachmentSizeBytes.coerceIn(0L, 700_000L) else 0L

            val batch = db.batch()
            val annPayload = mutableMapOf<String, Any>(
                "workspaceId" to workspaceId,
                "title" to safeTitle,
                "body" to safeBody,
                "scope" to safeScope,
                "targetTeamId" to safeTargetTeamId,
                "targetTeamName" to safeTargetTeamName,
                "authorUid" to uid,
                "authorName" to safeAuthor,
                "authorRole" to authorRole.key,
                "isPriorityNotice" to isPriorityNotice,
                "seenByUids" to listOf(uid),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (resolvedTargetMemberUids.isNotEmpty()) {
                annPayload["targetMemberUids"] = resolvedTargetMemberUids
            }
            if (resolvedTargetMemberNames.isNotEmpty()) {
                annPayload["targetMemberNames"] = resolvedTargetMemberNames
            }
            if (hasFile) {
                annPayload["fileName"] = safeFileName
                annPayload["mimeType"] = safeMime
                annPayload["sizeBytes"] = safeSize
                annPayload["hasInlineAttachment"] = true
                batch.set(
                    db.document(attachmentPath),
                    mapOf(
                        "workspaceId" to workspaceId,
                        "postId" to announcementId,
                        "authorUid" to uid,
                        "fileName" to safeFileName,
                        "mimeType" to safeMime,
                        "sizeBytes" to safeSize,
                        "dataBase64" to attachmentBase64,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.set(db.document(path), annPayload)

            val (ownerUid, _) = resolveOwnerAndPushConfig()
            val baseRecipientUids = if (isPriorityNotice) {
                // Priority notices reach ALL targeted non-suspended members (including Leaders & Inactive).
                resolvedNoticeTargets.map { it.uid }
            } else {
                // Regular announcements exclude Leaders & Suspended members.
                nonSuspendedRecipients.filter { m ->
                    m.role != MemberRole.LEADER.key &&
                        (safeScope == "all_teams" || m.belongsToTeam(safeTargetTeamId) || m.isAdminOrOwner())
                }.map { it.uid }
            }
            val ownerUidsFromPool = nonSuspendedRecipients
                .filter { it.role == MemberRole.OWNER.key || it.email.equals(DESIGNATED_OWNER_EMAIL, ignoreCase = true) }
                .map { it.uid }
            val finalNotifUids = (baseRecipientUids + ownerUidsFromPool + listOfNotNull(ownerUid.takeIf { it.isNotBlank() }))
                .distinct()
                .take(450)

            val notifType = if (isPriorityNotice) "notice" else "announcement"
            val notifPrefix = if (isPriorityNotice) "PRIORITY NOTICE" else "Announcement"
            val annNotifTitle = "$notifPrefix ($safeTargetTeamName): $safeTitle".take(140)
            val annNotifBody = "By $safeAuthor: ${safeBody.take(160)}".take(600)
            finalNotifUids.forEach { recipientUid ->
                val member = nonSuspendedRecipients.firstOrNull { it.uid == recipientUid }
                val notifId = "${if (isPriorityNotice) "notice" else "ann"}_${announcementId}_${recipientUid}"
                val notifRef = db.collection("workspaces").document(workspaceId)
                    .collection("notifications").document(notifId)
                val notifTeamId = when (safeScope) {
                    "all_teams", "individual" -> member?.teamId?.ifBlank { "all" } ?: "all"
                    else -> safeTargetTeamId
                }.take(60)
                batch.set(
                    notifRef,
                    mapOf(
                        "workspaceId" to workspaceId,
                        "recipientUid" to recipientUid,
                        "senderUid" to uid,
                        "teamId" to notifTeamId,
                        "type" to notifType,
                        "title" to annNotifTitle,
                        "body" to annNotifBody,
                        "referenceId" to announcementId,
                        "isRead" to false,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            batch.commit().await()
            dispatchInstantPush(
                recipientUids = finalNotifUids,
                title = annNotifTitle,
                body = annNotifBody,
                type = notifType,
                referenceId = announcementId,
                notificationId = "${if (isPriorityNotice) "notice" else "ann"}_$announcementId"
            )
            Result.success(announcementId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path, auth)
            Result.failure(e)
        }
    }

    suspend fun acknowledgePriorityNotice(
        workspaceId: String,
        announcementId: String
    ): Result<Unit> {
        val uid = requireUserId()
        val path = "workspaces/$workspaceId/announcements/$announcementId"
        return try {
            db.document(path).update(
                mapOf(
                    "seenByUids" to FieldValue.arrayUnion(uid),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path, auth)
            Result.failure(e)
        }
    }

    suspend fun getAnnouncementAttachment(workspaceId: String, announcementId: String): Result<FeedAttachment?> {
        requireUserId()
        val path = "workspaces/$workspaceId/announcements/$announcementId/attachment/file"
        return try {
            val snap = db.document(path).get().await()
            Result.success(snap.toObject(FeedAttachment::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path, auth)
            Result.failure(e)
        }
    }

    suspend fun deleteAnnouncement(
        workspaceId: String,
        announcementId: String,
        hasInlineAttachment: Boolean = false
    ): Result<Unit> {
        requireUserId()
        val path = "workspaces/$workspaceId/announcements/$announcementId"
        return try {
            val batch = db.batch()
            if (hasInlineAttachment) {
                val attachRef = db.document("$path/attachment/file")
                if (attachRef.get().await().exists()) {
                    batch.delete(attachRef)
                }
            }
            batch.delete(db.document(path))
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path, auth)
            Result.failure(e)
        }
    }

    suspend fun updateAnnouncement(
        workspaceId: String,
        announcementId: String,
        title: String,
        body: String,
        scope: String,
        targetTeamId: String,
        targetTeamName: String
    ): Result<Unit> {
        requireUserId()
        val path = "workspaces/$workspaceId/announcements/$announcementId"
        return try {
            val safeScope = when (scope) {
                "all_teams" -> "all_teams"
                "individual" -> "individual"
                else -> "specific_team"
            }
            val safeTargetTeamId = when (safeScope) {
                "all_teams" -> "all"
                "individual" -> "individual"
                else -> targetTeamId.trim().take(60)
            }
            if (safeScope == "specific_team") {
                require(safeTargetTeamId.isNotBlank() && safeTargetTeamId != "all" && safeTargetTeamId != "executive") {
                    "Select a valid target team."
                }
            }
            val safeTargetTeamName = if (safeScope == "all_teams") "All Teams" else targetTeamName.trim().ifBlank { safeTargetTeamId }.take(120)
            val safeTitle = title.trim().ifBlank { "Announcement" }.take(140)
            val safeBody = body.trim().ifBlank { safeTitle }.take(2000)

            db.document(path).update(
                mapOf(
                    "title" to safeTitle,
                    "body" to safeBody,
                    "scope" to safeScope,
                    "targetTeamId" to safeTargetTeamId,
                    "targetTeamName" to safeTargetTeamName,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path, auth)
            Result.failure(e)
        }
    }

    suspend fun recordEmailOutbox(
        workspaceId: String,
        recipientEmails: List<String>,
        subject: String,
        body: String,
        category: String,
        deliveryStatus: String,
        errorDetail: String? = null
    ): Result<Unit> {
        val uid = requireUserId()
        val id = UUID.randomUUID().toString()
        val path = "emailOutbox/$id"
        return try {
            val payload = mutableMapOf<String, Any>(
                "senderUid" to uid,
                "workspaceId" to workspaceId,
                "recipientEmails" to recipientEmails.distinct().take(25),
                "subject" to subject.trim().ifBlank { "AERM Notification" }.take(200),
                "body" to body.trim().ifBlank { "Notification from AERM Workspace." }.take(5000),
                "category" to category,
                "deliveryStatus" to deliveryStatus,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!errorDetail.isNullOrBlank()) {
                payload["errorDetail"] = errorDetail.take(500)
            }
            db.document(path).set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path, auth)
            Result.failure(e)
        }
    }

    fun observeEmailOutbox(senderUid: String): Flow<List<EmailOutboxRecord>> = flow {
        emitAll(
            db.collection("emailOutbox")
                .whereEqualTo("senderUid", senderUid)
                .limit(50)
                .snapshots()
                .map { snap ->
                    snap.toObjects(EmailOutboxRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { e ->
                    handleCatch(e, OperationType.LIST, "emailOutbox", senderUid)
                    throw e
                }
        )
    }

    // -------------------------------------------------------------------------
    // Complete Database Backup & Non-Destructive Recovery
    // -------------------------------------------------------------------------
    suspend fun exportFullWorkspaceBackup(
        workspaceId: String,
        callerUid: String,
        onProgress: (String) -> Unit = {}
    ): Result<BackupExportResult> {
        requireUserId()
        return try {
            AermBackupManager.exportFullBackup(
                db = db,
                workspaceId = workspaceId,
                callerUid = callerUid,
                onProgress = onProgress
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "workspaces/$workspaceId", auth)
            Result.failure(e)
        }
    }

    suspend fun restoreFullWorkspaceBackupNonDestructive(
        workspaceId: String,
        rawJson: String,
        onProgress: (String) -> Unit = {}
    ): Result<BackupRestoreReport> {
        requireUserId()
        return try {
            AermBackupManager.restoreFullBackupNonDestructive(
                db = db,
                targetWorkspaceId = workspaceId,
                rawJson = rawJson,
                onProgress = onProgress
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "workspaces/$workspaceId", auth)
            Result.failure(e)
        }
    }
}
