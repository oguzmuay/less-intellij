package dev.less.iforge.changes

import com.intellij.openapi.project.Project
import com.intellij.openapi.project.guessProjectDir
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.openapi.vfs.VirtualFile
import dev.iforge.core.PipelineFiles
import dev.iforge.core.PipelineKind
import dev.iforge.core.change.PipelineFileRef

/** Pipeline files of a project, identified by their path relative to the project directory. */
object ProjectPipelines {

    /** Project-relative path of [file] ('/' separators), or null when it lies outside the project directory. */
    fun relativePath(project: Project, file: VirtualFile): String? {
        val base = project.guessProjectDir() ?: return null
        return VfsUtilCore.getRelativePath(file, base)
    }

    /** Pipeline kind of [file], or null when it is not a pipeline file of [project]. */
    fun kindOf(project: Project, file: VirtualFile?): PipelineKind? =
        file?.takeIf { !it.isDirectory }?.let { relativePath(project, it) }?.let(PipelineFiles::kindOf)

    /** The file at a project-relative [path], or null. */
    fun find(project: Project, path: String): VirtualFile? = project.guessProjectDir()?.findFileByRelativePath(path)

    /** All pipeline files: root-level files plus `.github/workflows/` (the only places [PipelineFiles] accepts). */
    fun list(project: Project): List<PipelineFileRef> {
        val base = project.guessProjectDir() ?: return emptyList()
        val candidates = base.children.toList() + (base.findFileByRelativePath(".github/workflows")?.children?.toList() ?: emptyList())
        return candidates.mapNotNull { f -> relativePath(project, f)?.let { p -> PipelineFiles.kindOf(p)?.let { PipelineFileRef(p, it) } } }
            .sortedBy { it.path }
    }
}
