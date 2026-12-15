package dev.less.iforge.settings

import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.components.StoragePathMacros
import com.intellij.openapi.project.Project
import dev.iforge.core.agent.ProviderId
import dev.iforge.core.change.EditMode

/** Per-project choices remembered by the AI panel: edit mode and last provider/model. */
@Service(Service.Level.PROJECT)
@State(name = "IForgeProject", storages = [Storage(StoragePathMacros.WORKSPACE_FILE)])
class IForgeProjectState : PersistentStateComponent<IForgeProjectStateData> {
    private var data = IForgeProjectStateData()

    /** The persisted state. */
    override fun getState(): IForgeProjectStateData = data

    /** Restores persisted state. */
    override fun loadState(loaded: IForgeProjectStateData) {
        data = loaded
    }

    /** Edit mode of this project; falls back to the default mode from settings. */
    var mode: EditMode
        get() = data.mode ?: IForgeSettings.getInstance().state.defaultMode
        set(value) {
            data.mode = value
        }

    /** Last provider picked in the panel, else the default from settings. */
    var provider: ProviderId
        get() = data.provider ?: IForgeSettings.getInstance().state.defaultProvider
        set(value) {
            data.provider = value
        }

    /** Last model picked in the panel, else the default from settings. */
    var model: String
        get() = data.model ?: IForgeSettings.getInstance().state.defaultModel
        set(value) {
            data.model = value
        }

    companion object {
        /** The instance of [project]. */
        fun getInstance(project: Project): IForgeProjectState = project.getService(IForgeProjectState::class.java)
    }
}

/** Persisted fields of [IForgeProjectState]; null = not chosen yet. */
class IForgeProjectStateData {
    var mode: EditMode? = null
    var provider: ProviderId? = null
    var model: String? = null
}
