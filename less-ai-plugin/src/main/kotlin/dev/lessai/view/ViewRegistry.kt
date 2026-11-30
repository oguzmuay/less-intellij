package dev.lessai.view

import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import java.util.concurrent.ConcurrentHashMap

/** Open view editors of a project by title, so MCP calls can reach them. */
@Service(Service.Level.PROJECT)
class ViewRegistry {
    val editors = ConcurrentHashMap<String, ViewEditor>()

    companion object {
        fun getInstance(project: Project): ViewRegistry = project.service()
    }
}
