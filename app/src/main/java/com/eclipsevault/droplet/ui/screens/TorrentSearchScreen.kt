package com.eclipsevault.droplet.ui.screens

import com.eclipsevault.droplet.ui.theme.livingScreenColor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.eclipsevault.droplet.core.Formatters
import com.eclipsevault.droplet.ui.components.fieldMotion
import com.eclipsevault.droplet.core.search.SearchResultUi
import com.eclipsevault.droplet.core.search.TorrentSearchSource
import com.eclipsevault.droplet.ui.theme.DropletThemeTokens
import com.eclipsevault.droplet.ui.theme.MonoTelemetryStyle

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TorrentSearchScreen(
    results: List<SearchResultUi>,
    initialQuery: String = "",
    isSearching: Boolean,
    errorMessage: String?,
    selectedSource: TorrentSearchSource,
    unavailableSources: List<String>,
    onSourceChange: (TorrentSearchSource) -> Unit,
    onSearch: (String) -> Unit,
    onAddResult: (SearchResultUi, Boolean) -> Unit,
    onSendToPc: ((SearchResultUi) -> Unit)? = null,
    onBack: () -> Unit
) {
    var query by rememberSaveable(initialQuery) { mutableStateOf(initialQuery) }
    var minSize by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableStateOf("Seeders") }
    var filtersExpanded by rememberSaveable { mutableStateOf(false) }
    val minimum = minSize.toLongOrNull() ?: 0L
    val filtered = results.filter { it.sizeBytes >= minimum * 1_048_576 }.let { list ->
        when (sort) {
            "Size" -> list.sortedByDescending { it.sizeBytes }
            "Title" -> list.sortedBy { it.title.lowercase() }
            else -> list.sortedByDescending { it.seeders }
        }
    }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val canSearch = query.isNotBlank() && !isSearching
    val submit = {
        if (canSearch) {
            focusManager.clearFocus()
            keyboard?.hide()
            onSearch(query)
        }
    }

    Scaffold(
        containerColor = livingScreenColor(),
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            TopAppBar(
                title = { Text("Torrent Search", fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = livingScreenColor()
                ),
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("search_screen_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(modifier = Modifier.widthIn(max = 760.dp).fillMaxSize()) {
                BoxWithConstraints(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    val compact = maxWidth / LocalDensity.current.fontScale < 300.dp
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            placeholder = { Text("Search torrents", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            singleLine = true,
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                            trailingIcon = {
                                if (query.isNotEmpty()) {
                                    IconButton(onClick = { query = "" }) {
                                        Icon(Icons.Default.Close, contentDescription = "Clear")
                                    }
                                }
                            },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { submit() }),
                            modifier = Modifier.weight(1f).fieldMotion().testTag("torrent_search_input")
                        )
                        val submitModifier = Modifier.testTag("torrent_search_submit_btn")
                        if (compact) {
                            FilledIconButton(onClick = submit, enabled = canSearch, modifier = submitModifier) {
                                Icon(Icons.Default.Search, contentDescription = "Search")
                            }
                        } else {
                            Button(onClick = submit, enabled = canSearch, modifier = submitModifier) {
                                Text("Search")
                            }
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TorrentSearchSource.entries.forEach { source ->
                                FilterChip(
                                    selected = source == selectedSource,
                                    onClick = { onSourceChange(source) },
                                    label = { Text(source.label) }
                                )
                            }
                            if (results.isNotEmpty()) {
                                FilterChip(
                                    selected = filtersExpanded || minimum > 0L || sort != "Seeders",
                                    onClick = { filtersExpanded = !filtersExpanded },
                                    label = { Text(if (filtersExpanded) "Hide filters" else "Filters") }
                                )
                            }
                        }
                    }

                    if (unavailableSources.isNotEmpty()) {
                        item {
                            Text(
                                text = "Unavailable: " + unavailableSources.joinToString(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (results.isNotEmpty() && filtersExpanded) {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                OutlinedTextField(
                                    value = minSize,
                                    onValueChange = { minSize = it.filter(Char::isDigit).take(10) },
                                    label = { Text("Minimum size (MiB)") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Text("Sort by", style = MaterialTheme.typography.labelMedium)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf("Seeders", "Size", "Title").forEach { option ->
                                        FilterChip(
                                            selected = sort == option,
                                            onClick = { sort = option },
                                            label = { Text(option) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    when {
                        isSearching -> item {
                            SearchStatus {
                                CircularProgressIndicator()
                                Text("Searching…", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        errorMessage != null -> item {
                            SearchStatus {
                                Text(errorMessage, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
                            }
                        }
                        filtered.isEmpty() -> item {
                            SearchStatus {
                                Text(
                                    text = when {
                                        results.isNotEmpty() -> "No results match the size filter."
                                        initialQuery.isNotBlank() -> "No matching torrents found."
                                        else -> "Search public torrents across Knaben and Bitsearch."
                                    },
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                        else -> items(filtered, key = { it.id }) { item ->
                            TorrentSearchResultCard(item, onAddResult, onSendToPc)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchStatus(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
        content = { content() }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TorrentSearchResultCard(
    item: SearchResultUi,
    onAddResult: (SearchResultUi, Boolean) -> Unit,
    onSendToPc: ((SearchResultUi) -> Unit)?
) {
    val scheme = MaterialTheme.colorScheme
    val semantic = DropletThemeTokens.semantic
    Card(
        modifier = Modifier.fillMaxWidth().testTag("torrent_search_result_${item.id}"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = scheme.surfaceContainerLowest, contentColor = scheme.onSurface),
        border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.5f))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Surface(
                    modifier = Modifier.align(Alignment.CenterVertically),
                    color = scheme.primaryContainer,
                    contentColor = scheme.onPrimaryContainer,
                    shape = CircleShape
                ) {
                    Text(
                        text = item.source,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
                if (item.categoryLabel.isNotBlank()) {
                    Text(
                        text = item.categoryLabel,
                        modifier = Modifier.align(Alignment.CenterVertically),
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant
                    )
                }
            }
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (item.sizeBytes > 0L) {
                    Text(Formatters.formatBytes(item.sizeBytes), style = MonoTelemetryStyle, color = scheme.onSurfaceVariant)
                }
                if (item.seeders >= 0) {
                    Text("S:${item.seeders}", style = MonoTelemetryStyle, color = semantic.seedingOnContainer)
                }
                if (item.leechers >= 0) {
                    Text("L:${item.leechers}", style = MonoTelemetryStyle, color = semantic.downloadingOnContainer)
                }
            }
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val stackActions = maxWidth / LocalDensity.current.fontScale < 240.dp
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    maxItemsInEachRow = if (stackActions) 1 else 2
                ) {
                    Button(onClick = { onAddResult(item, false) }) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Download")
                    }
                    OutlinedButton(onClick = { onAddResult(item, true) }) {
                        Text("Inspect Files")
                    }
                    if (onSendToPc != null && item.isMagnet) {
                        OutlinedButton(onClick = { onSendToPc(item) }) { Text("Send to PC") }
                    }
                }
            }
        }
    }
}
