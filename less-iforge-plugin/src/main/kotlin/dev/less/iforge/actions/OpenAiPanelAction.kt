package dev.less.iforge.actions

import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.wm.ToolWindowManager
import dev.less.iforge.ai.IForgeToolWindowFactory

/** Shows and focuses the iForge AI tool window. */
class OpenAiPanelAction : AnAction(), DumbAware {

    /** Tool window lookups happen on the EDT. */
    override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.EDT

    /** Enabled when a project is open. */
    override fun update(e: AnActionEvent) {
        e.presentation.isEnabled = e.project != null
    }

    /** Activates the tool window (focus goes to its input). */
    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return
        ToolWindowManager.getInstance(project).getToolWindow(IForgeToolWindowFactory.ID)?.activate(null, true)
    }
}
