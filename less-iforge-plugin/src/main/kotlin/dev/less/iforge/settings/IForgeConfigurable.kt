package dev.less.iforge.settings

import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory
import com.intellij.openapi.options.BoundConfigurable
import com.intellij.openapi.ui.DialogPanel
import com.intellij.ui.EditorNotifications
import com.intellij.ui.components.JBPasswordField
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.bindIntText
import com.intellij.ui.dsl.builder.bindItem
import com.intellij.ui.dsl.builder.bindText
import com.intellij.ui.dsl.builder.panel
import com.intellij.openapi.project.ProjectManager
import dev.iforge.core.agent.ProviderId
import dev.iforge.core.change.EditMode

/** Settings > Tools > iForge: linter, provider endpoints and binaries, defaults and loop limits. */
class IForgeConfigurable : BoundConfigurable("iForge") {
    private val settings = IForgeSettings.getInstance()
    private val apiKeyField = JBPasswordField()

    /** Builds the form bound to [IForgeSettingsState]. */
    override fun createPanel(): DialogPanel {
        val s = settings.state
        apiKeyField.text = settings.ollamaApiKey.orEmpty()
        val file = FileChooserDescriptorFactory.createSingleFileNoJarsDescriptor()
        val dir = FileChooserDescriptorFactory.createSingleFolderDescriptor()
        return panel {
            group("Linter") {
                row("actionlint path:") {
                    textFieldWithBrowseButton(file).bindText(s::actionlintPath).align(AlignX.FILL)
                        .comment("Empty: /opt/homebrew/bin, /usr/local/bin, ~/.local/bin, then PATH. Install: brew install actionlint")
                }
            }
            group("Providers") {
                row("Ollama local URL:") { textField().bindText(s::ollamaLocalUrl).align(AlignX.FILL) }
                row("Ollama cloud URL:") { textField().bindText(s::ollamaCloudUrl).align(AlignX.FILL) }
                row("Ollama cloud API key:") { cell(apiKeyField).align(AlignX.FILL).comment("Stored in the IDE password safe") }
                row("claude binary:") { textFieldWithBrowseButton(file).bindText(s::claudePath).align(AlignX.FILL) }
                row("Claude config dir:") {
                    textFieldWithBrowseButton(dir).bindText(s::claudeConfigDir).align(AlignX.FILL)
                        .comment("CLAUDE_CONFIG_DIR for the claude CLI; empty = ~/.claude")
                }
                row("codex binary:") { textFieldWithBrowseButton(file).bindText(s::codexPath).align(AlignX.FILL) }
                row("gemini binary:") { textFieldWithBrowseButton(file).bindText(s::geminiPath).align(AlignX.FILL) }
            }
            group("Defaults") {
                row("Provider:") { comboBox(ProviderId.entries.toList()).bindItem({ s.defaultProvider }, { s.defaultProvider = it ?: ProviderId.OLLAMA_LOCAL }) }
                row("Model:") { textField().bindText(s::defaultModel).comment("Empty = first model the provider lists") }
                row("Mode:") {
                    comboBox(EditMode.entries.toList()).bindItem({ s.defaultMode }, { s.defaultMode = it ?: EditMode.MANUAL })
                        .comment("Projects remember the mode last picked in the iForge AI panel")
                }
            }
            group("Fix loop") {
                row("Max attempts:") { intTextField(1..20).bindIntText(s::maxAttempts) }
                row("Total timeout (s):") { intTextField(5..3600).bindIntText(s::totalTimeoutSec) }
                row("Request timeout (s):") { intTextField(5..3600).bindIntText(s::requestTimeoutSec) }
            }
        }
    }

    /** The API key field is not bound, so it counts separately. */
    override fun isModified(): Boolean = super.isModified() || String(apiKeyField.password) != settings.ollamaApiKey.orEmpty()

    /** Saves the form, the API key, and refreshes dependants (banner, preview, panel). */
    override fun apply() {
        super.apply()
        settings.ollamaApiKey = String(apiKeyField.password)
        settings.fireChanged()
        ProjectManager.getInstance().openProjects.forEach { EditorNotifications.getInstance(it).updateAllNotifications() }
    }

    /** Restores the form and the API key field. */
    override fun reset() {
        super.reset()
        apiKeyField.text = settings.ollamaApiKey.orEmpty()
    }
}
