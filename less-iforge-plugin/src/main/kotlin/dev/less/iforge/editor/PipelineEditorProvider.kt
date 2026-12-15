package dev.less.iforge.editor

import com.intellij.openapi.fileEditor.FileEditor
import com.intellij.openapi.fileEditor.TextEditor
import com.intellij.openapi.fileEditor.TextEditorWithPreview
import com.intellij.openapi.fileEditor.TextEditorWithPreviewProvider
import com.intellij.openapi.project.DumbAware

/** Pipeline files open as Code | Split | Preview, the preview being the forge-hammer graph. */
class PipelineEditorProvider : TextEditorWithPreviewProvider(PipelinePreviewProvider()), DumbAware {
    /** Wraps both halves in a split editor that starts with code and graph side by side. */
    override fun createSplitEditor(firstEditor: TextEditor, secondEditor: FileEditor): FileEditor =
        TextEditorWithPreview(firstEditor, secondEditor, "Pipeline Editor", TextEditorWithPreview.Layout.SHOW_EDITOR_AND_PREVIEW)
            .also { split -> (secondEditor as? PipelinePreviewEditor)?.split = split }
}
