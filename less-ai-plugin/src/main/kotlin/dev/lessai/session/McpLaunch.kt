package dev.lessai.session

import com.intellij.openapi.project.Project
import dev.lessai.view.McpServerUrl

/** Connects a session's agent to IntelliJ's MCP server (view tools) as server "less". */
object McpLaunch {

    /**
     * CLI args that register the server for this session; empty if the MCP plugin is missing or the server is off.
     * Example: CLAUDE -> [--mcp-config '{"mcpServers":{"less":{"type":"http","url":"http://127.0.0.1:64342/stream",...}}}']
     */
    fun contextFor(project: Project, provider: AiProvider): LaunchContext {
        // McpServerUrl links against the optional MCP plugin; without it the class fails to load.
        val url = try { McpServerUrl.get() } catch (e: Throwable) { null } ?: return LaunchContext.EMPTY
        val base = project.basePath ?: return LaunchContext.EMPTY
        // The header tells the server which open project the calls belong to.
        val header = "IJ_MCP_SERVER_PROJECT_PATH"
        return when (provider) {
            AiProvider.CLAUDE -> {
                val json = """{"mcpServers":{"less":{"type":"http","url":${CommandBuilder.jsonString(url)},""" +
                    """"headers":{"$header":${CommandBuilder.jsonString(base)}}}}}"""
                LaunchContext(extraArgs = listOf("--mcp-config", CommandBuilder.shellQuote(json)))
            }
            AiProvider.CODEX -> LaunchContext(
                extraArgs = listOf(
                    "-c", CommandBuilder.shellQuote("mcp_servers.less.url=${CommandBuilder.tomlString(url)}"),
                    "-c", CommandBuilder.shellQuote("mcp_servers.less.http_headers={\"$header\"=${CommandBuilder.tomlString(base)}}"),
                )
            )
            // shortcut: Gemini has no per-run MCP flag; add it to ~/.gemini/settings.json by hand if needed.
            AiProvider.GEMINI, AiProvider.OLLAMA -> LaunchContext.EMPTY
        }
    }
}
