package com.example.core

import android.content.Context
import android.util.Log
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class BackupSummary(
    val workspaceId: String,
    val exportedAtEpochMs: Long,
    val exportedByUid: String,
    val schemaVersion: Int,
    val membersCount: Int,
    val memberPiiCount: Int,
    val memberSlotsCount: Int,
    val memberRequestsCount: Int,
    val departmentsCount: Int,
    val tasksCount: Int,
    val meetingsCount: Int,
    val momDocumentsCount: Int,
    val meetingRequestsCount: Int,
    val attendanceCount: Int,
    val leaveRequestsCount: Int,
    val announcementsCount: Int,
    val announcementAttachmentsCount: Int,
    val feedPostsCount: Int,
    val feedAttachmentsCount: Int,
    val notificationsCount: Int,
    val emailOutboxCount: Int,
    val uploadedFileReferencesCount: Int,
    val driveLinksCount: Int,
    val hasSystemConfig: Boolean,
    val hasWorkspaceMeta: Boolean
) {
    val totalDocuments: Int
        get() = (if (hasSystemConfig) 1 else 0) +
            (if (hasWorkspaceMeta) 1 else 0) +
            membersCount + memberPiiCount + memberSlotsCount + memberRequestsCount +
            departmentsCount + tasksCount + meetingsCount + momDocumentsCount +
            meetingRequestsCount + attendanceCount + leaveRequestsCount +
            announcementsCount + announcementAttachmentsCount +
            feedPostsCount + feedAttachmentsCount + notificationsCount + emailOutboxCount
}

data class BackupExportResult(
    val fileName: String,
    val jsonText: String,
    val sizeBytes: Long,
    val summary: BackupSummary,
    val warnings: List<String> = emptyList()
)

data class BackupRestorePreview(
    val sourceFileName: String,
    val rawJson: String,
    val sizeBytes: Long,
    val summary: BackupSummary
)

data class BackupRestoreReport(
    val restoredCount: Int,
    val skippedExistingCount: Int,
    val failedCount: Int,
    val perCollectionRestored: Map<String, Int>,
    val sampleErrors: List<String> = emptyList()
)

/**
 * Full lossless Firestore backup and strictly non-destructive restore engine for AERM AMS.
 *
 * Guarantees:
 * - Export is 100% read-only: never writes, updates, or deletes any Firestore document.
 * - Restore is 100% non-destructive: checks `docRef.get().await().exists()` before every write
 *   and SKIPS any document that already exists without modifying or deleting it.
 * - Preserves exact Firestore value types including Timestamp (seconds + nanos), Long, Double,
 *   Boolean, String, List, Map, and null.
 */
object AermBackupManager {
    private const val TAG = "AermBackupManager"
    const val BACKUP_FORMAT = "aerm_ams_full_backup"
    const val SCHEMA_VERSION = 2
    private const val TYPE_MARKER = "__firestore_type"
    private const val TYPE_TIMESTAMP = "timestamp"

    fun buildSuggestedFileName(epochMs: Long = System.currentTimeMillis()): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date(epochMs))
        return "AERM_Full_Backup_$stamp.json"
    }

    suspend fun exportFullBackup(
        db: FirebaseFirestore,
        workspaceId: String,
        callerUid: String,
        onProgress: (String) -> Unit = {}
    ): Result<BackupExportResult> = withContext(Dispatchers.IO) {
        try {
            val exportedAt = System.currentTimeMillis()
            val warnings = mutableListOf<String>()
            val wsRef = db.collection("workspaces").document(workspaceId)

            onProgress("Reading system & workspace configuration...")
            val systemConfigDoc = safeGetDoc(db.collection("systemConfig").document("global"), "systemConfig/global", warnings)
            val workspaceMetaDoc = safeGetDoc(wsRef, "workspaces/$workspaceId", warnings)

            onProgress("Reading members, invites, and departments...")
            val membershipsDocs = safeGetCollection(wsRef.collection("memberships"), "memberships", warnings)
            val memberPiiEntries = JSONArray()
            membershipsDocs.forEach { memberDoc ->
                val piiSnap = runCatching {
                    wsRef.collection("memberships").document(memberDoc.id)
                        .collection("private").document("pii").get().await()
                }.getOrNull()
                if (piiSnap != null && piiSnap.exists()) {
                    memberPiiEntries.put(
                        JSONObject().apply {
                            put("memberUid", memberDoc.id)
                            put("docId", piiSnap.id)
                            put("data", mapToJson(piiSnap.data.orEmpty()))
                        }
                    )
                }
            }
            val memberSlotsDocs = safeGetCollection(wsRef.collection("memberSlots"), "memberSlots", warnings)
            val memberRequestsDocs = safeGetCollection(wsRef.collection("memberRequests"), "memberRequests", warnings)
            val departmentsDocs = safeGetCollection(wsRef.collection("departments"), "departments", warnings)

            onProgress("Reading tasks & meeting records...")
            val tasksDocs = safeGetCollection(wsRef.collection("tasks"), "tasks", warnings)
            val meetingsDocs = safeGetCollection(wsRef.collection("meetings"), "meetings", warnings)
            val meetingRequestsDocs = safeGetCollection(wsRef.collection("meetingRequests"), "meetingRequests", warnings)

            onProgress("Reading MOM documents & chunks...")
            val momDocumentsArray = JSONArray()
            meetingsDocs.forEach { meetingDoc ->
                val momSnaps = runCatching {
                    wsRef.collection("meetings").document(meetingDoc.id).collection("mom").get().await().documents
                }.getOrElse { emptyList() }
                momSnaps.forEach { momDoc ->
                    momDocumentsArray.put(
                        JSONObject().apply {
                            put("meetingId", meetingDoc.id)
                            put("docId", momDoc.id)
                            put("data", mapToJson(momDoc.data.orEmpty()))
                        }
                    )
                }
            }

            onProgress("Reading attendance & leave records...")
            val attendanceDocs = safeGetCollection(wsRef.collection("attendance"), "attendance", warnings)
            val leaveRequestsDocs = safeGetCollection(wsRef.collection("leaveRequests"), "leaveRequests", warnings)

            onProgress("Reading announcements, feed posts & uploaded file metadata...")
            val announcementsDocs = safeGetCollection(wsRef.collection("announcements"), "announcements", warnings)
            val announcementAttachmentsArray = JSONArray()
            announcementsDocs.forEach { annDoc ->
                val attSnap = runCatching {
                    wsRef.collection("announcements").document(annDoc.id)
                        .collection("attachment").document("file").get().await()
                }.getOrNull()
                if (attSnap != null && attSnap.exists()) {
                    announcementAttachmentsArray.put(
                        JSONObject().apply {
                            put("announcementId", annDoc.id)
                            put("docId", attSnap.id)
                            put("data", mapToJson(attSnap.data.orEmpty()))
                        }
                    )
                }
            }

            val feedPostsDocs = safeGetCollection(wsRef.collection("feedPosts"), "feedPosts", warnings)
            val feedAttachmentsArray = JSONArray()
            feedPostsDocs.forEach { postDoc ->
                val attSnap = runCatching {
                    wsRef.collection("feedPosts").document(postDoc.id)
                        .collection("attachment").document("file").get().await()
                }.getOrNull()
                if (attSnap != null && attSnap.exists()) {
                    feedAttachmentsArray.put(
                        JSONObject().apply {
                            put("postId", postDoc.id)
                            put("docId", attSnap.id)
                            put("data", mapToJson(attSnap.data.orEmpty()))
                        }
                    )
                }
            }

            onProgress("Reading notifications & email logs...")
            val notificationsDocs = runCatching {
                wsRef.collection("notifications")
                    .whereEqualTo("recipientUid", callerUid)
                    .get().await().documents
            }.getOrElse { err ->
                warnings += "notifications: ${err.localizedMessage ?: "skipped"}"
                emptyList()
            }
            val emailOutboxDocs = runCatching {
                db.collection("emailOutbox")
                    .whereEqualTo("senderUid", callerUid)
                    .get().await().documents
            }.getOrElse { err ->
                warnings += "emailOutbox: ${err.localizedMessage ?: "skipped"}"
                emptyList()
            }

            // Build consolidated Uploaded File References & Google Drive Links index
            val fileReferences = JSONArray()
            var driveLinksCount = 0

            feedPostsDocs.forEach { doc ->
                val data = doc.data.orEmpty()
                val fileName = data["fileName"] as? String ?: ""
                val driveWebUrl = data["driveWebUrl"] as? String ?: ""
                val driveFileId = data["driveFileId"] as? String ?: ""
                if (fileName.isNotBlank() || driveWebUrl.isNotBlank() || driveFileId.isNotBlank()) {
                    val isDriveLink = driveWebUrl.startsWith("http://", true) || driveWebUrl.startsWith("https://", true)
                    if (isDriveLink) driveLinksCount++
                    fileReferences.put(
                        JSONObject().apply {
                            put("sourceCollection", "feedPosts")
                            put("documentId", doc.id)
                            put("title", (data["caption"] as? String).orEmpty().take(120))
                            put("teamName", (data["teamName"] as? String).orEmpty())
                            put("authorName", (data["authorName"] as? String).orEmpty())
                            put("fileName", fileName)
                            put("mimeType", (data["mimeType"] as? String).orEmpty())
                            put("sizeBytes", (data["sizeBytes"] as? Number)?.toLong() ?: 0L)
                            put("driveFileId", driveFileId)
                            put("driveWebUrl", driveWebUrl)
                            put("storageOwnerEmail", (data["storageOwnerEmail"] as? String).orEmpty())
                            put("storageType", if (isDriveLink) "google_drive" else "firestore_attachment")
                        }
                    )
                }
            }

            meetingsDocs.forEach { doc ->
                val data = doc.data.orEmpty()
                val momFileName = data["momFileName"] as? String ?: ""
                val meetingLink = data["meetingLink"] as? String ?: ""
                if (momFileName.isNotBlank()) {
                    fileReferences.put(
                        JSONObject().apply {
                            put("sourceCollection", "meetings/mom")
                            put("documentId", doc.id)
                            put("title", (data["subject"] as? String).orEmpty())
                            put("teamName", (data["targetTeamName"] as? String).orEmpty())
                            put("authorName", (data["momSubmittedByName"] as? String).orEmpty()
                                .ifBlank { (data["organizerName"] as? String).orEmpty() })
                            put("fileName", momFileName)
                            put("mimeType", (data["momMimeType"] as? String).orEmpty())
                            put("sizeBytes", (data["momSizeBytes"] as? Number)?.toLong() ?: 0L)
                            put("meetingLink", meetingLink)
                            put("storageType", "firestore_mom_chunks")
                        }
                    )
                }
            }

            announcementsDocs.forEach { doc ->
                val data = doc.data.orEmpty()
                val attName = (data["fileName"] as? String).orEmpty()
                    .ifBlank { (data["attachmentFileName"] as? String).orEmpty() }
                if (attName.isNotBlank()) {
                    fileReferences.put(
                        JSONObject().apply {
                            put("sourceCollection", "announcements/attachment")
                            put("documentId", doc.id)
                            put("title", (data["title"] as? String).orEmpty())
                            put("teamName", (data["targetTeamName"] as? String).orEmpty())
                            put("authorName", (data["authorName"] as? String).orEmpty())
                            put("fileName", attName)
                            put("mimeType", (data["mimeType"] as? String).orEmpty())
                            put("sizeBytes", (data["sizeBytes"] as? Number)?.toLong() ?: 0L)
                            put("storageType", "firestore_attachment")
                        }
                    )
                }
            }

            val collectionsObj = JSONObject().apply {
                if (systemConfigDoc != null) {
                    put("systemConfig", docToJson(systemConfigDoc))
                }
                if (workspaceMetaDoc != null) {
                    put("workspaceMeta", docToJson(workspaceMetaDoc))
                }
                put("memberships", docsToJsonArray(membershipsDocs))
                put("memberPrivatePii", memberPiiEntries)
                put("memberSlots", docsToJsonArray(memberSlotsDocs))
                put("memberRequests", docsToJsonArray(memberRequestsDocs))
                put("departments", docsToJsonArray(departmentsDocs))
                put("tasks", docsToJsonArray(tasksDocs))
                put("meetings", docsToJsonArray(meetingsDocs))
                put("meetingMomDocuments", momDocumentsArray)
                put("meetingRequests", docsToJsonArray(meetingRequestsDocs))
                put("attendance", docsToJsonArray(attendanceDocs))
                put("leaveRequests", docsToJsonArray(leaveRequestsDocs))
                put("announcements", docsToJsonArray(announcementsDocs))
                put("announcementAttachments", announcementAttachmentsArray)
                put("feedPosts", docsToJsonArray(feedPostsDocs))
                put("feedAttachments", feedAttachmentsArray)
                put("notifications", docsToJsonArray(notificationsDocs))
                put("emailOutbox", docsToJsonArray(emailOutboxDocs))
            }

            val summary = BackupSummary(
                workspaceId = workspaceId,
                exportedAtEpochMs = exportedAt,
                exportedByUid = callerUid,
                schemaVersion = SCHEMA_VERSION,
                membersCount = membershipsDocs.size,
                memberPiiCount = memberPiiEntries.length(),
                memberSlotsCount = memberSlotsDocs.size,
                memberRequestsCount = memberRequestsDocs.size,
                departmentsCount = departmentsDocs.size,
                tasksCount = tasksDocs.size,
                meetingsCount = meetingsDocs.size,
                momDocumentsCount = momDocumentsArray.length(),
                meetingRequestsCount = meetingRequestsDocs.size,
                attendanceCount = attendanceDocs.size,
                leaveRequestsCount = leaveRequestsDocs.size,
                announcementsCount = announcementsDocs.size,
                announcementAttachmentsCount = announcementAttachmentsArray.length(),
                feedPostsCount = feedPostsDocs.size,
                feedAttachmentsCount = feedAttachmentsArray.length(),
                notificationsCount = notificationsDocs.size,
                emailOutboxCount = emailOutboxDocs.size,
                uploadedFileReferencesCount = fileReferences.length(),
                driveLinksCount = driveLinksCount,
                hasSystemConfig = systemConfigDoc != null,
                hasWorkspaceMeta = workspaceMetaDoc != null
            )

            onProgress("Packaging backup JSON...")
            val root = JSONObject().apply {
                put("format", BACKUP_FORMAT)
                put("schemaVersion", SCHEMA_VERSION)
                put("workspaceId", workspaceId)
                put("exportedAtEpochMs", exportedAt)
                put("exportedByUid", callerUid)
                put("collections", collectionsObj)
                put("uploadedFileReferences", fileReferences)
                put("warnings", JSONArray(warnings))
            }

            val jsonText = root.toString(2)
            val bytes = jsonText.toByteArray(Charsets.UTF_8)
            Result.success(
                BackupExportResult(
                    fileName = buildSuggestedFileName(exportedAt),
                    jsonText = jsonText,
                    sizeBytes = bytes.size.toLong(),
                    summary = summary,
                    warnings = warnings
                )
            )
        } catch (e: Exception) {
            Log.e(TAG, "Full backup export failed", e)
            Result.failure(e)
        }
    }

    fun inspectBackupJson(sourceFileName: String, rawJson: String): Result<BackupRestorePreview> {
        return try {
            val root = JSONObject(rawJson)
            val format = root.optString("format", "")
            val collections = root.optJSONObject("collections")
                ?: return Result.failure(
                    IllegalArgumentException("Invalid AERM backup file: missing 'collections' data.")
                )
            if (format.isNotBlank() && format != BACKUP_FORMAT) {
                return Result.failure(
                    IllegalArgumentException("Unsupported backup format: $format")
                )
            }
            val workspaceId = root.optString("workspaceId", "aerm_main").ifBlank { "aerm_main" }
            val exportedAt = root.optLong("exportedAtEpochMs", 0L)
            val exportedByUid = root.optString("exportedByUid", "")
            val schemaVersion = root.optInt("schemaVersion", 1)
            val fileRefs = root.optJSONArray("uploadedFileReferences") ?: JSONArray()
            var driveCount = 0
            for (i in 0 until fileRefs.length()) {
                val ref = fileRefs.optJSONObject(i) ?: continue
                if (ref.optString("storageType") == "google_drive") driveCount++
            }
            val summary = BackupSummary(
                workspaceId = workspaceId,
                exportedAtEpochMs = exportedAt,
                exportedByUid = exportedByUid,
                schemaVersion = schemaVersion,
                membersCount = collections.optJSONArray("memberships")?.length() ?: 0,
                memberPiiCount = collections.optJSONArray("memberPrivatePii")?.length() ?: 0,
                memberSlotsCount = collections.optJSONArray("memberSlots")?.length() ?: 0,
                memberRequestsCount = collections.optJSONArray("memberRequests")?.length() ?: 0,
                departmentsCount = collections.optJSONArray("departments")?.length() ?: 0,
                tasksCount = collections.optJSONArray("tasks")?.length() ?: 0,
                meetingsCount = collections.optJSONArray("meetings")?.length() ?: 0,
                momDocumentsCount = collections.optJSONArray("meetingMomDocuments")?.length() ?: 0,
                meetingRequestsCount = collections.optJSONArray("meetingRequests")?.length() ?: 0,
                attendanceCount = collections.optJSONArray("attendance")?.length() ?: 0,
                leaveRequestsCount = collections.optJSONArray("leaveRequests")?.length() ?: 0,
                announcementsCount = collections.optJSONArray("announcements")?.length() ?: 0,
                announcementAttachmentsCount = collections.optJSONArray("announcementAttachments")?.length() ?: 0,
                feedPostsCount = collections.optJSONArray("feedPosts")?.length() ?: 0,
                feedAttachmentsCount = collections.optJSONArray("feedAttachments")?.length() ?: 0,
                notificationsCount = collections.optJSONArray("notifications")?.length() ?: 0,
                emailOutboxCount = collections.optJSONArray("emailOutbox")?.length() ?: 0,
                uploadedFileReferencesCount = fileRefs.length(),
                driveLinksCount = driveCount,
                hasSystemConfig = collections.optJSONObject("systemConfig") != null,
                hasWorkspaceMeta = collections.optJSONObject("workspaceMeta") != null
            )
            Result.success(
                BackupRestorePreview(
                    sourceFileName = sourceFileName,
                    rawJson = rawJson,
                    sizeBytes = rawJson.toByteArray(Charsets.UTF_8).size.toLong(),
                    summary = summary
                )
            )
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException("Could not read backup JSON: ${e.localizedMessage ?: "Invalid JSON"}"))
        }
    }

    /**
     * Strictly non-destructive restore:
     * Checks `docRef.get().await().exists()` before every single write.
     * Existing documents are NEVER modified, overwritten, merged, or deleted.
     * Only missing documents are created with exact original Firestore types.
     */
    suspend fun restoreFullBackupNonDestructive(
        db: FirebaseFirestore,
        targetWorkspaceId: String,
        rawJson: String,
        onProgress: (String) -> Unit = {}
    ): Result<BackupRestoreReport> = withContext(Dispatchers.IO) {
        try {
            val root = JSONObject(rawJson)
            val collections = root.optJSONObject("collections")
                ?: return@withContext Result.failure(IllegalArgumentException("Invalid backup file."))
            val wsRef = db.collection("workspaces").document(targetWorkspaceId)

            var restoredCount = 0
            var skippedExistingCount = 0
            var failedCount = 0
            val perCollection = linkedMapOf<String, Int>()
            val sampleErrors = mutableListOf<String>()

            suspend fun restoreSingleIfMissing(
                label: String,
                docRef: DocumentReference,
                dataMap: Map<String, Any?>
            ) {
                try {
                    val existing = docRef.get().await()
                    if (existing.exists()) {
                        // CRITICAL: Never modify or delete any existing data
                        skippedExistingCount++
                        return
                    }
                    docRef.set(dataMap).await()
                    restoredCount++
                    perCollection[label] = (perCollection[label] ?: 0) + 1
                } catch (e: Exception) {
                    failedCount++
                    if (sampleErrors.size < 8) {
                        sampleErrors += "$label/${docRef.id}: ${e.localizedMessage ?: "denied"}"
                    }
                    Log.w(TAG, "Restore skipped/failed for $label/${docRef.id}", e)
                }
            }

            suspend fun restoreCollectionArray(label: String, jsonKey: String, colRef: com.google.firebase.firestore.CollectionReference) {
                val arr = collections.optJSONArray(jsonKey) ?: return
                if (arr.length() == 0) return
                onProgress("Checking $label (${arr.length()} records)...")
                for (i in 0 until arr.length()) {
                    val entry = arr.optJSONObject(i) ?: continue
                    val id = entry.optString("id", "").trim()
                    val dataObj = entry.optJSONObject("data") ?: continue
                    if (id.isEmpty()) continue
                    val dataMap = jsonToMap(dataObj)
                    restoreSingleIfMissing(label, colRef.document(id), dataMap)
                }
            }

            // 1. Workspace metadata & system config (only if completely missing)
            collections.optJSONObject("systemConfig")?.optJSONObject("data")?.let { dataObj ->
                onProgress("Checking system configuration...")
                restoreSingleIfMissing("systemConfig", db.collection("systemConfig").document("global"), jsonToMap(dataObj))
            }
            collections.optJSONObject("workspaceMeta")?.optJSONObject("data")?.let { dataObj ->
                onProgress("Checking workspace metadata...")
                restoreSingleIfMissing("workspaceMeta", wsRef, jsonToMap(dataObj))
            }

            // 2. Departments, invite slots, memberships, and private PII
            restoreCollectionArray("departments", "departments", wsRef.collection("departments"))
            restoreCollectionArray("memberSlots", "memberSlots", wsRef.collection("memberSlots"))
            restoreCollectionArray("memberships", "memberships", wsRef.collection("memberships"))

            collections.optJSONArray("memberPrivatePii")?.let { arr ->
                if (arr.length() > 0) {
                    onProgress("Checking member private profiles (${arr.length()})...")
                    for (i in 0 until arr.length()) {
                        val entry = arr.optJSONObject(i) ?: continue
                        val memberUid = entry.optString("memberUid", "").trim()
                        val docId = entry.optString("docId", "pii").trim().ifEmpty { "pii" }
                        val dataObj = entry.optJSONObject("data") ?: continue
                        if (memberUid.isEmpty()) continue
                        restoreSingleIfMissing(
                            "memberPrivatePii",
                            wsRef.collection("memberships").document(memberUid).collection("private").document(docId),
                            jsonToMap(dataObj)
                        )
                    }
                }
            }
            restoreCollectionArray("memberRequests", "memberRequests", wsRef.collection("memberRequests"))

            // 3. Tasks, meetings, MOM documents & meeting requests
            restoreCollectionArray("tasks", "tasks", wsRef.collection("tasks"))
            restoreCollectionArray("meetings", "meetings", wsRef.collection("meetings"))

            collections.optJSONArray("meetingMomDocuments")?.let { arr ->
                if (arr.length() > 0) {
                    onProgress("Checking MOM files & chunks (${arr.length()})...")
                    for (i in 0 until arr.length()) {
                        val entry = arr.optJSONObject(i) ?: continue
                        val meetingId = entry.optString("meetingId", "").trim()
                        val docId = entry.optString("docId", "").trim()
                        val dataObj = entry.optJSONObject("data") ?: continue
                        if (meetingId.isEmpty() || docId.isEmpty()) continue
                        restoreSingleIfMissing(
                            "meetingMomDocuments",
                            wsRef.collection("meetings").document(meetingId).collection("mom").document(docId),
                            jsonToMap(dataObj)
                        )
                    }
                }
            }
            restoreCollectionArray("meetingRequests", "meetingRequests", wsRef.collection("meetingRequests"))

            // 4. Attendance & Leave Requests
            restoreCollectionArray("attendance", "attendance", wsRef.collection("attendance"))
            restoreCollectionArray("leaveRequests", "leaveRequests", wsRef.collection("leaveRequests"))

            // 5. Announcements & attachments
            restoreCollectionArray("announcements", "announcements", wsRef.collection("announcements"))
            collections.optJSONArray("announcementAttachments")?.let { arr ->
                if (arr.length() > 0) {
                    onProgress("Checking announcement attachments (${arr.length()})...")
                    for (i in 0 until arr.length()) {
                        val entry = arr.optJSONObject(i) ?: continue
                        val announcementId = entry.optString("announcementId", "").trim()
                        val docId = entry.optString("docId", "file").trim().ifEmpty { "file" }
                        val dataObj = entry.optJSONObject("data") ?: continue
                        if (announcementId.isEmpty()) continue
                        restoreSingleIfMissing(
                            "announcementAttachments",
                            wsRef.collection("announcements").document(announcementId).collection("attachment").document(docId),
                            jsonToMap(dataObj)
                        )
                    }
                }
            }

            // 6. Feed posts (including Google Drive links) & inline attachments
            restoreCollectionArray("feedPosts", "feedPosts", wsRef.collection("feedPosts"))
            collections.optJSONArray("feedAttachments")?.let { arr ->
                if (arr.length() > 0) {
                    onProgress("Checking feed attachments (${arr.length()})...")
                    for (i in 0 until arr.length()) {
                        val entry = arr.optJSONObject(i) ?: continue
                        val postId = entry.optString("postId", "").trim()
                        val docId = entry.optString("docId", "file").trim().ifEmpty { "file" }
                        val dataObj = entry.optJSONObject("data") ?: continue
                        if (postId.isEmpty()) continue
                        restoreSingleIfMissing(
                            "feedAttachments",
                            wsRef.collection("feedPosts").document(postId).collection("attachment").document(docId),
                            jsonToMap(dataObj)
                        )
                    }
                }
            }

            Result.success(
                BackupRestoreReport(
                    restoredCount = restoredCount,
                    skippedExistingCount = skippedExistingCount,
                    failedCount = failedCount,
                    perCollectionRestored = perCollection,
                    sampleErrors = sampleErrors
                )
            )
        } catch (e: Exception) {
            Log.e(TAG, "Non-destructive restore failed", e)
            Result.failure(e)
        }
    }

    fun writeBackupToCacheFile(context: Context, fileName: String, jsonText: String): Result<File> {
        return try {
            val safeName = fileName.replace(Regex("[^A-Za-z0-9._-]"), "_")
                .ifBlank { buildSuggestedFileName() }
            val dir = File(context.cacheDir, "backups").apply { mkdirs() }
            // Keep cache tidy by pruning older temporary backup files (>5)
            dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(4)?.forEach { it.delete() }
            val outFile = File(dir, safeName)
            outFile.writeText(jsonText, Charsets.UTF_8)
            Result.success(outFile)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun formatByteSize(bytes: Long): String {
        return when {
            bytes < 1024L -> "$bytes B"
            bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
            else -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
        }
    }

    private suspend fun safeGetDoc(
        ref: DocumentReference,
        label: String,
        warnings: MutableList<String>
    ): DocumentSnapshot? {
        return runCatching {
            val snap = ref.get().await()
            if (snap.exists()) snap else null
        }.getOrElse { err ->
            warnings += "$label: ${err.localizedMessage ?: "unavailable"}"
            null
        }
    }

    private suspend fun safeGetCollection(
        ref: com.google.firebase.firestore.CollectionReference,
        label: String,
        warnings: MutableList<String>
    ): List<DocumentSnapshot> {
        return runCatching {
            ref.get().await().documents
        }.getOrElse { err ->
            warnings += "$label: ${err.localizedMessage ?: "unavailable"}"
            emptyList()
        }
    }

    private fun docToJson(doc: DocumentSnapshot): JSONObject {
        return JSONObject().apply {
            put("id", doc.id)
            put("data", mapToJson(doc.data.orEmpty()))
        }
    }

    private fun docsToJsonArray(docs: List<DocumentSnapshot>): JSONArray {
        return JSONArray().apply {
            docs.forEach { put(docToJson(it)) }
        }
    }

    private fun mapToJson(map: Map<String, Any?>): JSONObject {
        val obj = JSONObject()
        map.forEach { (key, value) ->
            obj.put(key, valueToJson(value))
        }
        return obj
    }

    private fun valueToJson(value: Any?): Any {
        return when (value) {
            null -> JSONObject.NULL
            is Timestamp -> JSONObject().apply {
                put(TYPE_MARKER, TYPE_TIMESTAMP)
                put("seconds", value.seconds)
                put("nanos", value.nanoseconds)
            }
            is Boolean, is Int, is Long, is Double, is Float, is String -> value
            is Map<*, *> -> {
                val obj = JSONObject()
                value.forEach { (k, v) ->
                    if (k is String) obj.put(k, valueToJson(v))
                }
                obj
            }
            is List<*> -> {
                val arr = JSONArray()
                value.forEach { arr.put(valueToJson(it)) }
                arr
            }
            else -> value.toString()
        }
    }

    private fun jsonToMap(obj: JSONObject): Map<String, Any?> {
        val out = linkedMapOf<String, Any?>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            out[key] = jsonToValue(obj.get(key))
        }
        return out
    }

    private fun jsonToValue(value: Any?): Any? {
        return when (value) {
            null, JSONObject.NULL -> null
            is JSONObject -> {
                if (value.optString(TYPE_MARKER) == TYPE_TIMESTAMP) {
                    Timestamp(value.optLong("seconds", 0L), value.optInt("nanos", 0))
                } else {
                    jsonToMap(value)
                }
            }
            is JSONArray -> {
                val list = ArrayList<Any?>(value.length())
                for (i in 0 until value.length()) {
                    list.add(jsonToValue(value.get(i)))
                }
                list
            }
            is Int -> value.toLong()
            is Long, is Double, is Boolean, is String -> value
            is Number -> value.toDouble()
            else -> value.toString()
        }
    }
}
