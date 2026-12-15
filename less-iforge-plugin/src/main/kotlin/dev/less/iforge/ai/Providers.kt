package dev.less.iforge.ai

import com.intellij.openapi.util.IconLoader
import dev.iforge.core.agent.Agents
import dev.iforge.core.agent.ModelInfo
import dev.iforge.core.agent.ProviderId
import dev.less.iforge.settings.IForgeSettings
import java.time.Duration
import javax.swing.Icon

/** Whether a provider can be used right now, its models, and otherwise why not. */
data class ProviderStatus(val id: ProviderId, val models: List<ModelInfo>, val reason: String?) {
    /** True when the provider answered (CLI found / server reachable). */
    val available: Boolean get() = reason == null
}

/** Display names, brand icons and availability checks of the AI providers. */
object Providers {
    private val ollama = IconLoader.getIcon("/icons/ollama.svg", Providers::class.java)
    private val claude = IconLoader.getIcon("/icons/claude.svg", Providers::class.java)
    private val codex = IconLoader.getIcon("/icons/codex.svg", Providers::class.java)
    private val gemini = IconLoader.getIcon("/icons/gemini.svg", Providers::class.java)

    /** Name shown in the panel. Example: OLLAMA_LOCAL -> "Ollama (local)" */
    fun label(id: ProviderId): String = when (id) {
        ProviderId.OLLAMA_LOCAL -> "Ollama (local)"
        ProviderId.OLLAMA_CLOUD -> "Ollama (cloud)"
        ProviderId.CLAUDE -> "Claude"
        ProviderId.CODEX -> "Codex"
        ProviderId.GEMINI -> "Gemini"
    }

    /** Brand icon (Simple Icons marks). */
    fun icon(id: ProviderId): Icon = when (id) {
        ProviderId.OLLAMA_LOCAL, ProviderId.OLLAMA_CLOUD -> ollama
        ProviderId.CLAUDE -> claude
        ProviderId.CODEX -> codex
        ProviderId.GEMINI -> gemini
    }

    /** Asks the provider for its models (blocking, short timeout); failures become the unavailability reason. */
    fun check(id: ProviderId): ProviderStatus {
        val settings = IForgeSettings.getInstance()
        if (id == ProviderId.OLLAMA_CLOUD && settings.ollamaApiKey.isNullOrBlank()) {
            return ProviderStatus(id, emptyList(), "API key not set (Settings > Tools > iForge)")
        }
        return try {
            val config = settings.agentConfig(id, null).copy(requestTimeout = Duration.ofSeconds(5))
            ProviderStatus(id, Agents.modelsBlocking(config), null)
        } catch (e: Exception) {
            ProviderStatus(id, emptyList(), e.message ?: e.toString())
        }
    }
}
