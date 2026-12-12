package x.github.module.treesitter.glue

import android.util.Log
import x.github.module.editor.highlight.SyntaxHighlighter
import x.github.module.treesitter.TSLanguage

/**
 * Entry point of the highlighting by tree-sitter. The app finds it by name (it is not
 * there in a build without this module), so it takes only plain types: the grammar
 * library and the highlights query are files the app downloaded, not part of the APK.
 */
object TreeSitterHighlighters {
    private const val TAG = "TreeSitter"

    // one loaded language per library file (loading the same file again gives the same handle)
    private val languages = HashMap<String, TSLanguage>()

    /**
     * A highlighter that colors a file from its syntax tree, or null when it cannot
     * (the library does not load: another CPU, a missing symbol, ...).
     *
     * @param languageName the grammar's name: the library exports `tree_sitter_<languageName>`
     * @param libraryPath the grammar's shared library
     * @param queryText the highlights query of the language, with what it inherits already in it
     * @param fallback colors the lines until the first tree is there, and always if tree-sitter fails; may be null
     * @param colors keyword, string, comment, number, type, function, variable (ARGB)
     */
    @JvmStatic
    @Synchronized
    fun create(
        languageName: String,
        libraryPath: String,
        queryText: String,
        fallback: SyntaxHighlighter?,
        colors: IntArray
    ): SyntaxHighlighter? {
        return try {
            val language = languages.getOrPut("$languageName|$libraryPath") {
                TSLanguage(libraryPath, "tree_sitter_$languageName")
            }
            TreeSitterHighlighter(Grammar(language, queryText), colors, fallback)
        } catch (t: Throwable) {
            Log.w(TAG, "tree-sitter is not available for $languageName", t)
            null
        }
    }
}

internal class Grammar(val language: TSLanguage, val queryText: String)
