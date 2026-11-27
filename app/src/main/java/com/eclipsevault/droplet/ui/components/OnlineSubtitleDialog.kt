package com.eclipsevault.droplet.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.eclipsevault.droplet.core.stream.SubtitleMatch
import com.eclipsevault.droplet.core.stream.SubtitleProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
internal fun OnlineSubtitleDialog(
    providers: List<SubtitleProvider>,
    onDismiss: () -> Unit,
    onSearch: suspend (SubtitleProvider, String, String?) -> List<SubtitleMatch>,
    onDownload: suspend (SubtitleProvider, SubtitleMatch) -> Unit
) {
    val scope = rememberCoroutineScope()
    var job by remember { mutableStateOf<Job?>(null) }
    var provider by remember(providers) { mutableStateOf(providers.firstOrNull()) }
    var language by remember { mutableStateOf("en") }
    var titleOverride by remember { mutableStateOf("") }
    var matches by remember { mutableStateOf(emptyList<SubtitleMatch>()) }
    var loading by remember { mutableStateOf(false) }
    var searched by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val selected = provider

    fun run(action: suspend () -> Unit) {
        job?.cancel()
        error = null
        loading = true
        job = scope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = failure.message ?: "The subtitle request failed."
            } finally {
                loading = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Find subtitles") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (providers.isEmpty()) {
                    Text("Add a provider key in Settings → Media & playback.")
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        providers.forEach { option ->
                            FilterChip(selected = selected == option, enabled = !loading, onClick = {
                                provider = option
                                matches = emptyList()
                                searched = false
                                error = null
                            }, label = { Text(option.label) })
                        }
                    }
                    OutlinedTextField(titleOverride, { titleOverride = it }, label = { Text("Title override (optional)") },
                        singleLine = true, modifier = Modifier.fillMaxWidth(), enabled = !loading)
                    OutlinedTextField(language, { language = it.take(8) }, label = { Text("Language code") },
                        supportingText = { Text("Examples: en, ur, es") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(), enabled = !loading)
                    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    if (!loading && searched && matches.isEmpty() && error == null) Text("No matching subtitles.")
                    if (matches.isNotEmpty() && selected != null) {
                        LazyColumn(Modifier.heightIn(max = 210.dp)) {
                            items(matches, key = { it.reference }) { match ->
                                TextButton(enabled = !loading, onClick = {
                                    run {
                                        onDownload(selected, match)
                                        onDismiss()
                                    }
                                }) {
                                    Text(match.label + " · " + match.language + if (match.exact) " · verified file match" else "")
                                }
                            }
                        }
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        confirmButton = {
            if (selected != null) TextButton(enabled = !loading && language.trim().matches(Regex("[a-zA-Z]{2,3}(-[a-zA-Z]{2})?")), onClick = {
                run {
                    matches = emptyList()
                    matches = onSearch(selected, language.trim(), titleOverride)
                    searched = true
                }
            }) { Text("Search") }
        }
    )
}
