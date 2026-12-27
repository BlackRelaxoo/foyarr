package io.github.blackrelaxoo.foyarr.core.auth

import java.io.BufferedReader
import java.io.File
import java.io.Writer
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * A real browser (Chromium or WebKit through Playwright), remote-controlled through
 * `src/test/browser/driver.cjs` with one JSON line per command. Browser tests run only when
 * `-Pfoyarr.browsers=chromium[,webkit]` is given.
 */
class BrowserDriver(private val browser: String) : AutoCloseable {
    private val process = ProcessBuilder("node", File("src/test/browser/driver.cjs").absolutePath)
        .redirectError(ProcessBuilder.Redirect.INHERIT)
        .start()
    private val input: Writer = process.outputStream.bufferedWriter()
    private val output: BufferedReader = process.inputStream.bufferedReader()

    init {
        val ready = output.readLine() ?: error("Browser driver did not start (is Playwright installed?)")
        check(ready.contains("ready")) { ready }
    }

    @Synchronized
    fun call(op: String, vararg args: Pair<String, String>): JsonObject {
        val command = JsonObject(mapOf("op" to JsonPrimitive(op), "browser" to JsonPrimitive(browser)) + args.associate { it.first to JsonPrimitive(it.second) })
        input.write(command.toString() + "\n")
        input.flush()
        val line = output.readLine() ?: error("Browser driver stopped during $op")
        val answer = Json.parseToJsonElement(line).jsonObject
        if (answer["ok"]?.jsonPrimitive?.boolean != true) throw AssertionError("$op ${args.toList().map { it.first }}: ${answer["error"]}")
        return answer
    }

    override fun close() {
        try {
            call("close")
        } catch (_: Throwable) {
            // already gone
        }
        input.close()
        if (!process.waitFor(10, TimeUnit.SECONDS)) process.destroyForcibly()
    }

    companion object {
        val enabledBrowsers: List<String> =
            System.getProperty("foyarr.browsers").orEmpty().split(',').map(String::trim).filter(String::isNotEmpty)
    }
}

fun JsonObject.string(key: String): String = getValue(key).jsonPrimitive.content

fun JsonObject.stringOrNull(key: String): String? = get(key)?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
