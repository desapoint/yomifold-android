package eu.kanade.presentation.more.settings.screen

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import eu.kanade.presentation.more.settings.Preference
import eu.kanade.tachiyomi.source.yomi.YomiServerSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import mihon.app.di.appGraph
import mihon.core.navigation.BrowseSourceRoute
import mihon.core.navigation.LocalNavigator
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

@Serializable
data object SettingsYomiServerScreen : SearchableSettings {

    @Composable
    @ReadOnlyComposable
    override fun getTitleRes() = MR.strings.yomi_server

    @Composable
    override fun getPreferences(): List<Preference> {
        val context = LocalContext.current
        val navigator = LocalNavigator.current
        val connection = remember(context) { context.appGraph.yomiServerConnection }
        var currentAddress by remember(connection) { mutableStateOf(connection.address) }
        var editing by remember { mutableStateOf(false) }

        if (editing) {
            var address by remember { mutableStateOf(currentAddress.orEmpty()) }
            val password = remember { TextFieldState() }
            var error by remember { mutableStateOf<String?>(null) }
            var connecting by remember { mutableStateOf(false) }
            val scope = rememberCoroutineScope()
            val connectionError = stringResource(MR.strings.yomi_server_connection_error)
            AlertDialog(
                onDismissRequest = { if (!connecting) editing = false },
                title = { Text(stringResource(MR.strings.yomi_server)) },
                text = {
                    Column {
                        OutlinedTextField(
                            value = address,
                            onValueChange = { address = it },
                            label = { Text(stringResource(MR.strings.yomi_server_address)) },
                            placeholder = { Text("192.168.1.10:8787") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            singleLine = true,
                            enabled = !connecting,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedSecureTextField(
                            state = password,
                            label = { Text(stringResource(MR.strings.password)) },
                            enabled = !connecting,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    }
                },
                confirmButton = {
                    TextButton(
                        enabled = !connecting && address.isNotBlank() && password.text.isNotEmpty(),
                        onClick = {
                            connecting = true
                            error = null
                            scope.launch {
                                try {
                                    connection.connect(address, password.text.toString())
                                    currentAddress = connection.address
                                    editing = false
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    error = e.message ?: connectionError
                                } finally {
                                    connecting = false
                                }
                            }
                        },
                    ) {
                        Text(
                            stringResource(
                                if (connecting) MR.strings.yomi_server_connecting else MR.strings.yomi_server_connect,
                            ),
                        )
                    }
                },
                dismissButton = {
                    TextButton(enabled = !connecting, onClick = { editing = false }) {
                        Text(stringResource(MR.strings.action_cancel))
                    }
                },
            )
        }

        return buildList {
            add(
                Preference.PreferenceItem.TextPreference(
                    title = stringResource(MR.strings.yomi_server_connection),
                    subtitle = currentAddress ?: stringResource(MR.strings.yomi_server_summary),
                    onClick = { editing = true },
                ),
            )
            if (currentAddress != null) {
                add(
                    Preference.PreferenceItem.TextPreference(
                        title = stringResource(MR.strings.yomi_server_browse),
                        onClick = { navigator.push(BrowseSourceRoute(YomiServerSource.ID, null)) },
                    ),
                )
                add(
                    Preference.PreferenceItem.TextPreference(
                        title = stringResource(MR.strings.yomi_server_disconnect),
                        onClick = {
                            connection.disconnect()
                            currentAddress = null
                        },
                    ),
                )
            }
        }
    }
}
