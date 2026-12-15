package dev.less.iforge.lint

import dev.iforge.core.PipelineKind
import dev.iforge.core.lint.LintResult
import dev.iforge.core.lint.Linters
import dev.iforge.core.process.Processes
import dev.less.iforge.settings.IForgeSettings
import java.util.Collections

/** Runs the core linters with the IDE settings; caches recent results so the annotator and the preview lint once. */
object PipelineLint {
    private const val CACHE_SIZE = 16
    private val cache: MutableMap<String, LintResult> = Collections.synchronizedMap(
        object : LinkedHashMap<String, LintResult>(CACHE_SIZE, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, LintResult>) = size > CACHE_SIZE
        },
    )

    /** Lints [text] (blocking; call off the EDT). Successful results are cached by kind, file name, text and settings. */
    fun lint(kind: PipelineKind, fileName: String, text: String): LintResult {
        val settings = IForgeSettings.getInstance().lintSettings()
        val key = "$kind\u0000$fileName\u0000${settings.actionlintPath}\u0000$text"
        cache[key]?.let { return it }
        return Linters.forKind(kind, settings).lint(text, fileName).also { if (it.available) cache[key] = it }
    }

    /** Short linter name for messages. Example: GITHUB_ACTIONS -> "actionlint", GITLAB_CI -> "schema" */
    fun linterName(kind: PipelineKind): String = if (kind == PipelineKind.GITHUB_ACTIONS) "actionlint" else "schema"

    /** True when [kind] needs actionlint and it cannot be found. */
    fun actionlintMissing(kind: PipelineKind): Boolean =
        kind == PipelineKind.GITHUB_ACTIONS && Processes.find("actionlint", IForgeSettings.getInstance().lintSettings().actionlintPath) == null

    /** Drops cached results (settings changed, e.g. actionlint was installed). */
    fun clear() = cache.clear()
}
