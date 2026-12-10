package com.devwithzachary.completelinuxinstaller.ui.screens.editor

import java.io.File

/** Works out the shell command that runs a file inside the container. */
object EditorRunner {

    /** The nearest folder above [file] (inside [rootfs]) that holds a Cargo.toml, or null. */
    fun cargoRoot(rootfs: File, file: File): File? {
        var dir = file.parentFile
        val top = rootfs.absolutePath
        while (dir != null && dir.absolutePath.startsWith(top)) {
            if (File(dir, "Cargo.toml").isFile) return dir
            if (dir.absolutePath == top) return null
            dir = dir.parentFile
        }
        return null
    }

    fun commandFor(file: File, rootfs: File): String? {
        val guestFile = EditorFiles.guestPath(rootfs, file)
        val guestDir = guestFile.substringBeforeLast('/', "").ifEmpty { "/" }
        val path = EditorFiles.shellQuote(guestFile)
        val ext = file.name.substringAfterLast('.', "").lowercase()
        val cc = "(command -v gcc >/dev/null 2>&1 && gcc $path -o /tmp/a.out || clang $path -o /tmp/a.out)"
        val cxx = "(command -v g++ >/dev/null 2>&1 && g++ -std=c++17 $path -o /tmp/a.out || clang++ -std=c++17 $path -o /tmp/a.out)"
        if (ext == "rs") {
            val cargo = cargoRoot(rootfs, file)
            if (cargo != null) {
                val cargoDir = EditorFiles.guestPath(rootfs, cargo)
                return "cd ${EditorFiles.shellQuote(cargoDir)} && cargo run"
            }
        }
        val run = when (ext) {
            "py" -> "python3 $path"
            "js", "mjs", "cjs" -> "node $path"
            "ts" -> "npx --yes tsx $path"
            "sh", "bash" -> "bash $path"
            "c" -> "$cc && /tmp/a.out"
            "cpp", "cc", "cxx" -> "$cxx && /tmp/a.out"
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
