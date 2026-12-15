package dev.less.iforge.mcp

import com.google.gson.JsonObject
import com.intellij.mcpserver.McpToolset
import com.intellij.mcpserver.annotations.McpDescription
import com.intellij.mcpserver.annotations.McpTool
import com.intellij.mcpserver.mcpFail
import com.intellij.mcpserver.project
import dev.iforge.core.mcp.McpTools
import dev.less.iforge.changes.IdeWorkspace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext

/**
 * iForge's core MCP tools on IntelliJ's built-in MCP server. McpToolset tools are typed Kotlin functions, so each core
 * tool gets one function that rebuilds the JSON arguments and delegates to the core definition.
 */
class IForgeToolset : McpToolset {

    @McpTool
    @McpDescription("List the CI pipeline files of the project with their provider kind.")
    suspend fun list_pipelines(): String = call("list_pipelines")

    @McpTool
    @McpDescription("Read a pipeline file.")
    suspend fun read_pipeline(@McpDescription("Pipeline file path relative to the project root") path: String): String =
        call("read_pipeline", "path" to path)

    @McpTool
    @McpDescription("Lint a pipeline file, or the given YAML text (pass kind or path to choose the linter).")
    suspend fun lint_pipeline(
        @McpDescription("Pipeline file path relative to the project root") path: String? = null,
        @McpDescription("YAML text to lint instead of the file content") yaml: String? = null,
        @McpDescription("github-actions | gitlab-ci | bitbucket | azure (needed when only yaml is given)") kind: String? = null,
    ): String = call("lint_pipeline", "path" to path, "yaml" to yaml, "kind" to kind)

    @McpTool
    @McpDescription(
        "Propose a complete new version of a pipeline file. Returns the lint result and a changeId; the IDE shows the " +
            "change as a diff. If lint fails, fix the issues and propose again. In Manual mode the user applies it in iForge."
    )
    suspend fun propose_change(
        @McpDescription("Pipeline file path relative to the project root") path: String,
        @McpDescription("The complete new file content") yaml: String,
        @McpDescription("One-line summary of the change") summary: String? = null,
        @McpDescription("Who proposes it, e.g. the client or model name") source: String? = null,
    ): String = call("propose_change", "path" to path, "yaml" to yaml, "summary" to summary, "source" to source)

    @McpTool
    @McpDescription("Apply a pending change (Auto mode only, and only when its lint is clean and the file is unchanged).")
    suspend fun apply_change(@McpDescription("changeId returned by propose_change") changeId: String): String =
        call("apply_change", "changeId" to changeId)

    @McpTool
    @McpDescription("Status of a proposed change: pending, applied or rejected.")
    suspend fun get_change_status(@McpDescription("changeId returned by propose_change") changeId: String): String =
        call("get_change_status", "changeId" to changeId)

    /** Runs core tool [name] on the calling project's workspace; tool errors become MCP errors. */
    private suspend fun call(name: String, vararg args: Pair<String, String?>): String {
        val project = currentCoroutineContext().project
        val def = McpTools.byName(name) ?: mcpFail("unknown tool $name")
        val json = JsonObject().apply { args.forEach { (k, v) -> if (v != null) addProperty(k, v) } }.toString()
        val result = withContext(Dispatchers.IO) { def.invoke(IdeWorkspace(project), json) }
        if (result.isError) mcpFail(result.json)
        return result.json
    }
}
