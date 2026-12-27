package io.github.blackrelaxoo.foyarr.core.data

import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Crash reports (PARITY): a crash is written to a file on the device, redacted, and sent on the
 * next start to the person's own Jellyfin server, only if they switched it on. Off: the files are
 * deleted unread. Nothing goes to any other place.
 */
class CrashReports(
    private val dir: File,
    /** App version, device and Android version: one line each, nothing personal. */
    private val about: () -> String,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    /**
     * Writes every uncaught crash first, then lets Android end the app as before. Android prints the
     * crash to the system log, so it gets the same crash with a redacted text. (A crash on a thread
     * without a coroutine is printed by Android before anybody is asked; docs/AUDIT.md, L9.)
     */
    fun install() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { record(thread.name, error) }
            previous?.uncaughtException(thread, runCatching { Redacted.of(error) }.getOrDefault(error))
        }
    }

    /** An exception with the same stack traces, whose texts carry no address, token or name. */
    private class Redacted(private val text: String, cause: Throwable?) : Exception(text, cause) {
        override fun toString() = text

        companion object {
            fun of(error: Throwable, depth: Int = 0): Throwable =
                Redacted(redact(error.toString()), error.cause?.takeIf { depth < 8 && it !== error }?.let { of(it, depth + 1) })
                    .apply { stackTrace = error.stackTrace }
        }
    }

    fun record(threadName: String, error: Throwable) {
        dir.mkdirs()
        val now = clock()
        val text = buildString {
            appendLine("Foyarr crash report")
            appendLine(about())
            appendLine("Time: ${utc(now)} UTC")
            appendLine("Thread: ${redact(threadName)}")
            appendLine()
            appendLine(redact(error.stackTraceToString()))
            appendLine(LOG_MARK)
            append(AppLog.export())
        }
        File(dir, "crash-$now.txt").writeText(text)
        // Only the newest few: a crash on every start must not fill the storage.
        pending().dropLast(KEEP).forEach { it.delete() }
    }

    /** Reports not sent yet, oldest first. */
    fun pending(): List<File> = dir.listFiles { file -> file.name.startsWith("crash-") && file.name.endsWith(".txt") }
        .orEmpty().sortedBy { it.name.removePrefix("crash-").removeSuffix(".txt").toLongOrNull() ?: 0 }

    /**
     * Sends what is waiting, oldest first; stops at the first that fails and tries again next time.
     * Switched off: deletes them. [withLog] false leaves the app's own log out.
     */
    suspend fun sendPending(enabled: Boolean, withLog: Boolean, send: suspend (String) -> Boolean): Int {
        val files = pending()
        if (!enabled) {
            files.forEach { it.delete() }
            return 0
        }
        var sent = 0
        for (file in files) {
            val text = file.readText().let { if (withLog) it else it.substringBefore(LOG_MARK) }
            if (!send(text)) break
            file.delete()
            sent++
        }
        return sent
    }

    companion object {
        const val LOG_MARK = "--- App log (redacted) ---"
        private const val KEEP = 5
        private val URL = Regex("""\b[a-zA-Z][a-zA-Z0-9+.-]*://\S+""")

        /** The log's redaction, and no web addresses either: exception messages can carry them. */
        fun redact(text: String): String = AppLog.redact(text.replace(URL, "<address>"))

        private fun utc(ms: Long): String = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT)
            .apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(ms))
    }
}
