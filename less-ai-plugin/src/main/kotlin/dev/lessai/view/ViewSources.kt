package dev.lessai.view

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.process.OSProcessHandler
import com.intellij.execution.process.ProcessEvent
import com.intellij.execution.process.ProcessListener
import com.intellij.execution.process.ProcessOutputTypes
import com.intellij.openapi.Disposable
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.util.Key
import com.intellij.util.concurrency.AppExecutorUtil
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import java.util.concurrent.TimeUnit

/** Starts the data feed of a [ViewSpec]; everything it starts stops when `parent` is disposed. */
object ViewSources {

    private val http: HttpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()

    /** Feeds `push` with JSON text from the spec's single source; `baseDir` resolves relative paths. */
    fun start(spec: ViewSpec, baseDir: Path, parent: Disposable, push: (String) -> Unit) {
        when {
            spec.data != null -> push(spec.data)
            spec.command != null -> runCommand(spec.command, baseDir, parent, push)
            spec.file != null -> watchFile(baseDir.resolve(spec.file), parent, push)
            spec.url != null -> poll(spec.everyMs, parent) { fetch(spec.url)?.let(push) }
        }
    }

    /**
     * Re-serializes JSON text so it is safe to splice into JavaScript; null when it is not JSON.
     * Example: "{\"a\": 1}" -> "{\"a\":1}", "not json {" -> null
     */
    fun normalize(text: String): String? =
        runCatching { JsonParser.parseString(text).toString() }.getOrNull()

    /** Runs the command via `sh -c`; stdout JSON lines go as-is, other lines as {log}, exit as {exitCode}. */
    private fun runCommand(command: String, baseDir: Path, parent: Disposable, push: (String) -> Unit) {
        val handler = try {
            OSProcessHandler(
                GeneralCommandLine("/bin/sh", "-c", command)
                    .withWorkingDirectory(baseDir)
                    .withParentEnvironmentType(GeneralCommandLine.ParentEnvironmentType.CONSOLE)
            )
        } catch (e: Exception) {
            push(obj("log", "Could not start: ${e.message}").also { it.addProperty("exitCode", -1) }.toString())
            return
        }
        handler.addProcessListener(object : ProcessListener {
            override fun onTextAvailable(event: ProcessEvent, outputType: Key<*>) {
                if (outputType == ProcessOutputTypes.SYSTEM) return
                val line = event.text.trimEnd('\n', '\r')
                if (line.isBlank()) return
                val json = if (outputType == ProcessOutputTypes.STDOUT && line.trimStart().startsWith("{")) normalize(line) else null
                push(json ?: obj("log", line).also { if (outputType == ProcessOutputTypes.STDERR) it.addProperty("stderr", true) }.toString())
            }

            override fun processTerminated(event: ProcessEvent) {
                push(JsonObject().also { it.addProperty("exitCode", event.exitCode) }.toString())
            }
        })
        Disposer.register(parent) { if (!handler.isProcessTerminated) handler.destroyProcess() }
        handler.startNotify()
    }

    /** Pushes the file's JSON now and whenever its modification time changes. */
    private fun watchFile(file: Path, parent: Disposable, push: (String) -> Unit) {
        var lastModified = -1L
        poll(500, parent) {
            val modified = runCatching { Files.getLastModifiedTime(file).toMillis() }.getOrNull() ?: return@poll
            if (modified == lastModified) return@poll
            lastModified = modified
            runCatching { Files.readString(file) }.getOrNull()?.let(::normalize)?.let(push)
        }
    }

    /** GETs the URL; returns its body when it is JSON, else null. */
    private fun fetch(url: String): String? = runCatching {
        val request = HttpRequest.newBuilder(URI(url)).timeout(Duration.ofSeconds(10)).build()
        normalize(http.send(request, HttpResponse.BodyHandlers.ofString()).body())
    }.getOrNull()

    /** Runs `task` now and every `everyMs` on a pooled thread until `parent` is disposed. */
    private fun poll(everyMs: Int, parent: Disposable, task: () -> Unit) {
        val future = AppExecutorUtil.getAppScheduledExecutorService()
            .scheduleWithFixedDelay(task, 0, everyMs.coerceAtLeast(200).toLong(), TimeUnit.MILLISECONDS)
        Disposer.register(parent) { future.cancel(true) }
    }

    /** One-property JSON object. */
    private fun obj(key: String, value: String) = JsonObject().also { it.addProperty(key, value) }
}
