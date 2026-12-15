package dev.less.iforge.editor

import com.google.gson.Gson
import com.google.gson.JsonParser
import dev.iforge.core.PipelineKind
import dev.iforge.core.lint.LintIssue
import dev.iforge.core.mcp.McpTools

/** A message the forge-hammer page sends to the host (contracts §1). */
sealed interface PageMessage {
    /** The page script has loaded. */
    data object Ready : PageMessage

    /** A node was clicked; [line] is 1-based. */
    data class Navigate(val line: Int) : PageMessage

    /** "Apply" in the proposal banner. */
    data object Apply : PageMessage

    /** "Reject" in the proposal banner. */
    data object Reject : PageMessage

    /** "Code diff" in the proposal banner. */
    data object CodeDiff : PageMessage

    /** A graph edit (arrow removed/added, step deleted, undo): [yaml] is the whole new document text. */
    data class Edit(val yaml: String, val summary: String) : PageMessage

    /** A step was clicked; [startLine]..[endLine] (1-based, inclusive) are its lines in the document. */
    data class StepOpen(val startLine: Int, val endLine: Int) : PageMessage
}

/** Replace `[start, end)` of the old text with [text]; the smallest change that turns old into new. */
data class Replacement(val start: Int, val end: Int, val text: String)

/** JSON encoding and decoding of the host <-> forge-hammer embed protocol (contracts §1). */
object PreviewProtocol {
    private val gson = Gson()

    /**
     * Parses a page message; unknown or malformed input -> null.
     * Example: {"type":"navigate","line":12} -> Navigate(12), {"type":"x"} -> null, "nope" -> null
     */
    fun parse(json: String): PageMessage? = runCatching {
        val o = JsonParser.parseString(json).asJsonObject
        when (o.get("type")?.asString) {
            "ready" -> PageMessage.Ready
            "navigate" -> PageMessage.Navigate(o.get("line").asInt.coerceAtLeast(1))
            "apply" -> PageMessage.Apply
            "reject" -> PageMessage.Reject
            "codeDiff" -> PageMessage.CodeDiff
            "edit" -> PageMessage.Edit(o.get("yaml").asString, o.get("summary")?.takeIf { it.isJsonPrimitive }?.asString ?: "Edit pipeline graph")
            "stepOpen" -> {
                val start = o.get("startLine").asInt.coerceAtLeast(1)
                PageMessage.StepOpen(start, o.get("endLine").asInt.coerceAtLeast(start))
            }
            else -> null
        }
    }.getOrNull()

    /**
     * The render(json) payload: PipelineViewProps without callbacks; severity lower-case, kind in forge-hammer naming,
     * [fileKey] (project-relative path) keeps dragged node positions per file, `stepOpen` sends step clicks to the host.
     * Example: (yaml, GITHUB_ACTIONS, [], null, null, "ci.yml") -> {"yaml":"...","kind":"github-actions","issues":[],"proposal":null,...,"fileKey":"ci.yml","stepOpen":true}
     */
    fun renderJson(yaml: String, kind: PipelineKind, issues: List<LintIssue>, proposal: String?, proposalSource: String?, fileKey: String): String =
        gson.newBuilder().serializeNulls().create().toJson(
            linkedMapOf(
                "yaml" to yaml,
                "kind" to McpTools.wireKind(kind),
                "issues" to issues.map {
                    linkedMapOf("line" to it.line, "column" to it.column, "message" to it.message, "kind" to it.kind, "severity" to it.severity.name.lowercase())
                },
                "proposal" to proposal,
                "proposalSource" to proposalSource,
                "fileKey" to fileKey,
                "stepOpen" to true,
            ),
        )

    /**
     * The changed middle between two texts (common prefix and suffix kept), so carets and markers outside it stay put.
     * Example: ("a\nb\nc", "a\nc") -> Replacement(2, 4, ""), equal texts -> null
     */
    fun replacement(old: CharSequence, new: String): Replacement? {
        if (old.contentEquals(new)) return null
        var start = 0
        while (start < old.length && start < new.length && old[start] == new[start]) start++
        var tail = 0
        while (tail < old.length - start && tail < new.length - start && old[old.length - 1 - tail] == new[new.length - 1 - tail]) tail++
        return Replacement(start, old.length - tail, new.substring(start, new.length - tail))
    }

    /** Script that defines `window.iforgeHost`; [sendExpression] is the JBCefJSQuery call taking the variable `m`. */
    fun hostScript(sendExpression: String): String = "window.iforgeHost={postMessage:function(m){$sendExpression}};"
}
