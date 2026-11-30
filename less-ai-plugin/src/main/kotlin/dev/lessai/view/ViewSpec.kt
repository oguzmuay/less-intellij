package dev.lessai.view

/** What a view tab shows: a library component fed by exactly one data source. */
data class ViewSpec(
    /** Folder name under the component library, e.g. "progress". */
    val component: String,
    /** Tab title; also the view's id for later data pushes. */
    val title: String,
    /** Inline JSON pushed once. */
    val data: String? = null,
    /** Shell command run in the project dir; each stdout JSON line is pushed. */
    val command: String? = null,
    /** File (project-relative or absolute) re-read whenever it changes. */
    val file: String? = null,
    /** URL polled every [everyMs]. */
    val url: String? = null,
    val everyMs: Int = 1000,
)
