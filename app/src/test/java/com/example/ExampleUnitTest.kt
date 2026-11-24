package com.example

import com.example.core.CryptoUtils
import com.example.data.model.FeedPost
import com.example.data.remote.GoogleDriveUploader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests covering ID normalization, passcode hashing, inline attachment detection,
 * and Google Drive URL extraction.
 */
class ExampleUnitTest {
    @Test
    fun flexibleMemberId_normalizationAndValidation() {
        assertEquals("AERM-OWN01", CryptoUtils.normalizeMemberId("  aerm-own01 "))
        assertEquals("INV-01", CryptoUtils.normalizeMemberId("inv-01"))
        assertTrue(CryptoUtils.isValidFlexibleMemberId("AB-12"))
        assertTrue(CryptoUtils.isValidFlexibleMemberId("EMP99"))
        assertFalse(CryptoUtils.isValidFlexibleMemberId("A"))
        assertFalse(CryptoUtils.isValidFlexibleMemberId("BAD ID!"))
    }

    @Test
    fun password_hashingAndVerification() {
        val salt = CryptoUtils.generateSaltHex()
        val hash = CryptoUtils.sha256WithSalt("AermSecure#2026", salt)
        assertTrue(CryptoUtils.verifySecret("AermSecure#2026", salt, hash))
        assertFalse(CryptoUtils.verifySecret("WrongPass#1", salt, hash))
    }

    @Test
    fun feedPost_inlineAttachmentAndDriveIdExtraction() {
        val inlineByScheme = FeedPost(driveFileId = "abc", driveWebUrl = "aerm://attachment/post_1")
        val inlineById = FeedPost(driveFileId = "inline_post_2", driveWebUrl = "https://example.com")
        val drivePost = FeedPost(driveFileId = "1AbC2DeF3GhI4JkL", driveWebUrl = "https://drive.google.com/file/d/1AbC2DeF3GhI4JkL/view")

        assertTrue(inlineByScheme.isInlineAttachment())
        assertTrue(inlineById.isInlineAttachment())
        assertFalse(drivePost.isInlineAttachment())

        assertEquals(
            "1AbC2DeF3GhI4JkL",
            GoogleDriveUploader.extractDriveFileIdFromUrl("https://drive.google.com/file/d/1AbC2DeF3GhI4JkL/view?usp=sharing")
        )
        assertEquals(
            "1XyZ9876543210Ab",
            GoogleDriveUploader.extractDriveFileIdFromUrl("https://drive.google.com/open?id=1XyZ9876543210Ab")
        )
        assertNull(GoogleDriveUploader.extractDriveFileIdFromUrl("https://example.com/no-id"))
    }
}
