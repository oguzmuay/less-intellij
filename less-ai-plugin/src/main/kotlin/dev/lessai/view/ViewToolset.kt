package dev.lessai.view

import com.google.gson.Gson
import com.intellij.mcpserver.McpToolset
import com.intellij.mcpserver.annotations.McpDescription
import com.intellij.mcpserver.annotations.McpTool
import com.intellij.mcpserver.mcpFail
import com.intellij.mcpserver.project
import com.intellij.openapi.application.EDT
import com.intellij.openapi.fileEditor.FileEditorManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext

/** MCP tools that let agents show results in IDE editor tabs instead of the terminal. */
class ViewToolset : McpToolset {

    @McpTool
    @McpDescription(
        "List the reusable view components (progress bars, review lists, ...). Each README is the component's " +
            "data contract. When the user asks you to show, display or visualize something, use a fitting component " +
            "with show_view instead of printing to the terminal; if none fits, create one with save_view_component."
    )
    suspend fun list_view_components(): String =
        Gson().toJson(ComponentLibrary.list().map { (name, readme) -> mapOf("name" to name, "readme" to readme) })

    @McpTool
    @McpDescription(
        "Open (or replace) an IDE editor tab rendering a library component. Give exactly one data source: " +
            "data (inline JSON), command (shell command run in the project dir; each stdout line that is a JSON " +
            "object is sent to the component, other lines as {\"log\":line}, at the end {\"exitCode\":n}), " +
            "file (JSON file re-read on change) or url (JSON polled every everyMs). Returns the view title."
    )
    suspend fun show_view(
        @McpDescription("Component name from list_view_components") component: String,
        @McpDescription("Tab title; reuse it to replace the view or to push_view_data") title: String,
        @McpDescription("Inline JSON data") data: String? = null,
        @McpDescription("Shell command whose stdout feeds the component") command: String? = null,
        @McpDescription("Path of a JSON file, relative to the project") file: String? = null,
        @McpDescription("URL returning JSON") url: String? = null,
        @McpDescription("Polling interval for url, in ms") everyMs: Int = 1000,
    ): String {
        val project = currentCoroutineContext().project
        if (ComponentLibrary.indexOf(component) == null) mcpFail("Unknown component '$component'. Call list_view_components.")
        if (listOf(data, command, file, url).count { it != null } != 1) mcpFail("Give exactly one of data, command, file, url.")
        if (data != null && ViewSources.normalize(data) == null) mcpFail("data is not valid JSON.")
        val spec = ViewSpec(component, title, data?.let(ViewSources::normalize), command, file, url, everyMs)
        withContext(Dispatchers.EDT) {
            val manager = FileEditorManager.getInstance(project)
            ViewRegistry.getInstance(project).editors[title]?.let { manager.closeFile(it.file) }
            manager.openFile(ViewFile(spec), true)
        }
        return title
    }

    @McpTool
    @McpDescription("Send one JSON message to an open view, as if its data source produced it.")
    suspend fun push_view_data(
        @McpDescription("Title of a view opened with show_view") title: String,
        @McpDescription("JSON message") data: String,
    ): String {
        val editor = ViewRegistry.getInstance(currentCoroutineContext().project).editors[title]
            ?: mcpFail("No open view titled '$title'.")
        editor.push(ViewSources.normalize(data) ?: mcpFail("data is not valid JSON."))
        return "ok"
    }

    @McpTool
    @McpDescription(
        "Create or overwrite a reusable view component, shared by all projects. Make it generic: it must not know " +
            "where data comes from. index.html is a self-contained page that defines window.onLessData(data), " +
            "called once per message; it may call less.open(path, line) to open a project file. " +
            "Style for both html[data-theme=dark] and html[data-theme=light]. readme documents the data contract " +
            "(message shape and an example) so other agents can reuse it."
    )
    suspend fun save_view_component(
        @McpDescription("lower-kebab-case name") name: String,
        @McpDescription("Full HTML of index.html") html: String,
        @McpDescription("README.md: what it shows and its data contract") readme: String,
    ): String {
        runCatching { ComponentLibrary.save(name, html, readme) }.onFailure { mcpFail(it.message ?: "Save failed") }
        return "saved ${ComponentLibrary.dir.resolve(name)}"
    }
}
