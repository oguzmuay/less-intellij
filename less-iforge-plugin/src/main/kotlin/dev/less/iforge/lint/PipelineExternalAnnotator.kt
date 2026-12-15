package dev.less.iforge.lint

import com.intellij.lang.annotation.AnnotationHolder
import com.intellij.lang.annotation.ExternalAnnotator
import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.openapi.editor.Document
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiFile
import dev.iforge.core.PipelineKind
import dev.iforge.core.lint.LintIssue
import dev.iforge.core.lint.LintResult
import dev.iforge.core.lint.Severity
import dev.less.iforge.changes.ProjectPipelines

/** Shows actionlint / schema findings of pipeline files as editor errors and warnings. */
class PipelineExternalAnnotator : ExternalAnnotator<PipelineExternalAnnotator.Input, LintResult>() {

    /** What the background lint needs, captured in a read action. */
    data class Input(val kind: PipelineKind, val fileName: String, val text: String)

    /** Captures the text of pipeline files; other YAML files are skipped. */
    override fun collectInformation(file: PsiFile, editor: Editor, hasErrors: Boolean): Input? {
        val vf = file.virtualFile ?: return null
        val kind = ProjectPipelines.kindOf(file.project, vf) ?: return null
        return Input(kind, ProjectPipelines.relativePath(file.project, vf) ?: vf.name, editor.document.text)
    }

    /** Runs the linter in the background. */
    override fun doAnnotate(input: Input): LintResult = PipelineLint.lint(input.kind, input.fileName, input.text)

    /** Turns issues into annotations from the issue position to the end of its word. */
    override fun apply(file: PsiFile, result: LintResult, holder: AnnotationHolder) {
        val document = PsiDocumentManager.getInstance(file.project).getDocument(file) ?: return
        val kind = ProjectPipelines.kindOf(file.project, file.virtualFile) ?: return
        result.issues.forEach { issue ->
            val severity = if (issue.severity == Severity.ERROR) HighlightSeverity.ERROR else HighlightSeverity.WARNING
            val message = "${PipelineLint.linterName(kind)}: ${issue.message} [${issue.kind}]"
            holder.newAnnotation(severity, message).range(rangeOf(document, issue)).create()
        }
    }

    private fun rangeOf(document: Document, issue: LintIssue): TextRange {
        if (document.lineCount == 0) return TextRange.EMPTY_RANGE
        val line = (issue.line - 1).coerceIn(0, document.lineCount - 1)
        val lineStart = document.getLineStartOffset(line)
        val lineEnd = document.getLineEndOffset(line)
        val start = (lineStart + issue.column - 1).coerceIn(lineStart, lineEnd)
        val text = document.charsSequence
        var end = start
        while (end < lineEnd && !text[end].isWhitespace()) end++
        // Column at end of line / on whitespace: mark the whole line instead of an empty range.
        return if (end > start) TextRange(start, end) else TextRange(lineStart, lineEnd)
    }
}
