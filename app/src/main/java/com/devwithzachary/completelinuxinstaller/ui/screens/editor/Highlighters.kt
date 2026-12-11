package com.devwithzachary.completelinuxinstaller.ui.screens.editor

import android.content.Context
import x.github.module.editor.highlight.SyntaxHighlighter

/**
 * Picks the highlighter of a file. Rust gets tree-sitter when this build has it (the
 * `treesitter` module is built only with `-Ptreesitter=true`) and its grammar loads;
 * everything else, and Rust when anything of that fails, gets [SimpleHighlighter].
 */
object Highlighters {

    fun create(context: Context, lang: Lang, palette: HighlightPalette): SyntaxHighlighter {
        val simple = SimpleHighlighter(lang, palette)
        if (lang.name == "Rust") {
            treeSitterRust(context, simple, palette)?.let { return it }
        }
        return simple
    }

    // by name: the class is not there in a build without the module
    private fun treeSitterRust(
        context: Context,
        fallback: SyntaxHighlighter,
        palette: HighlightPalette
    ): SyntaxHighlighter? = try {
        val entry = Class.forName("x.github.module.treesitter.glue.RustHighlighters")
        val create = entry.getMethod(
            "create",
            Context::class.java,
            SyntaxHighlighter::class.java,
            IntArray::class.java
        )
        val colors = intArrayOf(
            palette.keyword, palette.string, palette.comment, palette.number,
            palette.type, palette.function, palette.variable
        )
        create.invoke(null, context.applicationContext, fallback, colors) as? SyntaxHighlighter
    } catch (t: Throwable) {
        null
    }
}
