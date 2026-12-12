package com.devwithzachary.completelinuxinstaller.ui.screens.editor

import android.content.Context
import java.util.concurrent.Executors
import x.github.module.editor.highlight.SyntaxHighlighter

/**
 * Picks the highlighter of a file. With the parsers downloaded (see [ParserStore]) and a
 * build that has the `treesitter` module (`-Ptreesitter=true`), a file whose language has a
 * grammar is colored from its syntax tree. Anything else, and tree-sitter when something of
 * that fails, gets [SimpleHighlighter]; a file with neither is left plain (null).
 */
object Highlighters {

    private const val ENTRY = "x.github.module.treesitter.glue.TreeSitterHighlighters"

    /** Does this build have tree-sitter in it? (The module is there only in some builds.) */
    val treeSitterBuilt: Boolean by lazy {
        try {
            Class.forName(ENTRY)
            true
        } catch (t: Throwable) {
            false
        }
    }

    // unpacking a grammar and reading its queries is file work: not for the main thread
    private val prepExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "highlighter-prep").apply { isDaemon = true }
    }

    /** The light highlighter of the language, at once; null for a language it does not know. */
    fun simple(lang: Lang?, palette: HighlightPalette): SyntaxHighlighter? =
        lang?.let { SimpleHighlighter(it, palette) }

    /**
     * Looks for the tree-sitter highlighter of the file on a background thread; [post] runs
     * [onReady] on the main thread, with it, when there is one (the parsers are installed, the
     * file's language has a grammar and it loads). Otherwise nothing happens.
     */
    fun treeSitterLater(
        context: Context,
        fileName: String,
        fallback: SyntaxHighlighter?,
        palette: HighlightPalette,
        post: (Runnable) -> Unit,
        onReady: (SyntaxHighlighter) -> Unit
    ) {
        if (!treeSitterBuilt) return
        val store = ParserStore.get(context)
        if (!store.isSupportedDevice || !store.isInstalled) return
        prepExecutor.execute {
            val highlighter = treeSitter(context, fileName, fallback, palette)
            if (highlighter != null) post(Runnable { onReady(highlighter) })
        }
    }

    fun create(context: Context, fileName: String, lang: Lang?, palette: HighlightPalette): SyntaxHighlighter? {
        val simple = lang?.let { SimpleHighlighter(it, palette) }
        return treeSitter(context, fileName, simple, palette) ?: simple
    }

    private fun treeSitter(
        context: Context,
        fileName: String,
        fallback: SyntaxHighlighter?,
        palette: HighlightPalette
    ): SyntaxHighlighter? {
        if (!treeSitterBuilt) return null
        val store = ParserStore.get(context)
        if (!store.isSupportedDevice || !store.isInstalled) return null
        val language = store.languageForFile(fileName) ?: return null
        val library = store.libraryFor(language) ?: return null
        val query = store.queryFor(language) ?: return null
        return try {
            val create = Class.forName(ENTRY).getMethod(
                "create",
                String::class.java,
                String::class.java,
                String::class.java,
                SyntaxHighlighter::class.java,
                IntArray::class.java
            )
            val colors = intArrayOf(
                palette.keyword, palette.string, palette.comment, palette.number,
                palette.type, palette.function, palette.variable
            )
            create.invoke(null, language, library.absolutePath, query, fallback, colors) as? SyntaxHighlighter
        } catch (t: Throwable) {
            null
        }
    }
}
