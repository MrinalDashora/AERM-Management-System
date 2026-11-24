package com.example.core

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale

object CryptoUtils {
    private val secureRandom = SecureRandom()
    private val ALPHANUMERIC_ID_REGEX = Regex("^[A-Za-z0-9-]+$")
    private val DOB_REGEX = Regex("^(0[1-9]|[12][0-9]|3[01])/(0[1-9]|1[0-2])/\\d{4}$")

    fun generateSaltHex(bytes: Int = 16): String {
        val buffer = ByteArray(bytes)
        secureRandom.nextBytes(buffer)
        return buffer.joinToString("") { "%02x".format(it) }
    }

    fun generateSixDigitOtp(): String {
        val code = secureRandom.nextInt(900000) + 100000
        return code.toString()
    }

    fun sha256WithSalt(secret: String, salt: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val input = "$salt:$secret".toByteArray(Charsets.UTF_8)
        return digest.digest(input).joinToString("") { "%02x".format(it) }
    }

    fun verifySecret(candidate: String, salt: String, expectedHash: String): Boolean {
        if (salt.isBlank() || expectedHash.isBlank()) return false
        val actualHash = sha256WithSalt(candidate, salt)
        return MessageDigest.isEqual(
            actualHash.toByteArray(Charsets.UTF_8),
            expectedHash.toByteArray(Charsets.UTF_8)
        )
    }

    /**
     * Normalizes an alphanumeric member ID for case-insensitive lookup and per-workspace uniqueness.
     * Supports any format of alphabets, numbers, and hyphens without enforcing any mandatory prefix.
     */
    fun normalizeMemberId(rawId: String): String =
        rawId.trim().uppercase(Locale.ROOT)

    fun isValidFlexibleMemberId(rawId: String): Boolean {
        val trimmed = rawId.trim()
        return trimmed.length in 2..40 && ALPHANUMERIC_ID_REGEX.matches(trimmed)
    }

    fun normalizeDobFormat(dob: String): String {
        val parts = dob.trim().replace("-", "/").split("/")
        if (parts.size != 3) return dob.trim()
        val d = parts[0].trim().padStart(2, '0')
        val m = parts[1].trim().padStart(2, '0')
        val y = parts[2].trim()
        return "$d/$m/$y"
    }

    fun isValidDobFormat(dob: String): Boolean = DOB_REGEX.matches(normalizeDobFormat(dob))
}
