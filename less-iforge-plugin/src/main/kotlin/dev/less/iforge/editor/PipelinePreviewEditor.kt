package dev.less.iforge.editor

import com.intellij.ide.ui.LafManagerListener
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.editor.event.DocumentEvent
import com.intellij.openapi.editor.event.DocumentListener
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.fileEditor.FileEditor
import com.intellij.openapi.fileEditor.FileEditorState
import com.intellij.openapi.fileEditor.TextEditor
import com.intellij.openapi.fileEditor.TextEditorWithPreview
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.LogicalPosition
import com.intellij.openapi.editor.ScrollType
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.util.UserDataHolderBase
import com.intellij.openapi.vfs.ReadonlyStatusHandler
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.wm.IdeFocusManager
import com.intellij.ui.JBColor
import com.intellij.ui.jcef.JBCefBrowser
import com.intellij.ui.jcef.JBCefBrowserBase
import com.intellij.ui.jcef.JBCefJSQuery
import com.intellij.util.Alarm
import dev.iforge.core.PipelineKind
import dev.iforge.core.change.ChangeStatus
import dev.iforge.core.lint.LintIssue
import dev.less.iforge.changes.IForgeChanges
import dev.less.iforge.changes.ProjectPipelines
import dev.less.iforge.lint.PipelineLint
import dev.less.iforge.settings.IForgeSettings
import org.cef.browser.CefBrowser
import org.cef.browser.CefFrame
import org.cef.handler.CefLoadHandlerAdapter
import java.beans.PropertyChangeListener
import javax.swing.JComponent

/** Preview half of a pipeline editor: forge-hammer in JCEF, fed with the document text, lint issues and pending proposal. */
class PipelinePreviewEditor(
    private val project: Project,
    private val file: VirtualFile,
    private val kind: PipelineKind,
) : UserDataHolderBase(), FileEditor, DocumentListener {
    private val browser = JBCefBrowser()
    private val bridge = JBCefJSQuery.create(browser as JBCefBrowserBase)
    private val document = FileDocumentManager.getInstance().getDocument(file)
    private val path = ProjectPipelines.relativePath(project, file) ?: file.name
    private val changes = IForgeChanges.getInstance(project)
    private val renderAlarm = Alarm(Alarm.ThreadToUse.SWING_THREAD, this)
    private val lintAlarm = Alarm(Alarm.ThreadToUse.POOLED_THREAD, this)

    @Volatile private var issues: List<LintIssue> = emptyList()
    private var loaded = false

    /** Split editor holding this preview; set by the provider so navigation can show the code. */
    var split: TextEditorWithPreview? = null

    init {
        Disposer.register(this, browser)
        Disposer.register(this, bridge)
        bridge.addHandler { json -> PreviewProtocol.parse(json)?.let { msg -> ApplicationManager.getApplication().invokeLater { handle(msg) } }; null }
        browser.jbCefClient.addLoadHandler(object : CefLoadHandlerAdapter() {
            override fun onLoadEnd(cefBrowser: CefBrowser, frame: CefFrame, httpStatusCode: Int) {
                if (frame.isMain) ApplicationManager.getApplication().invokeLater { onPageLoaded() }
            }
        }, browser.cefBrowser)
        document?.addDocumentListener(this, this)
        val connection = project.messageBus.connect(this)
        connection.subscribe(IForgeChanges.TOPIC, dev.less.iforge.changes.IForgeChangeListener { change ->
            if (change.path == path) ApplicationManager.getApplication().invokeLater { onChange(change.status) }
        })
        val appConnection = ApplicationManager.getApplication().messageBus.connect(this)
        appConnection.subscribe(LafManagerListener.TOPIC, LafManagerListener { applyTheme() })
        appConnection.subscribe(IForgeSettings.TOPIC, dev.less.iforge.settings.IForgeSettingsListener { scheduleLint(0) })
        browser.loadHTML(BUNDLE)
        scheduleLint(0)
    }

    /** Re-renders 300 ms after the last edit and re-lints shortly after. */
    override fun documentChanged(event: DocumentEvent) {
        scheduleRender()
        scheduleLint(DEBOUNCE_MS)
    }

    /** The page's script ran: install the host bridge, theme and first render. */
    private fun onPageLoaded() {
        if (Disposer.isDisposed(this)) return
        js(PreviewProtocol.hostScript(bridge.inject("m")))
        loaded = true
        applyTheme()
        render()
    }

    /** Dispatches a page message (EDT). */
    private fun handle(msg: PageMessage) {
        val pending = changes.pending(path)
        when (msg) {
            PageMessage.Ready -> render()
            is PageMessage.Navigate -> navigate(msg.line)
            PageMessage.Apply -> pending?.let { changes.apply(it.id) }
            PageMessage.Reject -> pending?.let { changes.reject(it.id) }
            PageMessage.CodeDiff -> pending?.let { changes.showDiff(it.id) }
            is PageMessage.Edit -> applyEdit(msg.yaml, msg.summary)
            is PageMessage.StepOpen -> selectLines(msg.startLine, msg.endLine)
        }
    }

    /** Writes a graph edit into the document as one undoable command (Cmd+Z), changing only the lines that differ. */
    private fun applyEdit(yaml: String, summary: String) {
        val doc = document ?: return
        if (!ReadonlyStatusHandler.ensureDocumentWritable(project, doc)) return
        val change = PreviewProtocol.replacement(doc.immutableCharSequence, yaml) ?: return
        WriteCommandAction.runWriteCommandAction(project, "iForge: $summary", null, {
            doc.replaceString(change.start, change.end, change.text)
        })
    }

    /** A change of this file arrived: show the diff (bringing the preview into view) or the plain graph again. */
    private fun onChange(status: ChangeStatus) {
        val split = split
        if (status == ChangeStatus.PENDING && split != null && split.getLayout() == TextEditorWithPreview.Layout.SHOW_EDITOR) {
            split.setLayout(TextEditorWithPreview.Layout.SHOW_EDITOR_AND_PREVIEW)
        }
        render()
    }

    /** Moves the caret of the code half to [line] and focuses it, showing the code if only the preview is visible. */
    private fun navigate(line: Int) {
        val editor = codeEditor() ?: return
        val target = (line - 1).coerceIn(0, (editor.document.lineCount - 1).coerceAtLeast(0))
        editor.caretModel.moveToLogicalPosition(LogicalPosition(target, 0))
        editor.scrollingModel.scrollToCaret(ScrollType.CENTER)
        IdeFocusManager.getInstance(project).requestFocus(editor.contentComponent, true)
    }

    /** A clicked step: selects its whole lines in the code half (the real editor stands in for the web modal). */
    private fun selectLines(startLine: Int, endLine: Int) {
        val editor = codeEditor() ?: return
        val doc = editor.document
        if (doc.lineCount == 0) return
        val first = (startLine - 1).coerceIn(0, doc.lineCount - 1)
        val last = (endLine - 1).coerceIn(first, doc.lineCount - 1)
        editor.caretModel.moveToOffset(doc.getLineStartOffset(first))
        editor.selectionModel.setSelection(doc.getLineStartOffset(first), doc.getLineEndOffset(last))
        editor.scrollingModel.scrollToCaret(ScrollType.CENTER)
        IdeFocusManager.getInstance(project).requestFocus(editor.contentComponent, true)
    }

    /** The code half's editor, switching Preview-only to Split so it is visible. */
    private fun codeEditor(): Editor? {
        val split = split ?: return null
        if (split.getLayout() == TextEditorWithPreview.Layout.SHOW_PREVIEW) split.setLayout(TextEditorWithPreview.Layout.SHOW_EDITOR_AND_PREVIEW)
        return (split.textEditor as TextEditor).editor
    }

    private fun scheduleRender() {
        renderAlarm.cancelAllRequests()
        renderAlarm.addRequest({ render() }, DEBOUNCE_MS)
    }

    private fun scheduleLint(delay: Int) {
        lintAlarm.cancelAllRequests()
        lintAlarm.addRequest({
            val text = document?.let { d -> ApplicationManager.getApplication().runReadAction<String> { d.text } } ?: return@addRequest
            issues = PipelineLint.lint(kind, path, text).issues
            ApplicationManager.getApplication().invokeLater { render() }
        }, delay)
    }

    /** Pushes yaml + issues + pending proposal to the page (EDT). */
    private fun render() {
        if (!loaded || Disposer.isDisposed(this)) return
        val pending = changes.pending(path)
        js("window.forgeHammer&&window.forgeHammer.render(${PreviewProtocol.renderJson(document?.text.orEmpty(), kind, issues, pending?.proposed, pending?.source, path)})")
    }

    private fun applyTheme() {
        if (loaded) js("window.forgeHammer&&window.forgeHammer.setTheme('${if (JBColor.isBright()) "light" else "dark"}')")
    }

    private fun js(code: String) = browser.cefBrowser.executeJavaScript(code, "", 0)

    override fun getComponent(): JComponent = browser.component
    override fun getPreferredFocusedComponent(): JComponent = browser.component
    override fun getName(): String = "Preview"
    override fun getFile(): VirtualFile = file
    override fun setState(state: FileEditorState) = Unit
    override fun isModified(): Boolean = false
    override fun isValid(): Boolean = file.isValid
    override fun addPropertyChangeListener(listener: PropertyChangeListener) = Unit
    override fun removePropertyChangeListener(listener: PropertyChangeListener) = Unit

    /** Browser, bridge, alarms and listeners are children of this disposable. */
    override fun dispose() = Unit

    private companion object {
        const val DEBOUNCE_MS = 300

        /** The forge-hammer embed bundle (single HTML file, synced by scripts/sync-forge-hammer.sh). */
        val BUNDLE: String by lazy {
            PipelinePreviewEditor::class.java.getResource("/iforge/forge-hammer.html")?.readText()
                ?: "<body style='font-family:sans-serif'>forge-hammer bundle missing; run scripts/sync-forge-hammer.sh</body>"
        }
    }
}
