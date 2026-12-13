package ru.fotofinish.splittime.protocol

import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Подпись PUT в Яндекс Object Storage — тот же AWS Signature V4, что iOS `S3Signer`.
 * Запрос уходит, только если судья вписал те же ключи, что на iPhone. Без ключей ничего не шлётся.
 */
object S3Signer {
    const val HOST = "storage.yandexcloud.net"
    const val REGION = "ru-central1"

    fun sha256Hex(data: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }

    fun hmac(key: ByteArray, text: String): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(text.toByteArray(Charsets.UTF_8))
    }

    fun signingKey(secret: String, date: String): ByteArray {
        val kDate = hmac("AWS4$secret".toByteArray(Charsets.UTF_8), date)
        val kRegion = hmac(kDate, REGION)
        val kService = hmac(kRegion, "s3")
        return hmac(kService, "aws4_request")
    }

    fun encodePath(path: String): String = buildString {
        path.forEach { ch ->
            if (ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9' || ch in "-_.~/") append(ch)
            else append("%%%02X".format(ch.code))
        }
    }

    data class SignedPut(
        val url: String,
        val authorization: String,
        val amzDate: String,
        val payloadHash: String,
        val body: ByteArray,
    )

    fun put(
        bucket: String,
        key: String,
        body: ByteArray,
        accessKey: String,
        secret: String,
        amzDate: String,
    ): SignedPut {
        val day = amzDate.take(8)
        val payloadHash = sha256Hex(body)
        val path = encodePath("/$bucket/$key")
        val signed = listOf(
            "host" to HOST,
            "x-amz-acl" to "public-read",
            "x-amz-content-sha256" to payloadHash,
            "x-amz-date" to amzDate,
        )
        val canonicalHeaders = signed.joinToString("") { "${it.first}:${it.second}\n" }
        val signedHeaders = signed.joinToString(";") { it.first }
        val canonical = listOf("PUT", path, "", canonicalHeaders, signedHeaders, payloadHash).joinToString("\n")
        val scope = "$day/$REGION/s3/aws4_request"
        val toSign = listOf("AWS4-HMAC-SHA256", amzDate, scope, sha256Hex(canonical.toByteArray())).joinToString("\n")
        val signature = hmac(signingKey(secret, day), toSign).joinToString("") { "%02x".format(it) }
        val authorization = "AWS4-HMAC-SHA256 Credential=$accessKey/$scope, SignedHeaders=$signedHeaders, Signature=$signature"
        return SignedPut("https://$HOST$path", authorization, amzDate, payloadHash, body)
    }
}

/** Текст для Telegram-канала. Разметка как у iOS: имя экранируется, столбцы не длиннее 18. */
object TelegramText {
    fun esc(text: String): String = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    fun table(columns: List<String>, rows: List<List<String>>, maxRows: Int = 20): String {
        val shown = rows.take(maxRows)
        val all = listOf(columns) + shown
        val count = all.maxOf { it.size }
        val widths = (0 until count).map { index ->
            minOf(18, all.maxOf { row -> row.getOrElse(index) { "" }.length })
        }
        fun line(row: List<String>) = widths.mapIndexed { i, w ->
            val cell = row.getOrElse(i) { "" }
            val cut = if (cell.length > w) cell.substring(0, w) else cell
            cut.padEnd(w)
        }.joinToString(" ")
        return (listOf(line(columns)) + shown.map { line(it) }).joinToString("\n")
    }
}
