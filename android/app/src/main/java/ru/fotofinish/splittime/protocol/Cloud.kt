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

/** Снимок страницы для родителей: тот же JSON, что отдаётся странице. */
data class LiveTable(val title: String, val columns: List<String>, val rows: List<List<String>>)

data class LiveSnap(val title: String, val subtitle: String, val updated: String, val tables: List<LiveTable>) {
    companion object {
        val empty = LiveSnap("СплитТайм SBL", "Результатов пока нет", "", emptyList())

        fun of(json: String): LiveSnap =
            runCatching { com.google.gson.Gson().fromJson(json, LiveSnap::class.java) }.getOrNull() ?: empty
    }
}

/** Папка страницы в хранилище. */
object LiveFolder {
    private const val ALPHABET = "abcdefghjkmnpqrstuvwxyz23456789"

    /** Случайное имя: ссылку не угадать по имени бакета. */
    fun random(pick: (Int) -> Int = { java.security.SecureRandom().nextInt(it) }): String =
        "live-" + String(CharArray(10) { ALPHABET[pick(ALPHABET.length)] })

    /** Только латиница, цифры, «-» и «_». */
    fun clean(folder: String): String =
        folder.lowercase().filter { it in 'a'..'z' || it in '0'..'9' || it == '-' || it == '_' }.ifEmpty { "live" }

    /** Папку легко угадать: «live», пусто или слишком короткое имя. */
    fun guessable(folder: String): Boolean = clean(folder).let { it == "live" || it.length < 10 }

    /** Первая настройка: у кого бакет уже указан, ссылка у родителей не меняется. */
    fun initial(bucket: String): String = if (bucket.isBlank()) random() else "live"
}

/** Ответ бота на правку поста. */
object TelegramReply {
    enum class Edit { DONE, GONE, FAILED }

    fun edit(ok: Boolean, description: String): Edit = when {
        ok || description.contains("not modified") -> Edit.DONE
        description.contains("not found") || description.contains("can't be edited") -> Edit.GONE
        else -> Edit.FAILED
    }

    data class Chat(val id: String, val title: String)

    /** Каналы и группы, куда добавили бота, — из последних событий бота. */
    fun chats(json: String): List<Chat> {
        val root = runCatching { com.google.gson.JsonParser.parseString(json).asJsonObject }.getOrNull() ?: return emptyList()
        val out = ArrayList<Chat>()
        for (update in root.getAsJsonArray("result") ?: return emptyList()) {
            for (kind in listOf("my_chat_member", "channel_post", "message")) {
                val chat = update.asJsonObject.getAsJsonObject(kind)?.getAsJsonObject("chat") ?: continue
                val id = chat.get("id")?.asString ?: continue
                val title = chat.get("title")?.asString ?: chat.get("username")?.asString?.let { "@$it" } ?: id
                if (out.none { it.id == id }) out += Chat(id, title)
            }
        }
        return out
    }
}

/** Текст для Telegram-канала: один пост с таблицами, как на iPhone. */
object TelegramText {
    fun esc(text: String): String = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    fun table(columns: List<String>, rows: List<List<String>>, maxRows: Int = 20): String {
        val all = listOf(columns) + rows.take(maxRows)
        val count = all.maxOf { it.size }
        val widths = (0 until count).map { index -> minOf(18, all.maxOf { row -> row.getOrElse(index) { "" }.length }) }
        fun line(row: List<String>) = widths.mapIndexed { i, w ->
            val cell = row.getOrElse(i) { "" }
            (if (cell.length > w) cell.take(w - 1) + "…" else cell).padEnd(w)
        }.joinToString(" ").trim()
        return all.joinToString("\n") { line(it) } + if (rows.size > maxRows) "\n… ещё ${rows.size - maxRows}" else ""
    }

    /** Сообщение целиком: HTML Telegram, не длиннее 4096 знаков. Не влезает — таблицы отбрасываются с конца. */
    fun message(snap: LiveSnap, link: String?): String {
        val parts = arrayListOf("<b>${esc(snap.title)}</b>", esc(snap.subtitle))
        for (t in snap.tables) {
            if (t.rows.isEmpty()) continue
            val rows = if (t.title.startsWith("Последние")) 8 else 25
            parts += "\n<b>${esc(t.title)}</b>\n<pre>${esc(table(t.columns, t.rows, rows))}</pre>"
        }
        parts += "\n<i>обновлено ${esc(snap.updated)}</i>"
        if (link != null) parts += "Подробно: ${esc(link)}"
        val text = parts.joinToString("\n")
        return if (text.length <= 4000 || snap.tables.isEmpty()) text else message(snap.copy(tables = snap.tables.dropLast(1)), link)
    }
}
