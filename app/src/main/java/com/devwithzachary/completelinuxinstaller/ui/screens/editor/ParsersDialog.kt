package com.devwithzachary.completelinuxinstaller.ui.screens.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

/**
 * Download, update and remove the syntax parsers. The question is the same the first time the
 * editor is opened: nothing is downloaded before the user says yes.
 */
@Composable
fun ParsersDialog(
    store: ParserStore,
    onDismiss: () -> Unit,
    onChanged: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var installed by remember { mutableStateOf(store.isInstalled) }
    var info by remember { mutableStateOf(store.info()) }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(-1f) }
    var message by remember { mutableStateOf<String?>(null) }
    var update by remember { mutableStateOf<ParserStore.UpdateState?>(null) }

    fun download() {
        busy = true
        message = null
        progress = -1f
        scope.launch {
            val result = store.install { done, total -> progress = if (total > 0) done.toFloat() / total else -1f }
            busy = false
            result.onSuccess {
                installed = true
                info = store.info()
                update = ParserStore.UpdateState.UP_TO_DATE
                message = "Done."
                onChanged()
            }.onFailure {
                message = "Failed: " + (it.message ?: it.javaClass.simpleName)
            }
        }
    }

    fun check() {
        busy = true
        message = null
        progress = -1f
        scope.launch {
            update = store.checkForUpdate()
            busy = false
            message = when (update) {
                ParserStore.UpdateState.UP_TO_DATE -> "The parsers are up to date."
                ParserStore.UpdateState.AVAILABLE -> "An update is available."
                else -> "Could not check (offline, or GitHub did not answer)."
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Syntax parsers") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!installed) {
                    Text(
                        "Colors code from its real syntax tree, for about 300 languages. " +
                            "It downloads about 24 MB from github.com/${ParserSource.REPOSITORY}. " +
                            "These are native libraries from that project; the app loads them. " +
                            "Nothing is downloaded until you tap Download.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                } else {
                    val current = info
                    if (current != null) {
                        Text(
                            "Installed " + DateFormat.getDateTimeInstance().format(Date(current.installedAt)) +
                                " · " + current.languages + " languages · " + (current.bytes / (1024 * 1024)) + " MB",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    TextButton(
                        enabled = !busy,
                        onClick = {
                            store.remove()
                            installed = false
                            info = null
                            update = null
                            message = "Removed."
                            onChanged()
                        }
                    ) { Text("Remove the parsers") }
                }
                if (busy) {
                    if (progress >= 0f) {
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
                message?.let { Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 2.dp)) }
            }
        },
        confirmButton = {
            if (!installed) {
                TextButton(enabled = !busy, onClick = { download() }) { Text("Download") }
            } else if (update == ParserStore.UpdateState.AVAILABLE) {
                TextButton(enabled = !busy, onClick = { download() }) { Text("Update") }
            } else {
                TextButton(enabled = !busy, onClick = { check() }) { Text("Check for updates") }
            }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) { Text(if (installed) "Close" else "Not now") }
        }
    )
}
