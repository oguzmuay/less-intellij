package dev.less.iforge.ai

import com.intellij.icons.AllIcons
import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.fileEditor.FileEditorManagerEvent
import com.intellij.openapi.fileEditor.FileEditorManagerListener
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.ComboBox
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.ui.AnimatedIcon
import com.intellij.ui.ColoredListCellRenderer
import com.intellij.ui.SimpleTextAttributes
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextArea
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.panel
import com.intellij.util.ui.JBFont
import com.intellij.util.ui.JBUI
import com.intellij.util.ui.UIUtil
import dev.iforge.core.PipelineKind
import dev.iforge.core.agent.Agents
import dev.iforge.core.agent.ChatMessage
import dev.iforge.core.agent.ModelInfo
import dev.iforge.core.agent.ProposeRequest
import dev.iforge.core.agent.ProviderId
import dev.iforge.core.change.Change
import dev.iforge.core.change.ChangeStatus
import dev.iforge.core.change.EditMode
import dev.iforge.core.lint.Linters
import dev.iforge.core.lint.Severity
import dev.iforge.core.loop.FixLoop
import dev.iforge.core.loop.LoopEvent
import dev.iforge.core.loop.LoopResult
import dev.iforge.core.loop.StopReason
import dev.less.iforge.changes.IForgeChangeListener
import dev.less.iforge.changes.IForgeChanges
import dev.less.iforge.changes.ProjectPipelines
import dev.less.iforge.lint.PipelineLint
import dev.less.iforge.settings.IForgeProjectState
import dev.less.iforge.settings.IForgeSettings
import dev.less.iforge.settings.IForgeSettingsListener
import java.awt.BorderLayout
import java.awt.CardLayout
import java.awt.FlowLayout
import java.awt.event.ActionEvent
import java.awt.event.KeyEvent
import javax.swing.AbstractAction
import javax.swing.JButton
import javax.swing.JList
import javax.swing.JPanel
import javax.swing.KeyStroke
import javax.swing.Timer
import javax.swing.text.DefaultEditorKit

/** The "iForge AI" tool window: target file, provider/model, Auto|Manual, conversation + fix-loop timeline, input. */
class AiPanel(private val project: Project, parent: Disposable) : JPanel(CardLayout()) {
    private val settings = IForgeSettings.getInstance()
    private val projectState = IForgeProjectState.getInstance(project)
    private val changes = IForgeChanges.getInstance(project)
    private val sessions = mutableMapOf<String, AiSession>()
    private var session: AiSession? = null
    private val statuses = mutableMapOf<ProviderId, ProviderStatus>()

    private val targetLabel = JBLabel().apply { font = JBFont.label().asBold() }
    private val kindLabel = JBLabel().apply { foreground = UIUtil.getContextHelpForeground() }
    private val stopButton = JButton("Stop", AllIcons.Actions.Suspend).apply { isEnabled = false }
    private val providerCombo = ComboBox(ProviderId.entries.toTypedArray())
    private val modelCombo = ComboBox<ModelInfo>()
    private val timelineHolder = JBScrollPane().apply { border = JBUI.Borders.customLineTop(JBUI.CurrentTheme.ToolWindow.borderColor()) }
    private val input = JBTextArea(3, 20).apply { lineWrap = true; wrapStyleWord = true; border = JBUI.Borders.empty(6, 8) }
    private val sendButton = JButton(AllIcons.Actions.Execute).apply { toolTipText = "Send (Enter)" }
    private val footer = JBLabel().apply { font = JBFont.small(); foreground = UIUtil.getContextHelpForeground() }
    private val emptyOpenButton = JButton()
    private val elapsedTimer = Timer(1000) { updateFooter() }
    private var lastProvider: ProviderId = projectState.provider

    init {
        add(mainView(), MAIN)
        add(emptyView(), EMPTY)
        providerCombo.renderer = providerRenderer()
        providerCombo.selectedItem = lastProvider
        providerCombo.addActionListener { onProviderPicked() }
        modelCombo.renderer = modelRenderer()
        modelCombo.addActionListener { (modelCombo.selectedItem as? ModelInfo)?.let { projectState.model = it.name } }
        stopButton.addActionListener { session?.handle?.cancel() }
        sendButton.addActionListener { send() }
        installKeys()
        val connection = project.messageBus.connect(parent)
        connection.subscribe(FileEditorManagerListener.FILE_EDITOR_MANAGER, object : FileEditorManagerListener {
            override fun selectionChanged(event: FileEditorManagerEvent) = followEditor(event.newFile)
        })
        connection.subscribe(IForgeChanges.TOPIC, IForgeChangeListener { c -> ApplicationManager.getApplication().invokeLater { onChange(c) } })
        ApplicationManager.getApplication().messageBus.connect(parent)
            .subscribe(IForgeSettings.TOPIC, IForgeSettingsListener { ApplicationManager.getApplication().invokeLater { refreshProviders() } })
        com.intellij.openapi.util.Disposer.register(parent) { elapsedTimer.stop(); sessions.values.forEach { it.handle?.cancel() } }
        followEditor(FileEditorManager.getInstance(project).selectedFiles.firstOrNull())
        refreshProviders()
        updateFooter()
    }

    private fun mainView(): JPanel {
        val header = panel {
            row("Target") {
                cell(targetLabel)
                cell(kindLabel)
                cell(stopButton).align(AlignX.RIGHT).resizableColumn()
            }
            row("Model") {
                cell(providerCombo)
                cell(modelCombo)
            }
            row("Mode") {
                segmentedButton(EditMode.entries) { text = if (it == EditMode.AUTO) "Auto" else "Manual" }.apply {
                    selectedItem = projectState.mode
                    whenItemSelectedFromUi { projectState.mode = it }
                }
            }
        }.apply { border = JBUI.Borders.empty(8, 12) }
        val inputBox = JPanel(BorderLayout()).apply {
            border = JBUI.Borders.customLine(JBUI.CurrentTheme.Focus.defaultButtonColor().darker(), 1)
            add(input, BorderLayout.CENTER)
            add(JPanel(FlowLayout(FlowLayout.RIGHT, 4, 4)).apply { isOpaque = false; add(sendButton) }, BorderLayout.SOUTH)
        }
        val bottom = JPanel(BorderLayout(0, JBUI.scale(6))).apply {
            border = JBUI.Borders.empty(8, 12)
            add(inputBox, BorderLayout.CENTER)
            add(footer, BorderLayout.SOUTH)
        }
        return JPanel(BorderLayout()).apply {
            add(header, BorderLayout.NORTH)
            add(timelineHolder, BorderLayout.CENTER)
            add(bottom, BorderLayout.SOUTH)
        }
    }

    private fun emptyView(): JPanel {
        emptyOpenButton.addActionListener {
            ProjectPipelines.list(project).firstOrNull()?.let { ref ->
                ProjectPipelines.find(project, ref.path)?.let { FileEditorManager.getInstance(project).openFile(it, true) }
            }
        }
        val content = panel {
            row { icon(AllIcons.General.GearPlain).align(AlignX.CENTER) }
            row { label("No pipeline file open").bold().align(AlignX.CENTER) }
            row { comment("Open a workflow file<br><code>.github/workflows/*.yml</code><br>to start").align(AlignX.CENTER) }
            row { cell(emptyOpenButton).align(AlignX.CENTER) }
        }
        return JPanel(java.awt.GridBagLayout()).apply { add(content) }
    }

    /** Enter sends, Shift+Enter inserts a newline. */
    private fun installKeys() {
        input.inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "iforge.send")
        input.inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, KeyEvent.SHIFT_DOWN_MASK), DefaultEditorKit.insertBreakAction)
        input.actionMap.put("iforge.send", object : AbstractAction() {
            override fun actionPerformed(e: ActionEvent) = send()
        })
    }

    /** Targets the selected pipeline file; a real non-pipeline file shows the empty state, diff/virtual tabs keep the target. */
    private fun followEditor(file: VirtualFile?) {
        val kind = ProjectPipelines.kindOf(project, file)
        if (file != null && kind != null) {
            val path = ProjectPipelines.relativePath(project, file)!!
            showSession(sessions.getOrPut(path) { AiSession(path, kind) }, file)
        } else if (file == null || ProjectPipelines.relativePath(project, file) != null) {
            if (session?.running == true) return
            session = null
            val first = ProjectPipelines.list(project).firstOrNull()
            emptyOpenButton.text = first?.let { "Open ${it.path.substringAfterLast('/')}" }.orEmpty()
            emptyOpenButton.isVisible = first != null
            (layout as CardLayout).show(this, EMPTY)
        }
    }

    private fun showSession(s: AiSession, file: VirtualFile) {
        session = s
        targetLabel.icon = file.fileType.icon
        targetLabel.text = file.name
        kindLabel.text = s.kind.displayName
        timelineHolder.setViewportView(s.timeline)
        changes.pending(s.path)?.let { onChange(it) }
        updateRunState()
        (layout as CardLayout).show(this, MAIN)
    }

    /** Checks all providers in the background and fills the combos as answers arrive. */
    private fun refreshProviders() {
        ProviderId.entries.forEach { id ->
            ApplicationManager.getApplication().executeOnPooledThread {
                val status = Providers.check(id)
                ApplicationManager.getApplication().invokeLater {
                    statuses[id] = status
                    providerCombo.repaint()
                    if (id == providerCombo.selectedItem) fillModels(status)
                }
            }
        }
    }

    /** Reverts the pick when the provider is known to be unavailable; else remembers it and loads its models. */
    private fun onProviderPicked() {
        val id = providerCombo.selectedItem as? ProviderId ?: return
        val status = statuses[id]
        if (status != null && !status.available) {
            providerCombo.selectedItem = lastProvider
            footer.text = "${Providers.label(id)}: ${status.reason}"
            return
        }
        lastProvider = id
        projectState.provider = id
        fillModels(status)
    }

    private fun fillModels(status: ProviderStatus?) {
        val models = status?.models.orEmpty()
        modelCombo.removeAllItems()
        models.forEach(modelCombo::addItem)
        (models.firstOrNull { it.name == projectState.model } ?: models.firstOrNull())?.let { modelCombo.selectedItem = it }
        updateRunState()
    }

    private fun providerRenderer() = object : ColoredListCellRenderer<ProviderId>() {
        override fun customizeCellRenderer(list: JList<out ProviderId>, value: ProviderId?, index: Int, selected: Boolean, hasFocus: Boolean) {
            value ?: return
            icon = Providers.icon(value)
            val status = statuses[value]
            val unavailable = status != null && !status.available
            append(Providers.label(value), if (unavailable) SimpleTextAttributes.GRAYED_ATTRIBUTES else SimpleTextAttributes.REGULAR_ATTRIBUTES)
            if (index >= 0 && unavailable) append("  ${status!!.reason}", SimpleTextAttributes.GRAYED_SMALL_ATTRIBUTES)
            if (index >= 0 && status == null) append("  checking…", SimpleTextAttributes.GRAYED_SMALL_ATTRIBUTES)
        }
    }

    private fun modelRenderer() = object : ColoredListCellRenderer<ModelInfo>() {
        override fun customizeCellRenderer(list: JList<out ModelInfo>, value: ModelInfo?, index: Int, selected: Boolean, hasFocus: Boolean) {
            value ?: return
            append(value.name)
            val ollama = providerCombo.selectedItem == ProviderId.OLLAMA_LOCAL || providerCombo.selectedItem == ProviderId.OLLAMA_CLOUD
            if (ollama && value.supportsTools) append("  · tools", SimpleTextAttributes.GRAYED_SMALL_ATTRIBUTES)
        }
    }

    /** Starts a fix loop for the input text on the current target. */
    private fun send() {
        val s = session ?: return
        val instruction = input.text.trim()
        if (instruction.isEmpty() || s.running) return
        val provider = providerCombo.selectedItem as? ProviderId ?: return
        val status = statuses[provider]
        if (status?.available != true) {
            footer.text = "${Providers.label(provider)}: ${status?.reason ?: "still checking…"}"
            return
        }
        val model = (modelCombo.selectedItem as? ModelInfo)?.name
        val original = changes.read(s.path) ?: return
        input.text = ""
        s.timeline.add(Rows.user(instruction))
        s.timeline.add(Rows.caption("Fix loop"))
        s.startedAt = System.nanoTime()
        s.lastDurationMs = null
        val source = Providers.label(provider).substringBefore(" (") + (model?.takeIf { it != "default" }?.let { " · $it" } ?: "")
        val loopView = LoopView(s, model ?: Providers.label(provider))
        s.starting = true
        updateRunState()
        ApplicationManager.getApplication().executeOnPooledThread {
            val kind = s.kind
            val config = settings.agentConfig(provider, model)
            val linter = Linters.forKind(kind, settings.lintSettings())
            val request = ProposeRequest(kind, s.path, original, instruction, PipelineLint.lint(kind, s.path, original).issues, s.history.toList())
            val handle = FixLoop(Agents.create(config, linter), linter, settings.limits()).start(request, { event ->
                ApplicationManager.getApplication().invokeLater { loopView.on(event, instruction, original, source) }
            })
            ApplicationManager.getApplication().invokeLater {
                s.starting = false
                if (!loopView.finished) s.handle = handle
                updateRunState()
            }
        }
    }

    /** Renders one loop's events into its session timeline (EDT). */
    private inner class LoopView(private val s: AiSession, private val model: String) {
        private var step: Rows.Step? = null
        private var lastIssues = 0
        private var summary = ""
        private val linterName = PipelineLint.linterName(s.kind)

        /** Set once Finished arrived, so a late handle is not registered as running. */
        var finished = false

        fun on(event: LoopEvent, instruction: String, original: String, source: String) {
            when (event) {
                is LoopEvent.AttemptStarted -> {
                    val doing = if (event.attempt == 1) "asking $model" else "fixing $lastIssues issue${if (lastIssues == 1) "" else "s"}"
                    step = Rows.Step(AnimatedIcon.Default.INSTANCE, "Attempt ${event.attempt}/${event.max} — $doing", null).also { s.timeline.add(it) }
                }
                is LoopEvent.ProposalReceived -> {
                    summary = event.summary
                    step?.update(AllIcons.General.InspectionsOK, "Attempt ${event.attempt} — proposal received", "%.1fs · %s".format(event.elapsedMs / 1000.0, model))
                }
                is LoopEvent.Linted -> {
                    val errors = event.issues.count { it.severity == Severity.ERROR }
                    lastIssues = event.issues.size
                    if (errors == 0) {
                        val warnings = event.issues.size
                        s.timeline.add(Rows.Step(AllIcons.General.InspectionsOK, "$linterName: clean ✓", if (warnings == 0) "no issues" else "$warnings warning(s)"))
                    } else {
                        val row = Rows.Step(AllIcons.General.Error, "$linterName: ${event.issues.size} issue${if (event.issues.size == 1) "" else "s"}", null)
                        row.addDetail(Rows.issues(event.issues.map { "L${it.line} › ${it.message}" }))
                        s.timeline.add(row)
                    }
                }
                is LoopEvent.Finished -> finish(event.result, instruction, original, source)
            }
        }

        private fun finish(result: LoopResult, instruction: String, original: String, source: String) {
            finished = true
            s.handle = null
            s.starting = false
            s.lastDurationMs = (System.nanoTime() - s.startedAt) / 1_000_000
            updateRunState()
            // The attempt that never got an answer stops spinning.
            if (result.yaml == null || result.stop in setOf(StopReason.TIMEOUT, StopReason.CANCELLED, StopReason.ERROR)) {
                step?.takeIf { !it.done }?.update(AllIcons.General.Error, "Attempt ${result.attempts} — no answer", result.error)
            }
            s.history += ChatMessage("user", instruction)
            s.history += ChatMessage("assistant", summary.ifBlank { result.error ?: result.stop.name })
            val yaml = result.yaml
            when {
                result.stop == StopReason.CANCELLED && yaml == null -> s.timeline.add(Rows.Step(AllIcons.Actions.Suspend, "Stopped", null))
                yaml == null -> s.timeline.add(Rows.Step(AllIcons.General.Error, "Failed", result.error ?: result.stop.name))
                yaml == original -> s.timeline.add(Rows.Step(AllIcons.General.Information, "No changes proposed", summary.ifBlank { null }))
                else -> {
                    notice(result)?.let { (icon, title, sub) -> s.timeline.add(Rows.Step(icon, title, sub)) }
                    val change = changes.propose(s.path, original, yaml, result.issues, summary, source)
                    if (result.stop == StopReason.CLEAN && projectState.mode == EditMode.AUTO) {
                        if (changes.read(s.path) == original) changes.apply(change.id)
                        else s.timeline.add(Rows.Step(AllIcons.General.Warning, "File changed while the AI worked", "Review the proposal instead of applying it automatically"))
                    }
                }
            }
        }

        /** Why a proposal waits for the user, or null when Auto will apply it. */
        private fun notice(result: LoopResult): Triple<javax.swing.Icon, String, String?>? = when (result.stop) {
            StopReason.CLEAN -> if (projectState.mode == EditMode.AUTO) null
            else Triple(AllIcons.General.User, "Waiting for your approval (Manual mode)", "Review the proposal in the Preview tab")
            StopReason.MAX_ATTEMPTS -> Triple(AllIcons.General.Warning, "Stopped after ${result.attempts} attempts — ${result.issues.size} issue(s) remain", "Not applied automatically; review the proposal")
            StopReason.TIMEOUT -> Triple(AllIcons.General.Warning, "Time limit reached", "Not applied automatically; review the last proposal")
            StopReason.CANCELLED -> Triple(AllIcons.Actions.Suspend, "Stopped", "Review the last proposal")
            StopReason.LINTER_UNAVAILABLE -> Triple(AllIcons.General.Warning, "Linter unavailable", result.error ?: "Review the proposal")
            StopReason.ERROR -> Triple(AllIcons.General.Error, "Error", result.error)
        }
    }

    /** Adds or updates the proposal block of [change] in its file's session. */
    private fun onChange(change: Change) {
        val s = sessions[change.path] ?: ProjectPipelines.kindOf(project, ProjectPipelines.find(project, change.path))
            ?.let { kind -> AiSession(change.path, kind).also { sessions[change.path] = it } } ?: return
        val existing = s.changeRows[change.id]
        when (change.status) {
            ChangeStatus.PENDING -> if (existing == null) s.changeRows[change.id] = proposalBlock(s, change)
            ChangeStatus.APPLIED -> (existing ?: proposalBlock(s, change, withButtons = false)).update(AllIcons.General.InspectionsOK, "Applied", change.summary.ifBlank { null })
            ChangeStatus.REJECTED -> existing?.update(AllIcons.Actions.Cancel, "Rejected", change.summary.ifBlank { null })
        }
    }

    private fun proposalBlock(s: AiSession, change: Change, withButtons: Boolean = true): Rows.Step {
        val errors = change.issues.count { it.severity == Severity.ERROR }
        val lint = if (errors == 0) "${PipelineLint.linterName(s.kind)} clean ✓" else "$errors lint error(s)"
        val step = Rows.Step(AllIcons.Actions.Diff, "Proposal ready · $lint", listOfNotNull(change.summary.ifBlank { null }, "by ${change.source}").joinToString("\n"))
        if (withButtons) {
            val buttons = JPanel(FlowLayout(FlowLayout.LEFT, 0, 0)).apply {
                isOpaque = false
                add(JButton("Apply").apply { putClientProperty("JButton.buttonType", "default"); isDefaultCapable = true; addActionListener { changes.apply(change.id) } })
                add(JButton("Reject").apply { addActionListener { changes.reject(change.id) } })
                add(JButton("Code diff").apply { addActionListener { changes.showDiff(change.id) } })
            }
            step.addDetail(buttons)
        }
        s.changeRows[change.id] = step
        s.timeline.add(Rows.card(step))
        return step
    }

    private fun updateRunState() {
        val running = session?.running == true
        stopButton.isEnabled = session?.handle != null
        sendButton.isEnabled = !running
        input.emptyText.text = if (session?.history.isNullOrEmpty()) "Describe a change to this pipeline…" else "Ask a follow-up…"
        if (running) elapsedTimer.start() else elapsedTimer.stop()
        updateFooter()
    }

    private fun updateFooter() {
        val limits = settings.limits()
        val s = session
        val tail = when {
            s == null -> null
            s.running -> "${(System.nanoTime() - s.startedAt) / 1_000_000_000}s elapsed"
            s.lastDurationMs != null -> "done in %.1fs".format(s.lastDurationMs!! / 1000.0)
            else -> null
        }
        footer.text = listOfNotNull("max ${limits.maxAttempts} attempts", "${limits.totalTimeout.toSeconds()}s timeout", tail).joinToString(" · ")
    }

    private companion object {
        const val MAIN = "main"
        const val EMPTY = "empty"

    }
}
