package x.github.module.treesitter.glue

import android.content.Context
import android.util.Log
import x.github.module.editor.highlight.SyntaxHighlighter
import x.github.module.treesitter.TSLanguage
import x.github.module.treesitter.TSQuery
import java.io.File

/**
 * Entry point of the Rust highlighting by tree-sitter. The app finds it by name (it is
 * not there in a build without this module), so it takes only plain types.
 */
object RustHighlighters {

    /**
     * A highlighter that colors a Rust file from its syntax tree, or null when it cannot
     * (another CPU than arm64, the grammar library or its query missing or not loading).
     *
     * @param fallback colors the lines until the first tree is there, and always if tree-sitter fails
     * @param colors keyword, string, comment, number, type, function, variable (ARGB)
     */
    @JvmStatic
    fun create(context: Context, fallback: SyntaxHighlighter?, colors: IntArray): SyntaxHighlighter? {
        val grammar = RustGrammarLoader.get(context) ?: return null
        return TreeSitterHighlighter(grammar, colors, fallback)
    }
}

internal class RustGrammar(val language: TSLanguage, val queryText: String)

internal object RustGrammarLoader {
    private const val TAG = "TreeSitterRust"

    private var cached: RustGrammar? = null
    private var failed = false

    @Synchronized
    fun get(context: Context): RustGrammar? {
        cached?.let { return it }
        if (failed) return null
        try {
            val library = File(context.applicationInfo.nativeLibraryDir, "libtree-sitter-rust.so")
            if (!library.isFile) {
                Log.i(TAG, "no grammar library: ${library.path}")
                failed = true
                return null
            }
            val language = TSLanguage(library.absolutePath, "tree_sitter_rust")
            val queryText = context.assets.open("treesitter/rust/highlights.scm")
                .bufferedReader().use { it.readText() }
            // does the query fit the grammar? (throws when it does not)
            TSQuery(language, queryText).close()
            return RustGrammar(language, queryText).also { cached = it }
        } catch (t: Throwable) {
            Log.w(TAG, "tree-sitter is not available", t)
            failed = true
            return null
        }
    }
}
