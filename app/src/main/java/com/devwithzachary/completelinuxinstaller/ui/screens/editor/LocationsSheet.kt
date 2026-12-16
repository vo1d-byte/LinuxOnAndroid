package com.devwithzachary.completelinuxinstaller.ui.screens.editor

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.devwithzachary.completelinuxinstaller.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** The places of a definition or of the references: file, line and the line itself. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LocationsSheet(
    title: String,
    places: List<PlaceRef>,
    onPick: (PlaceRef) -> Unit,
    onDismiss: () -> Unit
) {
    val previews by produceState<Map<PlaceRef, String>>(emptyMap(), places) {
        value = withContext(Dispatchers.IO) { previewsOf(places) }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.7f)) {
            Text(
                "$title (${places.size})",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
            LazyColumn(Modifier.fillMaxSize()) {
                items(places) { place ->
                    ListItem(
                        modifier = Modifier.clickable { onPick(place) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        headlineContent = {
                            Text(
                                (place.file?.name ?: place.uri.substringAfterLast('/')) + ":" + place.line,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        supportingContent = previews[place]?.let { line ->
                            {
                                Text(
                                    line,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    )
                }
            }
        }
    }
}

private fun previewsOf(places: List<PlaceRef>): Map<PlaceRef, String> {
    val out = HashMap<PlaceRef, String>()
    for ((file, group) in places.groupBy { it.file }) {
        if (file == null || !file.isFile || file.length() > MAX_PREVIEW_FILE) continue
        val lines = try {
            file.readLines()
        } catch (e: Exception) {
            continue
        }
        for (place in group) {
            lines.getOrNull(place.line - 1)?.let { out[place] = it.trim().take(160) }
        }
    }
    return out
}

private const val MAX_PREVIEW_FILE = 2_000_000L

/** A short list of things to do (the code actions), one tap each. */
@Composable
internal fun ActionChooser(title: String, titles: List<String>, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                titles.forEachIndexed { index, label ->
                    TextButton(onClick = { onPick(index) }, modifier = Modifier.fillMaxWidth()) {
                        Text(label, textAlign = TextAlign.Start, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(context.getString(R.string.editor_cancel)) } }
    )
}
