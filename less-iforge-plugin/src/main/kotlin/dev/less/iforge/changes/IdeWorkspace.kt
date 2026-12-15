package dev.less.iforge.changes

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.guessProjectDir
import dev.iforge.core.change.Change
import dev.iforge.core.change.ChangeStatus
import dev.iforge.core.change.ChangeStore
import dev.iforge.core.change.EditMode
import dev.iforge.core.change.PipelineFileRef
import dev.iforge.core.change.PipelineWorkspace
import dev.iforge.core.lint.LintSettings
import dev.iforge.core.loop.LoopLimits
import dev.iforge.core.mcp.McpToolException
import dev.less.iforge.settings.IForgeProjectState
import dev.less.iforge.settings.IForgeSettings
import java.nio.file.Path

/** The IntelliJ project as an iForge workspace for the MCP tools; paths are relative to the project directory. */
class IdeWorkspace(private val project: Project) : PipelineWorkspace {
    private val changes = IForgeChanges.getInstance(project)

    /** Pipeline files of the project. */
    override fun list(): List<PipelineFileRef> = ProjectPipelines.list(project)

    /** Document text (unsaved edits included); a missing file is a tool error. */
    override fun read(path: String): String = changes.read(path) ?: throw McpToolException("file not found: $path")

    /** Writes through the document as one undo step and saves it. */
    override fun write(path: String, yaml: String) = changes.write(path, yaml)

    /** Mode picked in this project's iForge AI panel. */
    override fun mode(): EditMode = IForgeProjectState.getInstance(project).mode

    /** Limits from settings. */
    override fun limits(): LoopLimits = IForgeSettings.getInstance().limits()

    /** Linter settings from settings. */
    override fun lintSettings(): LintSettings = IForgeSettings.getInstance().lintSettings()

    /** Publishes the change; a new pending change also opens the file so its preview shows the diff. */
    override fun onChange(change: Change) {
        changes.fire(change)
        if (change.status != ChangeStatus.PENDING) return
        ApplicationManager.getApplication().invokeLater {
            if (project.isDisposed) return@invokeLater
            ProjectPipelines.find(project, change.path)?.let { FileEditorManager.getInstance(project).openFile(it, false) }
        }
    }

    /** The project's change store. */
    override fun changes(): ChangeStore = changes.store

    /** Project directory on disk, so symlink escapes are rejected. */
    override fun root(): Path? = project.guessProjectDir()?.takeIf { it.isInLocalFileSystem }?.let { Path.of(it.path) }
}
