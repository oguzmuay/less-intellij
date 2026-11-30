package dev.lessai.view

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.io.path.isDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name

/** The shared view component library: `~/.less/components/<name>/{index.html,README.md}`. */
object ComponentLibrary {

    /** Library root; scripts/install.sh links it to the repo's `components/` folder. */
    val dir: Path = Paths.get(System.getProperty("user.home"), ".less", "components")

    private val NAME = Regex("[a-z0-9][a-z0-9-]*")

    /** Every component with its README (the data contract), sorted by name. */
    fun list(): List<Pair<String, String>> {
        if (!dir.isDirectory()) return emptyList()
        return dir.listDirectoryEntries()
            .filter { Files.isRegularFile(it.resolve("index.html")) }
            .sortedBy { it.name }
            .map { it.name to (runCatching { Files.readString(it.resolve("README.md")) }.getOrDefault("")) }
    }

    /** index.html of [name], or null if the component does not exist. */
    fun indexOf(name: String): Path? =
        dir.resolve(name).resolve("index.html").takeIf { NAME.matches(name) && Files.isRegularFile(it) }

    /** Creates or overwrites a component; fails on a name that is not lower-kebab-case. */
    fun save(name: String, html: String, readme: String) {
        require(NAME.matches(name)) { "Component name must be lower-kebab-case: $name" }
        val target = dir.resolve(name)
        Files.createDirectories(target)
        Files.writeString(target.resolve("index.html"), html)
        Files.writeString(target.resolve("README.md"), readme)
    }
}
