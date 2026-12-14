package com.devwithzachary.completelinuxinstaller.ui.screens.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.devwithzachary.completelinuxinstaller.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import x.github.module.piecetable.common.Range

/** What the find bar shows. */
class FindState {
    var open by mutableStateOf(false)
    var query by mutableStateOf("")
    var replacement by mutableStateOf("")
    var caseSensitive by mutableStateOf(false)
    var regex by mutableStateOf(false)
    var showReplace by mutableStateOf(false)

    /** How many matches there are, and which one is the current (1-based; 0: none). */
    var count by mutableIntStateOf(0)
    var current by mutableIntStateOf(0)

    /** The query is a regex that does not parse. */
    var invalid by mutableStateOf(false)
}

/** Searches the text of the editor that is on screen and moves between the matches. */
class FindController(
    private val state: FindState,
    private val liveView: () -> CodeEditorView?,
    private val scope: CoroutineScope
) {
    private var job: Job? = null

    /** Opens the bar; a short selection becomes the query. */
    fun open(view: CodeEditorView?) {
        val selected = if (view != null && view.isSelected()) view.getSelectedText() else ""
        if (selected.isNotEmpty() && selected.length <= 200 && '\n' !in selected) state.query = selected
        state.open = true
        search(select = true)
    }

    fun close() {
        job?.cancel()
        state.open = false
        state.count = 0
        state.current = 0
        liveView()?.clearSearchResults()
    }

    /** Finds the matches again (the query changed, or the text did); [select]: go to the first one at the cursor. */
    fun search(select: Boolean) {
        val view = liveView() ?: return
        job?.cancel()
        if (state.query.isEmpty()) {
            view.clearSearchResults()
            state.count = 0
            state.current = 0
            state.invalid = false
            return
        }
        val options = if (state.caseSensitive) emptySet() else setOf(RegexOption.IGNORE_CASE)
        val regex = try {
            if (state.regex) Regex(state.query, options) else Regex(Regex.escape(state.query), options)
        } catch (e: Exception) {
            state.invalid = true
            state.count = 0
            state.current = 0
            view.clearSearchResults()
            return
        }
        state.invalid = false
        job = scope.launch {
            val found = withContext(Dispatchers.Default) {
                view.find(regex, limitResultCount = MAX_MATCHES).filter { !Range.isEmpty(it) }
            }
            view.setSearchResults(found)
            state.count = found.size
            if (found.isEmpty()) {
                state.current = 0
            } else if (select) {
                show(view, found, firstAtOrAfter(view, found))
            } else {
                state.current = state.current.coerceIn(1, found.size)
            }
        }
    }

    fun next() {
        val view = liveView() ?: return
        val list = view.getSearchResults()
        if (list.isEmpty()) return
        show(view, list, state.current % list.size)
    }

    fun previous() {
        val view = liveView() ?: return
        val list = view.getSearchResults()
        if (list.isEmpty()) return
        show(view, list, (state.current - 2 + list.size) % list.size)
    }

    fun replaceCurrent() {
        val view = liveView() ?: return
        val list = view.getSearchResults()
        val index = state.current - 1
        if (index in list.indices) view.replace(state.replacement, list[index])
        search(select = true)
    }

    fun replaceAll() {
        val view = liveView() ?: return
        val list = view.getSearchResults()
        if (list.isNotEmpty()) view.replaceAll(state.replacement, list)
        view.clearSearchResults()
        search(select = false)
    }

    private fun show(view: CodeEditorView, matches: List<Range>, index: Int) {
        state.current = index + 1
        view.setSelection(matches[index])
        view.scrollToRange(matches[index])
    }

    // the first match from the start of the selection (or the cursor) on; the first of all if none
    private fun firstAtOrAfter(view: CodeEditorView, matches: List<Range>): Int {
        val selection = view.getSelection()
        val line = selection?.startLine ?: view.getCursorLine()
        val column = selection?.startColumn ?: view.getCursorColumn()
        val index = matches.indexOfFirst { it.startLine > line || (it.startLine == line && it.startColumn >= column) }
        return if (index >= 0) index else 0
    }

    private companion object {
        const val MAX_MATCHES = 20_000
    }
}

@Composable
internal fun FindBar(state: FindState, controller: FindController) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    Surface(color = scheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                IconButton(onClick = { controller.close() }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(20.dp))
                }
                CompactField(
                    value = state.query,
                    onChange = {
                        state.query = it
                        controller.search(select = true)
                    },
                    hint = context.getString(R.string.editor_find_hint),
                    modifier = Modifier.weight(1f).focusRequester(focus),
                    error = state.invalid,
                    onDone = { controller.next() }
                )
                Text(
                    if (state.count == 0) "0" else "${state.current}/${state.count}",
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                IconButton(onClick = { controller.previous() }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = null)
                }
                IconButton(onClick = { controller.next() }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Toggle("Aa", state.caseSensitive) {
                    state.caseSensitive = !state.caseSensitive
                    controller.search(select = true)
                }
                Toggle(".*", state.regex) {
                    state.regex = !state.regex
                    controller.search(select = true)
                }
                Toggle(context.getString(R.string.editor_find_replace), state.showReplace) {
                    state.showReplace = !state.showReplace
                }
            }
            if (state.showReplace) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    CompactField(
                        value = state.replacement,
                        onChange = { state.replacement = it },
                        hint = context.getString(R.string.editor_replace_hint),
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { controller.replaceCurrent() }) {
                        Text(context.getString(R.string.editor_find_replace))
                    }
                    TextButton(onClick = { controller.replaceAll() }) {
                        Text(context.getString(R.string.editor_find_replace_all))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Toggle(label: String, on: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = if (on) scheme.secondaryContainer else Color.Transparent,
        contentColor = if (on) scheme.onSecondaryContainer else scheme.onSurfaceVariant
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun CompactField(
    value: String,
    onChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    error: Boolean = false,
    onDone: () -> Unit = {}
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(10.dp)
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = scheme.onSurface, fontFamily = FontFamily.Monospace),
        cursorBrush = SolidColor(scheme.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onDone() }, onDone = { onDone() }),
        modifier = modifier,
        decorationBox = { inner ->
            Box(
                Modifier
                    .height(38.dp)
                    .clip(shape)
                    .background(scheme.surfaceContainerHighest)
                    .border(if (error) 1.dp else 0.dp, scheme.error, shape)
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (value.isEmpty()) Text(hint, color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                inner()
            }
        }
    )
}
