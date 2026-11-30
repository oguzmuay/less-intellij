package dev.lessai.view

import com.intellij.testFramework.LightVirtualFile

/** In-memory file that stands for one open view tab; it is never written to disk. */
class ViewFile(val spec: ViewSpec) : LightVirtualFile(spec.title) {
    init {
        isWritable = false
    }
}
