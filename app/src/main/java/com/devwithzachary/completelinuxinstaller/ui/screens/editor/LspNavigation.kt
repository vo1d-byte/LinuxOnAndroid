package com.devwithzachary.completelinuxinstaller.ui.screens.editor

import android.graphics.Typeface
import android.net.Uri
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import x.github.module.lsp.TextEdit
import java.io.File

/** A place in a file (lines and columns from 1; the end is not part of it). */
data class PlaceRef(
    val file: File?,
    val uri: String,
    val line: Int,
    val column: Int,
    val endLine: Int,
    val endColumn: Int
)

/** What the language server's answers need of the screen: the user, files, lists. */
interface LspUi {
    fun message(text: String)

    /** Goes to [place]: in this file, or in the file it is in (opened if need be). */
    fun openLocation(place: PlaceRef)

    /** Lets the user choose among [places]. */
    fun showLocations(title: String, places: List<PlaceRef>)

    /** Asks for a new name; [onConfirm] gets it. */
    fun promptRename(current: String, onConfirm: (String) -> Unit)

    /** Lets the user choose one of [titles]; [onPick] gets its index. */
    fun chooseAction(title: String, titles: List<String>, onPick: (Int) -> Unit)

    /** Whether the file is open with changes that are not saved. */
    fun hasUnsavedChanges(file: File): Boolean
}

object LspFiles {

    /** The file of a `file://` URI of the container (its path as the container sees it), or null. */
    fun fileForUri(rootfs: File, uri: String): File? {
        if (!uri.startsWith("file://")) return null
        val path = Uri.decode(uri.removePrefix("file://"))
        val file = EditorFiles.resolve(rootfs, File(rootfs, path.trimStart('/')))
        return file.takeIf { it.exists() }
    }

    /** [text] with [edits] put in (the ranges are of the text as it is: positions from 0). */
    fun applyEdits(text: String, edits: List<TextEdit>): String {
        val starts = ArrayList<Int>()
        starts.add(0)
        for (i in text.indices) if (text[i] == '\n') starts.add(i + 1)
        fun offset(line: Int, character: Int): Int {
            val start = starts.getOrElse(line) { text.length }
            return (start + character).coerceAtMost(text.length)
        }
        val sorted = edits.sortedByDescending { it.range.start }
        val out = StringBuilder(text)
        for (edit in sorted) {
            val from = offset(edit.range.start.line, edit.range.start.character)
            val to = offset(edit.range.end.line, edit.range.end.character)
            out.replace(from, maxOf(from, to), edit.newText)
        }
        return out.toString()
    }
}

/** A small Markdown for what a language server says: headings, `code`, code blocks, bold, links. */
object HoverMarkdown {
    private val HEADING = Regex("^#{1,6}\\s+(.*)$")
    private val RULE = Regex("^\\s*([-*_])(\\s*\\1){2,}\\s*$")

    fun render(markdown: String): CharSequence {
        val out = SpannableStringBuilder()
        var inFence = false
        for (line in markdown.trim().lines()) {
            if (line.trimStart().startsWith("```")) {
                inFence = !inFence
                continue
            }
            if (inFence) {
                val start = out.length
                out.append(line).append('\n')
                out.setSpan(TypefaceSpan("monospace"), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                continue
            }
            if (line.isBlank()) {
                if (out.isNotEmpty() && !out.endsWith("\n\n")) out.append('\n')
                continue
            }
            if (RULE.matches(line)) continue
            val heading = HEADING.matchEntire(line)
            if (heading != null) {
                val start = out.length
                inline(out, heading.groupValues[1])
                out.setSpan(StyleSpan(Typeface.BOLD), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            } else {
                inline(out, line)
            }
            out.append('\n')
        }
        while (out.isNotEmpty() && out[out.length - 1] == '\n') out.delete(out.length - 1, out.length)
        return out
    }

    // `code`, **bold** and [text](link) inside a line
    private fun inline(out: SpannableStringBuilder, text: String) {
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                c == '`' -> {
                    val close = text.indexOf('`', i + 1)
                    if (close > i) {
                        val start = out.length
                        out.append(text, i + 1, close)
                        out.setSpan(TypefaceSpan("monospace"), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        i = close + 1
                    } else {
                        out.append(c)
                        i++
                    }
                }
                text.startsWith("**", i) -> {
                    val close = text.indexOf("**", i + 2)
                    if (close > i) {
                        val start = out.length
                        out.append(text, i + 2, close)
                        out.setSpan(StyleSpan(Typeface.BOLD), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        i = close + 2
                    } else {
                        out.append("**")
                        i += 2
                    }
                }
                c == '[' -> {
                    val mid = text.indexOf("](", i + 1)
                    val end = if (mid > i) text.indexOf(')', mid + 2) else -1
                    if (end > mid) {
                        out.append(text, i + 1, mid)
                        i = end + 1
                    } else {
                        out.append(c)
                        i++
                    }
                }
                else -> {
                    out.append(c)
                    i++
                }
            }
        }
    }

    /** A signature with the parameter being typed in color. */
    fun signature(label: String, start: Int?, end: Int?): CharSequence {
        val out = SpannableStringBuilder(label)
        out.setSpan(TypefaceSpan("monospace"), 0, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (start != null && end != null && start in 0..end && end <= out.length) {
            out.setSpan(ForegroundColorSpan(0xFF82AAFF.toInt()), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            out.setSpan(StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return out
    }
}
