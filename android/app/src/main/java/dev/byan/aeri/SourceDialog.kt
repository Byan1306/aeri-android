// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun SourceDialog(
    query: String, address: String, saveAddress: (String) -> Unit,
    close: () -> Unit, play: (AeriSource.Ticket, Boolean) -> Unit
) {
    val client = remember { AeriSource() }
    val scope = rememberCoroutineScope()
    var base by remember { mutableStateOf(address) }
    var title by remember { mutableStateOf(query.take(256)) }
    var artist by remember { mutableStateOf("") }
    var results by remember { mutableStateOf(emptyList<AeriSource.Hit>()) }
    var status by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    fun reset() { results = emptyList(); status = "" }
    fun runRequest(action: suspend () -> Unit) {
        if (loading) return
        loading = true
        status = ""
        scope.launch {
            try { action() }
            catch (e: CancellationException) { throw e }
            catch (e: MusicSearch.HttpError) { status = "Source returned HTTP ${e.status}." }
            catch (_: Exception) { status = "Source unavailable. Check the address and access permissions." }
            finally { loading = false }
        }
    }
    AlertDialog(onDismissRequest = close, title = { Text("Authorized Aeri source") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Use a trusted HTTPS add-on that permits streaming. Only this source receives your search. Access stays in memory.")
                OutlinedTextField(base, { base = it.take(4096); reset() }, label = { Text("Manifest address") },
                    enabled = !loading, singleLine = true, visualTransformation = PasswordVisualTransformation())
                OutlinedTextField(title, { title = it.take(256); reset() }, label = { Text("Title or keywords") },
                    enabled = !loading, singleLine = true)
                OutlinedTextField(artist, { artist = it.take(256); reset() }, label = { Text("Artist for exact match (optional)") },
                    enabled = !loading, singleLine = true)
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (status.isNotBlank()) Text(status)
                results.forEach { hit ->
                    TextButton(enabled = !loading, onClick = { runRequest { play(client.prepare(hit), false) } }) {
                        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            if (hit.artwork.isNotBlank()) Art(Song("source-art",hit.title,hit.artist,"aerisource://artwork",artwork=hit.artwork),Modifier.size(40.dp),MaterialTheme.colorScheme.primary)
                            Text(listOf(hit.title, hit.artist, hit.album).filter { it.isNotBlank() }.joinToString(" · "))
                        }
                    }
                    TextButton(enabled = !loading, onClick = { runRequest { play(client.prepare(hit), true) } }) {
                        Text("Add to queue")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !loading && base.isNotBlank() && title.isNotBlank(), onClick = {
                runRequest {
                    reset()
                    results = client.search(base.trim(), title.trim(), artist.trim())
                    saveAddress(base.trim())
                    status = if (results.isEmpty()) "No matching recordings." else "Select a recording to play."
                }
            }) { Text("Search") }
        },
        dismissButton = { TextButton(onClick = { saveAddress(""); close() }) { Text("Forget address") } }
    )
}
