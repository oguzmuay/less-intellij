package dev.lessai.view

import com.intellij.openapi.fileEditor.FileEditor
import com.intellij.openapi.fileEditor.FileEditorPolicy
import com.intellij.openapi.fileEditor.FileEditorProvider
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile

/** Opens [ViewFile]s in a JCEF [ViewEditor] instead of a text editor. */
class ViewEditorProvider : FileEditorProvider, DumbAware {

    /** Only our in-memory view files. */
    override fun accept(project: Project, file: VirtualFile): Boolean = file is ViewFile

    /** Builds the browser tab for the view. */
    override fun createEditor(project: Project, file: VirtualFile): FileEditor = ViewEditor(project, file as ViewFile)

    /** Stable id for the editor type. */
    override fun getEditorTypeId(): String = "less-ai-view"

    /** The view replaces any default editor. */
    override fun getPolicy(): FileEditorPolicy = FileEditorPolicy.HIDE_DEFAULT_EDITOR
}
