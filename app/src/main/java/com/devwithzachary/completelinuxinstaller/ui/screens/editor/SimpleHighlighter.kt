package com.devwithzachary.completelinuxinstaller.ui.screens.editor

import android.graphics.Typeface
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import x.github.module.editor.highlight.SyntaxHighlighter
import x.github.module.editor.model.EditorDocument

/** Colors used by [SimpleHighlighter], as ARGB ints. */
class HighlightPalette(
    val keyword: Int,
    val string: Int,
    val comment: Int,
    val number: Int,
    val type: Int,
    val function: Int,
    val variable: Int
) {
    companion object {
        val DARK = HighlightPalette(
            keyword = 0xFF569CD6.toInt(),
            string = 0xFFCE9178.toInt(),
            comment = 0xFF6A9955.toInt(),
            number = 0xFFB5CEA8.toInt(),
            type = 0xFF4EC9B0.toInt(),
            function = 0xFFDCDCAA.toInt(),
            variable = 0xFF9CDCFE.toInt()
        )
        val LIGHT = HighlightPalette(
            keyword = 0xFF0000FF.toInt(),
            string = 0xFFA31515.toInt(),
            comment = 0xFF008000.toInt(),
            number = 0xFF098658.toInt(),
            type = 0xFF267F99.toInt(),
            function = 0xFF795E26.toInt(),
            variable = 0xFF001080.toInt()
        )
    }
}

/**
 * A small, fast, line-based highlighter. It keeps one number per line (the lexer
 * state at the start of the line: inside a block comment, a triple quoted string, a
 * template string) so comments and strings that span lines are colored correctly.
 * It is meant as the first engine; tree-sitter can replace it behind the same
 * [SyntaxHighlighter] interface.
 */
class SimpleHighlighter(
    private val lang: Lang,
    private val palette: HighlightPalette
) : SyntaxHighlighter {

    private companion object {
        const val ST_NORMAL = 0
        const val ST_BLOCK = 1
        const val ST_TRIPLE_DOUBLE = 2
        const val ST_TRIPLE_SINGLE = 3
        const val ST_BACKTICK = 4

        const val KIND_KEYWORD = 1
        const val KIND_STRING = 2
        const val KIND_COMMENT = 3
        const val KIND_NUMBER = 4
        const val KIND_TYPE = 5
        const val KIND_FUNCTION = 6
        const val KIND_VARIABLE = 7

        const val MAX_LINE_LENGTH = 10_000
        const val MAX_CATCH_UP_LINES = 60_000
    }

    private val isRust = lang.name == "Rust"

    // the word after one of these is a name being defined: colored as a function or a type
    private val functionDefs: Set<String> = when (lang.name) {
        "Rust" -> setOf("fn")
        "Python", "Ruby" -> setOf("def")
        "Kotlin" -> setOf("fun")
        "Go" -> setOf("func")
        "JavaScript", "TypeScript", "PHP" -> setOf("function")
        else -> emptySet()
    }
    private val typeDefs: Set<String> = when (lang.name) {
        "Rust" -> setOf("struct", "enum", "trait", "type", "union", "mod")
        "Python" -> setOf("class")
        "Ruby" -> setOf("class", "module")
        "Kotlin" -> setOf("class", "object", "interface", "typealias")
        "Go" -> setOf("type")
        "JavaScript", "TypeScript" -> setOf("class", "interface", "type", "enum")
        "Java" -> setOf("class", "interface", "enum", "record")
        "C/C++" -> setOf("struct", "class", "enum", "union", "namespace")
        "PHP" -> setOf("class", "interface", "trait")
        else -> emptySet()
    }

    private var host: SyntaxHighlighter.Host? = null

    // states[n] = lexer state at the start of line n (1-based); valid for n <= validUpTo
    private var states = IntArray(1024)
    private var validUpTo = 1
    private var dirtyFrom = Int.MAX_VALUE

    // token buffer, reused (styleLine runs on the main thread only)
    private var tokStart = IntArray(64)
    private var tokEnd = IntArray(64)
    private var tokKind = IntArray(64)
    private var tokCount = 0

    private fun addToken(start: Int, end: Int, kind: Int) {
        if (end <= start) return
        if (tokCount == tokStart.size) {
            val size = tokCount * 2
            tokStart = tokStart.copyOf(size)
            tokEnd = tokEnd.copyOf(size)
            tokKind = tokKind.copyOf(size)
        }
        tokStart[tokCount] = start
        tokEnd[tokCount] = end
        tokKind[tokCount] = kind
        tokCount++
    }

    override fun onAttached(host: SyntaxHighlighter.Host) {
        this.host = host
        validUpTo = 1
    }

    override fun onDetached() {
        host = null
    }

    override fun onTextReplaced(buffer: x.github.module.editor.model.EditorBuffer) {
        validUpTo = 1
        states[1] = ST_NORMAL
    }

    override fun onTextChanged(change: EditorDocument.AppliedChange) {
        val line = change.range.startLine
        if (line < validUpTo) validUpTo = line
        if (line < dirtyFrom) dirtyFrom = line
    }

    override fun onEditFinished() {
        val from = dirtyFrom
        dirtyFrom = Int.MAX_VALUE
        if (lang.hasMultiline && from != Int.MAX_VALUE) {
            val h = host ?: return
            h.invalidateStyles(from, h.buffer.getLineCount())
        }
    }

    override fun styleLine(text: String, bufferLine: Int, lineStartOffset: Int, start: Int, end: Int): Spanned? {
        if (text.isEmpty() || text.length > MAX_LINE_LENGTH) return null
        val state = stateAtStart(bufferLine)
        tokCount = 0
        scan(text, state, true)
        if (tokCount == 0) return null
        val spannable = SpannableString(text)
        for (i in 0 until tokCount) {
            val kind = tokKind[i]
            spannable.setSpan(
                ForegroundColorSpan(colorOf(kind)),
                tokStart[i], tokEnd[i], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            if (kind == KIND_COMMENT) {
                spannable.setSpan(
                    StyleSpan(Typeface.ITALIC),
                    tokStart[i], tokEnd[i], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
        }
        return spannable
    }

    private fun colorOf(kind: Int): Int = when (kind) {
        KIND_KEYWORD -> palette.keyword
        KIND_STRING -> palette.string
        KIND_COMMENT -> palette.comment
        KIND_NUMBER -> palette.number
        KIND_TYPE -> palette.type
        KIND_FUNCTION -> palette.function
        else -> palette.variable
    }

    private fun stateAtStart(line: Int): Int {
        if (!lang.hasMultiline || line <= 1) return ST_NORMAL
        val buffer = host?.buffer ?: return ST_NORMAL
        if (line <= validUpTo) return states[line]
        if (line - validUpTo > MAX_CATCH_UP_LINES) return ST_NORMAL
        if (line + 1 >= states.size) states = states.copyOf(maxOf(states.size * 2, line + 2))
        val savedCount = tokCount
        var current = validUpTo
        while (current < line) {
            states[current + 1] = scan(buffer.getLineContent(current), states[current], false)
            current++
        }
        tokCount = savedCount
        validUpTo = line
        return states[line]
    }

    /** Lexes one line; returns the state at its end. Collects tokens when [collect]. */
    private fun scan(text: String, startState: Int, collect: Boolean): Int {
        val n = text.length
        var i = 0
        var state = startState
        var defKind = 0
        while (i < n) {
            when (state) {
                ST_BLOCK -> {
                    val endMark = lang.blockEnd ?: return ST_NORMAL
                    val close = text.indexOf(endMark, i)
                    if (close < 0) {
                        if (collect) addToken(i, n, KIND_COMMENT)
                        return ST_BLOCK
                    }
                    if (collect) addToken(i, close + endMark.length, KIND_COMMENT)
                    i = close + endMark.length
                    state = ST_NORMAL
                }
                ST_TRIPLE_DOUBLE, ST_TRIPLE_SINGLE -> {
                    val mark = if (state == ST_TRIPLE_DOUBLE) "\"\"\"" else "'''"
                    val close = text.indexOf(mark, i)
                    if (close < 0) {
                        if (collect) addToken(i, n, KIND_STRING)
                        return state
                    }
                    if (collect) addToken(i, close + 3, KIND_STRING)
                    i = close + 3
                    state = ST_NORMAL
                }
                ST_BACKTICK -> {
                    val close = findUnescaped(text, '`', i)
                    if (close < 0) {
                        if (collect) addToken(i, n, KIND_STRING)
                        return ST_BACKTICK
                    }
                    if (collect) addToken(i, close + 1, KIND_STRING)
                    i = close + 1
                    state = ST_NORMAL
                }
                else -> {
                    val c = text[i]
                    if (c == ' ' || c == '\t') {
                        i++
                        continue
                    }
                    // line comments
                    var isComment = false
                    for (marker in lang.lineComments) {
                        if (text.startsWith(marker, i)) {
                            isComment = true
                            break
                        }
                    }
                    if (isComment) {
                        if (collect) addToken(i, n, KIND_COMMENT)
                        return ST_NORMAL
                    }
                    // block comment
                    val blockStart = lang.blockStart
                    if (blockStart != null && text.startsWith(blockStart, i)) {
                        state = ST_BLOCK
                        val before = i
                        i += blockStart.length
                        val endMark = lang.blockEnd ?: ""
                        val close = text.indexOf(endMark, i)
                        if (close < 0) {
                            if (collect) addToken(before, n, KIND_COMMENT)
                            return ST_BLOCK
                        }
                        if (collect) addToken(before, close + endMark.length, KIND_COMMENT)
                        i = close + endMark.length
                        state = ST_NORMAL
                        continue
                    }
                    // triple quoted strings
                    if (lang.tripleQuotes && (text.startsWith("\"\"\"", i) || text.startsWith("'''", i))) {
                        val mark = text.substring(i, i + 3)
                        val close = text.indexOf(mark, i + 3)
                        if (close < 0) {
                            if (collect) addToken(i, n, KIND_STRING)
                            return if (mark == "\"\"\"") ST_TRIPLE_DOUBLE else ST_TRIPLE_SINGLE
                        }
                        if (collect) addToken(i, close + 3, KIND_STRING)
                        i = close + 3
                        continue
                    }
                    // template / raw strings
                    if (lang.backtick && c == '`') {
                        val close = findUnescaped(text, '`', i + 1)
                        if (close < 0) {
                            if (collect) addToken(i, n, KIND_STRING)
                            return ST_BACKTICK
                        }
                        if (collect) addToken(i, close + 1, KIND_STRING)
                        i = close + 1
                        continue
                    }
                    // Rust: attributes, character literals and lifetimes
                    if (isRust && c == '#' && i + 1 < n &&
                        (text[i + 1] == '[' || (text[i + 1] == '!' && i + 2 < n && text[i + 2] == '['))
                    ) {
                        val close = text.indexOf(']', i)
                        val stop = if (close < 0) n else close + 1
                        if (collect) addToken(i, stop, KIND_FUNCTION)
                        i = stop
                        continue
                    }
                    if (isRust && c == '\'') {
                        var stop = -1
                        if (i + 2 < n && text[i + 1] == '\\') {
                            val close = text.indexOf('\'', i + 2)
                            if (close > 0) stop = close + 1
                        } else if (i + 2 < n && text[i + 2] == '\'') {
                            stop = i + 3
                        }
                        if (stop > 0) {
                            if (collect) addToken(i, stop, KIND_STRING)
                            i = stop
                            continue
                        }
                        var j = i + 1
                        while (j < n && (text[j].isLetterOrDigit() || text[j] == '_')) j++
                        if (j > i + 1 && collect) addToken(i, j, KIND_TYPE)
                        i = maxOf(j, i + 1)
                        continue
                    }
                    // quoted strings
                    if (lang.quotes.indexOf(c) >= 0) {
                        val close = findUnescaped(text, c, i + 1)
                        val stop = if (close < 0) n else close + 1
                        if (collect) addToken(i, stop, KIND_STRING)
                        i = stop
                        continue
                    }
                    // html tags
                    if (lang.tagMode && c == '<') {
                        var j = i + 1
                        if (j < n && (text[j] == '/' || text[j] == '!' || text[j] == '?')) j++
                        val nameStart = j
                        while (j < n && (text[j].isLetterOrDigit() || text[j] == '-' || text[j] == ':' || text[j] == '_')) j++
                        if (j > nameStart && collect) addToken(nameStart, j, KIND_KEYWORD)
                        i = if (j > i) j else i + 1
                        continue
                    }
                    // numbers
                    if (c.isDigit() || (c == '.' && i + 1 < n && text[i + 1].isDigit())) {
                        var j = i + 1
                        while (j < n && (text[j].isLetterOrDigit() || text[j] == '_' || text[j] == '.')) j++
                        if (collect) addToken(i, j, KIND_NUMBER)
                        i = j
                        continue
                    }
                    // shell / php variables
                    if (lang.dollarVars && c == '$') {
                        var j = i + 1
                        if (j < n && text[j] == '{') {
                            val close = text.indexOf('}', j)
                            j = if (close < 0) n else close + 1
                        } else {
                            while (j < n && (text[j].isLetterOrDigit() || text[j] == '_')) j++
                        }
                        if (j > i + 1 && collect) addToken(i, j, KIND_VARIABLE)
                        i = maxOf(j, i + 1)
                        continue
                    }
                    // annotations / decorators
                    if (lang.annotations && c == '@' && i + 1 < n && text[i + 1].isLetter()) {
                        var j = i + 1
                        while (j < n && (text[j].isLetterOrDigit() || text[j] == '_' || text[j] == '.')) j++
                        if (collect) addToken(i, j, KIND_FUNCTION)
                        i = j
                        continue
                    }
                    // identifiers
                    if (c.isLetter() || c == '_') {
                        var j = i + 1
                        while (j < n && (text[j].isLetterOrDigit() || text[j] == '_')) j++
                        if (collect) {
                            val word = text.substring(i, j)
                            val key = if (lang.ignoreCase) word.lowercase() else word
                            val isKeyword = key in lang.keywords
                            if (isRust && !isKeyword && j < n && text[j] == '!' &&
                                !(j + 1 < n && text[j + 1] == '=')
                            ) {
                                // a macro call: println!, vec!
                                addToken(i, j + 1, KIND_FUNCTION)
                                i = j + 1
                                defKind = 0
                                continue
                            }
                            var kind = when {
                                isKeyword -> KIND_KEYWORD
                                key in lang.types -> KIND_TYPE
                                nextNonSpace(text, j) == '(' -> KIND_FUNCTION
                                lang.classNames && word.length > 1 && word[0].isUpperCase() &&
                                    word.any { it.isLowerCase() } -> KIND_TYPE
                                else -> 0
                            }
                            if (defKind != 0 && !isKeyword) kind = defKind
                            defKind = when {
                                key in functionDefs -> KIND_FUNCTION
                                key in typeDefs -> KIND_TYPE
                                else -> 0
                            }
                            if (kind != 0) addToken(i, j, kind)
                        }
                        i = j
                        continue
                    }
                    i++
                }
            }
        }
        return state
    }

    private fun nextNonSpace(text: String, from: Int): Char {
        var k = from
        while (k < text.length && (text[k] == ' ' || text[k] == '\t')) k++
        return if (k < text.length) text[k] else '\u0000'
    }

    private fun findUnescaped(text: String, quote: Char, from: Int): Int {
        var k = from
        while (k < text.length) {
            val ch = text[k]
            if (ch == '\\') {
                k += 2
                continue
            }
            if (ch == quote) return k
            k++
        }
        return -1
    }
}
