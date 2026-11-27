package com.eclipsevault.droplet.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.eclipsevault.droplet.core.Formatters
import com.eclipsevault.droplet.core.search.SearchResultUi
import com.eclipsevault.droplet.core.search.TorrentSearchSource
import com.eclipsevault.droplet.ui.components.FloatingNavFooterSpacer
import com.eclipsevault.droplet.ui.theme.DropletThemeTokens
import com.eclipsevault.droplet.ui.theme.MonoTelemetryStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TorrentSearchScreen(
    results: List<SearchResultUi>,
    initialQuery: String = "",
    isSearching: Boolean,
    errorMessage: String?,
    selectedSource: TorrentSearchSource,
    torznabConfigured: Boolean,
    onSourceChange: (TorrentSearchSource) -> Unit,
    onSearch: (String) -> Unit,
    onAddResult: (SearchResultUi, Boolean) -> Unit,
    onOpenNetworkSettings: () -> Unit,
    onBack: () -> Unit
) {
    var query by androidx.compose.runtime.saveable.rememberSaveable(initialQuery) { mutableStateOf(initialQuery) }
    var minSize by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var sort by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("Seeders") }
    val hasSearched = initialQuery.isNotBlank()
    val minimum = minSize.toLongOrNull()?.coerceIn(0, Long.MAX_VALUE / 1_048_576) ?: 0L
    val filtered = results.filter { it.sizeBytes >= minimum * 1_048_576 }.let { list ->
        when (sort) {
            "Size" -> list.sortedByDescending { it.sizeBytes }
            "Title" -> list.sortedBy { it.title.lowercase() }
            else -> list.sortedByDescending { it.seeders }
        }
    }
    val semantic = DropletThemeTokens.semantic

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Torrent Search", fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ),
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("search_screen_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = onOpenNetworkSettings) {
                        Icon(Icons.Default.Settings, contentDescription = "Configure search sources")
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxSize()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("Search torrents") },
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
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                if (query.isNotBlank()) {
                                    onSearch(query)
                                }
                            }
                        ),
                        modifier = Modifier.weight(1f).testTag("torrent_search_input")
                    )
                    Button(
                        onClick = {
                            if (query.isNotBlank()) {
                                onSearch(query)
                            }
                        },
                        enabled = query.isNotBlank() && !isSearching,
                        modifier = Modifier.testTag("torrent_search_submit_btn")
                    ) {
                        Text("Search")
                    }
                }

                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(TorrentSearchSource.entries) { src ->
                        FilterChip(
                            selected = src == selectedSource,
                            onClick = { onSourceChange(src) },
                            label = { Text(src.label) }
                        )
                    }
                }

                if (selectedSource == TorrentSearchSource.TORZNAB && !torznabConfigured) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Configure a custom Torznab / Jackett / Prowlarr API endpoint in Settings to enable private or custom indexers.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = onOpenNetworkSettings) {
                                Text("Configure")
                            }
                        }
                    }
                }

                if (results.isNotEmpty()) {
                    OutlinedTextField(minSize, { minSize = it.filter(Char::isDigit).take(10) }, label = { Text("Minimum size (MiB)") },
                        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(listOf("Seeders", "Size", "Title")) { option ->
                            FilterChip(selected = sort == option, onClick = { sort = option }, label = { Text(option) })
                        }
                    }
                }
                when {
                    isSearching -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator()
                                Spacer(modifier = Modifier.height(10.dp))
                                Text("Searching...", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    errorMessage != null -> {
                        Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                            Text(
                                text = errorMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                    filtered.isEmpty() -> {
                        Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                            Text(
                                text = if (results.isNotEmpty()) "No results match the size filter."
                                else if (hasSearched) "No matching torrents found."
                                else "Search Internet Archive, Academic Torrents, or a configured Torznab indexer.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                    else -> {
                        LazyColumn(
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(filtered, key = { it.id }) { item ->
                                Card(
                                    shape = RoundedCornerShape(18.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Surface(
                                                color = MaterialTheme.colorScheme.primaryContainer,
                                                shape = CircleShape
                                            ) {
                                                Text(
                                                    text = item.source,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                )
                                            }
                                            if (item.categoryLabel.isNotBlank()) {
                                                Text(
                                                    text = item.categoryLabel,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        Text(
                                            text = item.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            if (item.sizeBytes > 0L) {
                                                Text(
                                                    text = Formatters.formatBytes(item.sizeBytes),
                                                    style = MonoTelemetryStyle,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            if (item.seeders >= 0) {
                                                Text(
                                                    text = "S:${item.seeders}",
                                                    style = MonoTelemetryStyle,
                                                    color = semantic.seedingOnContainer
                                                )
                                            }
                                            if (item.leechers >= 0) {
                                                Text(
                                                    text = "L:${item.leechers}",
                                                    style = MonoTelemetryStyle,
                                                    color = semantic.downloadingOnContainer
                                                )
                                            }
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Button(onClick = { onAddResult(item, false) }) {
                                                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("Download")
                                            }
                                            OutlinedButton(onClick = { onAddResult(item, true) }) {
                                                Text("Inspect Files")
                                            }
                                        }
                                    }
                                }
                            }
                            item { FloatingNavFooterSpacer() }
                        }
                    }
                }
            }
        }
    }
}
