package dev.less.iforge

import dev.iforge.core.agent.ProviderId
import dev.less.iforge.settings.IForgeSettings
import dev.less.iforge.settings.IForgeSettingsState
import java.time.Duration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Settings -> core AgentConfig / LoopLimits mapping. */
class SettingsMappingTest {
    private val state = IForgeSettingsState().apply {
        claudePath = " /opt/claude "
        codexPath = ""
        claudeConfigDir = "/Users/x/.claude-work"
        ollamaCloudUrl = "https://ollama.com"
        requestTimeoutSec = 30
    }

    @Test
    fun `claude gets its binary and config dir, no url or key`() {
        val c = IForgeSettings.agentConfigOf(state, ProviderId.CLAUDE, "opus", "secret")
        assertEquals("/opt/claude", c.binaryPath)
        assertEquals("/Users/x/.claude-work", c.claudeConfigDir)
        assertEquals("opus", c.model)
        assertNull(c.baseUrl)
        assertNull(c.apiKey)
        assertEquals(Duration.ofSeconds(30), c.requestTimeout)
    }

    @Test
    fun `ollama cloud gets url and key, blanks become null`() {
        val c = IForgeSettings.agentConfigOf(state, ProviderId.OLLAMA_CLOUD, " ", "secret")
        assertEquals("https://ollama.com", c.baseUrl)
        assertEquals("secret", c.apiKey)
        assertNull(c.model)
        assertNull(c.claudeConfigDir)
    }

    @Test
    fun `ollama local never gets the cloud key and codex blank path means default`() {
        assertNull(IForgeSettings.agentConfigOf(state, ProviderId.OLLAMA_LOCAL, "gemma3:12b", "secret").apiKey)
        assertEquals("http://localhost:11434", IForgeSettings.agentConfigOf(state, ProviderId.OLLAMA_LOCAL, null, null).baseUrl)
        assertNull(IForgeSettings.agentConfigOf(state, ProviderId.CODEX, null, null).binaryPath)
    }

    @Test
    fun `limits are at least one`() {
        val l = IForgeSettings.limitsOf(IForgeSettingsState().apply { maxAttempts = 0; totalTimeoutSec = -5 })
        assertEquals(1, l.maxAttempts)
        assertEquals(Duration.ofSeconds(1), l.totalTimeout)
        assertEquals(Duration.ofSeconds(300), l.requestTimeout)
    }
}
