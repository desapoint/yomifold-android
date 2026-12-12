package eu.kanade.presentation.reader

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ListItem
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.icerock.moko.resources.StringResource
import eu.kanade.tachiyomi.network.HttpException
import eu.kanade.tachiyomi.source.yomi.YomiReaderLayout
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.LoadingScreen

@Composable
fun YomiLayoutDialog(
    onDismiss: () -> Unit,
    onLoad: suspend () -> YomiReaderLayout,
    onPrefer: suspend (String?) -> Unit,
    onRead: suspend (String, Boolean) -> Boolean,
    onReadChapter: (suspend (String) -> Boolean)? = null,
    currentRelease: String? = null,
) {
    val scope = rememberCoroutineScope()
    var layout by remember { mutableStateOf<YomiReaderLayout?>(null) }
    var selected by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var openSaved by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<StringResource?>(null) }
    LaunchedEffect(Unit) {
        try {
            val result = onLoad()
            layout = result
            selected = result.releases.firstOrNull { it.id == result.preferred }?.id
                ?: result.releases.firstOrNull()?.id
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = if (e is HttpException && e.code == 404) {
                MR.strings.yomi_reader_layout_update_server
            } else {
                MR.strings.yomi_reader_layout_error
            }
        }
    }

    val preferred = layout?.preferred
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(stringResource(MR.strings.yomi_reader_layouts)) },
        text = {
            Column {
                error?.let { Text(stringResource(it)) }
                if (openSaved) Text(stringResource(MR.strings.yomi_reader_layout_no_match))
                val choices = layout?.releases
                when {
                    choices == null && error == null -> LoadingScreen(Modifier.heightIn(max = 72.dp))
                    choices?.isEmpty() == true -> Text(stringResource(MR.strings.yomi_reader_no_layouts))
                    choices != null -> LazyColumn(Modifier.heightIn(max = 300.dp)) {
                        items(choices, key = { it.id }) { release ->
                            ListItem(
                                headlineContent = { Text(release.name) },
                                supportingContent = if (release.id == preferred) {
                                    { Text(stringResource(MR.strings.yomi_reader_layout_preferred)) }
                                } else {
                                    null
                                },
                                leadingContent = { RadioButton(selected = selected == release.id, onClick = null) },
                                modifier = Modifier.selectable(
                                    selected = selected == release.id,
                                    enabled = !saving,
                                    role = Role.RadioButton,
                                ) {
                                    selected = release.id
                                    openSaved = false
                                    error = null
                                },
                            )
                        }
                    }
                }
                if (onReadChapter != null) {
                    TextButton(
                        enabled = selected != null && selected != currentRelease && !saving,
                        onClick = {
                            val release = checkNotNull(selected)
                            saving = true
                            error = null
                            openSaved = false
                            scope.launch {
                                try {
                                    if (!onReadChapter(release)) error = MR.strings.yomi_reader_layout_no_chapter_return
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                    error = MR.strings.yomi_reader_layout_open_error
                                } finally {
                                    saving = false
                                }
                            }
                        },
                    ) {
                        Text(stringResource(MR.strings.yomi_reader_layout_chapter_only))
                    }
                }
                if (selected != null) {
                    TextButton(
                        enabled = !saving,
                        onClick = {
                            val choice = selected.takeUnless { it == preferred }
                            saving = true
                            error = null
                            scope.launch {
                                try {
                                    onPrefer(choice)
                                    layout = layout?.copy(preferred = choice)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                    error = MR.strings.yomi_reader_layout_save_error
                                } finally {
                                    saving = false
                                }
                            }
                        },
                    ) {
                        val label = if (selected == preferred) {
                            MR.strings.yomi_reader_layout_clear
                        } else {
                            MR.strings.yomi_reader_layout_prefer
                        }
                        Text(stringResource(label))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = selected != null && !saving, onClick = {
                selected?.let { release ->
                    saving = true
                    error = null
                    scope.launch {
                        try {
                            openSaved = !onRead(release, openSaved)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            error = MR.strings.yomi_reader_layout_open_error
                        } finally {
                            saving = false
                        }
                    }
                }
            }) {
                val label = if (openSaved) {
                    MR.strings.yomi_reader_layout_saved_position
                } else {
                    MR.strings.yomi_reader_layout_open
                }
                Text(stringResource(label))
            }
        },
        dismissButton = {
            TextButton(enabled = !saving, onClick = onDismiss) {
                Text(stringResource(MR.strings.action_cancel))
            }
        },
    )
}
