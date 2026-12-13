package x.github.module.treesitter.glue

import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.util.Log
import x.github.module.editor.highlight.SyntaxHighlighter
import x.github.module.editor.model.EditorBuffer
import x.github.module.editor.model.EditorDocument
import x.github.module.treesitter.TSParser
import x.github.module.treesitter.TSQuery
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

private const val TAG = "TreeSitter"

private const val K_KEYWORD = 1
private const val K_STRING = 2
private const val K_COMMENT = 3
private const val K_NUMBER = 4
private const val K_TYPE = 5
private const val K_FUNCTION = 6
private const val K_VARIABLE = 7
private const val K_NONE = 0

// a capture that is a number (1, 0xff, 2.5) or a keyword (true, false): looked at in the text
private const val K_CONST_BUILTIN = -1

// a capture that is a function-like name, unless a quote comes right before it (a lifetime, 'a)
private const val K_ATTRIBUTE = -2

/** Spans longer than this are kept apart, so a line only looks at the short ones near it. */
private const val LONG_SPAN = 2048

/**
 * The color class of a capture of a highlights query (nvim-treesitter's names); [K_NONE]
 * for no color. A capture is painted by the nearest name that is known, so
 * `@function.method.call` is a function and `@keyword.return` a keyword.
 */
private fun kindOf(name: String): Int = when {
    name == "constant.builtin" -> K_CONST_BUILTIN
    name == "variable.builtin" -> K_KEYWORD
    name == "string.escape" || name == "escape" -> K_NUMBER
    name == "diff.plus" -> K_NUMBER
    name == "diff.minus" -> K_STRING
    name == "diff.delta" -> K_TYPE
    name == "boolean" -> K_KEYWORD
    name.startsWith("keyword") -> K_KEYWORD
    name == "attribute" || name.startsWith("attribute.") -> K_ATTRIBUTE
    name.startsWith("function") -> K_FUNCTION
    name.startsWith("type") || name == "constructor" || name == "label" ||
        name == "module" || name.startsWith("module.") || name == "namespace" -> K_TYPE
    name.startsWith("number") -> K_NUMBER
    name.startsWith("string") || name == "character" || name.startsWith("character.") -> K_STRING
    name.startsWith("comment") -> K_COMMENT
    name == "tag" || name == "tag.builtin" -> K_KEYWORD
    name.startsWith("tag") -> K_VARIABLE
    name.startsWith("markup.heading") -> K_FUNCTION
    name.startsWith("markup.link") || name.startsWith("markup.raw") -> K_STRING
    name.startsWith("variable") || name == "property" || name.startsWith("constant") -> K_VARIABLE
    else -> K_NONE
}

/** The colored ranges of a file (char offsets), in the order of the query: later ones win. */
internal class Spans(
    val start: IntArray,
    val end: IntArray,
    val kind: IntArray,
    var count: Int,
    val longStart: IntArray,
    val longEnd: IntArray,
    val longKind: IntArray,
    var longCount: Int
) {
    /** Keeps the ranges where they belong in the text after [deleted] chars at [offset] were replaced by [inserted]. */
    fun shift(offset: Int, deleted: Int, inserted: Int) {
        shift(start, end, count, offset, deleted, inserted)
        shift(longStart, longEnd, longCount, offset, deleted, inserted)
    }

    private fun shift(starts: IntArray, ends: IntArray, n: Int, offset: Int, deleted: Int, inserted: Int) {
        val editEnd = offset + deleted
        val delta = inserted - deleted
        for (i in 0 until n) {
            val s = starts[i]
            val e = ends[i]
            when {
                e <= offset -> {}
                s >= editEnd -> {
                    starts[i] = s + delta
                    ends[i] = e + delta
                }
                s < offset && e > editEnd -> ends[i] = e + delta
                s < offset -> ends[i] = offset
                e > editEnd -> {
                    starts[i] = offset + inserted
                    ends[i] = e + delta
                }
                else -> {
                    starts[i] = offset
                    ends[i] = offset
                }
            }
        }
    }

    /** The first index whose start is not before [key]. */
    fun lowerBound(key: Int): Int {
        var lo = 0
        var hi = count
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (start[mid] < key) lo = mid + 1 else hi = mid
        }
        return lo
    }
}

/**
 * Colors a file from its syntax tree. The file is parsed and queried on a worker
 * thread, a moment after the last edit; until then the ranges of the last result are
 * kept in place as the text changes, so the colors do not jump while typing. Lines are
 * colored by [fallback] until the first result, and for good if tree-sitter fails.
 */
internal class TreeSitterHighlighter(
    private val grammar: Grammar,
    private val colors: IntArray,
    private val fallback: SyntaxHighlighter?
) : SyntaxHighlighter {

    private val main = Handler(Looper.getMainLooper())
    private val worker: ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, "ts-rust").apply { isDaemon = true }
    }

    private var host: SyntaxHighlighter.Host? = null
    private var version = 0
    private var parsing = false
    private var detached = false
    private var failed = false
    private var spans: Spans? = null
    private var lineKinds = IntArray(256)

    // used on the worker only
    private var parser: TSParser? = null
    private var query: TSQuery? = null
    private var captureKinds = IntArray(0)

    private val parseTask = Runnable { startParse() }

    override fun onAttached(host: SyntaxHighlighter.Host) {
        this.host = host
        fallback?.onAttached(host)
        schedule(0)
    }

    override fun onDetached() {
        detached = true
        host = null
        main.removeCallbacksAndMessages(null)
        fallback?.onDetached()
        worker.execute {
            runCatching { query?.close() }
            runCatching { parser?.close() }
            query = null
            parser = null
        }
        worker.shutdown()
    }

    override fun onTextReplaced(buffer: EditorBuffer) {
        version++
        spans = null
        fallback?.onTextReplaced(buffer)
        schedule(0)
    }

    override fun onTextChanged(change: EditorDocument.AppliedChange) {
        version++
        spans?.shift(change.rangeOffset, change.deletedTextLength, change.insertedTextLength)
        fallback?.onTextChanged(change)
        schedule(150)
    }

    private fun schedule(delayMillis: Long) {
        if (detached) return
        main.removeCallbacks(parseTask)
        main.postDelayed(parseTask, delayMillis)
    }

    private fun startParse() {
        if (detached || parsing || failed) return
        val h = host ?: return
        val text = h.buffer.getText()
        val started = version
        parsing = true
        worker.execute {
            val result = try {
                parse(text)
            } catch (t: Throwable) {
                Log.w(TAG, "parse failed", t)
                null
            }
            main.post { finishParse(started, result) }
        }
    }

    private fun finishParse(started: Int, result: Spans?) {
        parsing = false
        if (detached) return
        if (result == null) {
            failed = true
            host?.invalidateStyles()
            return
        }
        if (started == version) {
            spans = result
            host?.invalidateStyles()
        } else {
            // the text changed meanwhile: this result is for older text
            schedule(0)
        }
    }

    /** Worker thread: parses [text] and runs the highlights query over all of it. */
    private fun parse(text: String): Spans {
        val p = parser ?: TSParser(grammar.language).also { parser = it }
        val q = query ?: TSQuery(grammar.language, grammar.queryText).also {
            query = it
            captureKinds = IntArray(it.captureNames.size) { i -> kindOf(it.captureNames[i]) }
        }
        var n = 0
        var starts = IntArray(4096)
        var ends = IntArray(4096)
        var kinds = IntArray(4096)
        val tree = p.parse(null, text)
        try {
            val cursor = q(tree.rootNode)
            try {
                cursor.setText(0u, text)
                cursor.forEachCapture { _, captureIndex, startByte, endByte ->
                    var kind = captureKinds[captureIndex]
                    if (kind != 0) {
                        // the text is UTF-16: two bytes a char
                        val s = startByte ushr 1
                        val e = endByte ushr 1
                        if (kind == K_CONST_BUILTIN) {
                            kind = if (s < text.length && text[s].isDigit()) K_NUMBER else K_KEYWORD
                        } else if (kind == K_ATTRIBUTE) {
                            kind = if (s > 0 && text[s - 1] == '\'') K_TYPE else K_FUNCTION
                        }
                        if (e > s) {
                            if (n == starts.size) {
                                starts = starts.copyOf(n * 2)
                                ends = ends.copyOf(n * 2)
                                kinds = kinds.copyOf(n * 2)
                            }
                            starts[n] = s
                            ends[n] = e
                            kinds[n] = kind
                            n++
                        }
                    }
                }
            } finally {
                cursor.close()
            }
        } finally {
            tree.close()
        }
        return buildSpans(starts, ends, kinds, n)
    }

    private fun buildSpans(starts: IntArray, ends: IntArray, kinds: IntArray, n: Int): Spans {
        // the query gives them by start; if not, sort (stable: the order of the patterns stays)
        var sorted = true
        for (i in 1 until n) {
            if (starts[i] < starts[i - 1]) {
                sorted = false
                break
            }
        }
        val order = if (sorted) null else (0 until n).sortedBy { starts[it] }
        var shortCount = 0
        var longCount = 0
        val s = IntArray(n)
        val e = IntArray(n)
        val k = IntArray(n)
        val ls = IntArray(n)
        val le = IntArray(n)
        val lk = IntArray(n)
        for (idx in 0 until n) {
            val i = order?.get(idx) ?: idx
            if (ends[i] - starts[i] > LONG_SPAN) {
                ls[longCount] = starts[i]
                le[longCount] = ends[i]
                lk[longCount] = kinds[i]
                longCount++
            } else {
                s[shortCount] = starts[i]
                e[shortCount] = ends[i]
                k[shortCount] = kinds[i]
                shortCount++
            }
        }
        return Spans(s, e, k, shortCount, ls, le, lk, longCount)
    }

    override fun styleLine(text: String, bufferLine: Int, lineStartOffset: Int, start: Int, end: Int): Spanned? {
        val current = spans
        if (current == null || failed) {
            return fallback?.styleLine(text, bufferLine, lineStartOffset, start, end)
        }
        val length = text.length
        if (length == 0) return null
        if (lineKinds.size < length) lineKinds = IntArray(maxOf(length, lineKinds.size * 2))
        val painted = lineKinds
        java.util.Arrays.fill(painted, 0, length, 0)
        val lineEnd = lineStartOffset + length
        var any = false

        // long ranges first (a block comment), the short ones over them
        for (i in 0 until current.longCount) {
            if (current.longEnd[i] > lineStartOffset && current.longStart[i] < lineEnd) {
                any = paint(painted, length, lineStartOffset, current.longStart[i], current.longEnd[i], current.longKind[i]) || any
            }
        }
        var i = current.lowerBound(lineStartOffset - LONG_SPAN)
        while (i < current.count && current.start[i] < lineEnd) {
            if (current.end[i] > lineStartOffset) {
                any = paint(painted, length, lineStartOffset, current.start[i], current.end[i], current.kind[i]) || any
            }
            i++
        }
        if (!any) return null

        val result = SpannableString(text)
        var p = 0
        while (p < length) {
            val kind = painted[p]
            if (kind == 0) {
                p++
                continue
            }
            var q = p + 1
            while (q < length && painted[q] == kind) q++
            result.setSpan(ForegroundColorSpan(colorOf(kind)), p, q, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (kind == K_COMMENT) {
                result.setSpan(StyleSpan(Typeface.ITALIC), p, q, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            p = q
        }
        return result
    }

    private fun paint(painted: IntArray, length: Int, lineStart: Int, from: Int, to: Int, kind: Int): Boolean {
        val a = maxOf(from - lineStart, 0)
        val b = minOf(to - lineStart, length)
        if (b <= a) return false
        java.util.Arrays.fill(painted, a, b, kind)
        return true
    }

    private fun colorOf(kind: Int): Int = when (kind) {
        K_KEYWORD -> colors[0]
        K_STRING -> colors[1]
        K_COMMENT -> colors[2]
        K_NUMBER -> colors[3]
        K_TYPE -> colors[4]
        K_FUNCTION -> colors[5]
        else -> colors[6]
    }
}
