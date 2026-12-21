package com.devwithzachary.completelinuxinstaller.ui.screens.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineScope
import java.io.File

/** One open file. The text itself lives in the editor view while it is on screen. */
class EditorTab(val file: File, val containerId: String) {
    val id: String = file.absolutePath
    val name: String get() = file.name

    /** Edits kept while the view is not on screen (another tab, another screen). */
    var unsavedText: String? = null
    var modified by mutableStateOf(false)
    var line: Int = 1
    var column: Int = 1
}

/** What the editor remembers while the user moves between screens or rotates. */
class EditorSession : ViewModel() {
    var containerId by mutableStateOf<String?>(null)
    var currentDir by mutableStateOf<File?>(null)
    var activeId by mutableStateOf<String?>(null)
    var wordWrap by mutableStateOf(false)

    /** Goes up when the syntax parsers are installed, updated or removed: files are colored again. */
    var parsersVersion by mutableIntStateOf(0)

    /** The language server (rust-analyzer) is off until the user turns it on: it is heavy. */
    var lspEnabled by mutableStateOf(false)

    /** The saved choice is read once per session (it is what the user left, not what this class starts with). */
    var lspRestored = false

    /** What the user chose for the editor (made by the screen, which has the context). */
    var settings: EditorSettings? = null
    var lspStatus by mutableStateOf("")
    val lspHosts = HashMap<String, LspHost>()
    val lspLog = LspLog()

    /** The find bar: what it searches for survives the screen being left. */
    val find = FindState()
    val hostScope: CoroutineScope get() = viewModelScope
    val tabs = mutableStateListOf<EditorTab>()

    val activeTab: EditorTab? get() = tabs.firstOrNull { it.id == activeId }

    fun activate(tab: EditorTab) {
        activeId = tab.id
    }

    fun add(tab: EditorTab) {
        tabs.add(tab)
        activeId = tab.id
    }

    override fun onCleared() {
        lspHosts.values.forEach { it.close() }
        lspHosts.clear()
    }

    fun close(tab: EditorTab) {
        val index = tabs.indexOf(tab)
        if (index < 0) return
        tabs.removeAt(index)
        if (activeId == tab.id) {
            activeId = tabs.getOrNull(minOf(index, tabs.lastIndex))?.id
        }
    }
}
