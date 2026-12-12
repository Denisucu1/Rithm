package app.ritm.core.json

import java.io.File

/** Locates files of the repository (docs/ is shared by every component). */
object RepoFiles {
    val root: File by lazy {
        System.getProperty("ritm.repoRoot")?.let(::File)
            ?: generateSequence(File("").absoluteFile) { it.parentFile }
                .first { File(it, "docs/contract.md").exists() }
    }

    fun file(path: String): File = File(root, path).also { require(it.exists()) { "missing $it" } }
}
