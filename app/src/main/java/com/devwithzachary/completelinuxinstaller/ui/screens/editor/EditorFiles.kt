package com.devwithzachary.completelinuxinstaller.ui.screens.editor

import android.system.ErrnoException
import android.system.Os
import java.io.File

/**
 * File helpers for the editor. Everything here works on the container's rootfs
 * directory from the Android side, so absolute symlinks (which point at the guest's
 * "/") have to be mapped into the rootfs by hand.
 */
object EditorFiles {

    /** Files above this size are refused (they are read into memory as text). */
    const val MAX_BYTES = 16L * 1024 * 1024

    sealed interface Probe {
        data object Ok : Probe
        data object TooLarge : Probe
        data object Binary : Probe
        data class Failed(val message: String) : Probe
    }

    data class Entry(
        val name: String,
        val file: File,
        val isDir: Boolean,
        val isLink: Boolean,
        val size: Long
    )

    /** Follows [file] if it is a symlink, mapping absolute targets into [rootfs]. */
    fun resolve(rootfs: File, file: File): File {
        var current = file
        repeat(16) {
            val target = try {
                Os.readlink(current.absolutePath)
            } catch (e: ErrnoException) {
                return current
            }
            current = if (target.startsWith("/")) {
                File(rootfs, target.trimStart('/'))
            } else {
                File(current.parentFile ?: rootfs, target)
            }
        }
        return current
    }

    /** Looks at the start of the file only: size and binary check, no full read. */
    fun probe(file: File): Probe {
        return try {
            if (!file.exists()) return Probe.Failed("File not found")
            if (file.isDirectory) return Probe.Failed("Is a directory")
            if (file.length() > MAX_BYTES) return Probe.TooLarge
            file.inputStream().use { input ->
                val buffer = ByteArray(8192)
                val read = input.read(buffer)
                for (i in 0 until maxOf(read, 0)) {
                    if (buffer[i] == 0.toByte()) return Probe.Binary
                }
            }
            Probe.Ok
        } catch (e: Exception) {
            Probe.Failed(e.message ?: e.javaClass.simpleName)
        }
    }

    fun readText(file: File): Result<String> = runCatching {
        String(file.readBytes(), Charsets.UTF_8)
    }

    fun writeText(file: File, text: String): Result<Unit> = runCatching {
        if (file.exists() && !file.canWrite()) file.setWritable(true, true)
        file.writeText(text, Charsets.UTF_8)
    }

    /** The path as the guest sees it, for example "/root/app.py". */
    fun guestPath(rootfs: File, file: File): String {
        val root = rootfs.absolutePath
        val path = file.absolutePath
        val relative = if (path.startsWith(root)) path.substring(root.length) else path
        return relative.ifEmpty { "/" }
    }

    fun homeDir(rootfs: File, user: String): File {
        val home = if (user == "root") File(rootfs, "root") else File(rootfs, "home/$user")
        return if (home.isDirectory) home else rootfs
    }

    fun list(rootfs: File, dir: File): List<Entry>? {
        val children = dir.listFiles() ?: return null
        val entries = ArrayList<Entry>(children.size)
        for (child in children) {
            var isLink = false
            var target = child
            try {
                Os.readlink(child.absolutePath)
                isLink = true
                target = resolve(rootfs, child)
            } catch (e: ErrnoException) {
                // not a symlink
            }
            val isDir = target.isDirectory
            entries.add(Entry(child.name, target, isDir, isLink, if (isDir) 0L else target.length()))
        }
        entries.sortWith(compareBy<Entry>({ !it.isDir }, { it.name.lowercase() }))
        return entries
    }

    fun rename(dir: File, entry: Entry, newName: String): Result<File> = runCatching {
        require(isValidName(newName)) { "invalid name" }
        val from = File(dir, entry.name)
        val to = File(dir, newName.trim())
        check(!to.exists()) { "already exists" }
        check(from.renameTo(to)) { "rename failed" }
        to
    }

    /** Deletes the entry; a link is only unlinked, and a folder is emptied without following links. */
    fun delete(dir: File, entry: Entry): Result<Unit> = runCatching {
        check(deleteTree(File(dir, entry.name))) { "delete failed" }
    }

    private fun deleteTree(file: File): Boolean {
        val isLink = try {
            Os.readlink(file.absolutePath)
            true
        } catch (e: ErrnoException) {
            false
        }
        if (!isLink && file.isDirectory) {
            file.listFiles()?.forEach { child -> if (!deleteTree(child)) return false }
        }
        return file.delete()
    }

    fun duplicate(dir: File, entry: Entry): Result<File> = runCatching {
        check(!entry.isDir) { "folders cannot be copied here" }
        val dot = entry.name.lastIndexOf('.')
        val hasExtension = dot > 0
        val base = if (hasExtension) entry.name.substring(0, dot) else entry.name
        val extension = if (hasExtension) entry.name.substring(dot) else ""
        var number = 1
        var copy: File
        do {
            copy = File(dir, base + " copy" + (if (number > 1) " $number" else "") + extension)
            number++
        } while (copy.exists())
        File(dir, entry.name).copyTo(copy)
    }

    fun isValidName(name: String): Boolean {
        val trimmed = name.trim()
        return trimmed.isNotEmpty() && trimmed != "." && trimmed != ".." &&
            !trimmed.contains('/') && !trimmed.contains('\u0000')
    }

    fun createFile(dir: File, name: String): Result<File> = runCatching {
        val file = File(dir, name.trim())
        if (!file.createNewFile() && !file.exists()) error("create failed")
        file
    }

    fun createFolder(dir: File, name: String): Result<File> = runCatching {
        val folder = File(dir, name.trim())
        if (!folder.mkdirs() && !folder.isDirectory) error("create failed")
        folder
    }

    fun formatSize(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "${bytes / 1024} KB"
        else -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
    }

    /** Single-quotes [value] for a POSIX shell. */
    fun shellQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"
}
