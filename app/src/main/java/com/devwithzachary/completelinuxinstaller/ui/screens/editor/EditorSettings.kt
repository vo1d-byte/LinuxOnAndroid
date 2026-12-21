package com.devwithzachary.completelinuxinstaller.ui.screens.editor

import android.content.SharedPreferences
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.devwithzachary.completelinuxinstaller.R
import kotlin.math.roundToInt

/** What the user chose for the editor; kept between runs of the app. */
class EditorSettings(private val prefs: SharedPreferences) {
    var fontSize by mutableFloatStateOf(prefs.getFloat(FONT_SIZE, DEFAULT_FONT_SIZE))
    var tabSize by mutableIntStateOf(prefs.getInt(TAB_SIZE, DEFAULT_TAB_SIZE))

    /** "app" (the colors of the app), "dark" or "light". */
    var theme by mutableStateOf(prefs.getString(THEME, "app") ?: "app")
    var wordWrap by mutableStateOf(prefs.getBoolean(WORD_WRAP, false))
    var lineNumbers by mutableStateOf(prefs.getBoolean(LINE_NUMBERS, true))
    var indentGuides by mutableStateOf(prefs.getBoolean(INDENT_GUIDES, true))
    var showHidden by mutableStateOf(prefs.getBoolean(SHOW_HIDDEN, true))

    fun save() {
        prefs.edit()
            .putFloat(FONT_SIZE, fontSize)
            .putInt(TAB_SIZE, tabSize)
            .putString(THEME, theme)
            .putBoolean(WORD_WRAP, wordWrap)
            .putBoolean(LINE_NUMBERS, lineNumbers)
            .putBoolean(INDENT_GUIDES, indentGuides)
            .putBoolean(SHOW_HIDDEN, showHidden)
            .apply()
    }

    fun reset() {
        fontSize = DEFAULT_FONT_SIZE
        tabSize = DEFAULT_TAB_SIZE
        theme = "app"
        wordWrap = false
        lineNumbers = true
        indentGuides = true
        showHidden = true
        save()
    }

    private companion object {
        const val FONT_SIZE = "font_size"
        const val TAB_SIZE = "tab_size"
        const val THEME = "theme"
        const val WORD_WRAP = "word_wrap"
        const val LINE_NUMBERS = "line_numbers"
        const val INDENT_GUIDES = "indent_guides"
        const val SHOW_HIDDEN = "show_hidden"
        const val DEFAULT_FONT_SIZE = 14f
        const val DEFAULT_TAB_SIZE = 4
    }
}

@Composable
internal fun EditorSettingsDialog(settings: EditorSettings, onClose: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(context.getString(R.string.editor_settings)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    context.getString(R.string.editor_set_font_size) + ": " + settings.fontSize.roundToInt(),
                    style = MaterialTheme.typography.labelLarge
                )
                Slider(
                    value = settings.fontSize,
                    onValueChange = { settings.fontSize = it.roundToInt().toFloat() },
                    onValueChangeFinished = { settings.save() },
                    valueRange = 10f..28f,
                    steps = 17
                )

                Text(context.getString(R.string.editor_set_tab_size), style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(2, 4, 8).forEach { size ->
                        FilterChip(
                            selected = settings.tabSize == size,
                            onClick = {
                                settings.tabSize = size
                                settings.save()
                            },
                            label = { Text(size.toString()) }
                        )
                    }
                }

                Text(context.getString(R.string.editor_set_theme), style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        "app" to R.string.editor_theme_app,
                        "dark" to R.string.editor_theme_dark,
                        "light" to R.string.editor_theme_light
                    ).forEach { (key, label) ->
                        FilterChip(
                            selected = settings.theme == key,
                            onClick = {
                                settings.theme = key
                                settings.save()
                            },
                            label = { Text(context.getString(label)) }
                        )
                    }
                }

                SwitchRow(context.getString(R.string.editor_set_word_wrap), settings.wordWrap) {
                    settings.wordWrap = it
                    settings.save()
                }
                SwitchRow(context.getString(R.string.editor_set_line_numbers), settings.lineNumbers) {
                    settings.lineNumbers = it
                    settings.save()
                }
                SwitchRow(context.getString(R.string.editor_set_indent_guides), settings.indentGuides) {
                    settings.indentGuides = it
                    settings.save()
                }
                SwitchRow(context.getString(R.string.editor_set_show_hidden), settings.showHidden) {
                    settings.showHidden = it
                    settings.save()
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(context.getString(R.string.editor_close)) } },
        dismissButton = { TextButton(onClick = { settings.reset() }) { Text(context.getString(R.string.editor_set_reset)) } }
    )
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
