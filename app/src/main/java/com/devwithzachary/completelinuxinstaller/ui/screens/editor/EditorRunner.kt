package com.devwithzachary.completelinuxinstaller.ui.screens.editor

import java.io.File

/** Works out the shell command that runs a file inside the container. */
object EditorRunner {

    fun commandFor(file: File, rootfs: File): String? {
        val guestFile = EditorFiles.guestPath(rootfs, file)
        val guestDir = guestFile.substringBeforeLast('/', "").ifEmpty { "/" }
        val path = EditorFiles.shellQuote(guestFile)
        val ext = file.name.substringAfterLast('.', "").lowercase()
        val run = when (ext) {
            "py" -> "python3 $path"
            "js", "mjs", "cjs" -> "node $path"
            "ts" -> "npx --yes tsx $path"
            "sh", "bash" -> "bash $path"
            "c" -> "gcc $path -o /tmp/a.out && /tmp/a.out"
            "cpp", "cc", "cxx" -> "g++ -std=c++17 $path -o /tmp/a.out && /tmp/a.out"
            "rs" -> "rustc $path -o /tmp/a.out && /tmp/a.out"
            "go" -> "go run $path"
            "java" -> "java $path"
            "php" -> "php $path"
            "rb" -> "ruby $path"
            "lua" -> "lua $path"
            "pl" -> "perl $path"
            else -> return null
        }
        return "cd ${EditorFiles.shellQuote(guestDir)} && $run"
    }

    fun canRun(file: File): Boolean = commandFor(file, File("/")) != null
}
