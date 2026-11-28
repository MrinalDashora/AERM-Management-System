package com.example.data.remote

import android.util.Base64
import android.util.Log
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

sealed interface SmtpDeliveryResult {
    data object Sent : SmtpDeliveryResult
    data class Unconfigured(val reason: String) : SmtpDeliveryResult
    data class Failed(val error: String) : SmtpDeliveryResult
}

class SmtpMailer {
    fun isConfigured(): Boolean {
        val email = BuildConfig.SMTP_EMAIL.trim()
        val pass = BuildConfig.SMTP_APP_PASSWORD.replace("\\s+".toRegex(), "")
        return email.isNotBlank() &&
            email.contains("@") &&
            !email.equals("your-org-smtp@gmail.com", ignoreCase = true) &&
            pass.isNotBlank() &&
            !pass.equals("YOUR_SMTP_APP_PASSWORD", ignoreCase = true)
    }

    fun configuredSenderEmail(): String = BuildConfig.SMTP_EMAIL.trim()

    suspend fun sendEmail(
        recipients: List<String>,
        subject: String,
        body: String
    ): SmtpDeliveryResult = withContext(Dispatchers.IO) {
        if (!isConfigured()) {
            return@withContext SmtpDeliveryResult.Unconfigured(
                "SMTP credentials are not configured in this APK build. Add SMTP_EMAIL & SMTP_APP_PASSWORD in GitHub Secrets and rebuild."
            )
        }
        val cleanRecipients = recipients.map { it.trim() }.filter { it.contains("@") }.distinct()
        if (cleanRecipients.isEmpty()) {
            return@withContext SmtpDeliveryResult.Failed("No valid recipient email addresses.")
        }

        val host = BuildConfig.SMTP_HOST.trim().ifBlank { "smtp.gmail.com" }
        val port = BuildConfig.SMTP_PORT.trim().toIntOrNull() ?: 465
        val username = BuildConfig.SMTP_EMAIL.trim()
        val password = BuildConfig.SMTP_APP_PASSWORD.replace("\\s+".toRegex(), "")

        var socket: Socket? = null
        try {
            socket = if (port == 465) {
                SSLSocketFactory.getDefault().createSocket().apply {
                    connect(InetSocketAddress(host, port), 15_000)
                    soTimeout = 15_000
                }
            } else {
                Socket().apply {
                    connect(InetSocketAddress(host, port), 15_000)
                    soTimeout = 15_000
                }
            }

            var reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
            var writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8))

            expectCode(reader, 220)
            sendCmd(writer, "EHLO aerm.local")
            expectCode(reader, 250)

            if (port != 465) {
                sendCmd(writer, "STARTTLS")
                expectCode(reader, 220)
                val tlsSocket = (SSLSocketFactory.getDefault() as SSLSocketFactory)
                    .createSocket(socket, host, port, true) as SSLSocket
                tlsSocket.soTimeout = 15_000
                tlsSocket.startHandshake()
                socket = tlsSocket
                reader = BufferedReader(InputStreamReader(tlsSocket.getInputStream(), Charsets.UTF_8))
                writer = BufferedWriter(OutputStreamWriter(tlsSocket.getOutputStream(), Charsets.UTF_8))
                sendCmd(writer, "EHLO aerm.local")
                expectCode(reader, 250)
            }

            sendCmd(writer, "AUTH LOGIN")
            expectCode(reader, 334)
            sendCmd(writer, Base64.encodeToString(username.toByteArray(Charsets.UTF_8), Base64.NO_WRAP))
            expectCode(reader, 334)
            sendCmd(writer, Base64.encodeToString(password.toByteArray(Charsets.UTF_8), Base64.NO_WRAP))
            expectCode(reader, 235)

            sendCmd(writer, "MAIL FROM:<$username>")
            expectCode(reader, 250)

            cleanRecipients.forEach { rcpt ->
                sendCmd(writer, "RCPT TO:<$rcpt>")
                expectCode(reader, 250, 251)
            }

            sendCmd(writer, "DATA")
            expectCode(reader, 354)

            val safeBody = body.replace("\r\n", "\n").replace("\n", "\r\n")
                .lines().joinToString("\r\n") { line -> if (line.startsWith(".")) ".$line" else line }

            val displayedTo = if (cleanRecipients.size == 1) {
                cleanRecipients.first()
            } else {
                "AERM Team <$username>"
            }

            val mimeMessage = buildString {
                append("From: AERM Workspace <$username>\r\n")
                append("To: $displayedTo\r\n")
                append("Subject: $subject\r\n")
                append("MIME-Version: 1.0\r\n")
                append("Content-Type: text/plain; charset=UTF-8\r\n")
                append("Content-Transfer-Encoding: 8bit\r\n")
                append("\r\n")
                append(safeBody)
                append("\r\n.\r\n")
            }
            writer.write(mimeMessage)
            writer.flush()
            expectCode(reader, 250)

            sendCmd(writer, "QUIT")
            SmtpDeliveryResult.Sent
        } catch (e: Exception) {
            Log.e(TAG, "SMTP email delivery failed", e)
            SmtpDeliveryResult.Failed(e.localizedMessage ?: "SMTP connection error")
        } finally {
            try {
                socket?.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun sendCmd(writer: BufferedWriter, cmd: String) {
        writer.write("$cmd\r\n")
        writer.flush()
    }

    private fun expectCode(reader: BufferedReader, vararg expectedCodes: Int) {
        var lastLine = ""
        while (true) {
            val line = reader.readLine() ?: throw IllegalStateException("SMTP server closed connection unexpectedly.")
            lastLine = line
            if (line.length >= 4 && line[3] == ' ') {
                break
            }
            if (line.length == 3) {
                break
            }
        }
        val code = lastLine.take(3).toIntOrNull() ?: -1
        if (code !in expectedCodes) {
            throw IllegalStateException("SMTP rejected command: $lastLine")
        }
    }

    private companion object {
        const val TAG = "SmtpMailer"
    }
}
