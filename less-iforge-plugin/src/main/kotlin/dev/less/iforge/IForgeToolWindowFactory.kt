package dev.less.iforge

import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.fileEditor.FileEditorManagerEvent
import com.intellij.openapi.fileEditor.FileEditorManagerListener
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.guessProjectDir
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.ui.components.JBPanelWithEmptyText
import dev.iforge.core.PipelineFiles

/** Creates the "iForge AI" tool window; for now only an empty state that follows the selected editor. */
class IForgeToolWindowFactory : ToolWindowFactory, DumbAware {

    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
        val panel = JBPanelWithEmptyText()
        fun refresh() = showState(project, panel)
        refresh()
        project.messageBus.connect(toolWindow.disposable).subscribe(
            FileEditorManagerListener.FILE_EDITOR_MANAGER,
            object : FileEditorManagerListener {
                override fun selectionChanged(event: FileEditorManagerEvent) = refresh()
            },
        )
        toolWindow.contentManager.addContent(toolWindow.contentManager.factory.createContent(panel, null, false))
    }

    /** Shows "<file> · <provider>" for a pipeline file, otherwise a hint to open one. */
    private fun showState(project: Project, panel: JBPanelWithEmptyText) {
        val file = FileEditorManager.getInstance(project).selectedFiles.firstOrNull()
        val base = project.guessProjectDir()
        val relative = if (file != null && base != null) VfsUtilCore.getRelativePath(file, base) else null
        val kind = relative?.let(PipelineFiles::kindOf)
        val text = panel.emptyText.clear()
        if (kind != null) {
            text.appendLine("${file!!.name} · ${kind.displayName}")
        } else {
            text.appendLine("No pipeline file open")
            text.appendLine("Open a workflow file (.github/workflows/*.yml) to start")
        }
        panel.repaint()
    }
}
