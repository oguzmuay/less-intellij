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
}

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
            else -> null
        }
    }.getOrNull()

    /**
     * The render(json) payload: PipelineViewProps without callbacks; severity lower-case, kind in forge-hammer naming.
     * Example: (yaml, GITHUB_ACTIONS, [], null, null) -> {"yaml":"...","kind":"github-actions","issues":[],"proposal":null}
     */
    fun renderJson(yaml: String, kind: PipelineKind, issues: List<LintIssue>, proposal: String?, proposalSource: String?): String =
        gson.newBuilder().serializeNulls().create().toJson(
            linkedMapOf(
                "yaml" to yaml,
                "kind" to McpTools.wireKind(kind),
                "issues" to issues.map {
                    linkedMapOf("line" to it.line, "column" to it.column, "message" to it.message, "kind" to it.kind, "severity" to it.severity.name.lowercase())
                },
                "proposal" to proposal,
                "proposalSource" to proposalSource,
            ),
        )

    /** Script that defines `window.iforgeHost`; [sendExpression] is the JBCefJSQuery call taking the variable `m`. */
    fun hostScript(sendExpression: String): String = "window.iforgeHost={postMessage:function(m){$sendExpression}};"
}
