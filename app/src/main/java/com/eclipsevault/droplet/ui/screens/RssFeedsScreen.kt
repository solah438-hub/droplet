package com.eclipsevault.droplet.ui.screens

import com.eclipsevault.droplet.ui.theme.livingScreenColor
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RssFeed
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.eclipsevault.droplet.core.rss.RssManager
import com.eclipsevault.droplet.data.db.CategoryEntity
import com.eclipsevault.droplet.data.db.RssArticleEntity
import com.eclipsevault.droplet.data.db.RssFeedEntity
import com.eclipsevault.droplet.ui.components.FloatingNavFooterSpacer
import com.eclipsevault.droplet.ui.components.FolderPickerDialog
import com.eclipsevault.droplet.ui.theme.DropletThemeTokens
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RssFeedsScreen(
    feeds: List<RssFeedEntity>,
    articles: List<RssArticleEntity>,
    categories: List<CategoryEntity>,
    refreshingFeedId: Long?,
    isRefreshingAll: Boolean,
    onSaveFeed: (
        id: Long,
        title: String,
        url: String,
        autoDownload: Boolean,
        includeRegex: String,
        excludeRegex: String,
        category: String,
        savePath: String
    ) -> Unit,
    onDeleteFeed: (Long) -> Unit,
    onRefreshFeed: (RssFeedEntity) -> Unit,
    onRefreshAll: () -> Unit,
    onQueueArticle: (RssArticleEntity, Boolean) -> Unit,
    onToggleArticleRead: (String, Boolean) -> Unit,
    onMarkFeedRead: (Long) -> Unit,
    onBack: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var unreadOnly by remember { mutableStateOf(false) }
    var editingFeed by remember { mutableStateOf<RssFeedEntity?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }

    val feedTitleMap = remember(feeds) { feeds.associate { it.id to it.title } }
    val displayedArticles = remember(articles, unreadOnly) {
        if (unreadOnly) articles.filter { !it.isRead } else articles
    }
    val unreadCount = remember(articles) { articles.count { !it.isRead } }
    val semantic = DropletThemeTokens.semantic

    Scaffold(
        containerColor = livingScreenColor(),
        topBar = {
            TopAppBar(
                title = { Text("RSS Feeds", fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = livingScreenColor(),
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ),
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("rss_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = onRefreshAll,
                        enabled = !isRefreshingAll && feeds.isNotEmpty(),
                        modifier = Modifier.testTag("rss_refresh_all_btn")
                    ) {
                        if (isRefreshingAll) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.Refresh, contentDescription = "Refresh all feeds")
                        }
                    }
                    IconButton(
                        onClick = { showAddDialog = true },
                        modifier = Modifier.testTag("rss_add_feed_btn")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Add RSS feed")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            PrimaryTabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text(if (unreadCount > 0) "Articles ($unreadCount new)" else "Articles") }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Feeds (${feeds.size})") }
                )
            }

            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                if (selectedTab == 0) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 760.dp)
                            .fillMaxSize()
                    ) {
                        if (articles.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                FilterChip(
                                    selected = !unreadOnly,
                                    onClick = { unreadOnly = false },
                                    label = { Text("All (${articles.size})") }
                                )
                                FilterChip(
                                    selected = unreadOnly,
                                    onClick = { unreadOnly = true },
                                    label = { Text("Unread ($unreadCount)") }
                                )
                            }
                        }

                        if (displayedArticles.isEmpty()) {
                            EmptyRssBox(
                                title = if (feeds.isEmpty()) "No RSS feeds configured" else "No matching articles",
                                subtitle = if (feeds.isEmpty()) {
                                    "Add a torrent RSS or Atom feed to browse releases or auto-download matches."
                                } else {
                                    "Tap Refresh to fetch the latest feed entries."
                                },
                                onAddFeed = { showAddDialog = true }
                            )
                        } else {
                            LazyColumn(
                                contentPadding = PaddingValues(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(displayedArticles, key = { it.articleId }) { art ->
                                    Card(
                                        shape = RoundedCornerShape(18.dp),
                                        colors = CardDefaults.cardColors(
                                            containerColor = if (art.isRead) {
                                                MaterialTheme.colorScheme.surfaceContainerLowest
                                            } else {
                                                MaterialTheme.colorScheme.surfaceContainerLow
                                            }
                                        ),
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
                                                if (!art.isRead) {
                                                    Surface(
                                                        color = MaterialTheme.colorScheme.primary,
                                                        shape = CircleShape,
                                                        modifier = Modifier.size(8.dp)
                                                    ) {}
                                                }
                                                Text(
                                                    text = feedTitleMap[art.feedId] ?: "Feed",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                if (art.autoQueued) {
                                                    Surface(
                                                        color = semantic.seeding.copy(alpha = 0.14f),
                                                        shape = CircleShape
                                                    ) {
                                                        Text(
                                                            text = "Queued",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = semantic.seedingOnContainer,
                                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                }
                                            }
                                            Text(
                                                text = art.title,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = if (art.isRead) FontWeight.Normal else FontWeight.SemiBold,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                                                    .format(Date(art.publishedAtMillis)),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Button(
                                                    onClick = { onQueueArticle(art, false) },
                                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                                ) {
                                                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text("Download")
                                                }
                                                OutlinedButton(
                                                    onClick = { onQueueArticle(art, true) },
                                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                                ) {
                                                    Text("Inspect Files")
                                                }
                                                Spacer(modifier = Modifier.weight(1f))
                                                IconButton(onClick = { onToggleArticleRead(art.articleId, !art.isRead) }) {
                                                    Icon(
                                                        imageVector = if (art.isRead) Icons.Default.Visibility else Icons.Default.Check,
                                                        contentDescription = if (art.isRead) "Mark unread" else "Mark read"
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                item { FloatingNavFooterSpacer() }
                            }
                        }
                    }
                } else {
                    if (feeds.isEmpty()) {
                        EmptyRssBox(
                            title = "No RSS feeds yet",
                            subtitle = "Subscribe to release feeds and define include/exclude regex rules.",
                            onAddFeed = { showAddDialog = true }
                        )
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .widthIn(max = 760.dp)
                                .fillMaxSize()
                        ) {
                            items(feeds, key = { it.id }) { feed ->
                                Card(
                                    shape = RoundedCornerShape(20.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                ) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Default.RssFeed, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(feed.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                                Text(
                                                    text = feed.url,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            IconButton(
                                                onClick = { onRefreshFeed(feed) },
                                                enabled = refreshingFeedId != feed.id
                                            ) {
                                                if (refreshingFeedId == feed.id) {
                                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                                } else {
                                                    Icon(Icons.Default.Refresh, contentDescription = "Refresh feed")
                                                }
                                            }
                                            IconButton(onClick = { onMarkFeedRead(feed.id) }) {
                                                Icon(Icons.Default.DoneAll, contentDescription = "Mark all read")
                                            }
                                            IconButton(onClick = { editingFeed = feed }) {
                                                Icon(Icons.Default.Edit, contentDescription = "Edit feed")
                                            }
                                            IconButton(onClick = { onDeleteFeed(feed.id) }) {
                                                Icon(Icons.Default.Delete, contentDescription = "Delete feed", tint = MaterialTheme.colorScheme.error)
                                            }
                                        }
                                        if (feed.autoDownload) {
                                            Text(
                                                text = buildString {
                                                    append("Auto-download ON")
                                                    if (feed.includeRegex.isNotBlank()) append(" • Include: ${feed.includeRegex}")
                                                    if (feed.excludeRegex.isNotBlank()) append(" • Exclude: ${feed.excludeRegex}")
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        if (!feed.lastError.isNullOrBlank()) {
                                            Text(
                                                text = "Last error: ${feed.lastError}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.error
                                            )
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

    if (showAddDialog || editingFeed != null) {
        val current = editingFeed
        RssFeedEditorDialog(
            initial = current,
            categories = categories,
            recentArticles = articles.filter { it.feedId == current?.id }.take(12),
            onSave = { title, url, autoDl, inc, exc, cat, path ->
                onSaveFeed(current?.id ?: 0L, title, url, autoDl, inc, exc, cat, path)
                showAddDialog = false
                editingFeed = null
            },
            onDismiss = {
                showAddDialog = false
                editingFeed = null
            }
        )
    }
}

@Composable
private fun EmptyRssBox(
    title: String,
    subtitle: String,
    onAddFeed: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            Icons.Default.RssFeed,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(48.dp)
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(16.dp))
        Button(onClick = onAddFeed) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Add RSS Feed")
        }
    }
}

@Composable
private fun RssFeedEditorDialog(
    initial: RssFeedEntity?,
    categories: List<CategoryEntity>,
    recentArticles: List<RssArticleEntity>,
    onSave: (
        title: String,
        url: String,
        autoDownload: Boolean,
        includeRegex: String,
        excludeRegex: String,
        category: String,
        savePath: String
    ) -> Unit,
    onDismiss: () -> Unit
) {
    var title by remember(initial) { mutableStateOf(initial?.title.orEmpty()) }
    var url by remember(initial) { mutableStateOf(initial?.url.orEmpty()) }
    var autoDownload by remember(initial) { mutableStateOf(initial?.autoDownload ?: false) }
    var includeRegex by remember(initial) { mutableStateOf(initial?.includeRegex.orEmpty()) }
    var excludeRegex by remember(initial) { mutableStateOf(initial?.excludeRegex.orEmpty()) }
    var category by remember(initial) { mutableStateOf(initial?.category.orEmpty()) }
    var savePath by remember(initial) { mutableStateOf(initial?.savePath.orEmpty()) }
    var regexTestSample by remember { mutableStateOf("") }
    var showFolderPicker by remember { mutableStateOf(false) }

    val regexTester = remember { RssManager() }
    val previewScope = rememberCoroutineScope()
    var previewItems by remember(initial) { mutableStateOf<List<RssArticleEntity>?>(null) }
    var previewStatus by remember(initial) { mutableStateOf<String?>(null) }
    var previewLoading by remember { mutableStateOf(false) }
    val testMatches = remember(regexTestSample, includeRegex, excludeRegex) {
        if (regexTestSample.isBlank()) null
        else regexTester.matchesFilters(regexTestSample, includeRegex, excludeRegex)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add RSS Feed" else "Edit RSS Feed", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Feed name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("RSS / Atom URL") },
                    placeholder = { Text("https://...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Auto-download matches", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Automatically queue new entries matching regex filters",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = autoDownload, onCheckedChange = { autoDownload = it })
                }
                OutlinedTextField(
                    value = includeRegex,
                    onValueChange = { includeRegex = it },
                    label = { Text("Include Regex (optional)") },
                    placeholder = { Text("e.g. 1080p|x265") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = excludeRegex,
                    onValueChange = { excludeRegex = it },
                    label = { Text("Exclude Regex (optional)") },
                    placeholder = { Text("e.g. CAM|TS") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = regexTestSample,
                    onValueChange = { regexTestSample = it },
                    label = { Text("Test regex against sample title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (testMatches != null) {
                    Text(
                        text = if (testMatches) "Rule result: MATCHES (would auto-download)" else "Rule result: SKIPPED",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (testMatches) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                    )
                }
                OutlinedButton(
                    onClick = {
                        previewLoading = true
                        previewStatus = null
                        val requestedUrl = url.trim()
                        previewScope.launch {
                            try {
                                if (requestedUrl == initial?.url && recentArticles.isNotEmpty()) {
                                    previewItems = recentArticles
                                } else {
                                    regexTester.fetchFeed(initial?.id ?: 0L, requestedUrl)
                                        .onSuccess { previewItems = it.articles.take(12) }
                                        .onFailure { previewStatus = it.message ?: "Couldn't fetch the feed" }
                                }
                            } finally {
                                previewLoading = false
                            }
                        }
                    },
                    enabled = !previewLoading && (url.startsWith("https://") || url.startsWith("http://")),
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (previewLoading) "Reading recent items…" else "Preview recent matches") }
                previewStatus?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                previewItems?.let { items ->
                    val results = remember(items, includeRegex, excludeRegex) {
                        items.map { it to regexTester.explainFilters(it.title, includeRegex, excludeRegex) }
                    }
                    Text(
                        "${results.count { it.second.matches }} of ${results.size} recent items would download",
                        style = MaterialTheme.typography.labelLarge
                    )
                    results.forEach { (article, decision) ->
                        Text(article.title, maxLines = 2, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "${if (decision.matches) "Match" else "Skipped"} · ${decision.reason}",
                            color = if (decision.matches) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                if (categories.isNotEmpty()) {
                    Text("Category", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = category.isBlank(),
                            onClick = { category = "" },
                            label = { Text("None") }
                        )
                        categories.forEach { cat ->
                            FilterChip(
                                selected = category.equals(cat.name, ignoreCase = true),
                                onClick = { category = cat.name },
                                label = { Text(cat.name) }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = savePath,
                    onValueChange = { savePath = it },
                    label = { Text("Custom Save Path (optional)") },
                    singleLine = true,
                    trailingIcon = {
                        IconButton(onClick = { showFolderPicker = true }) {
                            Icon(Icons.Default.FolderOpen, contentDescription = "Browse folder")
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(title, url, autoDownload, includeRegex, excludeRegex, category, savePath) },
                enabled = url.isNotBlank()
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )

    if (showFolderPicker) {
        FolderPickerDialog(
            initialPath = savePath,
            onSelectPosixPath = { chosen ->
                savePath = chosen
                showFolderPicker = false
            },
            onDismiss = { showFolderPicker = false }
        )
    }
}
