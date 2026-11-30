package dev.lessai.view

import com.intellij.mcpserver.impl.McpServerService

/** Streamable-HTTP URL of IntelliJ's built-in MCP server (which hosts [ViewToolset]), or null if it is off. */
object McpServerUrl {
    /** Example: running -> "http://127.0.0.1:64342/stream", disabled -> null */
    fun get(): String? = McpServerService.getInstance().takeIf { it.isRunning }?.serverStreamUrl
}
