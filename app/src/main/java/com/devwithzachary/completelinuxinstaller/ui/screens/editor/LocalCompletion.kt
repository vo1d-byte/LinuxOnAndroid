package com.devwithzachary.completelinuxinstaller.ui.screens.editor

import x.github.module.editor.model.EditorDocument
import x.github.module.editor.view.CompletionWindow
import x.github.module.editor.view.EditorView
import x.github.module.lsp.CompletionRanker
import x.github.module.lsp.SnippetParser
import x.github.module.piecetable.common.Range
import java.util.Calendar

/**
 * Completions that need no language server: the snippets of friendly-snippets, the
 * keywords of the language and the words of the file. They are there at once, from the
 * first letter, and with a server running they come after its own.
 */
class LocalCompletion(
    private val view: CodeEditorView,
    private val fileName: String,
    private val snippets: () -> List<SnippetEntry>
) {
    sealed interface Pick {
        class Snippet(val entry: SnippetEntry) : Pick
        class Word(val text: String) : Pick
    }

    private val lang = EditorLanguages.forFile(fileName)

    fun owns(item: CompletionWindow.Item): Boolean = item.tag is Pick

    /** The items for [prefix] (what is typed before the cursor): snippets, then keywords, then words. */
    fun items(prefix: String): List<CompletionWindow.Item> {
        if (prefix.isEmpty()) return emptyList()
        val out = ArrayList<CompletionWindow.Item>()
        val taken = HashSet<String>()

        snippets()
            .filter { it.prefix.startsWith(prefix, ignoreCase = true) }
            .sortedWith(compareBy({ it.prefix.length }, { it.prefix }))
            .forEach { s ->
                if (taken.add(s.prefix)) out.add(item(s.prefix, s.description, "s", COLOR_SNIPPET, prefix, Pick.Snippet(s)))
            }

        lang?.let { l ->
            (l.keywords + l.types).filter { it.length > prefix.length && it.startsWith(prefix, ignoreCase = true) }
                .sortedWith(compareBy({ it.length }, { it }))
                .forEach { k ->
                    if (taken.add(k)) out.add(item(k, null, "k", COLOR_KEYWORD, prefix, Pick.Word(k)))
                }
        }

        for (w in wordsOf(prefix)) {
            if (taken.add(w)) out.add(item(w, null, "w", COLOR_WORD, prefix, Pick.Word(w)))
        }
        return out.take(40)
    }

    private fun item(
        label: String,
        detail: String?,
        badge: String,
        color: Int,
        prefix: String,
        pick: Pick
    ) = CompletionWindow.Item(
        label = label,
        detail = detail?.takeIf { it.isNotBlank() && it != label },
        kind = badge,
        kindColor = color,
        matchLength = prefix.length,
        tag = pick
    )

    /** The words of the file that start with [prefix] and are longer than it (the nearest the shortest). */
    private fun wordsOf(prefix: String): List<String> {
        // one letter matches too many words to be of use
        if (prefix.length < 2) return emptyList()
        val text = view.getText()
        if (text.length > MAX_TEXT_FOR_WORDS) return emptyList()
        val found = LinkedHashSet<String>()
        val n = text.length
        var i = 0
        while (i < n) {
            val c = text[i]
            if (c.isLetter() || c == '_') {
                var j = i + 1
                while (j < n && (text[j].isLetterOrDigit() || text[j] == '_')) j++
                val length = j - i
                if (length in (prefix.length + 1)..MAX_WORD && text.startsWith(prefix, i, ignoreCase = true)) {
                    found.add(text.substring(i, j))
                }
                i = j
            } else {
                i++
            }
        }
        return found.sortedWith(compareBy({ it.length }, { it })).take(20)
    }

    /** Puts the picked item in place of what is typed before the cursor. */
    fun apply(item: CompletionWindow.Item) {
        val pick = item.tag as? Pick ?: return
        val line = view.getCursorLine()
        val column = view.getCursorColumn()
        val lineText = view.getTextBuffer().getLineContent(line)
        val prefix = CompletionRanker.prefixAt(lineText, column - 1)
        val range = Range(line, column - prefix.length, line, column)
        val edit = when (pick) {
            is Pick.Word -> EditorView.CompletionEdit(range, pick.text)
            is Pick.Snippet -> snippetEdit(range, pick.entry, lineText)
        }
        view.applyCompletion(edit)
    }

    private fun snippetEdit(range: Range, entry: SnippetEntry, lineText: String): EditorView.CompletionEdit {
        // its lines go with the indentation of the line it is put in; a tab is one level
        val indent = lineText.takeWhile { it == ' ' || it == '\t' }
        val body = entry.body.replace("\t", "    ").replace("\n", "\n$indent")
        val parsed = SnippetParser.parse(body) { name -> variable(name) }
        val stops = parsed.tabStops.map { it.start to it.end }.toMutableList()
        if (parsed.tabStops.none { it.index == 0 }) stops += parsed.text.length to parsed.text.length
        val first = parsed.cursor
        return EditorView.CompletionEdit(range, parsed.text, first.start, first.end - first.start, emptyList(), stops)
    }

    private fun variable(name: String): String? = when (name) {
        "TM_FILENAME" -> fileName
        "TM_FILENAME_BASE" -> fileName.substringBeforeLast('.')
        "CURRENT_YEAR" -> Calendar.getInstance().get(Calendar.YEAR).toString()
        "TM_SELECTED_TEXT", "TM_CURRENT_WORD" -> ""
        else -> null
    }

    private companion object {
        const val MAX_TEXT_FOR_WORDS = 300_000
        const val MAX_WORD = 40
        val COLOR_SNIPPET = 0xFFCE9178.toInt()
        val COLOR_KEYWORD = 0xFF569CD6.toInt()
        val COLOR_WORD = 0xFF9E9E9E.toInt()
    }
}

/** Shows the local completions as the user types, when no language server is doing it. */
class LocalCompletionBinding(
    private val view: CodeEditorView,
    private val completion: LocalCompletion
) {
    private var suppress = false

    fun attach() {
        view.onEdits = { changes -> onEdits(changes) }
    }

    fun detach() {
        view.onEdits = null
        view.dismissCompletions()
    }

    private fun onEdits(changes: List<EditorDocument.AppliedChange>) {
        if (suppress) return
        val change = changes.singleOrNull()
        if (change == null || change.insertedTextLength == 0 || change.insertedTextLength > 64) {
            view.dismissCompletions()
            return
        }
        val line = view.getCursorLine()
        val column = view.getCursorColumn()
        val lineText = view.getTextBuffer().getLineContent(line)
        val before = lineText.substring(0, (column - 1).coerceIn(0, lineText.length))
        val last = before.lastOrNull()
        if (last == null || !CompletionRanker.isWordChar(last)) {
            view.dismissCompletions()
            return
        }
        val items = completion.items(CompletionRanker.prefixAt(lineText, column - 1))
        if (items.isEmpty()) {
            view.dismissCompletions()
            return
        }
        view.showCompletions(items) { picked ->
            suppress = true
            try {
                completion.apply(picked)
            } finally {
                view.post { suppress = false }
            }
        }
    }
}
