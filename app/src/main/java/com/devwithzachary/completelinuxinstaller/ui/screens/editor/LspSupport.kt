package com.devwithzachary.completelinuxinstaller.ui.screens.editor

import android.content.Context
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.util.Log
import com.devwithzachary.completelinuxinstaller.engine.PRootConfig
import com.devwithzachary.completelinuxinstaller.engine.PRootEngine
import com.devwithzachary.completelinuxinstaller.model.ContainerInstance
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import x.github.module.editor.model.EditorDocument
import x.github.module.editor.view.CompletionWindow
import x.github.module.editor.view.EditorView
import x.github.module.lsp.CompletionKind
import x.github.module.lsp.CompletionRanker
import x.github.module.lsp.CompletionResult
import x.github.module.lsp.LanguageServerConnection
import x.github.module.lsp.LspClient
import x.github.module.lsp.LspClientConfig
import x.github.module.lsp.LspClientListener
import x.github.module.lsp.LspCompletionItem
import x.github.module.lsp.LspDiagnostic
import x.github.module.lsp.LspDocument
import x.github.module.lsp.LspLocation
import x.github.module.lsp.LspWorkspaceEdit
import x.github.module.lsp.ServerFeatures
import x.github.module.lsp.TextEdit
import x.github.module.lsp.MessageKind
import x.github.module.lsp.ProcessConnection
import x.github.module.lsp.TextChange
import x.github.module.lsp.TextPosition
import x.github.module.lsp.TextRange
import x.github.module.piecetable.common.Range
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.Executors

/** An [EditorView] that also tells a listener about every edit (what the language server follows). */
class CodeEditorView(context: Context) : EditorView(context) {

    var onEdits: ((List<EditorDocument.AppliedChange>) -> Unit)? = null

    override fun afterTextChanged(
        changes: List<EditorDocument.AppliedChange>,
        lastLineNumber: Int,
        lastColumn: Int
    ) {
        super.afterTextChanged(changes, lastLineNumber, lastColumn)
        onEdits?.invoke(changes)
    }
}

/** The last lines the language server and this client said: shown in the "log" dialog. */
class LspLog {
    private val lines = ArrayList<String>()

    @Synchronized
    fun add(line: String) {
        lines.add(line)
        if (lines.size > 400) lines.removeAt(0)
    }

    @Synchronized
    fun clear() {
        lines.clear()
    }

    @Synchronized
    fun text(): String = lines.joinToString("\n")
}

/**
 * One language server process running inside a container, started on first use and
 * shared by every file of the same project.
 */
class LspHost(
    val key: String,
    private val scope: CoroutineScope,
    private val connection: LanguageServerConnection,
    rootUri: String,
    initializationOptions: Any?,
    val log: LspLog,
    /** The files outside any Cargo project the server was told about (it knows no others). */
    val detachedFiles: Set<String>,
    private val onStatus: (String) -> Unit
) {
    /** One thread: the messages to the server go out in the order they were made. */
    val serial = Executors.newSingleThreadExecutor { r -> Thread(r, "lsp-serial").apply { isDaemon = true } }
        .asCoroutineDispatcher()

    private val clientDeferred: Deferred<LspClient?> = scope.async(serial) {
        onStatus("starting…")
        try {
            val listener = object : LspClientListener {
                override fun onLogMessage(kind: MessageKind, message: String) {
                    Log.d(TAG, "[$kind] $message")
                    log.add("[$kind] $message")
                }

                override fun onShowMessage(kind: MessageKind, message: String) {
                    log.add("show [$kind] $message")
                }

                override fun onStateChanged(state: LspClient.State) {
                    log.add("state: $state".take(300))
                    when (state) {
                        is LspClient.State.Running -> onStatus("ready")
                        is LspClient.State.Failed -> onStatus("failed")
                        LspClient.State.Stopped -> onStatus("stopped")
                        else -> {}
                    }
                }
            }
            val config = LspClientConfig(
                rootUri = rootUri,
                initializationOptions = initializationOptions,
                snippetSupport = false,
                requestTimeoutMillis = 30_000,
                initializeTimeoutMillis = 240_000
            )
            val client = LspClient(connection, config, listener)
            client.start()
            onStatus("ready")
            client
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Log.w(TAG, "language server failed", e)
            log.add("ERROR: " + e.stackTraceToString().take(1500))
            onStatus("failed: " + (e.message ?: e.javaClass.simpleName).take(120))
            runCatching { connection.close() }
            null
        }
    }

    suspend fun client(): LspClient? = clientDeferred.await()

    fun close() {
        // not in [scope]: it is cancelled already when the view model that owns it is cleared
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            val client = runCatching { clientDeferred.await() }.getOrNull()
            runCatching { withTimeout(1_500) { client?.shutdown() } }
            runCatching { connection.close() }
            serial.close()
        }
    }

    private companion object {
        const val TAG = "EditorLsp"
    }
}

/** The language server of one open file, tied to the [CodeEditorView] showing it. */
class LspBinding(
    private val view: CodeEditorView,
    private val host: LspHost,
    private val uri: String,
    private val languageId: String,
    private val hostScope: CoroutineScope,
    private val local: LocalCompletion? = null,
    private val localBinding: LocalCompletionBinding? = null,
    private val rootfs: File? = null,
    private val ui: LspUi? = null
) {
    private var features: ServerFeatures? = null
    private var lastDiagnostics: List<LspDiagnostic> = emptyList()
    private var signatureJob: Job? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var document: LspDocument? = null
    private var triggers: Set<String> = emptySet()
    private var completionJob: Job? = null
    private var syncJob: Job? = null
    private var suppress = false

    @Volatile
    private var closed = false

    fun attach() {
        view.onEdits = { changes -> onEdits(changes) }
        scope.launch {
            val client = host.client() ?: return@launch
            if (closed) return@launch
            val text = view.getText()
            val opened = try {
                withContext(host.serial) { client.open(uri, languageId, text) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "open failed", e)
                host.log.add("open failed: " + (e.message ?: e.javaClass.simpleName))
                return@launch
            }
            if (closed) {
                hostScope.launch(host.serial) { runCatching { opened.close() } }
                return@launch
            }
            document = opened
            triggers = client.features?.completionTriggers.orEmpty()
            features = client.features
            // the text may have changed while the document was opening
            scheduleSync(0)
            client.diagnostics.collect { all -> showDiagnostics(all[uri].orEmpty()) }
        }
    }

    fun detach() {
        if (closed) return
        closed = true
        view.onEdits = null
        completionJob?.cancel()
        syncJob?.cancel()
        signatureJob?.cancel()
        view.dismissInfo()
        view.setDiagnostics(emptyList())
        view.dismissCompletions()
        val doc = document
        document = null
        scope.cancel()
        if (doc != null) hostScope.launch(host.serial) { runCatching { doc.close() } }
        // the completions that need no server go on
        localBinding?.attach()
    }

    private fun onEdits(changes: List<EditorDocument.AppliedChange>) {
        if (closed) return
        scheduleSync(350)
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
        when {
            last == null -> view.dismissCompletions()
            before.endsWith("::") && ":" in triggers -> requestCompletion(":")
            last == '.' && "." in triggers -> requestCompletion(".")
            (last == '(' || last == ',') && features?.signatureHelp == true -> requestSignature()
            last == ')' -> {
                view.dismissInfo()
                view.dismissCompletions()
            }
            CompletionRanker.isWordChar(last) -> {
                showLocalNow()
                requestCompletion(null)
            }
            else -> view.dismissCompletions()
        }
    }

    /** The snippets, keywords and words at once; the server's items come in when they are there. */
    private fun showLocalNow() {
        val completion = local ?: return
        val line = view.getCursorLine()
        val column = view.getCursorColumn()
        val prefix = CompletionRanker.prefixAt(view.getTextBuffer().getLineContent(line), column - 1)
        val items = completion.items(prefix)
        if (items.isNotEmpty()) view.showCompletions(items) { picked -> dispatch(picked) }
    }

    private fun dispatch(picked: CompletionWindow.Item) {
        val tag = picked.tag
        val completion = local
        if (tag is LspCompletionItem) {
            pick(tag)
        } else if (completion != null && completion.owns(picked)) {
            suppress = true
            try {
                completion.apply(picked)
            } finally {
                view.post { suppress = false }
            }
            scheduleSync(150)
        }
    }

    private fun scheduleSync(delayMillis: Long) {
        syncJob?.cancel()
        syncJob = scope.launch {
            if (delayMillis > 0) delay(delayMillis)
            val doc = document ?: return@launch
            val text = view.getText()
            withContext(host.serial) {
                runCatching { doc.change(TextChange.full(text)) { text } }
            }
        }
    }

    private fun requestCompletion(trigger: String?) {
        val doc = document ?: return
        completionJob?.cancel()
        val line = view.getCursorLine()
        val column = view.getCursorColumn()
        completionJob = scope.launch {
            delay(60)
            if (view.getCursorLine() != line || view.getCursorColumn() != column) return@launch
            val text = view.getText()
            val result = try {
                withContext(host.serial) {
                    // the server must have the text the cursor is in
                    doc.change(TextChange.full(text)) { text }
                    doc.completion(TextPosition.fromOneBased(line, column), trigger)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                host.log.add("completion failed: " + (e.message ?: e.javaClass.simpleName))
                return@launch
            }
            if (closed || view.getCursorLine() != line || view.getCursorColumn() != column) return@launch
            showCompletions(result, line, column)
        }
    }

    private fun showCompletions(result: CompletionResult, line: Int, column: Int) {
        val lineText = view.getTextBuffer().getLineContent(line)
        val prefix = CompletionRanker.prefixAt(lineText, column - 1)
        val fuzzy = CompletionRanker.rank(result.items, prefix)
        // names with the typed text in them first-class; the ones that only share its letters are noise
        val strict = if (prefix.isEmpty()) fuzzy else fuzzy.filter { it.label.contains(prefix, ignoreCase = true) }
        val ranked = (if (strict.isNotEmpty()) strict else fuzzy).take(60)
        val serverItems = ranked.map { item ->
            val (badge, color) = badgeOf(item.kind)
            CompletionWindow.Item(
                label = item.label,
                detail = listOfNotNull(item.labelDetail, item.detail).joinToString(" ").ifEmpty { null },
                kind = badge,
                kindColor = color,
                matchLength = prefix.length,
                tag = item
            )
        }
        // the server's items first, then the snippets, keywords and words it did not give
        val given = serverItems.mapTo(HashSet()) { it.label }
        val localItems = local?.items(prefix).orEmpty().filter { it.label !in given }
        val items = serverItems + localItems
        if (items.isEmpty()) {
            view.dismissCompletions()
            return
        }
        view.showCompletions(items) { picked -> dispatch(picked) }
    }

    /** Asks the server for what the item still lacks (the `use` of an auto-import), then puts it in. */
    private fun pick(item: LspCompletionItem) {
        completionJob?.cancel()
        scope.launch {
            var complete = item
            val client = host.client()
            if (client != null && client.features?.completionResolve == true && item.additionalEdits.isEmpty()) {
                val resolved = withTimeoutOrNull(1_500) {
                    runCatching { withContext(host.serial) { client.resolve(item) } }.getOrNull()
                }
                if (resolved != null) complete = resolved
            }
            if (!closed) apply(complete)
        }
    }

    private fun apply(item: LspCompletionItem) {
        val line = view.getCursorLine()
        val column = view.getCursorColumn()
        val lineText = view.getTextBuffer().getLineContent(line)
        val prefix = CompletionRanker.prefixAt(lineText, column - 1)
        val text = item.edit?.newText ?: item.insertText
        // the server's range, reaching to the cursor (the user may have typed on since)
        val range = item.edit?.range?.let { r ->
            val start = r.start.toOneBased()
            val end = r.end.toOneBased()
            if (end.first == line && end.second < column) {
                Range(start.first, start.second, line, column)
            } else {
                Range(start.first, start.second, end.first, end.second)
            }
        } ?: Range(line, column - prefix.length, line, column)
        val additional = item.additionalEdits.map { edit ->
            val start = edit.range.start.toOneBased()
            val end = edit.range.end.toOneBased()
            Range(start.first, start.second, end.first, end.second) to edit.newText
        }
        suppress = true
        try {
            view.applyCompletion(EditorView.CompletionEdit(range, text, additionalEdits = additional))
        } finally {
            view.post { suppress = false }
        }
        scheduleSync(150)
    }

    private fun showDiagnostics(list: List<LspDiagnostic>) {
        if (closed) return
        lastDiagnostics = list
        view.setDiagnostics(
            list.map { d ->
                EditorView.Diagnostic(
                    editorRange(d.range),
                    d.severity.ordinal + 1,
                    listOfNotNull(d.message, d.source?.let { "($it)" }).joinToString(" ")
                )
            }
        )
    }

    // region navigation: what the selection bar asks of the server

    val canHover: Boolean get() = features?.hover == true
    val canDefine: Boolean get() = features?.definition == true
    val canFindReferences: Boolean get() = features?.references == true
    val canRename: Boolean get() = features?.rename == true
    val canFormat: Boolean get() = features?.formatting == true
    val canCodeAction: Boolean get() = features?.codeAction == true

    private fun cursorPosition() = TextPosition.fromOneBased(view.getCursorLine(), view.getCursorColumn())

    /** Runs a request on the server's thread, with the text the cursor is in; null (and a message) if it fails. */
    private suspend fun <T> ask(name: String, block: suspend (LspDocument) -> T): T? {
        val doc = document
        if (doc == null) {
            ui?.message("The language server is not ready yet")
            return null
        }
        val text = view.getText()
        return try {
            withContext(host.serial) {
                doc.change(TextChange.full(text)) { text }
                block(doc)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val reason = e.message ?: e.javaClass.simpleName
            host.log.add("$name failed: $reason")
            ui?.message("$name: ${reason.take(120)}")
            null
        }
    }

    /** The diagnostics at the cursor and what the server says of what is there. */
    fun hover() {
        scope.launch {
            val here = view.diagnosticsAt(view.getCursorLine(), view.getCursorColumn())
            val position = cursorPosition()
            val info = if (canHover) ask("hover") { it.hover(position) } else null
            val text = SpannableStringBuilder()
            for (d in here) {
                val (label, color) = when (d.severity) {
                    EditorView.SEVERITY_ERROR -> "error" to 0xFFE5534B.toInt()
                    EditorView.SEVERITY_WARNING -> "warning" to 0xFFD4A72C.toInt()
                    EditorView.SEVERITY_INFORMATION -> "info" to 0xFF4FA3E0.toInt()
                    else -> "hint" to 0xFF8B949E.toInt()
                }
                val start = text.length
                text.append(label)
                text.setSpan(ForegroundColorSpan(color), start, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                text.setSpan(StyleSpan(Typeface.BOLD), start, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                text.append(": ").append(d.message).append('\n')
            }
            info?.text?.takeIf { it.isNotBlank() }?.let { content ->
                if (text.isNotEmpty()) text.append('\n')
                text.append(if (info.isMarkdown) HoverMarkdown.render(content) else content.trim())
            }
            while (text.isNotEmpty() && text[text.length - 1] == '\n') text.delete(text.length - 1, text.length)
            if (text.isEmpty()) ui?.message("Nothing found") else view.showInfo(text)
        }
    }

    /** Where what is at the cursor is defined: there at once, or a list to choose from. */
    fun definition() {
        scope.launch {
            val position = cursorPosition()
            val found = ask("definition") { it.definition(position) } ?: return@launch
            val places = found.mapNotNull { placeOf(it) }
            when {
                places.isEmpty() -> ui?.message("Nothing found")
                places.size == 1 -> ui?.openLocation(places[0])
                else -> ui?.showLocations("Definitions", places)
            }
        }
    }

    fun references() {
        scope.launch {
            val position = cursorPosition()
            val found = ask("references") { it.references(position) } ?: return@launch
            val places = found.mapNotNull { placeOf(it) }
            if (places.isEmpty()) ui?.message("Nothing found") else ui?.showLocations("References", places)
        }
    }

    private fun placeOf(location: LspLocation): PlaceRef? {
        val root = rootfs ?: return null
        val (startLine, startColumn) = location.range.start.toOneBased()
        val (endLine, endColumn) = location.range.end.toOneBased()
        return PlaceRef(LspFiles.fileForUri(root, location.uri), location.uri, startLine, startColumn, endLine, endColumn)
    }

    fun rename() {
        val line = view.getCursorLine()
        val column = view.getCursorColumn()
        val word = wordAt(view.getTextBuffer().getLineContent(line), column - 1)
        ui?.promptRename(word) { newName ->
            if (newName.isNotBlank() && newName != word) scope.launch { doRename(newName) }
        }
    }

    private fun wordAt(lineText: String, index: Int): String {
        var start = index.coerceIn(0, lineText.length)
        var end = start
        while (start > 0 && CompletionRanker.isWordChar(lineText[start - 1])) start--
        while (end < lineText.length && CompletionRanker.isWordChar(lineText[end])) end++
        return lineText.substring(start, end)
    }

    private suspend fun doRename(newName: String) {
        val position = cursorPosition()
        val edit = ask("rename") { it.rename(position, newName) } ?: return
        if (edit.isEmpty) {
            ui?.message("Nothing to rename")
            return
        }
        applyWorkspaceEdit(edit)?.let { count -> ui?.message("Renamed in $count places") }
    }

    /**
     * Puts the edits of a rename or a code action in: those of this file in the editor at once
     * (one step to undo), those of other files in the files; returns how many edits were made,
     * or null if nothing was done (a file with unsaved changes is in the way).
     */
    private suspend fun applyWorkspaceEdit(edit: LspWorkspaceEdit): Int? {
        val root = rootfs
        val own = edit.changes.entries.firstOrNull { sameUri(it.key, uri) }?.value.orEmpty()
        val others = ArrayList<Pair<File, List<TextEdit>>>()
        for ((otherUri, edits) in edit.changes) {
            if (sameUri(otherUri, uri) || edits.isEmpty()) continue
            val file = root?.let { LspFiles.fileForUri(it, otherUri) } ?: continue
            if (ui?.hasUnsavedChanges(file) == true) {
                ui.message("${file.name} has unsaved changes: save or close it first")
                return null
            }
            others.add(file to edits)
        }
        var count = 0
        if (own.isNotEmpty() && view.applyTextEdits(own.map { editorRange(it.range) to it.newText })) count += own.size
        for ((file, edits) in others) {
            val done = withContext(Dispatchers.IO) {
                runCatching { file.writeText(LspFiles.applyEdits(file.readText(), edits)) }.isSuccess
            }
            if (done) count += edits.size else ui?.message("Could not write ${file.name}")
        }
        return count
    }

    private fun sameUri(a: String, b: String) = android.net.Uri.decode(a) == android.net.Uri.decode(b)

    fun format() {
        scope.launch {
            val edits = ask("format") { it.formatting(4, true) } ?: return@launch
            if (edits.isEmpty()) {
                ui?.message("Already formatted")
                return@launch
            }
            view.applyTextEdits(edits.map { editorRange(it.range) to it.newText })
        }
    }

    /** The fixes and changes the server offers for the selection (or the cursor), to choose from. */
    fun codeActions() {
        scope.launch {
            val selection = view.getSelection()
            val range = if (view.isSelected() && selection != null) {
                TextRange(
                    TextPosition.fromOneBased(selection.startLine, selection.startColumn),
                    TextPosition.fromOneBased(selection.endLine, selection.endColumn)
                )
            } else {
                cursorPosition().let { TextRange(it, it) }
            }
            val position = cursorPosition()
            val here = lastDiagnostics.filter { position in it.range }
            val actions = ask("code actions") { it.codeActions(range, here) } ?: return@launch
            // those that are changes of text; the ones that are a command to the server cannot be run here
            val usable = actions.filter { it.edit?.isEmpty == false }
            if (usable.isEmpty()) {
                ui?.message(if (actions.isEmpty()) "Nothing found" else "This action needs a command the editor cannot run")
                return@launch
            }
            ui?.chooseAction("Code actions", usable.map { it.title }) { index ->
                usable.getOrNull(index)?.edit?.let { change -> scope.launch { applyWorkspaceEdit(change) } }
            }
        }
    }

    // the signature of the call the cursor is in, the parameter being typed in color
    private fun requestSignature() {
        if (features?.signatureHelp != true) return
        val doc = document ?: return
        signatureJob?.cancel()
        val position = cursorPosition()
        signatureJob = scope.launch {
            delay(40)
            val text = view.getText()
            val help = try {
                withContext(host.serial) {
                    doc.change(TextChange.full(text)) { text }
                    doc.signatureHelp(position)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            val active = help?.active
            if (active == null) {
                view.dismissInfo()
                return@launch
            }
            val (signature, index) = active
            val parameter = signature.parameters.getOrNull(index)
            val rendered = SpannableStringBuilder(HoverMarkdown.signature(signature.label, parameter?.start, parameter?.end))
            parameter?.documentation?.takeIf { it.isNotBlank() }?.let {
                rendered.append("\n\n").append(HoverMarkdown.render(it))
            }
            if (help.signatures.size > 1) rendered.append("\n(${help.activeSignature + 1}/${help.signatures.size})")
            view.showInfo(rendered)
        }
    }

    // endregion

    private fun editorRange(range: TextRange): Range {
        val (startLine, startColumn) = range.start.toOneBased()
        val (endLine, endColumn) = range.end.toOneBased()
        return Range(startLine, startColumn, endLine, endColumn)
    }

    private fun badgeOf(kind: CompletionKind?): Pair<String, Int> = when (kind) {
        CompletionKind.METHOD, CompletionKind.FUNCTION, CompletionKind.CONSTRUCTOR -> "ƒ" to 0xFFDCDCAA.toInt()
        CompletionKind.FIELD, CompletionKind.PROPERTY -> "p" to 0xFF9CDCFE.toInt()
        CompletionKind.VARIABLE -> "v" to 0xFF9CDCFE.toInt()
        CompletionKind.CLASS, CompletionKind.STRUCT -> "S" to 0xFF4EC9B0.toInt()
        CompletionKind.INTERFACE -> "T" to 0xFF4EC9B0.toInt()
        CompletionKind.ENUM, CompletionKind.ENUM_MEMBER -> "E" to 0xFFB5CEA8.toInt()
        CompletionKind.MODULE -> "M" to 0xFFC586C0.toInt()
        CompletionKind.KEYWORD -> "k" to 0xFF569CD6.toInt()
        CompletionKind.CONSTANT -> "C" to 0xFFB5CEA8.toInt()
        CompletionKind.SNIPPET -> "s" to 0xFFCE9178.toInt()
        else -> "·" to 0xFF9E9E9E.toInt()
    }

    private companion object {
        const val TAG = "EditorLsp"
    }
}

/** Starting rust-analyzer in a container and finding the project a file belongs to. */
object LspSupport {

    /** The Cargo project the file is in, or else the folder of the file (a file on its own). */
    fun projectRoot(rootfs: File, file: File): File =
        EditorRunner.cargoRoot(rootfs, file) ?: file.parentFile ?: rootfs

    fun uriOf(guestPath: String): String =
        "file://" + guestPath.split('/').joinToString("/") { part ->
            URLEncoder.encode(part, "UTF-8").replace("+", "%20")
        }

    /**
     * What rust-analyzer needs to look at a file that is in no Cargo project: it is told
     * about the lone `.rs` files of the folder (a detached file), or it finds nothing.
     */
    fun initOptions(rootfs: File, file: File): Any? {
        if (EditorRunner.cargoRoot(rootfs, file) != null) return null
        val dir = file.parentFile ?: return null
        val others = dir.listFiles { f -> f.isFile && f.name.endsWith(".rs") }?.take(30).orEmpty()
        val paths = (others + file).map { EditorFiles.guestPath(rootfs, it) }.distinct()
        return mapOf("detachedFiles" to paths)
    }

    fun connectionFor(
        engine: PRootEngine,
        container: ContainerInstance,
        guestRoot: String,
        log: LspLog
    ): LanguageServerConnection {
        val rootfs = container.rootDir
        val script = "export HOME=/root; " +
            "export PATH=/root/.cargo/bin:/usr/local/cargo/bin:/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin; " +
            "cd ${EditorFiles.shellQuote(guestRoot)} 2>/dev/null || cd /root; " +
            "exec rust-analyzer"
        val command = engine.buildPRootCommand(
            config = PRootConfig(rootfsDir = rootfs, tmpDir = engine.tmpDir),
            command = listOf("/bin/sh", "-c", script)
        )
        val environment = HashMap(engine.getEnvironmentVariables(targetRootfs = rootfs)).apply {
            put("PROOT_FORCE_SETID", "1")
            put("PROOT_LINK2SYMLINK", "1")
            put("TMPDIR", "/tmp")
        }
        log.add("start: " + command.joinToString(" ").take(400))
        return ProcessConnection(command, rootfs, environment) { line -> log.add("stderr: $line") }
    }

    /** The server of [guestRoot] in [container]: the one already running, or a new one. */
    fun hostFor(
        session: EditorSession,
        engine: PRootEngine,
        container: ContainerInstance,
        guestRoot: String,
        initOptions: Any?,
        filePath: String
    ): LspHost {
        val key = "${container.id}|$guestRoot|rust"
        val detached = ((initOptions as? Map<*, *>)?.get("detachedFiles") as? List<*>)
            ?.filterIsInstance<String>()?.toSet().orEmpty()
        val running = session.lspHosts[key]
        if (running != null && initOptions != null && filePath !in running.detachedFiles) {
            // rust-analyzer only knows the lone files it was started with: start it again with this one
            running.close()
            session.lspHosts.remove(key)
        }
        return session.lspHosts.getOrPut(key) {
            session.lspLog.clear()
            LspHost(
                key = key,
                scope = session.hostScope,
                connection = connectionFor(engine, container, guestRoot, session.lspLog),
                rootUri = uriOf(guestRoot),
                initializationOptions = initOptions,
                log = session.lspLog,
                detachedFiles = detached,
                onStatus = { session.lspStatus = it }
            )
        }
    }
}
