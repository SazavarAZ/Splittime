package ru.fotofinish.splittime.protocol

/**
 * Кто может править протокол с телефона на финише. Логика iOS `EditorAccess`:
 * незнакомый ключ ждёт судью на старте, отказ держится 10 минут, чужой запрос не перебивает текущий 2 минуты.
 */
class EditorAccess(allowed: Map<String, String> = emptyMap()) {
    val allowed = LinkedHashMap<String, String>()
    private val deniedUntil = LinkedHashMap<String, Long>()
    var pendingKey: String? = null
        private set
    var pendingName: String? = null
        private set
    var pendingAt: Long = 0
        private set

    init {
        allowed.forEach { (key, name) -> if (isValid(key)) this.allowed[key] = name }
    }

    fun decide(key: String?, name: String, now: Long): Decision {
        if (!isValid(key)) return Decision.DENIED
        val editor = key!!
        if (allowed.containsKey(editor)) return Decision.ALLOWED
        val until = deniedUntil[editor]
        if (until != null) {
            if (now < until) return Decision.DENIED
            deniedUntil.remove(editor)
        }
        val pending = pendingKey
        if (pending != null && pending != editor && now - pendingAt < PENDING_MS) return Decision.WAIT
        if (pending != editor) {
            pendingKey = editor
            pendingName = cleanName(name)
            pendingAt = now
        }
        return Decision.WAIT
    }

    fun answer(allow: Boolean, now: Long) {
        val key = pendingKey ?: return
        val name = pendingName ?: "Телефон"
        pendingKey = null
        pendingName = null
        deniedUntil.entries.removeAll { it.value <= now }
        if (allow) {
            allowed[key] = name
            deniedUntil.remove(key)
        } else {
            deniedUntil[key] = now + DENY_MS
        }
    }

    enum class Decision { ALLOWED, WAIT, DENIED }

    companion object {
        const val DENY_MS = 600_000L
        const val PENDING_MS = 120_000L

        fun isValid(key: String?): Boolean {
            if (key == null || key.length !in 16..64) return false
            return key.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' }
        }

        fun cleanName(raw: String): String {
            val text = raw.filter { !it.isISOControl() }.trim()
            if (text.isEmpty()) return "Телефон"
            return text.take(40)
        }

        private const val ALPHABET = "abcdefghjkmnpqrstuvwxyz23456789"

        fun makeKey(draw: () -> Int = { ALPHABET.indices.random() }): String =
            buildString { repeat(20) { append(ALPHABET[draw().mod(ALPHABET.length)]) } }

        fun makeAccess(draw: () -> Int = { ALPHABET.indices.random() }): String =
            buildString { repeat(8) { append(ALPHABET[draw().mod(ALPHABET.length)]) } }
    }
}

data class FinishEdit(
    val action: String,
    val id: String? = null,
    val bib: Int? = null,
    val by: String = "",
    val reason: String? = null,
    val editor: String? = null,
)

/**
 * Ответ стартового телефона на `POST /edit?k=…`. Те же коды, что iOS `LiveServer.applyEdit`:
 * 200 ok, 403 wait, 403 denied, 400, 404. Ключ просмотра `k` сам право править не даёт.
 */
object LiveEdit {
    fun editUrl(sessionUrl: String): String? {
        val trimmed = sessionUrl.trim()
        if (!trimmed.startsWith("http://")) return null
        val hash = trimmed.indexOf('#')
        val base = if (hash >= 0) trimmed.substring(0, hash) else trimmed
        val q = base.indexOf('?')
        val query = if (q >= 0) base.substring(q) else ""
        val path = if (q >= 0) base.substring(0, q) else base
        val scheme = path.indexOf("://")
        if (scheme < 0) return null
        val slash = path.indexOf('/', scheme + 3)
        val root = if (slash >= 0) path.substring(0, slash) else path
        return "$root/edit$query"
    }

    fun respond(
        request: String,
        accessKey: String,
        gate: EditorAccess,
        now: Long,
        sessionJson: String? = null,
        pageHtml: String? = null,
        dataJson: String? = null,
        apply: (FinishEdit) -> Boolean,
    ): String {
        if (keyOf(request) != accessKey) {
            return http(403, "Нет доступа: откройте ссылку или QR-код из приложения судьи.")
        }
        val head = request.lineSequence().firstOrNull().orEmpty()
        if (!head.startsWith("POST ") || pathOf(request) != "/edit") {
            val path = pathOf(request)
            if (head.startsWith("GET ") && path == "/session.json" && !sessionJson.isNullOrEmpty()) {
                return http(200, sessionJson, "application/json; charset=utf-8")
            }
            if (head.startsWith("GET ") && (path == "/" || path == "/index.html") && !pageHtml.isNullOrEmpty()) {
                return http(200, pageHtml, "text/html; charset=utf-8")
            }
            if (head.startsWith("GET ") && path == "/data.json" && !dataJson.isNullOrEmpty()) {
                return http(200, dataJson, "application/json; charset=utf-8")
            }
            return http(404, "Не найдено")
        }
        val edit = decode(bodyOf(request)) ?: return http(400, "bad edit")
        return when (gate.decide(edit.editor, edit.by, now)) {
            EditorAccess.Decision.WAIT -> http(403, "wait")
            EditorAccess.Decision.DENIED -> http(403, "denied")
            EditorAccess.Decision.ALLOWED -> {
                if (edit.action == "hello") http(200, "ok")
                else if (apply(edit)) http(200, "ok") else http(404, "not found")
            }
        }
    }

    fun keyOf(request: String): String? {
        val first = request.lineSequence().firstOrNull() ?: return null
        val parts = first.split(' ')
        if (parts.size < 2) return null
        val target = parts[1]
        val q = target.substringAfter('?', "")
        return q.split('&').mapNotNull { item ->
            val kv = item.split('=', limit = 2)
            if (kv.size == 2 && kv[0] == "k") kv[1] else null
        }.firstOrNull()
    }

    fun pathOf(request: String): String {
        val first = request.lineSequence().firstOrNull() ?: return "/"
        val parts = first.split(' ')
        if (parts.size < 2) return "/"
        return parts[1].substringBefore('?').ifEmpty { "/" }
    }

    fun bodyOf(request: String): String {
        val mark = request.indexOf("\r\n\r\n")
        if (mark < 0) return ""
        return request.substring(mark + 4)
    }

    fun decode(json: String): FinishEdit? {
        val text = json.trim()
        if (!text.startsWith("{")) return null
        fun field(name: String): String? {
            val raw = Regex(""""$name"\s*:\s*("(?:\\.|[^"])*"|-?\d+|null)""").find(text)?.groupValues?.get(1) ?: return null
            if (raw == "null") return null
            if (raw.startsWith("\"")) return raw.substring(1, raw.length - 1).replace("\\\"", "\"").replace("\\\\", "\\")
            return raw
        }
        val action = field("action") ?: return null
        return FinishEdit(
            action = action,
            id = field("id"),
            bib = field("bib")?.toIntOrNull(),
            by = field("by").orEmpty(),
            reason = field("reason"),
            editor = field("editor"),
        )
    }

    fun http(code: Int, body: String, type: String = "text/plain; charset=utf-8"): String {
        val status = when (code) {
            200 -> "OK"
            403 -> "Forbidden"
            400 -> "Bad Request"
            else -> "Not Found"
        }
        val bytes = body.toByteArray(Charsets.UTF_8)
        return "HTTP/1.1 $code $status\r\nContent-Type: $type\r\nContent-Length: ${bytes.size}\r\n" +
            "Cache-Control: no-store\r\nConnection: close\r\n\r\n$body"
    }
}
