package io.github.blackrelaxoo.foyarr.core.network.log

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CopyOnWriteArraySet

/**
 * The app's only logger. Every message is redacted before it is stored or printed: registered
 * secrets (server host, cookies, tokens, pairing codes) and anything that looks like an email
 * address, an IP address or a token never reach logcat or the downloadable log.
 */
object AppLog {
    enum class Level { DEBUG, INFO, WARN, ERROR }

    data class Entry(val time: Long, val level: Level, val tag: String, val message: String)

    /** Where entries go besides the in-memory buffer, for example logcat. */
    fun interface Sink {
        fun write(entry: Entry)
    }

    private const val CAPACITY = 500
    private val buffer = ArrayDeque<Entry>(CAPACITY)
    private val secrets = CopyOnWriteArraySet<String>()

    @Volatile var sink: Sink? = null

    @Volatile var clock: () -> Long = System::currentTimeMillis

    /** Registers a value that must never appear in logs. Short values (<4 chars) are ignored. */
    fun registerSecret(value: String?) {
        if (value != null && value.length >= 4) secrets += value
    }

    fun d(tag: String, message: String) = log(Level.DEBUG, tag, message, null)
    fun i(tag: String, message: String) = log(Level.INFO, tag, message, null)
    fun w(tag: String, message: String, error: Throwable? = null) = log(Level.WARN, tag, message, error)
    fun e(tag: String, message: String, error: Throwable? = null) = log(Level.ERROR, tag, message, error)

    fun log(level: Level, tag: String, message: String, error: Throwable?) {
        val text = if (error == null) message else "$message: ${describe(error)}"
        val entry = Entry(clock(), level, tag, redact(text))
        synchronized(buffer) {
            if (buffer.size == CAPACITY) buffer.removeFirst()
            buffer.addLast(entry)
        }
        sink?.write(entry)
    }

    fun entries(): List<Entry> = synchronized(buffer) { buffer.toList() }

    /** Most recent warnings and errors, for the diagnostics screen. */
    fun lastErrors(count: Int = 5): List<Entry> = entries().filter { it.level >= Level.WARN }.takeLast(count)

    /** The whole buffer as text, already redacted, for the download on the phone page. */
    fun export(): String {
        val format = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT)
        return entries().joinToString("\n") { "${format.format(Date(it.time))} ${it.level.name.first()} ${it.tag}: ${it.message}" }
    }

    fun clear() = synchronized(buffer) { buffer.clear() }

    fun redact(text: String): String {
        var result = text
        secrets.sortedByDescending { it.length }.forEach { result = result.replace(it, "<redacted>", ignoreCase = true) }
        result = EMAIL.replace(result, "<email>")
        result = COOKIES.replace(result, "$1<redacted>")
        result = AUTH_PARAMS.replace(result) { "${it.groupValues[1]}<redacted>" }
        result = BEARER.replace(result, "$1<redacted>")
        result = IPV4.replace(result, "<ip>")
        result = IPV6.replace(result, "<ip>")
        return result
    }

    /** Exception class and message, redacted. No stack traces with URLs in them. */
    private fun describe(error: Throwable): String = generateSequence(error) { it.cause }
        .take(4)
        .joinToString(" <- ") { "${it::class.java.simpleName}(${it.message.orEmpty()})" }

    private val EMAIL = Regex("""[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}""")
    private val AUTH_PARAMS = Regex("""((?:Token|token|api_key|ApiKey|apikey|access_token|Cookie|cookie|code|Code)\s*[=:]\s*"?)[^",;\s&]+""")

    /** A cookie header with its values, to the end of the line: "Cookie: a=1; b=2" has more than one. */
    private val COOKIES = Regex("""((?:set-)?cookie\s*[=:]\s*"?)[^\s=;,"&]+=.*""", RegexOption.IGNORE_CASE)
    private val BEARER = Regex("""(Bearer\s+)\S+""")

    // "Failed to connect to example.com/203.0.113.5:443": an address says as much as the name.
    private val IPV4 = Regex("""\b\d{1,3}(?:\.\d{1,3}){3}\b""")

    /** At least five groups, or a "::"; a time of day has only three. */
    private val IPV6 = Regex("""(?<![\w:.])(?:(?:[0-9A-Fa-f]{1,4}:){4,7}[0-9A-Fa-f]{1,4}|(?:[0-9A-Fa-f]{1,4}(?::[0-9A-Fa-f]{1,4}){0,6})?::(?:[0-9A-Fa-f]{1,4}(?::[0-9A-Fa-f]{1,4}){0,6})?)(?:%\w+)?(?![\w:])""")
}
