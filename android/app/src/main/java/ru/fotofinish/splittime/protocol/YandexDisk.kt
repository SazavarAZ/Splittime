package ru.fotofinish.splittime.protocol

import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Яндекс Диск, как `YandexDisk` на iPhone: REST `cloud-api.yandex.net`,
 * OAuth-токен со страницы `oauth.yandex.ru`. Это не Яндекс Облако (`Cloud.kt`).
 * Живой запрос отсюда не уходит — его делает экран по кнопке.
 */
object YandexDiskApi {
    const val CLIENT_KEY = "yadisk.clientID"
    const val TOKEN_KEY = "yadisk.token"
    const val REDIRECT = "https://oauth.yandex.ru/verification_code"
    const val API = "https://cloud-api.yandex.net/v1/disk/resources"

    const val NOT_SIGNED_IN = "Сначала войдите в Яндекс Диск: «?» → «Настройки» → «Результаты и данные»."
    const val UNAUTHORIZED = "Яндекс не принял вход (истёк или отозван). Войдите заново: «?» → «Настройки» → «Результаты и данные»."
    const val BAD_RESPONSE = "Непонятный ответ Яндекс Диска."
    const val FOOTER = "Тренировки отправляются только по кнопке в «Протоколе» или «Ещё» → «Статистика» — в папку «Приложения» на вашем Диске. Приложение видит только свою папку. Во время тренировки интернет не нужен."

    fun authorizeUrl(clientId: String): String? {
        val id = clientId.trim()
        if (id.isEmpty()) return null
        return "https://oauth.yandex.ru/authorize?response_type=token" +
            "&client_id=" + enc(id) +
            "&redirect_uri=" + enc(REDIRECT) +
            "&force_confirm=yes"
    }

    /** Токен из фрагмента или query: `access_token=…`. */
    fun token(url: String): String? {
        val raw = url.substringAfter('#', "")
            .ifEmpty { url.substringAfter('?', "") }
            .substringBefore('#')
        if (raw.isEmpty() || raw.startsWith("http")) return null
        for (pair in raw.split('&')) {
            val kv = pair.split('=', limit = 2)
            if (kv.size == 2 && kv[0] == "access_token" && kv[1].isNotEmpty()) {
                return URLDecoder.decode(kv[1], Charsets.UTF_8.name())
            }
        }
        return null
    }

    fun folderPath(folder: String) = "app:/$folder"

    fun filePath(folder: String, name: String, hasFolder: Boolean): String =
        if (hasFolder) "app:/$folder/$name" else "app:/$folder — $name"

    /** «Тренировка ГГГГ-ММ-ДД ЧЧ-ММ», как папка выгрузки на iPhone. */
    fun folderName(day: String, time: String): String = "Тренировка $day $time"

    data class Call(val method: String, val url: String)

    fun folderPut(folder: String): Call =
        Call("PUT", resource("", mapOf("path" to folderPath(folder))))

    fun uploadGet(path: String): Call =
        Call("GET", resource("/upload", mapOf("path" to path, "overwrite" to "true")))

    fun publishPut(path: String): Call =
        Call("PUT", resource("/publish", mapOf("path" to path)))

    fun publicGet(path: String): Call =
        Call("GET", resource("", mapOf("path" to path, "fields" to "public_url")))

    fun authorization(token: String) = "OAuth $token"

    sealed class Reply {
        data object Ok : Reply()
        data object Unauthorized : Reply()
        data class Http(val code: Int, val message: String) : Reply()
        data object Bad : Reply()
    }

    /** 2xx — успех. 409 при создании папки — «уже есть», не ошибка. 401 — выйти. */
    fun interpret(code: Int, body: String, allow: Set<Int> = emptySet()): Reply {
        if (code in 200..299 || code in allow) return Reply.Ok
        if (code == 401) return Reply.Unauthorized
        if (code <= 0) return Reply.Bad
        return Reply.Http(code, message(body))
    }

    fun message(body: String): String {
        val key = "\"message\""
        val at = body.indexOf(key)
        if (at < 0) return ""
        val colon = body.indexOf(':', at + key.length)
        if (colon < 0) return ""
        val q = body.indexOf('"', colon + 1)
        val end = if (q < 0) return "" else body.indexOf('"', q + 1)
        if (end < 0) return ""
        return body.substring(q + 1, end)
    }

    fun href(body: String): String? = jsonString(body, "href")

    fun publicUrl(body: String): String? = jsonString(body, "public_url")

    fun httpError(code: Int, text: String) = "Яндекс Диск ответил ошибкой $code. $text"

    private fun jsonString(body: String, key: String): String? {
        val mark = "\"$key\""
        val at = body.indexOf(mark)
        if (at < 0) return null
        val colon = body.indexOf(':', at + mark.length)
        if (colon < 0) return null
        val q = body.indexOf('"', colon + 1)
        val end = if (q < 0) return null else body.indexOf('"', q + 1)
        if (end < 0) return null
        val value = body.substring(q + 1, end)
        return value.ifEmpty { null }
    }

    private fun resource(path: String, query: Map<String, String>): String {
        val tail = query.entries.joinToString("&") { (k, v) -> "$k=${enc(v)}" }
        return API + path + if (tail.isEmpty()) "" else "?$tail"
    }

    private fun enc(value: String): String =
        URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")
}
