package com.devwithzachary.completelinuxinstaller.ui.screens.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.devwithzachary.completelinuxinstaller.R

/** The ⋮ of an entry of the file browser. */
@Composable
internal fun EntryMenu(
    entry: EditorFiles.Entry,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onDuplicate: () -> Unit,
    onCopyPath: () -> Unit,
    onTerminal: () -> Unit
) {
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Rounded.MoreVert, contentDescription = null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(context.getString(R.string.editor_menu_rename)) },
                onClick = { open = false; onRename() }
            )
            if (!entry.isDir) {
                DropdownMenuItem(
                    text = { Text(context.getString(R.string.editor_menu_duplicate)) },
                    onClick = { open = false; onDuplicate() }
                )
            }
            DropdownMenuItem(
                text = { Text(context.getString(R.string.editor_menu_copy_path)) },
                onClick = { open = false; onCopyPath() }
            )
            DropdownMenuItem(
                text = { Text(context.getString(R.string.editor_menu_terminal)) },
                onClick = { open = false; onTerminal() }
            )
            DropdownMenuItem(
                text = { Text(context.getString(R.string.editor_menu_delete)) },
                onClick = { open = false; onDelete() }
            )
        }
    }
}
