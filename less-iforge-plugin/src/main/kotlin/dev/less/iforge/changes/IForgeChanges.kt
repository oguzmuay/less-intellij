package dev.less.iforge.changes

import com.intellij.diff.DiffContentFactory
import com.intellij.diff.DiffManager
import com.intellij.diff.requests.SimpleDiffRequest
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.components.Service
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.project.Project
import com.intellij.util.messages.Topic
import dev.iforge.core.change.Change
import dev.iforge.core.change.ChangeStatus
import dev.iforge.core.change.ChangeStore
import dev.iforge.core.lint.LintIssue

/** Proposed changes of one project (AI panel and MCP), plus applying, rejecting and diffing them. */
@Service(Service.Level.PROJECT)
class IForgeChanges(private val project: Project) {
    /** Store shared with the MCP tools. */
    val store = ChangeStore()

    /** Records a new pending change and notifies listeners. */
    fun propose(path: String, original: String, proposed: String, issues: List<LintIssue>, summary: String, source: String): Change =
        store.add(path, original, proposed, issues, summary, source).also(::fire)

    /** The newest pending change of [path], or null. */
    fun pending(path: String): Change? = store.list(path, ChangeStatus.PENDING).firstOrNull()

    /** Writes the change into the file (one undo step) and resolves older pending changes of the file as rejected. */
    fun apply(id: String) {
        val change = store.get(id)?.takeIf { it.status == ChangeStatus.PENDING } ?: return
        write(change.path, change.proposed)
        resolve(change, ChangeStatus.APPLIED)
    }

    /** Rejects the change (and older pending changes of the same file). */
    fun reject(id: String) {
        val change = store.get(id)?.takeIf { it.status == ChangeStatus.PENDING } ?: return
        resolve(change, ChangeStatus.REJECTED)
    }

    /** Opens IntelliJ's diff viewer: current (editable) document vs. the proposal. */
    fun showDiff(id: String) {
        val change = store.get(id) ?: return
        val file = ProjectPipelines.find(project, change.path) ?: return
        val document = FileDocumentManager.getInstance().getDocument(file) ?: return
        val factory = DiffContentFactory.getInstance()
        val request = SimpleDiffRequest(
            "iForge: ${change.path}",
            factory.create(project, document),
            factory.create(project, change.proposed, file.fileType),
            "Current",
            "Proposed by ${change.source}",
        )
        ApplicationManager.getApplication().invokeLater { DiffManager.getInstance().showDiff(project, request) }
    }

    /** Current text of a project file (unsaved edits included). */
    fun read(path: String): String? {
        val file = ProjectPipelines.find(project, path) ?: return null
        return ReadAction.compute<String?, RuntimeException> { FileDocumentManager.getInstance().getDocument(file)?.text }
    }

    /** Replaces the text of a project file as one undoable command and saves it; runs on the EDT. */
    fun write(path: String, yaml: String) {
        val file = ProjectPipelines.find(project, path) ?: throw IllegalStateException("file not found: $path")
        ApplicationManager.getApplication().invokeAndWait({
            val documents = FileDocumentManager.getInstance()
            val document = documents.getDocument(file) ?: throw IllegalStateException("not a text file: $path")
            WriteCommandAction.runWriteCommandAction(project, "iForge: Apply Change", null, { document.setText(yaml) })
            documents.saveDocument(document)
        }, ModalityState.defaultModalityState())
    }

    /** Notifies listeners about [change]. */
    fun fire(change: Change) = project.messageBus.syncPublisher(TOPIC).changed(change)

    private fun resolve(change: Change, status: ChangeStatus) {
        store.list(change.path, ChangeStatus.PENDING).filter { it.id != change.id }
            .forEach { fire(store.setStatus(it.id, ChangeStatus.REJECTED)) }
        fire(store.setStatus(change.id, status))
    }

    companion object {
        val TOPIC = Topic.create("iForge changes", IForgeChangeListener::class.java)

        /** The instance of [project]. */
        fun getInstance(project: Project): IForgeChanges = project.getService(IForgeChanges::class.java)
    }
}
