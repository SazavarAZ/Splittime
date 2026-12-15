package ru.fotofinish.splittime.link

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.Gson
import com.google.gson.JsonParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.fotofinish.splittime.protocol.LiveFolder
import ru.fotofinish.splittime.protocol.LivePage
import ru.fotofinish.splittime.protocol.LiveSnap
import ru.fotofinish.splittime.protocol.ParentsLink
import ru.fotofinish.splittime.protocol.S3Signer
import ru.fotofinish.splittime.protocol.SharedSession
import ru.fotofinish.splittime.protocol.TelegramReply
import ru.fotofinish.splittime.protocol.TelegramText
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

/**
 * Публикация в интернет, как `CloudLive` на iPhone: страница в Яндекс Object Storage и один пост в Telegram-канале,
 * который бот правит. Снимок уходит, только если изменился. Состояние читает экран «Страница для родителей».
 */
class CloudLive(
    private val prefs: SharedPreferences,
    private val scope: CoroutineScope,
    private val snapshot: () -> String,
    /** Наблюдатель на мосту держит копию без номеров: протокол родителям выкладывает ведущий телефон. */
    private val canPublish: () -> Boolean,
    /** Изменилась настройка: другие экраны показывают, включена ли публикация. */
    private val onChange: () -> Unit = {},
    /** Работало и перестало, причём не из-за пропавшего интернета: telegram и причина. */
    private val onTrouble: (Boolean, String) -> Unit = { _, _ -> },
    /** Общая сессия тренеров: код и данные; null — ею не делятся. */
    private val session: () -> Pair<String, SharedSession>? = { null },
) {
    data class View(
        val yandexOn: Boolean,
        val bucket: String,
        val folder: String,
        val hasKeys: Boolean,
        val telegramOn: Boolean,
        val chat: String,
        val hasToken: Boolean,
        val yandexStatus: String? = null,
        val yandexOk: Boolean = false,
        val telegramStatus: String? = null,
        val telegramOk: Boolean = false,
        val observer: Boolean = false,
        val chats: List<TelegramReply.Chat> = emptyList(),
    ) {
        val url: String? get() = ParentsLink.url(bucket, folder)
        val ready: Boolean get() = hasKeys && bucket.isNotBlank()
    }

    private class Refused(message: String) : Exception(message)

    private fun text(key: String) = prefs.getString(key, "").orEmpty().trim()

    var view by mutableStateOf(read(null))
        private set

    private var pageFor: String? = null
    private var lastYandex: String? = null
    private var lastPost: String? = null
    private var lastPostAt = 0L
    private var busy = false

    /** Пока правят имя бакета, папки или канала, ничего не отправляем: недописанный адрес чужой. */
    private var holdUntil = 0L

    init {
        if (!prefs.contains("cloud.folder")) prefs.edit().putString("cloud.folder", LiveFolder.initial(text("cloud.bucket"))).apply()
        view = read(null)
        scope.launch {
            while (isActive) {
                delay(3_000)
                tick()
                tickSession()
            }
        }
    }

    private fun read(old: View?) = View(
        yandexOn = prefs.getBoolean("cloud.on", false),
        bucket = prefs.getString("cloud.bucket", "").orEmpty(),
        folder = prefs.getString("cloud.folder", "live").orEmpty(),
        hasKeys = text("cloud.key").isNotEmpty() && text("cloud.secret").isNotEmpty(),
        telegramOn = prefs.getBoolean("tg.on", false),
        chat = prefs.getString("tg.chat", "").orEmpty(),
        hasToken = text("tg.token").isNotEmpty(),
        yandexStatus = old?.yandexStatus, yandexOk = old?.yandexOk == true,
        telegramStatus = old?.telegramStatus, telegramOk = old?.telegramOk == true,
        observer = old?.observer == true, chats = old?.chats.orEmpty(),
    )

    private fun edit(change: SharedPreferences.Editor.() -> Unit) {
        prefs.edit().apply(change).apply()
        view = read(view)
        onChange()
    }

    fun setYandex(on: Boolean) = edit { putBoolean("cloud.on", on) }
    fun setBucket(value: String) { typing(); pageFor = null; lastYandex = null; edit { putString("cloud.bucket", value.trim()) } }
    fun setFolder(value: String) { typing(); pageFor = null; lastYandex = null; edit { putString("cloud.folder", value.trim()) } }
    private fun typing() { holdUntil = System.currentTimeMillis() + 8_000 }
    fun makeUnguessable() = setFolder(LiveFolder.random())

    fun setKeys(id: String, secret: String) {
        pageFor = null
        lastYandex = null
        edit {
            if (id.isBlank() || secret.isBlank()) remove("cloud.key").remove("cloud.secret").putBoolean("cloud.on", false)
            else putString("cloud.key", id.trim()).putString("cloud.secret", secret.trim())
        }
    }

    fun setTelegram(on: Boolean) = edit { putBoolean("tg.on", on) }

    /** Другой канал — другой пост: старый номер сообщения к нему не относится. */
    fun setChat(value: String) { typing(); lastPost = null; edit { putString("tg.chat", value.trim()).remove("tg.message") } }

    fun setToken(token: String) {
        lastPost = null
        edit { if (token.isBlank()) remove("tg.token").putBoolean("tg.on", false) else putString("tg.token", token.trim()) }
    }

    /** Новый пост в канале — для следующей тренировки. Дальше бот правит уже его. */
    fun newPost() {
        lastPost = null
        lastPostAt = 0L
        edit { remove("tg.message") }
    }

    private fun content(snap: LiveSnap, json: String) = json.replaceFirst("\"updated\":\"${snap.updated}\"", "\"updated\":\"\"")

    private suspend fun tick() {
        if (busy || (!view.yandexOn && !view.telegramOn) || System.currentTimeMillis() < holdUntil) return
        if (!allowed()) return
        val json = snapshot()
        val snap = LiveSnap.of(json)
        busy = true
        try {
            if (view.yandexOn && view.ready && content(snap, json) != lastYandex) putYandex(snap, json)
            // Правка поста — не чаще раза в 5 секунд.
            if (view.telegramOn && view.hasToken && System.currentTimeMillis() - lastPostAt >= 5_000) {
                val key = TelegramText.message(snap.copy(updated = ""), null)
                if (key != lastPost) post(TelegramText.message(snap, link()), key)
            }
        } finally {
            busy = false
        }
    }

    /** Состояние сессии в облаке: ушла ли и что написать. */
    var sessionStatus by mutableStateOf<Pair<Boolean, String>?>(null)
        private set
    private var lastSession: String? = null

    fun resetSession() {
        lastSession = null
        sessionStatus = null
    }

    private suspend fun tickSession() {
        if (!view.ready || System.currentTimeMillis() < holdUntil || !canPublish()) return
        val (token, data) = session() ?: return
        val content = token + data.content()
        if (content == lastSession) return
        val result = withContext(Dispatchers.IO) {
            runCatching { put("coach/$token.json", data.json(), "application/json; charset=utf-8") }
        }
        if (result.isSuccess) lastSession = content
        sessionStatus = result.isSuccess to (result.exceptionOrNull()?.let(::describe) ?: "В облаке, обновлено ${clock()}")
    }

    private fun allowed(): Boolean {
        val ok = canPublish()
        if (view.observer == ok) view = view.copy(observer = !ok)
        return ok
    }

    private fun link() = if (view.yandexOn && view.yandexOk) view.url else null

    fun publishNow() {
        if (!allowed() || busy) return
        pageFor = null
        scope.launch {
            busy = true
            try {
                val json = snapshot()
                putYandex(LiveSnap.of(json), json)
            } finally {
                busy = false
            }
        }
    }

    fun postNow() {
        if (!allowed() || busy) return
        scope.launch {
            busy = true
            try {
                post(TelegramText.message(LiveSnap.of(snapshot()), link()), "")
            } finally {
                busy = false
            }
        }
    }

    private suspend fun putYandex(snap: LiveSnap, json: String) {
        val dir = LiveFolder.clean(view.folder)
        val result = withContext(Dispatchers.IO) {
            runCatching {
                if (pageFor != dir) {
                    put("$dir/index.html", LivePage.html(5_000, "нет связи, пробуем снова…"), "text/html; charset=utf-8")
                    pageFor = dir
                }
                put("$dir/data.json", json, "application/json; charset=utf-8")
            }
        }
        result.onSuccess { lastYandex = content(snap, json) }
        result.exceptionOrNull()?.let { if (view.yandexOk && it is Refused) onTrouble(false, it.message.orEmpty()) }
        view = view.copy(yandexOk = result.isSuccess, yandexStatus = result.exceptionOrNull()?.let(::describe) ?: "Обновлено ${clock()}")
    }

    private fun put(key: String, body: String, type: String) {
        val signed = S3Signer.put(
            text("cloud.bucket").ifEmpty { throw Refused("Не указан бакет") }, key, body.toByteArray(),
            text("cloud.key").ifEmpty { throw Refused("Нет ключа доступа") }, text("cloud.secret"),
            DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC).format(Instant.now()),
        )
        val (code, reply) = exchange("PUT", signed.url, type, signed.body) {
            setRequestProperty("x-amz-acl", "public-read")
            setRequestProperty("x-amz-content-sha256", signed.payloadHash)
            setRequestProperty("x-amz-date", signed.amzDate)
            setRequestProperty("Authorization", signed.authorization)
        }
        if (code in 200..299) return
        val reason = Regex("<Code>(.*?)</Code>").find(reply)?.groupValues?.get(1)
        throw Refused("Хранилище ответило $code" + reason?.let { " ($it)" }.orEmpty())
    }

    private suspend fun post(text: String, key: String) {
        lastPostAt = System.currentTimeMillis()
        val chat = view.chat.trim()
        if (chat.isEmpty()) {
            view = view.copy(telegramOk = false, telegramStatus = "Не указан канал")
            return
        }
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val params = mapOf("chat_id" to chat, "text" to text, "parse_mode" to "HTML", "disable_web_page_preview" to true)
                val old = prefs.getLong("tg.message", 0L)
                val (ok, why, _) = if (old == 0L) Triple(false, "not found", "") else api("editMessageText", params + ("message_id" to old))
                when (TelegramReply.edit(ok, why)) {
                    TelegramReply.Edit.DONE -> Unit
                    TelegramReply.Edit.FAILED -> throw Refused("Telegram: $why")
                    // Поста ещё нет или его удалили — пишем новый.
                    TelegramReply.Edit.GONE -> {
                        val (sent, reason, reply) = api("sendMessage", params)
                        if (!sent) throw Refused("Telegram: $reason")
                        val id = JsonParser.parseString(reply).asJsonObject.getAsJsonObject("result").get("message_id").asLong
                        prefs.edit().putLong("tg.message", id).apply()
                        // Закрепить, чтобы родители сразу видели. Нет права — не страшно.
                        runCatching { api("pinChatMessage", mapOf("chat_id" to chat, "message_id" to id, "disable_notification" to true)) }
                    }
                }
            }
        }
        result.onSuccess { lastPost = key }
        result.exceptionOrNull()?.let { if (view.telegramOk && it is Refused) onTrouble(true, it.message.orEmpty()) }
        view = view.copy(telegramOk = result.isSuccess, telegramStatus = result.exceptionOrNull()?.let(::describe) ?: "Обновлено ${clock()}")
    }

    fun findChats() {
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val (ok, why, reply) = api("getUpdates", mapOf("allowed_updates" to listOf("my_chat_member", "channel_post", "message")))
                    if (!ok) throw Refused("Telegram: $why")
                    TelegramReply.chats(reply)
                }
            }
            val found = result.getOrDefault(emptyList())
            view = view.copy(
                chats = found,
                telegramStatus = result.exceptionOrNull()?.let(::describe)
                    ?: if (found.isEmpty()) "Каналов не найдено. Добавьте бота администратором канала и опубликуйте там любой пост, затем повторите."
                    else "Найдено: ${found.size}",
            )
        }
    }

    /** Успех, описание ошибки, тело ответа. */
    private fun api(method: String, params: Map<String, Any>): Triple<Boolean, String, String> {
        val token = text("tg.token").ifEmpty { throw Refused("Нет токена бота") }
        val (_, reply) = exchange("POST", "https://api.telegram.org/bot$token/$method", "application/json", Gson().toJson(params).toByteArray()) {}
        val json = runCatching { JsonParser.parseString(reply).asJsonObject }.getOrNull() ?: throw Refused("Непонятный ответ Telegram")
        return Triple(json.get("ok")?.asBoolean == true, json.get("description")?.asString ?: "ошибка Telegram", reply)
    }

    private fun exchange(method: String, url: String, type: String, body: ByteArray, headers: HttpURLConnection.() -> Unit): Pair<Int, String> {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.connectTimeout = 15_000
            conn.readTimeout = 15_000
            conn.setRequestProperty("Content-Type", type)
            conn.headers()
            conn.doOutput = true
            conn.outputStream.use { it.write(body) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            return code to stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        } finally {
            conn.disconnect()
        }
    }

    /** Адрес запроса в текст не попадает: в нём токен бота. */
    private fun describe(error: Throwable): String = when (error) {
        is Refused -> error.message.orEmpty()
        is SocketTimeoutException -> "Нет ответа (медленный интернет?) — повторим"
        is IOException -> "Нет интернета — повторим"
        else -> "Не удалось отправить — повторим"
    }

    private fun clock() = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
}
