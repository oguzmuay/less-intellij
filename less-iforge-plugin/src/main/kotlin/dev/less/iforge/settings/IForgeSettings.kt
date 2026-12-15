package dev.less.iforge.settings

import com.intellij.credentialStore.CredentialAttributes
import com.intellij.credentialStore.generateServiceName
import com.intellij.ide.passwordSafe.PasswordSafe
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.util.messages.Topic
import dev.iforge.core.agent.AgentConfig
import dev.iforge.core.agent.ProviderId
import dev.iforge.core.change.EditMode
import dev.iforge.core.lint.LintSettings
import dev.iforge.core.loop.LoopLimits
import java.time.Duration

/** Application-wide iForge settings (Settings > Tools > iForge); the Ollama cloud API key lives in PasswordSafe. */
@Service(Service.Level.APP)
@State(name = "IForgeSettings", storages = [Storage("iforge.xml")])
class IForgeSettings : PersistentStateComponent<IForgeSettingsState> {
    private var state = IForgeSettingsState()

    /** The persisted state. */
    override fun getState(): IForgeSettingsState = state

    /** Restores persisted state. */
    override fun loadState(loaded: IForgeSettingsState) {
        state = loaded
    }

    /** Ollama cloud API key from PasswordSafe, or null. */
    var ollamaApiKey: String?
        get() = PasswordSafe.instance.getPassword(API_KEY)
        set(value) = PasswordSafe.instance.setPassword(API_KEY, value?.takeIf { it.isNotBlank() })

    /** Agent config for [provider]/[model] from the current settings. */
    fun agentConfig(provider: ProviderId, model: String?): AgentConfig =
        agentConfigOf(state, provider, model, if (provider == ProviderId.OLLAMA_CLOUD) ollamaApiKey else null)

    /** Loop limits from the current settings. */
    fun limits(): LoopLimits = limitsOf(state)

    /** Linter settings from the current settings. */
    fun lintSettings(): LintSettings = LintSettings(state.actionlintPath.blankToNull())

    /** Tells listeners (preview, panel, banner) that settings were applied. */
    fun fireChanged() = ApplicationManager.getApplication().messageBus.syncPublisher(TOPIC).settingsChanged()

    companion object {
        val TOPIC = Topic.create("iForge settings", IForgeSettingsListener::class.java)
        private val API_KEY = CredentialAttributes(generateServiceName("iForge", "ollama-cloud-api-key"))

        /** The application instance. */
        fun getInstance(): IForgeSettings = ApplicationManager.getApplication().getService(IForgeSettings::class.java)

        /**
         * Maps settings to the core agent config; blank paths/URLs mean "provider default".
         * Example: (CLAUDE, "opus") -> AgentConfig(CLAUDE, "opus", binaryPath=claudePath, claudeConfigDir=...)
         */
        fun agentConfigOf(s: IForgeSettingsState, provider: ProviderId, model: String?, apiKey: String?): AgentConfig = AgentConfig(
            provider = provider,
            model = model.blankToNull(),
            baseUrl = when (provider) {
                ProviderId.OLLAMA_LOCAL -> s.ollamaLocalUrl.blankToNull()
                ProviderId.OLLAMA_CLOUD -> s.ollamaCloudUrl.blankToNull()
                else -> null
            },
            apiKey = apiKey.takeIf { provider == ProviderId.OLLAMA_CLOUD }.blankToNull(),
            binaryPath = when (provider) {
                ProviderId.CLAUDE -> s.claudePath.blankToNull()
                ProviderId.CODEX -> s.codexPath.blankToNull()
                ProviderId.GEMINI -> s.geminiPath.blankToNull()
                else -> null
            },
            claudeConfigDir = s.claudeConfigDir.blankToNull().takeIf { provider == ProviderId.CLAUDE },
            requestTimeout = Duration.ofSeconds(s.requestTimeoutSec.coerceAtLeast(1).toLong()),
        )

        /** Loop limits; values below 1 are raised to 1. */
        fun limitsOf(s: IForgeSettingsState): LoopLimits = LoopLimits(
            s.maxAttempts.coerceAtLeast(1),
            Duration.ofSeconds(s.totalTimeoutSec.coerceAtLeast(1).toLong()),
            Duration.ofSeconds(s.requestTimeoutSec.coerceAtLeast(1).toLong()),
        )

        private fun String?.blankToNull(): String? = this?.trim()?.takeIf { it.isNotEmpty() }
    }
}

/** Persisted fields of [IForgeSettings]; blank strings mean "use the default". */
class IForgeSettingsState {
    var actionlintPath: String = ""
    var ollamaLocalUrl: String = "http://localhost:11434"
    var ollamaCloudUrl: String = "https://ollama.com"
    var claudePath: String = ""
    var codexPath: String = ""
    var geminiPath: String = ""
    var claudeConfigDir: String = ""
    var defaultProvider: ProviderId = ProviderId.OLLAMA_LOCAL
    var defaultModel: String = "qwen3.6:35b-a3b-coding"
    var defaultMode: EditMode = EditMode.MANUAL
    var maxAttempts: Int = 3
    var totalTimeoutSec: Int = 600
    var requestTimeoutSec: Int = 300
}

/** Notified after iForge settings were applied. */
fun interface IForgeSettingsListener {
    /** Settings changed; re-read whatever depends on them. */
    fun settingsChanged()
}
