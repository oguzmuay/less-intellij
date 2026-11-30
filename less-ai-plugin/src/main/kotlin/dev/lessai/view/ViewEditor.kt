package dev.lessai.view

import com.google.gson.JsonParser
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.fileEditor.FileEditor
import com.intellij.openapi.fileEditor.FileEditorState
import com.intellij.openapi.fileEditor.OpenFileDescriptor
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.util.UserDataHolderBase
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.ui.JBColor
import com.intellij.ui.jcef.JBCefBrowser
import com.intellij.ui.jcef.JBCefBrowserBase
import com.intellij.ui.jcef.JBCefJSQuery
import org.cef.browser.CefBrowser
import org.cef.browser.CefFrame
import org.cef.handler.CefLoadHandlerAdapter
import java.beans.PropertyChangeListener
import java.nio.file.Path
import java.nio.file.Paths
import javax.swing.JComponent

/**
 * Browser tab that loads a library component and feeds it data. Contract for components:
 * define `window.onLessData(data)`; they may call `less.open(path, line)` to jump to code.
 */
class ViewEditor(private val project: Project, private val file: ViewFile) : UserDataHolderBase(), FileEditor {
    private val spec = file.spec
    private val browser = JBCefBrowser()
    private val bridge = JBCefJSQuery.create(browser as JBCefBrowserBase)
    private val pending = mutableListOf<String>()
    private var loaded = false

    init {
        Disposer.register(this, browser)
        Disposer.register(this, bridge)
        bridge.addHandler { request -> openInEditor(request); null }
        browser.jbCefClient.addLoadHandler(object : CefLoadHandlerAdapter() {
            override fun onLoadEnd(cefBrowser: CefBrowser, frame: CefFrame, httpStatusCode: Int) {
                if (frame.isMain) onPageReady()
            }
        }, browser.cefBrowser)
        ViewRegistry.getInstance(project).editors[spec.title] = this
        val index = ComponentLibrary.indexOf(spec.component)
        if (index == null) {
            browser.loadHTML("<body style='font-family:sans-serif'>Component not found: ${spec.component}</body>")
        } else {
            browser.loadURL(index.toUri().toString())
            ViewSources.start(spec, baseDir(), this, ::push)
        }
    }

    /** Sends JSON text to the component, queueing it until the page has loaded. */
    fun push(json: String) {
        synchronized(pending) {
            if (!loaded) {
                pending += json
                return
            }
        }
        browser.cefBrowser.executeJavaScript("window.onLessData && window.onLessData($json)", "", 0)
    }

    /** Sets the theme, installs the `less` bridge and flushes data that arrived before the page loaded. */
    private fun onPageReady() {
        val theme = if (JBColor.isBright()) "light" else "dark"
        val js = "document.documentElement.dataset.theme='$theme';" +
            "window.less={open:function(path,line){var msg=JSON.stringify({path:path,line:line||1});${bridge.inject("msg")}}};"
        browser.cefBrowser.executeJavaScript(js, "", 0)
        val queued = synchronized(pending) { loaded = true; pending.toList().also { pending.clear() } }
        queued.forEach(::push)
    }

    /** Handles `less.open(path, line)`: opens the project file at that 1-based line. */
    private fun openInEditor(request: String) {
        val msg = runCatching { JsonParser.parseString(request).asJsonObject }.getOrNull() ?: return
        val path = baseDir().resolve(msg.get("path")?.asString ?: return).normalize().toString()
        val line = (msg.get("line")?.asInt ?: 1).coerceAtLeast(1)
        ApplicationManager.getApplication().invokeLater {
            val target = LocalFileSystem.getInstance().refreshAndFindFileByPath(path) ?: return@invokeLater
            OpenFileDescriptor(project, target, line - 1, 0).navigate(true)
        }
    }

    /** Project directory that relative paths and commands use. */
    private fun baseDir(): Path = Paths.get(project.basePath ?: System.getProperty("user.home"))

    override fun getComponent(): JComponent = browser.component
    override fun getPreferredFocusedComponent(): JComponent = browser.component
    override fun getName(): String = spec.title
    override fun getFile(): VirtualFile = file
    override fun setState(state: FileEditorState) = Unit
    override fun isModified(): Boolean = false
    override fun isValid(): Boolean = true
    override fun addPropertyChangeListener(listener: PropertyChangeListener) = Unit
    override fun removePropertyChangeListener(listener: PropertyChangeListener) = Unit

    /** Unregisters the view; browser, bridge and data source are children and stop with it. */
    override fun dispose() {
        ViewRegistry.getInstance(project).editors.remove(spec.title, this)
    }
}
