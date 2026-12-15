package dev.less.iforge.ai

import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory

/** Creates the "iForge AI" tool window. */
class IForgeToolWindowFactory : ToolWindowFactory, DumbAware {

    /** Fills the tool window with the AI panel, disposed with the tool window. */
    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
        val panel = AiPanel(project, toolWindow.disposable)
        toolWindow.contentManager.addContent(toolWindow.contentManager.factory.createContent(panel, null, false))
    }

    companion object {
        const val ID = "iForge AI"
    }
}
