package com.devwithzachary.completelinuxinstaller.ui.screens.editor

import com.devwithzachary.completelinuxinstaller.engine.ContainerManager
import java.io.File

/** A program a file type needs in the container, and the Software package that installs it. */
data class ToolReq(
    val recipeId: String,
    val title: String,
    /** Guest paths: the tool is there if any of them exists. */
    val anyOf: List<String>
)

object EditorTools {

    private val RUST = ToolReq(
        "rust_dev", "Rust & Cargo",
        listOf("/usr/bin/rustc", "/usr/local/bin/rustc", "/root/.cargo/bin/rustc")
    )
    private val RUST_ANALYZER = ToolReq(
        "rust_analyzer", "Rust Analyzer",
        listOf("/usr/bin/rust-analyzer", "/usr/local/bin/rust-analyzer", "/root/.cargo/bin/rust-analyzer")
    )
    private val C_CPP = ToolReq(
        "c_cpp_dev", "C/C++ tools",
        listOf("/usr/bin/gcc", "/usr/bin/g++", "/usr/bin/clang", "/usr/bin/cc")
    )
    private val PYTHON = ToolReq("python_dev", "Python", listOf("/usr/bin/python3", "/usr/local/bin/python3"))
    private val NODE = ToolReq("node_dev", "Node.js", listOf("/usr/bin/node", "/usr/local/bin/node"))
    private val GO = ToolReq("go_dev", "Go", listOf("/usr/bin/go", "/usr/local/go/bin/go", "/usr/local/bin/go"))
    private val PHP = ToolReq("php_dev", "PHP", listOf("/usr/bin/php"))
    private val RUBY = ToolReq("ruby_dev", "Ruby", listOf("/usr/bin/ruby"))

    fun extensionOf(fileName: String): String = fileName.substringAfterLast('.', "").lowercase()

    /** What it takes to run a file of this name; null when nothing needs installing. */
    fun runRequirement(fileName: String): ToolReq? = when (extensionOf(fileName)) {
        "rs" -> RUST
        "c", "cc", "cpp", "cxx" -> C_CPP
        "py" -> PYTHON
        "js", "mjs", "cjs", "ts" -> NODE
        "go" -> GO
        "php" -> PHP
        "rb" -> RUBY
        else -> null
    }

    /** What the language server of this file type needs on top of [runRequirement]. */
    fun lspRequirement(fileName: String): ToolReq? = when (extensionOf(fileName)) {
        "rs" -> RUST_ANALYZER
        else -> null
    }

    fun isInstalled(rootfs: File, req: ToolReq): Boolean =
        req.anyOf.any { ContainerManager.fileOrGuestSymlinkExists(rootfs, it) }

    /** The tools missing in [rootfs] for this file; the language server's are asked for only when [withLsp]. */
    fun missing(rootfs: File, fileName: String, withLsp: Boolean): List<ToolReq> {
        val needed = buildList {
            runRequirement(fileName)?.let { add(it) }
            if (withLsp) lspRequirement(fileName)?.let { add(it) }
        }
        return needed.filter { !isInstalled(rootfs, it) }
    }
}
