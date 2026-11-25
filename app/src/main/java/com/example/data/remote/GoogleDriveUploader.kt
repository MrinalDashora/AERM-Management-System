package com.example.data.remote

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.TimeUnit

data class SelectedDocumentMeta(
    val uri: Uri,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long
)

data class DriveUploadResult(
    val driveFileId: String,
    val driveWebUrl: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long
)

data class PreparedInlineAttachment(
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val base64: String
)

sealed interface DriveAuthState {
    data class Ready(val accessToken: String) : DriveAuthState
    data class NeedsResolution(val result: AuthorizationResult) : DriveAuthState
}

class GoogleDriveUploader(
    private val context: Context
) {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(90, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    fun extractDocumentMeta(uri: Uri): SelectedDocumentMeta {
        val resolver = context.contentResolver
        val mimeType = resolver.getType(uri) ?: "application/octet-stream"
        var name = "document_${System.currentTimeMillis()}"
        var size = 0L
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) name = cursor.getString(nameIdx) ?: name
                    if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
                }
            }
        return SelectedDocumentMeta(uri = uri, fileName = name, mimeType = mimeType, sizeBytes = size)
    }

    suspend fun authorizeDriveScope(): Result<DriveAuthState> {
        return try {
            val request = AuthorizationRequest.builder()
                .setRequestedScopes(listOf(Scope(DRIVE_FILE_SCOPE)))
                .build()
            val result = Identity.getAuthorizationClient(context).authorize(request).await()
            if (result.hasResolution()) {
                Result.success(DriveAuthState.NeedsResolution(result))
            } else {
                val token = result.accessToken
                    ?: return Result.failure(IllegalStateException("Google Drive authorization returned no access token."))
                Result.success(DriveAuthState.Ready(token))
            }
        } catch (e: Exception) {
            val detail = e.localizedMessage.orEmpty()
            val friendly = if (detail.contains("16") || detail.contains("CANCELED", ignoreCase = true) ||
                detail.contains("verification", ignoreCase = true) || detail.contains("access_denied", ignoreCase = true)
            ) {
                "Google Drive OAuth was blocked or cancelled ($detail). Add your email to Google Cloud OAuth Test users or use 'Attach Drive Link' instead."
            } else {
                detail.ifBlank { "Google Drive authorization unavailable." }
            }
            Result.failure(IllegalStateException(friendly, e))
        }
    }

    suspend fun prepareInlineAttachment(uri: Uri): Result<PreparedInlineAttachment> = withContext(Dispatchers.IO) {
        try {
            val meta = extractDocumentMeta(uri)
            val maxRawBytes = 650 * 1024
            val resolver = context.contentResolver

            val finalBytes: ByteArray
            var finalMime = meta.mimeType
            var finalName = meta.fileName

            if (meta.mimeType.startsWith("image/", ignoreCase = true)) {
                val rawBytes = readBoundedBytes(resolver.openInputStream(uri), 15 * 1024 * 1024)
                    ?: return@withContext Result.failure(IllegalStateException("Could not read selected image."))
                if (rawBytes.size <= maxRawBytes) {
                    finalBytes = rawBytes
                } else {
                    val compressed = compressImageToLimit(rawBytes, maxRawBytes)
                        ?: return@withContext Result.failure(
                            IllegalStateException("Image is too large even after compression. Use 'Attach Drive Link' instead.")
                        )
                    finalBytes = compressed
                    finalMime = "image/jpeg"
                    if (!finalName.endsWith(".jpg", ignoreCase = true) && !finalName.endsWith(".jpeg", ignoreCase = true)) {
                        finalName = "${finalName.substringBeforeLast('.')}.jpg"
                    }
                }
            } else {
                if (meta.sizeBytes > maxRawBytes) {
                    return@withContext Result.failure(
                        IllegalStateException("File '${meta.fileName}' exceeds the 650 KB in-app upload limit. Tap 'Attach Drive Link' to share larger documents or videos.")
                    )
                }
                val read = readBoundedBytes(resolver.openInputStream(uri), maxRawBytes)
                    ?: return@withContext Result.failure(
                        IllegalStateException("File exceeds 650 KB in-app limit or could not be opened. Try 'Attach Drive Link' for large files.")
                    )
                finalBytes = read
            }

            val encoded = Base64.encodeToString(finalBytes, Base64.NO_WRAP)
            Result.success(
                PreparedInlineAttachment(
                    fileName = finalName,
                    mimeType = finalMime,
                    sizeBytes = finalBytes.size.toLong(),
                    base64 = encoded
                )
            )
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.localizedMessage ?: "Failed to read attachment.", e))
        }
    }

    suspend fun writeAttachmentToCache(
        postId: String,
        fileName: String,
        base64Data: String
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val bytes = Base64.decode(base64Data, Base64.DEFAULT)
            val dir = File(context.cacheDir, "attachments").apply { mkdirs() }
            val safeName = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "attachment.bin" }
            val target = File(dir, "${postId.take(12)}_$safeName")
            target.writeBytes(bytes)
            Result.success(target)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    data class PreparedChunkedAttachment(
        val fileName: String,
        val mimeType: String,
        val sizeBytes: Long,
        val base64Chunks: List<String>
    )

    /**
     * Prepares a Meeting MOM attachment without the 700 KB single-document restriction.
     * Splits raw bytes into 512 KB chunks (~682 KB Base64 each) so each Firestore document
     * remains safely within Firestore's 1 MiB per-document ceiling.
     */
    suspend fun prepareChunkedMomAttachment(uri: Uri): Result<PreparedChunkedAttachment> = withContext(Dispatchers.IO) {
        try {
            val meta = extractDocumentMeta(uri)
            val resolver = context.contentResolver
            val maxTotalBytes = 25 * 1024 * 1024 // 25 MB safety ceiling against device OOM
            val chunkSizeBytes = 512 * 1024 // 512 KB raw -> ~682 KB base64 per Firestore doc

            val chunks = mutableListOf<String>()
            var totalBytes = 0L
            val stream = resolver.openInputStream(uri)
                ?: return@withContext Result.failure(IllegalStateException("Could not open selected MOM file."))

            stream.use { input ->
                val chunkOut = ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(buf)
                    if (read == -1) break
                    totalBytes += read
                    if (totalBytes > maxTotalBytes) {
                        return@withContext Result.failure(
                            IllegalStateException("MOM file is too large for mobile memory (max 25 MB).")
                        )
                    }
                    var offset = 0
                    while (offset < read) {
                        val remainingInChunk = chunkSizeBytes - chunkOut.size()
                        val toWrite = minOf(remainingInChunk, read - offset)
                        chunkOut.write(buf, offset, toWrite)
                        offset += toWrite
                        if (chunkOut.size() >= chunkSizeBytes) {
                            chunks.add(Base64.encodeToString(chunkOut.toByteArray(), Base64.NO_WRAP))
                            chunkOut.reset()
                        }
                    }
                }
                if (chunkOut.size() > 0) {
                    chunks.add(Base64.encodeToString(chunkOut.toByteArray(), Base64.NO_WRAP))
                }
            }

            if (chunks.isEmpty() || totalBytes <= 0L) {
                return@withContext Result.failure(IllegalStateException("Selected MOM file is empty."))
            }

            Result.success(
                PreparedChunkedAttachment(
                    fileName = meta.fileName,
                    mimeType = meta.mimeType,
                    sizeBytes = totalBytes,
                    base64Chunks = chunks
                )
            )
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.localizedMessage ?: "Failed to read MOM file.", e))
        }
    }

    suspend fun writeChunkedAttachmentToCache(
        postId: String,
        fileName: String,
        base64Chunks: List<String>
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val dir = File(context.cacheDir, "attachments").apply { mkdirs() }
            val safeName = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "mom_document.bin" }
            val target = File(dir, "${postId.take(12)}_$safeName")
            target.outputStream().use { out ->
                base64Chunks.forEach { chunk ->
                    if (chunk.isNotBlank()) {
                        out.write(Base64.decode(chunk, Base64.DEFAULT))
                    }
                }
            }
            Result.success(target)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun readBoundedBytes(stream: java.io.InputStream?, maxBytes: Int): ByteArray? {
        if (stream == null) return null
        return stream.use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            var total = 0
            while (true) {
                val read = input.read(buf)
                if (read == -1) break
                total += read
                if (total > maxBytes) {
                    return null
                }
                out.write(buf, 0, read)
            }
            out.toByteArray()
        }
    }

    private fun compressImageToLimit(rawBytes: ByteArray, maxBytes: Int): ByteArray? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
        val maxDim = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
        for (targetMaxDim in listOf(1440, 960, 640)) {
            var sampleSize = 1
            while (maxDim / sampleSize > targetMaxDim) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bitmap = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts) ?: return null
            try {
                var quality = 85
                while (quality >= 35) {
                    val out = ByteArrayOutputStream()
                    bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
                    val compressed = out.toByteArray()
                    if (compressed.size <= maxBytes) {
                        return compressed
                    }
                    quality -= 15
                }
            } finally {
                bitmap.recycle()
            }
        }
        return null
    }

    suspend fun prepareAvatarBase64(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        try {
            val resolver = context.contentResolver
            val rawBytes = readBoundedBytes(resolver.openInputStream(uri), 15 * 1024 * 1024)
                ?: return@withContext Result.failure(IllegalStateException("Could not read selected image (max 15 MB)."))

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
            var sampleSize = 1
            while (maxDim / sampleSize > 256) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
                ?: return@withContext Result.failure(IllegalStateException("Unsupported image format."))

            val scaled: Bitmap = try {
                val curMax = maxOf(decoded.width, decoded.height)
                if (curMax > 256) {
                    val ratio = 256f / curMax.toFloat()
                    val w = (decoded.width * ratio).toInt().coerceAtLeast(1)
                    val h = (decoded.height * ratio).toInt().coerceAtLeast(1)
                    Bitmap.createScaledBitmap(decoded, w, h, true)
                } else {
                    decoded
                }
            } finally {
                // Recycle decoded only if createScaledBitmap created a distinct instance below
            }
            if (scaled !== decoded) {
                decoded.recycle()
            }

            try {
                val maxRawBytes = 160 * 1024
                var quality = 86
                while (quality >= 30) {
                    val out = ByteArrayOutputStream()
                    scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
                    val compressed = out.toByteArray()
                    if (compressed.size <= maxRawBytes) {
                        return@withContext Result.success(Base64.encodeToString(compressed, Base64.NO_WRAP))
                    }
                    quality -= 14
                }
                Result.failure(IllegalStateException("Image is too large even after compression."))
            } finally {
                scaled.recycle()
            }
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.localizedMessage ?: "Failed to process profile picture.", e))
        }
    }

    suspend fun uploadToPersonalDrive(
        accessToken: String,
        meta: SelectedDocumentMeta,
        onProgress: (Float) -> Unit
    ): Result<DriveUploadResult> = withContext(Dispatchers.IO) {
        val bytes = context.contentResolver.openInputStream(meta.uri)?.use { it.readBytes() }
            ?: return@withContext Result.failure(IllegalStateException("Could not read selected file."))

        val actualSize = bytes.size.toLong()
        var lastError: Exception? = null

        for (attempt in 1..3) {
            try {
                onProgress(0.1f)
                val sessionUri = initiateResumableSession(accessToken, meta.fileName, meta.mimeType, actualSize)
                onProgress(0.35f)
                val uploadedJson = uploadBytesChunked(sessionUri, meta.mimeType, bytes, onProgress)
                val fileId = uploadedJson.getString("id")
                makeReadableByLink(accessToken, fileId)
                onProgress(1.0f)
                val webLink = uploadedJson.optString(
                    "webViewLink",
                    "https://drive.google.com/file/d/$fileId/view"
                )
                return@withContext Result.success(
                    DriveUploadResult(
                        driveFileId = fileId,
                        driveWebUrl = webLink,
                        fileName = meta.fileName,
                        mimeType = meta.mimeType,
                        sizeBytes = actualSize
                    )
                )
            } catch (e: Exception) {
                lastError = e
                if (attempt < 3) {
                    delay(800L * attempt)
                }
            }
        }
        Result.failure(lastError ?: IllegalStateException("Google Drive upload failed after retries."))
    }

    private fun initiateResumableSession(
        accessToken: String,
        fileName: String,
        mimeType: String,
        sizeBytes: Long
    ): String {
        val metadataJson = JSONObject().apply {
            put("name", fileName)
            put("mimeType", mimeType)
        }.toString()

        val req = Request.Builder()
            .url("https://www.googleapis.com/upload/drive/v3/files?uploadType=resumable&fields=id,name,mimeType,size,webViewLink")
            .header("Authorization", "Bearer $accessToken")
            .header("X-Upload-Content-Type", mimeType)
            .header("X-Upload-Content-Length", sizeBytes.toString())
            .post(metadataJson.toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull()))
            .build()

        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("Drive session initiation failed (HTTP ${resp.code}): ${resp.body?.string().orEmpty()}")
            }
            return resp.header("Location")
                ?: throw IllegalStateException("Drive API did not return resumable upload Location header.")
        }
    }

    private fun uploadBytesChunked(
        sessionUri: String,
        mimeType: String,
        bytes: ByteArray,
        onProgress: (Float) -> Unit
    ): JSONObject {
        val chunkSize = 512 * 1024 // 512 KB chunks for reliable mobile uploads
        var offset = 0
        val total = bytes.size

        if (total == 0) {
            val req = Request.Builder()
                .url(sessionUri)
                .put(ByteArray(0).toRequestBody(mimeType.toMediaTypeOrNull()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Empty file upload failed (HTTP ${resp.code})")
                }
                return JSONObject(resp.body?.string().orEmpty())
            }
        }

        var finalJson: JSONObject? = null
        while (offset < total) {
            val end = minOf(offset + chunkSize, total)
            val slice = bytes.copyOfRange(offset, end)
            val req = Request.Builder()
                .url(sessionUri)
                .header("Content-Range", "bytes $offset-${end - 1}/$total")
                .put(slice.toRequestBody(mimeType.toMediaTypeOrNull()))
                .build()

            httpClient.newCall(req).execute().use { resp ->
                when (resp.code) {
                    308 -> {
                        // Chunk accepted, continue
                    }
                    in 200..299 -> {
                        finalJson = JSONObject(resp.body?.string().orEmpty())
                    }
                    else -> {
                        throw IllegalStateException("Drive chunk upload failed (HTTP ${resp.code}): ${resp.body?.string().orEmpty()}")
                    }
                }
            }
            offset = end
            onProgress(0.35f + 0.55f * (offset.toFloat() / total.toFloat()))
        }
        return finalJson ?: throw IllegalStateException("Drive upload completed without file metadata.")
    }

    private fun makeReadableByLink(accessToken: String, fileId: String) {
        val permJson = JSONObject().apply {
            put("role", "reader")
            put("type", "anyone")
        }.toString()
        val req = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files/$fileId/permissions")
            .header("Authorization", "Bearer $accessToken")
            .post(permJson.toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull()))
            .build()
        httpClient.newCall(req).execute().close()
    }

    companion object {
        const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"

        private val DRIVE_ID_REGEX = Regex("(?:file/d/|folders/|document/d/|spreadsheets/d/|presentation/d/|[?&]id=)([a-zA-Z0-9_-]{10,})")

        fun extractDriveFileIdFromUrl(url: String): String? {
            return DRIVE_ID_REGEX.find(url.trim())?.groupValues?.getOrNull(1)
        }
    }
}
