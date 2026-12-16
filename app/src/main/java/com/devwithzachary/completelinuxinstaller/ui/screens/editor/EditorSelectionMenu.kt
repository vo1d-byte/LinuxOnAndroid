package com.devwithzachary.completelinuxinstaller.ui.screens.editor

import android.content.ActivityNotFoundException
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.os.Build
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.devwithzachary.completelinuxinstaller.R
import x.github.module.editor.view.EditorView
import x.github.module.editor.view.FloatingBar

/**
 * What the floating bar over the selection (or the cursor) offers, as in xedit: in the
 * bar search, cut, copy, paste and select all; in its menu comment, share and the apps
 * of the phone that take text (translators, assistants, ...).
 */
class EditorSelectionMenu(
    private val context: Context,
    private val fileName: () -> String,
    private val onSearch: () -> Unit,
    /** The language server of the file on screen, or null when there is none running. */
    private val lsp: () -> LspBinding? = { null }
) : EditorView.SelectionMenu {

    // the apps that take text (Intent.ACTION_PROCESS_TEXT), asked for once
    private val processTextActivities: List<ResolveInfo> by lazy {
        val intent = Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain")
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.queryIntentActivities(intent, 0)
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    override fun onCreateItems(editor: EditorView): List<FloatingBar.Item> {
        val selected = editor.isSelected()
        val editable = editor.isEditable()
        val items = ArrayList<FloatingBar.Item>()
        items += FloatingBar.Item(ID_SEARCH, context.getString(R.string.editor_sel_search), icon(R.drawable.editor_sel_search))
        if (selected && editable) {
            items += FloatingBar.Item(ID_CUT, context.getString(R.string.editor_sel_cut), icon(R.drawable.editor_sel_cut))
        }
        if (selected) {
            items += FloatingBar.Item(ID_COPY, context.getString(R.string.editor_sel_copy), icon(R.drawable.editor_sel_copy))
        }
        if (editable && clipboardHasText()) {
            items += FloatingBar.Item(ID_PASTE, context.getString(R.string.editor_sel_paste), icon(R.drawable.editor_sel_paste))
        }
        items += FloatingBar.Item(
            ID_SELECT_ALL, context.getString(R.string.editor_sel_select_all), icon(R.drawable.editor_sel_select_all)
        )
        // the selection (or the line of the cursor) commented out, or back in if it is one
        if (editable) {
            commentStyleFor(fileName())?.let { style ->
                editor.isCommentedOut(style)?.let { commented ->
                    items += FloatingBar.Item(
                        ID_COMMENT,
                        context.getString(if (commented) R.string.editor_sel_uncomment else R.string.editor_sel_comment),
                        icon(R.drawable.editor_sel_comment),
                        overflow = true
                    )
                }
            }
        }
        // what the language server can tell and do (info and the diagnostics also without a selection)
        lsp()?.let { nav ->
            items += FloatingBar.Item(
                ID_HOVER, context.getString(R.string.editor_lsp_hover), icon(R.drawable.editor_lsp_hover), overflow = true
            )
            if (nav.canDefine) {
                items += FloatingBar.Item(
                    ID_DEFINITION, context.getString(R.string.editor_lsp_definition),
                    icon(R.drawable.editor_lsp_definition), overflow = true
                )
            }
            if (nav.canFindReferences) {
                items += FloatingBar.Item(
                    ID_REFERENCES, context.getString(R.string.editor_lsp_references),
                    icon(R.drawable.editor_lsp_references), overflow = true
                )
            }
            if (editable && nav.canRename) {
                items += FloatingBar.Item(
                    ID_RENAME, context.getString(R.string.editor_lsp_rename), icon(R.drawable.editor_lsp_rename), overflow = true
                )
            }
            if (editable && nav.canCodeAction) {
                items += FloatingBar.Item(
                    ID_CODE_ACTIONS, context.getString(R.string.editor_lsp_code_actions),
                    icon(R.drawable.editor_lsp_code_action), overflow = true
                )
            }
            if (editable && nav.canFormat) {
                items += FloatingBar.Item(
                    ID_FORMAT, context.getString(R.string.editor_lsp_format), icon(R.drawable.editor_lsp_format), overflow = true
                )
            }
        }
        if (selected) {
            items += FloatingBar.Item(
                ID_SHARE, context.getString(R.string.editor_sel_share), icon(R.drawable.editor_sel_share), overflow = true
            )
            processTextActivities.forEachIndexed { index, info ->
                items += FloatingBar.Item(
                    ID_PROCESS_TEXT + index,
                    info.loadLabel(context.packageManager),
                    info.loadIcon(context.packageManager),
                    overflow = true,
                    tintIcon = false
                )
            }
        }
        return items
    }

    override fun onItemClick(editor: EditorView, item: FloatingBar.Item): Boolean {
        when (item.id) {
            ID_SEARCH -> onSearch()
            ID_COPY -> editor.copy()
            ID_CUT -> editor.cut()
            ID_PASTE -> editor.paste()
            // it shows the bar again itself, over all the text
            ID_SELECT_ALL -> editor.selectAll()
            ID_COMMENT -> commentStyleFor(fileName())?.let { editor.toggleComment(it) }
            ID_HOVER -> lsp()?.hover()
            ID_DEFINITION -> lsp()?.definition()
            ID_REFERENCES -> lsp()?.references()
            ID_RENAME -> lsp()?.rename()
            ID_CODE_ACTIONS -> lsp()?.codeActions()
            ID_FORMAT -> lsp()?.format()
            ID_SHARE -> selectedTextToSend(editor)?.let { text ->
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                startSafely(Intent.createChooser(send, null))
            }
            else -> {
                val info = processTextActivities.getOrNull(item.id - ID_PROCESS_TEXT) ?: return true
                selectedTextToSend(editor)?.let { text ->
                    startSafely(
                        Intent(Intent.ACTION_PROCESS_TEXT)
                            .setType("text/plain")
                            .setClassName(info.activityInfo.packageName, info.activityInfo.name)
                            .putExtra(Intent.EXTRA_PROCESS_TEXT, text)
                            // what they give back is not put in place of the selection
                            .putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
                    )
                }
            }
        }
        return true
    }

    private fun icon(id: Int) = ContextCompat.getDrawable(context, id)

    // The selected text, if it is small enough to go in an Intent: more than about a
    // megabyte in a transaction makes the system throw, and all of a large file would.
    private fun selectedTextToSend(editor: EditorView): String? {
        val text = editor.getSelectedText()
        if (text.length > MAX_SENT_CHARS) {
            Toast.makeText(context, R.string.editor_sel_too_large, Toast.LENGTH_SHORT).show()
            return null
        }
        return text
    }

    private fun clipboardHasText(): Boolean {
        val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return false
        return clipboard.primaryClipDescription?.hasMimeType("text/*") == true
    }

    private fun startSafely(intent: Intent) {
        try {
            context.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            // the app is gone: nothing to do
        } catch (e: SecurityException) {
            // not allowed to start it
        }
    }

    private companion object {
        const val ID_SEARCH = 1
        const val ID_COPY = 2
        const val ID_CUT = 3
        const val ID_PASTE = 4
        const val ID_SELECT_ALL = 5
        const val ID_COMMENT = 6
        const val ID_SHARE = 7
        const val ID_HOVER = 20
        const val ID_DEFINITION = 21
        const val ID_REFERENCES = 22
        const val ID_RENAME = 23
        const val ID_CODE_ACTIONS = 24
        const val ID_FORMAT = 25
        const val ID_PROCESS_TEXT = 100
        const val MAX_SENT_CHARS = 100_000
    }
}
