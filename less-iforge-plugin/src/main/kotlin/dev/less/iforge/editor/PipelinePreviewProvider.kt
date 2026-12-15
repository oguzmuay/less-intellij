package dev.less.iforge.editor

import com.intellij.openapi.fileEditor.FileEditor
import com.intellij.openapi.fileEditor.FileEditorPolicy
import com.intellij.openapi.fileEditor.FileEditorProvider
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.ui.jcef.JBCefApp
import dev.less.iforge.changes.ProjectPipelines

/** Creates the forge-hammer preview half; used only through [PipelineEditorProvider]. */
class PipelinePreviewProvider : FileEditorProvider, DumbAware {
    /** Accepts pipeline files of the project when JCEF is available. */
    override fun accept(project: Project, file: VirtualFile): Boolean =
        ProjectPipelines.kindOf(project, file) != null && JBCefApp.isSupported()

    /** Builds the JCEF preview. */
    override fun createEditor(project: Project, file: VirtualFile): FileEditor =
        PipelinePreviewEditor(project, file, ProjectPipelines.kindOf(project, file)!!)

    /** Stable id; also part of the split editor's id. */
    override fun getEditorTypeId(): String = "iforge-pipeline-preview"

    /** Irrelevant for a wrapped provider. */
    override fun getPolicy(): FileEditorPolicy = FileEditorPolicy.PLACE_AFTER_DEFAULT_EDITOR
}
