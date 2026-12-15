package dev.less.iforge.ai

import dev.iforge.core.PipelineKind
import dev.iforge.core.agent.ChatMessage
import dev.iforge.core.loop.LoopHandle

/** Conversation with the AI about one pipeline file: its timeline rows, chat history and the running loop. */
class AiSession(val path: String, val kind: PipelineKind) {
    /** Rows shown in the panel. */
    val timeline = TimelinePanel()

    /** Earlier turns passed to the agent. */
    val history = mutableListOf<ChatMessage>()

    /** Proposal blocks by change id, updated when the change is applied or rejected. */
    val changeRows = mutableMapOf<String, Rows.Step>()

    /** The running fix loop, or null. */
    var handle: LoopHandle? = null

    /** Start of the running loop (System.nanoTime) or of the last one. */
    var startedAt: Long = 0

    /** Duration of the last finished loop in ms, or null. */
    var lastDurationMs: Long? = null

    /** True while the agent for a new loop is being created (before [handle] exists). */
    var starting = false

    /** True while a loop runs. */
    val running: Boolean get() = handle != null || starting
}
