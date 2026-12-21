package com.devwithzachary.completelinuxinstaller.ui.screens.editor

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.viewmodel.compose.viewModel
import com.devwithzachary.completelinuxinstaller.R
import com.devwithzachary.completelinuxinstaller.engine.PRootEngine
import com.devwithzachary.completelinuxinstaller.model.ContainerInstance
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import x.github.module.editor.input.AutoPair
import x.github.module.editor.input.CommentToggle
import x.github.module.editor.structure.IndentationGuideProvider
import x.github.module.editor.structure.PlainBracketMatcher
import x.github.module.editor.view.EditorView
import x.github.module.piecetable.common.Range
import java.io.File
import java.util.concurrent.Executors

private val ioExecutor = Executors.newSingleThreadExecutor()

/** Colors the editor view needs, taken from the app's Material 3 color scheme. */
private data class EditorColors(
    val background: Int,
    val text: Int,
    val lineNumber: Int,
    val currentLineNumber: Int,
    val currentLine: Int,
    val selection: Int,
    val accent: Int,
    val gutter: Int,
    val divider: Int,
    val dark: Boolean
)

private val FIXED_DARK_COLORS = EditorColors(
    background = 0xFF1B1D23.toInt(),
    text = 0xFFD4D4D4.toInt(),
    lineNumber = 0xFF6E7681.toInt(),
    currentLineNumber = 0xFFC9D1D9.toInt(),
    currentLine = 0xFF252830.toInt(),
    selection = 0x553B82F6,
    accent = 0xFF82AAFF.toInt(),
    gutter = 0xFF1B1D23.toInt(),
    divider = 0xFF30343C.toInt(),
    dark = true
)

private val FIXED_LIGHT_COLORS = EditorColors(
    background = 0xFFFFFFFF.toInt(),
    text = 0xFF24292F.toInt(),
    lineNumber = 0xFF8C959F.toInt(),
    currentLineNumber = 0xFF24292F.toInt(),
    currentLine = 0xFFF3F4F6.toInt(),
    selection = 0x55338FFF,
    accent = 0xFF0969DA.toInt(),
    gutter = 0xFFF6F8FA.toInt(),
    divider = 0xFFD0D7DE.toInt(),
    dark = false
)

/** What of the settings the view itself shows. */
private data class ViewSettings(
    val fontSize: Float,
    val tabSize: Int,
    val lineNumbers: Boolean,
    val indentGuides: Boolean,
    val wrap: Boolean
)

/** Per-view bookkeeping, kept in the view's tag. */
private class ViewState(var dark: Boolean) {
    var colors: EditorColors? = null
    var applied: ViewSettings? = null
    var lsp: LspBinding? = null
    var parsers = 0
    var highlighterGeneration = 0
    var localCompletion: LocalCompletion? = null
    var localBinding: LocalCompletionBinding? = null
    @Volatile var released = false
    var loaded = false
}

/** Whether the tab is of [path] or of a file in it (it is a folder). */
private fun tabIsUnder(tab: EditorTab, path: File): Boolean {
    val file = tab.file.absolutePath
    val base = path.absolutePath
    return file == base || file.startsWith("$base/")
}

/** Lets the language server's binding, made once, talk to the screen as it is now. */
private class LspUiProxy : LspUi {
    var target: LspUi? = null

    override fun message(text: String) {
        target?.message(text)
    }

    override fun openLocation(place: PlaceRef) {
        target?.openLocation(place)
    }

    override fun showLocations(title: String, places: List<PlaceRef>) {
        target?.showLocations(title, places)
    }

    override fun promptRename(current: String, onConfirm: (String) -> Unit) {
        target?.promptRename(current, onConfirm)
    }

    override fun chooseAction(title: String, titles: List<String>, onPick: (Int) -> Unit) {
        target?.chooseAction(title, titles, onPick)
    }

    override fun hasUnsavedChanges(file: File): Boolean = target?.hasUnsavedChanges(file) ?: false
}

private class LiveRef {
    var view: CodeEditorView? = null
}

/** Files bigger than this are not sent to a language server. */
private const val LSP_MAX_BYTES = 400_000L

private val EXTRA_KEYS = listOf(
    "⇥" to "    ", "{" to "{", "}" to "}", "(" to "(", ")" to ")", "[" to "[", "]" to "]",
    "<" to "<", ">" to ">", ";" to ";", ":" to ":", "\"" to "\"", "'" to "'", "=" to "=",
    "+" to "+", "-" to "-", "*" to "*", "/" to "/", "\\" to "\\", "|" to "|", "&" to "&",
    "!" to "!", "?" to "?", "_" to "_", "#" to "#", "$" to "$", "%" to "%", "~" to "~",
    "`" to "`", "," to ",", "." to "."
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    containers: List<ContainerInstance>,
    defaultContainerId: String,
    onRunInTerminal: (command: String, containerId: String) -> Unit,
    pRootEngine: PRootEngine,
    onInstallPackage: (packageId: String, containerId: String) -> Unit,
    modifier: Modifier = Modifier,
    session: EditorSession = viewModel()
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val settings = remember {
        session.settings ?: EditorSettings(context.getSharedPreferences("editor_prefs", Context.MODE_PRIVATE))
            .also { session.settings = it }
    }
    val liveRef = remember { LiveRef() }
    val findController = remember { FindController(session.find, { liveRef.view }, scope) }
    fun openSearch() {
        findController.open(liveRef.view)
    }
    // another file, another text: the matches were of the one that is gone
    LaunchedEffect(session.activeId) {
        if (session.find.open) findController.close()
    }
    val scheme = MaterialTheme.colorScheme
    val appIsDark = scheme.surface.luminance() < 0.5f
    val dark = when (settings.theme) {
        "dark" -> true
        "light" -> false
        else -> appIsDark
    }

    val editorColors = when (settings.theme) {
        "dark" -> FIXED_DARK_COLORS
        "light" -> FIXED_LIGHT_COLORS
        else -> EditorColors(
            background = scheme.surface.toArgb(),
            text = scheme.onSurface.toArgb(),
            lineNumber = scheme.onSurfaceVariant.copy(alpha = 0.6f).toArgb(),
            currentLineNumber = scheme.primary.toArgb(),
            currentLine = scheme.surfaceContainerHigh.copy(alpha = 0.6f).toArgb(),
            selection = scheme.primary.copy(alpha = 0.35f).toArgb(),
            accent = scheme.primary.toArgb(),
            gutter = scheme.surfaceContainerLow.toArgb(),
            divider = scheme.outlineVariant.toArgb(),
            dark = dark
        )
    }
    val viewSettings = ViewSettings(
        fontSize = settings.fontSize,
        tabSize = settings.tabSize,
        lineNumbers = settings.lineNumbers,
        indentGuides = settings.indentGuides,
        wrap = settings.wordWrap
    )

    val container: ContainerInstance? = remember(containers, session.containerId, defaultContainerId) {
        containers.firstOrNull { it.id == session.containerId }
            ?: containers.firstOrNull { it.id == defaultContainerId }
            ?: containers.firstOrNull()
    }

    LaunchedEffect(container?.id) {
        val c = container ?: return@LaunchedEffect
        val dir = session.currentDir
        if (session.containerId != c.id || dir == null || !dir.absolutePath.startsWith(c.rootDir.absolutePath)) {
            session.containerId = c.id
            session.currentDir = withContext(Dispatchers.IO) { EditorFiles.homeDir(c.rootDir, c.defaultUser) }
        }
    }

    var showFiles by rememberSaveable { mutableStateOf(false) }
    var showGoto by rememberSaveable { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var showLspLog by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var locationsSheet by remember { mutableStateOf<Pair<String, List<PlaceRef>>?>(null) }
    var renamePrompt by remember { mutableStateOf<Pair<String, (String) -> Unit>?>(null) }
    var actionChooser by remember { mutableStateOf<Triple<String, List<String>, (Int) -> Unit>?>(null) }

    val parserStore = remember { ParserStore.get(context) }
    val parsersAvailable = remember { Highlighters.treeSitterBuilt && parserStore.isSupportedDevice }

    // the choice of the language server survives a restart of the app
    val editorPrefs = remember { context.getSharedPreferences("editor_prefs", Context.MODE_PRIVATE) }
    LaunchedEffect(Unit) {
        if (!session.lspRestored) {
            session.lspRestored = true
            session.lspEnabled = editorPrefs.getBoolean("lsp_enabled", false)
        }
    }

    // parsers installed before the snippets were part of them: fetch the snippets (a small file)
    LaunchedEffect(Unit) {
        if (parserStore.isInstalled && !parserStore.hasSnippets) parserStore.ensureSnippets()
    }
    var showParsers by rememberSaveable { mutableStateOf(false) }

    // the first time the editor is opened: offer the parsers once; later, look for an update now and then
    LaunchedEffect(parsersAvailable) {
        if (!parsersAvailable) return@LaunchedEffect
        if (!parserStore.isInstalled) {
            if (!parserStore.promptDismissed) showParsers = true
        } else if (System.currentTimeMillis() - parserStore.lastUpdateCheck > 7L * 24 * 60 * 60 * 1000) {
            if (parserStore.checkForUpdate() == ParserStore.UpdateState.AVAILABLE) {
                snackbar.showSnackbar("Syntax parser update available: menu, Syntax parsers.")
            }
        }
    }
    var pendingClose by remember { mutableStateOf<EditorTab?>(null) }

    fun message(id: Int, vararg args: Any) {
        scope.launch { snackbar.showSnackbar(context.getString(id, *args)) }
    }

    fun openFile(file: File, line: Int = 1, column: Int = 1) {
        val c = container ?: return
        scope.launch {
            val target = withContext(Dispatchers.IO) { EditorFiles.resolve(c.rootDir, file) }
            val existing = session.tabs.firstOrNull { it.id == target.absolutePath }
            if (existing != null) {
                if (line > 1 || column > 1) {
                    existing.line = line
                    existing.column = column
                }
                if (existing.id == session.activeId) {
                    liveRef.view?.gotoLine(line, column, true)
                } else {
                    session.activate(existing)
                }
                return@launch
            }
            when (val probe = withContext(Dispatchers.IO) { EditorFiles.probe(target) }) {
                EditorFiles.Probe.Ok -> session.add(
                    EditorTab(target, c.id).also {
                        it.line = line
                        it.column = column
                    }
                )
                EditorFiles.Probe.TooLarge -> message(R.string.editor_too_large)
                EditorFiles.Probe.Binary -> message(R.string.editor_binary)
                is EditorFiles.Probe.Failed -> message(R.string.editor_open_failed, probe.message)
            }
        }
    }

    fun navigateTo(place: PlaceRef) {
        val file = place.file
        if (file == null) {
            message(R.string.editor_open_failed, place.uri)
            return
        }
        val range = Range(place.line, place.column, place.endLine, place.endColumn)
        val current = session.activeTab
        if (current != null && current.file.absolutePath == file.absolutePath) {
            liveRef.view?.let { v ->
                v.setSelection(range)
                v.scrollToRange(range)
            }
        } else {
            openFile(file, place.line, place.column)
        }
    }

    // what the language server of the file on screen asks of the screen (the newest one is used)
    val lspUiProxy = remember { LspUiProxy() }
    SideEffect {
        lspUiProxy.target = object : LspUi {
            override fun message(text: String) {
                scope.launch { snackbar.showSnackbar(text) }
            }

            override fun openLocation(place: PlaceRef) = navigateTo(place)

            override fun showLocations(title: String, places: List<PlaceRef>) {
                locationsSheet = title to places
            }

            override fun promptRename(current: String, onConfirm: (String) -> Unit) {
                renamePrompt = current to onConfirm
            }

            override fun chooseAction(title: String, titles: List<String>, onPick: (Int) -> Unit) {
                actionChooser = Triple(title, titles, onPick)
            }

            override fun hasUnsavedChanges(file: File): Boolean =
                session.tabs.any { it.modified && it.file.absolutePath == file.absolutePath }
        }
    }

    suspend fun saveTab(tab: EditorTab): Boolean {
        val live = liveRef.view
        val isLive = live != null && tab.id == session.activeId
        val text: String
        var version = 0L
        if (isLive) {
            text = live!!.getText()
            version = live.getTextVersion()
        } else {
            text = tab.unsavedText ?: return true
        }
        val result = withContext(Dispatchers.IO) { EditorFiles.writeText(tab.file, text) }
        return if (result.isSuccess) {
            if (isLive) live!!.markSaved(version)
            tab.unsavedText = null
            tab.modified = false
            true
        } else {
            message(R.string.editor_save_failed, result.exceptionOrNull()?.message ?: "")
            false
        }
    }

    fun closeNow(tab: EditorTab) {
        session.close(tab)
    }

    fun requestClose(tab: EditorTab) {
        if (tab.modified) pendingClose = tab else closeNow(tab)
    }

    val active = session.activeTab
    val runnable = active != null && EditorRunner.canRun(active.file)

    var toolTick by remember { mutableIntStateOf(0) }
    var installing by remember { mutableStateOf(setOf<String>()) }
    val missing by produceState(emptyList<ToolReq>(), active?.id, container?.id, session.lspEnabled, toolTick) {
        val tab = active
        val c = container
        value = if (tab == null || c == null) {
            emptyList()
        } else {
            withContext(Dispatchers.IO) { EditorTools.missing(c.rootDir, tab.name, session.lspEnabled) }
        }
    }
    // while something installs, look again every few seconds
    LaunchedEffect(installing, toolTick) {
        if (installing.isNotEmpty()) {
            delay(4000)
            toolTick++
        }
    }
    LaunchedEffect(missing) {
        val still = installing.filter { id -> missing.any { it.recipeId == id } }.toSet()
        if (still != installing) installing = still
    }

    fun bindLsp(view: CodeEditorView, tab: EditorTab) {
        val state = view.tag as? ViewState ?: return
        if (state.lsp != null || state.released || !state.loaded || !session.lspEnabled) return
        if (EditorTools.lspRequirement(tab.name) == null) return
        val c = containers.firstOrNull { it.id == tab.containerId } ?: return
        scope.launch {
            val ready = withContext(Dispatchers.IO) {
                EditorTools.missing(c.rootDir, tab.name, true).isEmpty() && tab.file.length() < LSP_MAX_BYTES
            }
            if (!ready || state.released || state.lsp != null || !session.lspEnabled) return@launch
            val root = withContext(Dispatchers.IO) { LspSupport.projectRoot(c.rootDir, tab.file) }
            val options = withContext(Dispatchers.IO) { LspSupport.initOptions(c.rootDir, tab.file) }
            val host = LspSupport.hostFor(
                session, pRootEngine, c, EditorFiles.guestPath(c.rootDir, root), options,
                EditorFiles.guestPath(c.rootDir, tab.file)
            )
            val uri = LspSupport.uriOf(EditorFiles.guestPath(c.rootDir, tab.file))
            val binding = LspBinding(
                view, host, uri, "rust", session.hostScope, state.localCompletion, state.localBinding,
                c.rootDir, lspUiProxy
            )
            state.lsp = binding
            binding.attach()
        }
    }

    // the server is turned on, or what it needs got installed
    LaunchedEffect(session.lspEnabled, missing, session.activeId) {
        val view = liveRef.view
        val tab = session.activeTab
        if (view != null && tab != null) {
            if (session.lspEnabled) {
                bindLsp(view, tab)
            } else {
                (view.tag as? ViewState)?.let { st ->
                    st.lsp?.detach()
                    st.lsp = null
                }
            }
        }
    }

    Box(modifier.fillMaxSize().background(scheme.surface)) {
        Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
            EditorTopBar(
                title = active?.name ?: context.getString(R.string.nav_editor),
                subtitle = (
                    active?.let { tab ->
                        container?.let { EditorFiles.guestPath(it.rootDir, tab.file) } ?: tab.file.absolutePath
                    } ?: container?.name
                    )?.let { base ->
                    if (session.lspEnabled && active != null && EditorTools.lspRequirement(active.name) != null) {
                        // the status first: a long path is cut at its end
                        "LSP " + session.lspStatus + "  ·  " + base
                    } else {
                        base
                    }
                },
                modified = active?.modified == true,
                hasFile = active != null,
                canRun = runnable,
                menuOpen = menuOpen,
                wordWrap = settings.wordWrap,
                onFiles = { showFiles = true },
                onUndo = { liveRef.view?.undo() },
                onRedo = { liveRef.view?.redo() },
                onSave = {
                    val tab = session.activeTab ?: return@EditorTopBar
                    scope.launch { if (saveTab(tab)) snackbar.showSnackbar(context.getString(R.string.editor_saved)) }
                },
                onRun = {
                    val tab = session.activeTab ?: return@EditorTopBar
                    scope.launch {
                        val c = containers.firstOrNull { it.id == tab.containerId } ?: return@launch
                        val lacking = withContext(Dispatchers.IO) { EditorTools.missing(c.rootDir, tab.name, false) }
                        if (lacking.isNotEmpty()) {
                            message(R.string.editor_tool_missing, lacking.first().title)
                            return@launch
                        }
                        if (!saveTab(tab)) return@launch
                        val command = EditorRunner.commandFor(tab.file, c.rootDir)
                        if (command == null) message(R.string.editor_no_run) else onRunInTerminal(command, c.id)
                    }
                },
                onMenu = { menuOpen = it },
                onGoto = { showGoto = true },
                canComment = active != null && commentStyleFor(active.name) != null,
                onToggleComment = {
                    val style = active?.let { commentStyleFor(it.name) }
                    if (style != null) liveRef.view?.toggleComment(style)
                },
                onToggleWrap = {
                    settings.wordWrap = !settings.wordWrap
                    settings.save()
                },
                onCloseTab = { session.activeTab?.let { requestClose(it) } },
                showLsp = active != null && EditorTools.lspRequirement(active.name) != null,
                lspOn = session.lspEnabled,
                onToggleLsp = {
                    session.lspEnabled = !session.lspEnabled
                    if (!session.lspEnabled) session.lspStatus = ""
                    editorPrefs.edit().putBoolean("lsp_enabled", session.lspEnabled).apply()
                },
                onShowLspLog = { showLspLog = true },
                showParsers = parsersAvailable,
                onParsers = { showParsers = true },
                onSettings = { showSettings = true }
            )

            if (session.tabs.isNotEmpty()) {
                TabStrip(
                    tabs = session.tabs,
                    activeId = session.activeId,
                    onSelect = { session.activate(it) },
                    onClose = { requestClose(it) }
                )
            }
            if (session.find.open && active != null) {
                FindBar(session.find, findController)
            }
            if (active != null && missing.isNotEmpty()) {
                ToolInstallBar(
                    missing = missing,
                    installing = installing,
                    onInstall = { req ->
                        installing = installing + req.recipeId
                        onInstallPackage(req.recipeId, active.containerId)
                        toolTick++
                    }
                )
            }
            HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))

            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (active != null) {
                    key(active.id) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                val view = CodeEditorView(ctx)
                                view.tag = ViewState(editorColors.dark)
                                configureView(view, editorColors, viewSettings)
                                (view.tag as ViewState).colors = editorColors
                                (view.tag as ViewState).applied = viewSettings
                                view.setSelectionMenu(
                                    EditorSelectionMenu(ctx, { active.name }, { openSearch() }, { (view.tag as? ViewState)?.lsp })
                                )
                                (view.tag as ViewState).parsers = session.parsersVersion
                                liveRef.view = view
                                attachTab(view, active) { loaded -> bindLsp(loaded, active) }
                                view
                            },
                            update = { view ->
                                val state = view.tag as? ViewState
                                if (state != null) {
                                    // update runs on every recomposition: only touch the view on a real change
                                    if (state.colors != editorColors) {
                                        state.colors = editorColors
                                        applyColors(view, editorColors)
                                    }
                                    if (state.dark != editorColors.dark || state.parsers != session.parsersVersion) {
                                        state.dark = editorColors.dark
                                        state.parsers = session.parsersVersion
                                        installHighlighter(view, active, editorColors.dark)
                                    }
                                }
                                if (state != null && state.applied != viewSettings) {
                                    state.applied = viewSettings
                                    applyViewSettings(view, viewSettings)
                                }
                            },
                            onRelease = { view ->
                                releaseTab(view, active)
                                if (liveRef.view === view) liveRef.view = null
                            }
                        )
                    }
                } else {
                    EmptyState(
                        hasContainer = container != null,
                        onBrowse = { showFiles = true }
                    )
                }
                SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(12.dp))
            }

            if (active != null) {
                ExtraKeysBar(onKey = { text -> liveRef.view?.insert(text) })
            }
        }
    }

    if (showFiles && container != null) {
        FilesSheet(
            containers = containers,
            container = container,
            dir = session.currentDir ?: container.rootDir,
            onDirChange = { session.currentDir = it },
            onSelectContainer = { c ->
                session.containerId = c.id
                scope.launch {
                    session.currentDir = withContext(Dispatchers.IO) { EditorFiles.homeDir(c.rootDir, c.defaultUser) }
                }
            },
            onOpenFile = { file ->
                showFiles = false
                openFile(file)
            },
            onDismiss = { showFiles = false },
            onMessage = { id -> message(id) },
            showHidden = settings.showHidden,
            onBeforeChange = { path ->
                val blocking = session.tabs.firstOrNull { tabIsUnder(it, path) && it.modified }
                if (blocking != null) message(R.string.editor_lsp_unsaved_elsewhere, blocking.name)
                blocking == null
            },
            onChanged = { path -> session.tabs.filter { tabIsUnder(it, path) }.forEach { session.close(it) } },
            onTerminalAt = { target ->
                onRunInTerminal(
                    "cd " + EditorFiles.shellQuote(EditorFiles.guestPath(container.rootDir, target)),
                    container.id
                )
            }
        )
    }

    pendingClose?.let { tab ->
        AlertDialog(
            onDismissRequest = { pendingClose = null },
            title = { Text(context.getString(R.string.editor_unsaved_title)) },
            text = { Text(context.getString(R.string.editor_unsaved_message, tab.name)) },
            confirmButton = {
                TextButton(onClick = {
                    pendingClose = null
                    scope.launch { if (saveTab(tab)) closeNow(tab) }
                }) { Text(context.getString(R.string.editor_save)) }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { pendingClose = null }) {
                        Text(context.getString(R.string.editor_cancel))
                    }
                    TextButton(onClick = {
                        pendingClose = null
                        tab.unsavedText = null
                        tab.modified = false
                        closeNow(tab)
                    }) { Text(context.getString(R.string.editor_discard)) }
                }
            }
        )
    }

    if (showParsers && parsersAvailable) {
        ParsersDialog(
            store = parserStore,
            onDismiss = {
                showParsers = false
                parserStore.promptDismissed = true
            },
            onChanged = { session.parsersVersion++ }
        )
    }

    if (showLspLog) {
        val logText = session.lspLog.text().ifEmpty { "(empty)" }
        AlertDialog(
            onDismissRequest = { showLspLog = false },
            title = { Text(context.getString(R.string.editor_lsp_log)) },
            text = {
                Box(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    SelectionContainer {
                        Text(logText, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("language server log", logText))
                }) { Text(context.getString(R.string.editor_copy)) }
            },
            dismissButton = {
                TextButton(onClick = { showLspLog = false }) { Text(context.getString(R.string.editor_close)) }
            }
        )
    }

    locationsSheet?.let { (title, places) ->
        LocationsSheet(
            title = title,
            places = places,
            onPick = { place ->
                locationsSheet = null
                navigateTo(place)
            },
            onDismiss = { locationsSheet = null }
        )
    }

    renamePrompt?.let { (current, confirm) ->
        NameDialog(
            title = context.getString(R.string.editor_lsp_rename_title),
            confirmLabel = context.getString(R.string.editor_lsp_rename),
            initial = current,
            onConfirm = { name ->
                renamePrompt = null
                confirm(name.trim())
            },
            onDismiss = { renamePrompt = null }
        )
    }

    actionChooser?.let { (title, titles, pick) ->
        ActionChooser(
            title = title,
            titles = titles,
            onPick = { index ->
                actionChooser = null
                pick(index)
            },
            onDismiss = { actionChooser = null }
        )
    }

    if (showSettings) EditorSettingsDialog(settings) { showSettings = false }

    if (showGoto) {
        NameDialog(
            title = context.getString(R.string.editor_goto_line),
            confirmLabel = "OK",
            label = context.getString(R.string.editor_goto_line),
            keyboardNumber = true,
            onConfirm = { text ->
                showGoto = false
                text.trim().toIntOrNull()?.let { liveRef.view?.gotoLine(it, 1, true) }
            },
            onDismiss = { showGoto = false }
        )
    }
}

// region editor view plumbing

private fun configureView(view: EditorView, colors: EditorColors, settings: ViewSettings) {
    view.setTypeface(Typeface.MONOSPACE)
    view.setGutterEnabled(true)

    // typing: indentation of the line above, closing brackets and quotes, matching bracket
    view.setAutoIndent(true)
    view.setAutoPairs(AutoPair.DEFAULTS)
    view.setBracketMatcher(PlainBracketMatcher())
    view.setBracketMatchStyle()
    applyViewSettings(view, settings)
    applyColors(view, colors)
}

private fun applyViewSettings(view: EditorView, settings: ViewSettings) {
    view.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, settings.fontSize, view.resources.displayMetrics))
    view.setTabSize(settings.tabSize)
    view.setIndentUnit(" ".repeat(settings.tabSize))
    view.setLineNumbersVisible(settings.lineNumbers)
    view.setIndentGuideProvider(if (settings.indentGuides) IndentationGuideProvider(settings.tabSize) else null)
    if (view.isWordwrap() != settings.wrap) view.setWordwrap(settings.wrap)
}

/** The pairs that close themselves in this file: a `'` is a lifetime or an apostrophe in many places. */
private fun autoPairsFor(fileName: String): List<AutoPair> {
    val ext = fileName.substringAfterLast('.', "").lowercase()
    val quoteIsNotAPair = ext in setOf("rs", "md", "txt", "tex", "lisp", "el", "clj", "ml", "hs") || ext.isEmpty()
    return if (quoteIsNotAPair) AutoPair.DEFAULTS.filter { it.open != '\'' } else AutoPair.DEFAULTS
}

/** The comment marks of the file's language, or null when the editor does not know them. */
internal fun commentStyleFor(fileName: String): CommentToggle.Style? {
    val lang = EditorLanguages.forFile(fileName) ?: return null
    val style = CommentToggle.Style(lang.lineComments.firstOrNull(), lang.blockStart, lang.blockEnd)
    return if (style.hasLine || style.hasBlock) style else null
}

private fun applyColors(view: EditorView, c: EditorColors) {
    view.setBackgroundColor(c.background)
    view.setTextColor(c.text)
    view.setLineNumberColor(c.lineNumber)
    view.setCurrentLineNumberColor(c.currentLineNumber)
    view.setCurrentLineColor(c.currentLine)
    view.setSelectionColor(c.selection)
    view.setHandleColor(c.accent)
    view.setGutterBackgroundColor(c.gutter)
    view.setGutterDividerColor(c.divider)
    view.setIndentGuideColors(c.divider, c.accent)
}

private fun installHighlighter(view: EditorView, tab: EditorTab, dark: Boolean) {
    val palette = if (dark) HighlightPalette.DARK else HighlightPalette.LIGHT
    val state = view.tag as? ViewState
    val generation = (state?.highlighterGeneration ?: 0) + 1
    state?.highlighterGeneration = generation

    // the light highlighter now; the one of tree-sitter replaces it when it is ready
    val simple = Highlighters.simple(EditorLanguages.forFile(tab.name), palette)
    view.setSyntaxHighlighter(simple)
    Highlighters.treeSitterLater(
        context = view.context,
        fileName = tab.name,
        fallback = simple,
        palette = palette,
        post = { view.post(it) }
    ) { treeSitter ->
        // not if the view is gone, or a newer highlighter was asked for meanwhile
        if (state == null || (!state.released && state.highlighterGeneration == generation)) {
            view.setSyntaxHighlighter(treeSitter)
        }
    }
}

/** Fills a fresh view with the tab's text: the stashed edits, or the file read in the background. */
private fun attachTab(view: CodeEditorView, tab: EditorTab, onLoaded: (CodeEditorView) -> Unit) {
    val state = view.tag as ViewState
    val stash = tab.unsavedText
    if (stash != null) {
        view.post { loadText(view, tab, stash, restoreModified = true, onLoaded = onLoaded) }
    } else {
        ioExecutor.execute {
            val result = EditorFiles.readText(tab.file)
            view.post {
                val text = result.getOrNull()
                if (text != null) loadText(view, tab, text, restoreModified = false, onLoaded = onLoaded)
            }
        }
    }
    // keep a reference-free marker so a released view is never touched
    state.loaded = false
}

private fun loadText(
    view: CodeEditorView,
    tab: EditorTab,
    text: String,
    restoreModified: Boolean,
    onLoaded: (CodeEditorView) -> Unit
) {
    val state = view.tag as? ViewState ?: return
    if (state.released) return
    if (!view.setText(text)) {
        // the layout is being rebuilt: try again shortly
        view.postDelayed({ loadText(view, tab, text, restoreModified, onLoaded) }, 50)
        return
    }
    state.loaded = true
    view.setAutoPairs(autoPairsFor(tab.name))
    installHighlighter(view, tab, state.dark)

    // completions that need no server: snippets, keywords and the words of the file
    val store = ParserStore.get(view.context)
    val completion = LocalCompletion(view, tab.name) { store.snippetsFor(tab.name) }
    val localBinding = LocalCompletionBinding(view, completion)
    localBinding.attach()
    state.localCompletion = completion
    state.localBinding = localBinding
    ioExecutor.execute { runCatching { store.snippetsFor(tab.name) } } // read before they are needed
    view.setOnModifiedChangeListener { modified -> tab.modified = modified }
    if (restoreModified) {
        view.markUnsaved()
        tab.modified = true
    } else {
        tab.modified = false
    }
    if (tab.line > 1 || tab.column > 1) view.gotoLine(tab.line, tab.column, false)
    onLoaded(view)
}

/** The view is leaving the screen: remember unsaved edits and the cursor. */
private fun releaseTab(view: CodeEditorView, tab: EditorTab) {
    val state = view.tag as? ViewState ?: return
    state.released = true
    if (state.loaded) {
        tab.line = view.getCursorLine()
        tab.column = view.getCursorColumn()
        tab.unsavedText = if (view.isModified()) view.getText() else null
        tab.modified = tab.unsavedText != null
    }
    state.lsp?.detach()
    state.lsp = null
    state.localBinding?.detach()
    state.localBinding = null
    state.localCompletion = null
    view.setOnModifiedChangeListener(null)
    view.setSyntaxHighlighter(null)
}

// endregion

@Composable
private fun EditorTopBar(
    title: String,
    subtitle: String?,
    modified: Boolean,
    hasFile: Boolean,
    canRun: Boolean,
    menuOpen: Boolean,
    wordWrap: Boolean,
    onFiles: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onSave: () -> Unit,
    onRun: () -> Unit,
    onMenu: (Boolean) -> Unit,
    onGoto: () -> Unit,
    canComment: Boolean,
    onToggleComment: () -> Unit,
    onToggleWrap: () -> Unit,
    onCloseTab: () -> Unit,
    showLsp: Boolean,
    lspOn: Boolean,
    onToggleLsp: () -> Unit,
    onShowLspLog: () -> Unit,
    showParsers: Boolean,
    onParsers: () -> Unit,
    onSettings: () -> Unit
) {
    val context = LocalContext.current
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(
            Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onFiles) {
                Icon(Icons.Rounded.FolderOpen, contentDescription = context.getString(R.string.editor_open_files))
            }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (modified) {
                        Spacer(Modifier.width(6.dp))
                        Box(Modifier.size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                    }
                }
                if (subtitle != null) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (hasFile) {
                IconButton(onClick = onUndo) {
                    Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = context.getString(R.string.editor_undo))
                }
                IconButton(onClick = onRedo) {
                    Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = context.getString(R.string.editor_redo))
                }
                IconButton(onClick = onSave) {
                    Icon(Icons.Rounded.Save, contentDescription = context.getString(R.string.editor_save))
                }
                if (canRun) {
                    IconButton(onClick = onRun) {
                        Icon(
                            Icons.Rounded.PlayArrow,
                            contentDescription = context.getString(R.string.editor_run),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Box {
                    IconButton(onClick = { onMenu(true) }) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = context.getString(R.string.editor_more))
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { onMenu(false) }) {
                        DropdownMenuItem(
                            text = { Text(context.getString(R.string.editor_goto_line)) },
                            onClick = { onMenu(false); onGoto() }
                        )
                        if (canComment) {
                            DropdownMenuItem(
                                text = { Text(context.getString(R.string.editor_comment)) },
                                onClick = { onMenu(false); onToggleComment() }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(context.getString(R.string.editor_word_wrap) + if (wordWrap) "  ✓" else "") },
                            onClick = { onMenu(false); onToggleWrap() }
                        )
                        if (showLsp) {
                            DropdownMenuItem(
                                text = { Text(context.getString(R.string.editor_lsp) + if (lspOn) "  ✓" else "") },
                                onClick = { onMenu(false); onToggleLsp() }
                            )
                            DropdownMenuItem(
                                text = { Text(context.getString(R.string.editor_lsp_log)) },
                                onClick = { onMenu(false); onShowLspLog() }
                            )
                        }
                        if (showParsers) {
                            DropdownMenuItem(
                                text = { Text("Syntax parsers") },
                                onClick = { onMenu(false); onParsers() }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(context.getString(R.string.editor_settings)) },
                            onClick = { onMenu(false); onSettings() }
                        )
                        DropdownMenuItem(
                            text = { Text(context.getString(R.string.editor_close_tab)) },
                            onClick = { onMenu(false); onCloseTab() }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TabStrip(
    tabs: List<EditorTab>,
    activeId: String?,
    onSelect: (EditorTab) -> Unit,
    onClose: (EditorTab) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    LazyRow(
        Modifier.fillMaxWidth().background(scheme.surfaceContainerLow).padding(vertical = 4.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        items(tabs, key = { it.id }) { tab ->
            val selected = tab.id == activeId
            Surface(
                onClick = { onSelect(tab) },
                shape = RoundedCornerShape(10.dp),
                color = if (selected) scheme.secondaryContainer else Color.Transparent,
                contentColor = if (selected) scheme.onSecondaryContainer else scheme.onSurfaceVariant
            ) {
                Row(
                    Modifier.height(36.dp).padding(start = 12.dp, end = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        tab.name,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 160.dp)
                    )
                    if (tab.modified) {
                        Spacer(Modifier.width(6.dp))
                        Box(Modifier.size(6.dp).clip(CircleShape).background(scheme.primary))
                    }
                    IconButton(onClick = { onClose(tab) }, modifier = Modifier.size(30.dp)) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = context.getString(R.string.editor_close_tab),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ExtraKeysBar(onKey: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(color = scheme.surfaceContainer) {
        LazyRow(
            Modifier.fillMaxWidth().padding(vertical = 6.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            items(EXTRA_KEYS) { (label, text) ->
                Box(
                    Modifier
                        .size(width = 42.dp, height = 40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(scheme.surfaceContainerHighest)
                        .clickable { onKey(text) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(label, fontFamily = FontFamily.Monospace, fontSize = 17.sp, color = scheme.onSurface)
                }
            }
        }
    }
}

@Composable
private fun ToolInstallBar(missing: List<ToolReq>, installing: Set<String>, onInstall: (ToolReq) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    Surface(color = scheme.tertiaryContainer, contentColor = scheme.onTertiaryContainer) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            missing.forEach { req ->
                val busy = req.recipeId in installing
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Build, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        context.getString(
                            if (busy) R.string.editor_tool_installing else R.string.editor_tool_missing,
                            req.title
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    if (!busy) {
                        TextButton(onClick = { onInstall(req) }) {
                            Text(context.getString(R.string.editor_tool_install))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyState(hasContainer: Boolean, onBrowse: () -> Unit) {
    val context = LocalContext.current
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            Icons.Rounded.Code,
            contentDescription = null,
            modifier = Modifier.size(56.dp),
            tint = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.height(16.dp))
        Text(
            context.getString(if (hasContainer) R.string.editor_no_file_title else R.string.editor_no_containers),
            style = MaterialTheme.typography.titleMedium
        )
        if (hasContainer) {
            Spacer(Modifier.height(6.dp))
            Text(
                context.getString(R.string.editor_no_file_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(20.dp))
            Button(onClick = onBrowse) {
                Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(context.getString(R.string.editor_browse))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FilesSheet(
    showHidden: Boolean,
    onBeforeChange: (File) -> Boolean,
    onChanged: (File) -> Unit,
    onTerminalAt: (File) -> Unit,
    containers: List<ContainerInstance>,
    container: ContainerInstance,
    dir: File,
    onDirChange: (File) -> Unit,
    onSelectContainer: (ContainerInstance) -> Unit,
    onOpenFile: (File) -> Unit,
    onDismiss: () -> Unit,
    onMessage: (Int) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
    val rootfs = container.rootDir
    var refresh by remember { mutableIntStateOf(0) }
    var creating by remember { mutableStateOf<Boolean?>(null) } // true = file, false = folder
    var containerMenu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<EditorFiles.Entry?>(null) }
    var deleting by remember { mutableStateOf<EditorFiles.Entry?>(null) }

    val entries by produceState<List<EditorFiles.Entry>?>(initialValue = null, dir, refresh) {
        value = null
        value = withContext(Dispatchers.IO) { EditorFiles.list(rootfs, dir) }
    }
    val atRoot by remember(dir, rootfs) { derivedStateOf { dir.absolutePath == rootfs.absolutePath } }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.85f)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.weight(1f)) {
                    if (containers.size > 1) {
                        FilledTonalButton(onClick = { containerMenu = true }) { Text(container.name, maxLines = 1) }
                        DropdownMenu(expanded = containerMenu, onDismissRequest = { containerMenu = false }) {
                            containers.forEach { c ->
                                DropdownMenuItem(
                                    text = { Text(c.name) },
                                    onClick = { containerMenu = false; onSelectContainer(c) }
                                )
                            }
                        }
                    } else {
                        Text(container.name, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                    }
                }
                IconButton(onClick = { creating = true }) {
                    Icon(Icons.Rounded.NoteAdd, contentDescription = context.getString(R.string.editor_new_file))
                }
                IconButton(onClick = { creating = false }) {
                    Icon(Icons.Rounded.CreateNewFolder, contentDescription = context.getString(R.string.editor_new_folder))
                }
            }

            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    enabled = !atRoot,
                    onClick = { dir.parentFile?.let(onDirChange) }
                ) {
                    Icon(Icons.Rounded.ArrowUpward, contentDescription = context.getString(R.string.editor_up))
                }
                Text(
                    EditorFiles.guestPath(rootfs, dir),
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState())
                )
            }

            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QuickDir("/", rootfs, onDirChange)
                val homeDir = remember(rootfs, container.defaultUser) { EditorFiles.homeDir(rootfs, container.defaultUser) }
                QuickDir("Home", homeDir, onDirChange)
                QuickDir("/etc", File(rootfs, "etc"), onDirChange)
                QuickDir("/usr", File(rootfs, "usr"), onDirChange)
                QuickDir("/tmp", File(rootfs, "tmp"), onDirChange)
            }
            HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))

            val list = entries?.filter { showHidden || !it.name.startsWith(".") }
            when {
                list == null -> Box(Modifier.fillMaxWidth().padding(24.dp)) {
                    Text("…", modifier = Modifier.align(Alignment.Center))
                }
                list.isEmpty() -> Text(
                    context.getString(R.string.editor_empty_folder),
                    modifier = Modifier.padding(24.dp),
                    color = scheme.onSurfaceVariant
                )
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    items(list, key = { it.name }) { entry ->
                        ListItem(
                            modifier = Modifier.clickable {
                                if (entry.isDir) onDirChange(entry.file) else onOpenFile(entry.file)
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            leadingContent = {
                                Icon(
                                    if (entry.isDir) Icons.Rounded.Folder else Icons.Rounded.Description,
                                    contentDescription = null,
                                    tint = if (entry.isDir) scheme.primary else scheme.onSurfaceVariant
                                )
                            },
                            headlineContent = {
                                Text(entry.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                            trailingContent = {
                                EntryMenu(
                                    entry = entry,
                                    onRename = { renaming = entry },
                                    onDelete = { deleting = entry },
                                    onDuplicate = {
                                        scope.launch {
                                            val done = withContext(Dispatchers.IO) { EditorFiles.duplicate(dir, entry) }
                                            if (done.isSuccess) refresh++ else onMessage(R.string.editor_action_failed)
                                        }
                                    },
                                    onCopyPath = {
                                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        clipboard.setPrimaryClip(
                                            ClipData.newPlainText("path", EditorFiles.guestPath(rootfs, File(dir, entry.name)))
                                        )
                                        onMessage(R.string.editor_path_copied)
                                    },
                                    onTerminal = { onTerminalAt(if (entry.isDir) entry.file else dir) }
                                )
                            },
                            supportingContent = if (!entry.isDir || entry.isLink) {
                                {
                                    Text(
                                        buildString {
                                            if (!entry.isDir) append(EditorFiles.formatSize(entry.size))
                                            if (entry.isLink) {
                                                if (isNotEmpty()) append(" · ")
                                                append("link")
                                            }
                                        }
                                    )
                                }
                            } else null
                        )
                    }
                }
            }
        }
    }

    renaming?.let { entry ->
        NameDialog(
            title = context.getString(R.string.editor_menu_rename),
            confirmLabel = context.getString(R.string.editor_menu_rename),
            initial = entry.name,
            onConfirm = { name ->
                renaming = null
                val path = File(dir, entry.name)
                if (name.trim() != entry.name && onBeforeChange(path)) {
                    scope.launch {
                        val done = withContext(Dispatchers.IO) { EditorFiles.rename(dir, entry, name) }
                        if (done.isSuccess) {
                            onChanged(path)
                            refresh++
                        } else {
                            onMessage(R.string.editor_action_failed)
                        }
                    }
                }
            },
            onDismiss = { renaming = null }
        )
    }

    deleting?.let { entry ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(context.getString(R.string.editor_delete_title, entry.name)) },
            text = {
                Text(
                    EditorFiles.guestPath(rootfs, File(dir, entry.name)) + "\n\n" +
                        context.getString(if (entry.isDir && !entry.isLink) R.string.editor_delete_folder else R.string.editor_delete_file)
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    deleting = null
                    val path = File(dir, entry.name)
                    if (onBeforeChange(path)) {
                        scope.launch {
                            val done = withContext(Dispatchers.IO) { EditorFiles.delete(dir, entry) }
                            if (done.isSuccess) {
                                onChanged(path)
                                refresh++
                            } else {
                                onMessage(R.string.editor_action_failed)
                            }
                        }
                    }
                }) { Text(context.getString(R.string.editor_menu_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) { Text(context.getString(R.string.editor_cancel)) }
            }
        )
    }

    creating?.let { isFile ->
        NameDialog(
            title = context.getString(if (isFile) R.string.editor_new_file else R.string.editor_new_folder),
            confirmLabel = context.getString(R.string.editor_create),
            onConfirm = { name ->
                creating = null
                if (!EditorFiles.isValidName(name)) {
                    onMessage(R.string.editor_invalid_name)
                } else {
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            if (isFile) EditorFiles.createFile(dir, name) else EditorFiles.createFolder(dir, name)
                        }
                        val created = result.getOrNull()
                        when {
                            created == null -> onMessage(R.string.editor_create_failed)
                            isFile -> onOpenFile(created)
                            else -> {
                                refresh++
                                onDirChange(created)
                            }
                        }
                    }
                }
            },
            onDismiss = { creating = null }
        )
    }
}

@Composable
private fun QuickDir(label: String, target: File, onDirChange: (File) -> Unit) {
    FilledTonalButton(
        onClick = { if (target.isDirectory) onDirChange(target) },
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 0.dp),
        modifier = Modifier.height(34.dp)
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun NameDialog(
    title: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    label: String = "",
    keyboardNumber: Boolean = false,
    initial: String = ""
) {
    val context = LocalContext.current
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                label = { Text(label.ifEmpty { context.getString(R.string.editor_name_hint) }) },
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    keyboardType = if (keyboardNumber) {
                        androidx.compose.ui.text.input.KeyboardType.Number
                    } else {
                        androidx.compose.ui.text.input.KeyboardType.Text
                    }
                )
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(text) }) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(context.getString(R.string.editor_cancel)) } }
    )
}
