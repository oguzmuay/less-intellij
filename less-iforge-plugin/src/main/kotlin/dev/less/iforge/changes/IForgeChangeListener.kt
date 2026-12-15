package dev.less.iforge.changes

import dev.iforge.core.change.Change

/** Notified (on any thread) when a change was proposed, applied or rejected. */
fun interface IForgeChangeListener {
    /** [change] is the new state of the change. */
    fun changed(change: Change)
}
