package com.tajchert.trefoil.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.tajchert.trefoil.R
import com.tajchert.trefoil.core.model.RemoteFolders
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun CreateProjectDialog(
    writable: Boolean,
    browse: suspend (String) -> RemoteFolders,
    create: suspend (String, String) -> Unit,
    dismiss: () -> Unit,
) {
    var path by rememberSaveable { mutableStateOf("~/") }
    var requested by remember { mutableStateOf(path to 0) }
    var title by rememberSaveable { mutableStateOf("") }
    var listing by remember { mutableStateOf<RemoteFolders?>(null) }
    var browseFailed by remember { mutableStateOf(false) }
    var createFailed by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun open(directory: String) {
        path = directory
        requested = directory to (requested.second + 1)
    }
    LaunchedEffect(requested, writable) {
        listing = null
        browseFailed = false
        if (!writable) return@LaunchedEffect
        val directory = requested.first
        try {
            val result = browse(directory)
            if (path == directory) {
                path = result.parentPath
                listing = result
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            browseFailed = path == directory
        }
    }

    val selected = listing?.takeIf { it.parentPath == path }
    AlertDialog(
        onDismissRequest = { if (!saving) dismiss() },
        title = { Text(stringResource(R.string.project_add)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it; createFailed = false }, Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.project_new_name)) }, singleLine = true, enabled = !saving)
                OutlinedTextField(path, { path = it; listing = null; browseFailed = false; createFailed = false },
                    Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.project_remote_path)) },
                    supportingText = { Text(stringResource(R.string.project_remote_path_hint)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), singleLine = true, enabled = !saving)
                Row {
                    TextButton(onClick = { open(path.trim()) }, enabled = writable && !saving && path.isNotBlank()) {
                        Text(stringResource(R.string.project_open_folder))
                    }
                    if (selected != null) {
                        TextButton(onClick = { open(selected.parentPath.trimEnd('/', '\\') + "/..") }, enabled = writable && !saving) {
                            Text(stringResource(R.string.project_parent_folder))
                        }
                    }
                }
                if (!writable) Text(stringResource(R.string.project_connection_required))
                else if (browseFailed) Text(stringResource(R.string.project_browse_failed))
                else if (createFailed) Text(stringResource(R.string.project_create_failed))
                else if (selected != null) {
                    LazyColumn(Modifier.heightIn(max = 160.dp)) {
                        items(selected.entries, key = { it.path }) { folder ->
                            TextButton(
                                onClick = { open(folder.path); createFailed = false },
                                modifier = Modifier.fillMaxWidth(),
                                enabled = !saving,
                            ) { Text(folder.name) }
                        }
                    }
                } else if (path == requested.first) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(
                enabled = writable && !saving && selected != null && title.isNotBlank(),
                onClick = {
                    val directory = selected?.parentPath ?: return@TextButton
                    saving = true
                    createFailed = false
                    scope.launch {
                        try {
                            create(title, directory)
                            dismiss()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            createFailed = true
                        } finally {
                            saving = false
                        }
                    }
                },
            ) { Text(stringResource(R.string.project_add)) }
        },
        dismissButton = { TextButton(onClick = dismiss, enabled = !saving) { Text(stringResource(R.string.cancel)) } },
    )
}
