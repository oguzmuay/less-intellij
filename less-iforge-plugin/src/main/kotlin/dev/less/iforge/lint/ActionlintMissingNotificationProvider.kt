package dev.less.iforge.lint

import com.intellij.openapi.fileEditor.FileEditor
import com.intellij.openapi.options.ShowSettingsUtil
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Key
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.ui.EditorNotificationPanel
import com.intellij.ui.EditorNotificationProvider
import com.intellij.ui.EditorNotifications
import dev.less.iforge.changes.ProjectPipelines
import dev.less.iforge.settings.IForgeConfigurable
import java.util.function.Function
import javax.swing.JComponent

/** Banner above GitHub workflows when actionlint is not installed: install hint, Settings link, Dismiss. */
class ActionlintMissingNotificationProvider : EditorNotificationProvider, DumbAware {

    /** Returns the banner factory for GitHub workflows without actionlint, else null. */
    override fun collectNotificationData(project: Project, file: VirtualFile): Function<in FileEditor, out JComponent?>? {
        if (project.getUserData(DISMISSED) == true) return null
        val kind = ProjectPipelines.kindOf(project, file) ?: return null
        if (!PipelineLint.actionlintMissing(kind)) return null
        return Function { editor ->
            EditorNotificationPanel(editor, EditorNotificationPanel.Status.Warning).apply {
                text = "actionlint not found — brew install actionlint"
                createActionLabel("Settings") {
                    ShowSettingsUtil.getInstance().showSettingsDialog(project, IForgeConfigurable::class.java)
                    PipelineLint.clear()
                    EditorNotifications.getInstance(project).updateAllNotifications()
                }
                createActionLabel("Dismiss") {
                    project.putUserData(DISMISSED, true)
                    EditorNotifications.getInstance(project).updateAllNotifications()
                }
            }
        }
    }

    private companion object {
        /** Dismissed for this project until restart. */
        val DISMISSED = Key.create<Boolean>("iforge.actionlintBannerDismissed")
    }
}
