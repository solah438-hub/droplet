package com.eclipsevault.droplet.ui.screens

import com.eclipsevault.droplet.ui.theme.livingScreenColor
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.eclipsevault.droplet.core.tmdb.DiscoverPage
import com.eclipsevault.droplet.core.tmdb.DiscoverShelf
import com.eclipsevault.droplet.core.tmdb.DiscoverTitle
import com.eclipsevault.droplet.core.tmdb.TmdbMediaFullDetails
import com.eclipsevault.droplet.ui.components.FloatingNavFooterSpacer
import com.eclipsevault.droplet.ui.components.motionClick
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.Locale

private enum class DiscoverFilter(val label: String, val kind: String) {
    ALL("For you", ""), MOVIES("Movies", "movie"), SHOWS("TV shows", "tv")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverScreen(
    credentialRevision: Int,
    shelves: List<DiscoverShelf>,
    watchlist: List<DiscoverTitle>,
    load: suspend (String, Int, List<DiscoverTitle>) -> DiscoverPage,
    refresh: suspend (List<DiscoverTitle>) -> Unit,
    onOpenTitle: (DiscoverTitle) -> Unit,
    onOpenShelf: (DiscoverShelf, String) -> Unit,
    onSearch: () -> Unit,
    scrollState: LazyListState = rememberLazyListState()
) {
    var filter by rememberSaveable { mutableStateOf(DiscoverFilter.ALL) }
    var refreshing by remember { mutableStateOf(false) }
    var refreshGeneration by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val onRefresh: () -> Unit = {
        if (!refreshing) {
            refreshing = true
            scope.launch {
                try {
                    refresh(watchlist)
                    refreshGeneration++
                } finally {
                    refreshing = false
                }
            }
        }
    }
    val featured = loadDiscover(true, "today", credentialRevision, refreshGeneration) { load("today", 1, emptyList()) }
    val hero = featured.value?.titles.orEmpty().filter { it.backdrop.isNotBlank() && (filter.kind.isEmpty() || it.kind == filter.kind) }.take(5)
    Scaffold(containerColor = livingScreenColor(), contentColor = MaterialTheme.colorScheme.onBackground, topBar = {
        TopAppBar(title = { Text("Discover", fontWeight = FontWeight.Bold) }, actions = {
            IconButton(onClick = onSearch, modifier = Modifier.testTag("discover_torrent_search")) {
                Icon(Icons.Default.Search, "Search public torrents")
            }
        })
    }) { padding ->
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize().padding(padding).testTag("discover_feed").semantics {
                customActions = listOf(CustomAccessibilityAction("Refresh Discover") {
                    if (refreshing) false else {
                        onRefresh()
                        true
                    }
                })
            }
        ) {
            LazyColumn(Modifier.fillMaxSize(), state = scrollState, verticalArrangement = Arrangement.spacedBy(19.dp)) {
                item(key = "browse_tabs") {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(DiscoverFilter.entries) { option ->
                            FilterChip(selected = filter == option, onClick = { filter = option }, label = { Text(option.label) })
                        }
                        item {
                            AssistChip(
                                onClick = { onOpenShelf(DiscoverShelf("watchlist", "My watchlist"), "") },
                                label = { Text("My List") }
                            )
                        }
                    }
                }
                item(key = "hero") {
                    AnimatedContent(hero, label = "featured_titles") { titles ->
                        if (titles.isNotEmpty()) DiscoverHero(titles, onOpenTitle)
                        else Box(Modifier.fillMaxWidth().heightIn(min = 320.dp).padding(20.dp),
                            contentAlignment = Alignment.Center) { LoadMessage(featured, "No featured titles right now.") }
                    }
                }
                val visibleShelves = shelves.filter { shelf ->
                    (shelf.id != "watchlist" || watchlist.isNotEmpty()) &&
                        (filter != DiscoverFilter.MOVIES || shelf.id !in setOf("kr", "jp", "tr", "pk", "gb"))
                }
                items(visibleShelves, key = { it.id }) { shelf ->
                    val saved = if (shelf.id in listOf("watchlist", "for-you")) watchlist else emptyList()
                    val state = if (shelf.id == "today") featured else loadDiscover(true, shelf.id, credentialRevision to saved, refreshGeneration) {
                        load(shelf.id, 1, saved)
                    }
                    Column(Modifier.animateItem()) {
                        ShelfHeader(shelf.title) { onOpenShelf(shelf, filter.kind) }
                        val results = state.value?.titles.orEmpty().filter { filter.kind.isEmpty() || it.kind == filter.kind }
                        if (results.isNotEmpty()) PosterRow(results.take(14), onOpenTitle)
                        else Box(
                            Modifier.fillMaxWidth()
                                .then(if (state.loading && shelf.id != "watchlist") Modifier.heightIn(min = 230.dp) else Modifier)
                                .padding(horizontal = 20.dp)
                        ) {
                            LoadMessage(state, when (shelf.id) {
                                "watchlist" -> "Save movies and series to build your watchlist."
                                "for-you" -> "Recommendations use saved titles and completed torrents matched on TMDB."
                                else -> "No titles found."
                            })
                        }
                    }
                }
                item { FloatingNavFooterSpacer() }
            }
        }
    }
}

@Composable
private fun DiscoverHero(titles: List<DiscoverTitle>, onOpen: (DiscoverTitle) -> Unit) {
    val pager = rememberPagerState { titles.size }
    Column {
        HorizontalPager(pager, contentPadding = PaddingValues(horizontal = 16.dp), pageSpacing = 10.dp,
            key = { titles[it].key }) { index ->
            val title = titles[index]
            Box(Modifier.fillMaxWidth().heightIn(min = 320.dp).clip(RoundedCornerShape(22.dp))
                .background(Color(0xFF101E2D)).motionClick { onOpen(title) }) {
                DiscoverImage(title.backdrop, Modifier.matchParentSize())
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                    0f to Color(0x08000000), .30f to Color(0x26060B12), .58f to Color(0xDE060B12), 1f to Color(0xFF060B12)
                )))
                Column(Modifier.align(Alignment.BottomStart).widthIn(max = 480.dp).padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(shape = RoundedCornerShape(8.dp), color = Color(0xBF102438)) {
                        val kind = if (title.isSeries) "Series" else "Film"
                        val rating = title.rating.takeIf { it > 0 }?.let { String.format(Locale.US, "★ %.1f", it) }.orEmpty()
                        Text(listOf(kind, title.year, rating).filter { it.isNotBlank() }.joinToString(" · "),
                            Modifier.padding(horizontal = 9.dp, vertical = 5.dp), color = Color(0xFFD0F3FF),
                            style = MaterialTheme.typography.labelMedium)
                    }
                    Text(title.title, color = Color.White, style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (title.synopsis.isNotBlank()) Text(title.synopsis, color = Color(0xFFDFE7F2),
                        style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Button(onClick = { onOpen(title) }) { Text("View details") }
                }
            }
        }
        Row(Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            repeat(titles.size) { index ->
                val selected = pager.currentPage == index
                val width by animateDpAsState(if (selected) 20.dp else 6.dp, tween(150), label = "hero_page")
                Box(Modifier.size(width, 6.dp).clip(CircleShape)
                    .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant))
            }
        }
    }
}

@Composable
internal fun DiscoverImage(url: String, modifier: Modifier) {
    val context = LocalContext.current
    val request = remember(context, url) { ImageRequest.Builder(context).data(url).crossfade(180).build() }
    AsyncImage(request, null, modifier, contentScale = ContentScale.Crop)
}

@Composable
private fun ShelfHeader(title: String, onMore: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 14.dp, bottom = 3.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        onMore?.let { TextButton(onClick = it) { Text("View all ›") } }
    }
}

@Composable
private fun PosterRow(titles: List<DiscoverTitle>, onOpen: (DiscoverTitle) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(titles, key = { it.key }) { title -> DiscoverPoster(title, Modifier.width(122.dp).animateItem()) { onOpen(title) } }
    }
}

@Composable
internal fun DiscoverPoster(title: DiscoverTitle, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(11.dp)
    Surface(
        modifier = modifier.fillMaxWidth().clip(shape).motionClick(onClick),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .7f))
    ) {
        Column {
            Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Movie, contentDescription = null)
                if (title.poster.isNotBlank()) DiscoverImage(title.poster, Modifier.fillMaxSize())
            }
            Column(Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 11.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title.title, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (title.year.isNotBlank()) Text(
                    title.year,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverShelfScreen(
    shelf: DiscoverShelf,
    watchlist: List<DiscoverTitle>,
    load: suspend (String, Int, List<DiscoverTitle>) -> DiscoverPage,
    mediaKind: String = "",
    onOpenTitle: (DiscoverTitle) -> Unit,
    onBack: () -> Unit
) {
    var page by remember(shelf.id, watchlist) { mutableIntStateOf(1) }
    var entries by remember(shelf.id, watchlist) { mutableStateOf(emptyList<DiscoverTitle>()) }
    var canLoadMore by remember(shelf.id, watchlist) { mutableStateOf(false) }
    val loaded = loadDiscover(true, "$page:" + shelf.id, watchlist) {
        val result = load(shelf.id, page, watchlist)
        entries = if (page == 1) result.titles else (entries + result.titles).distinctBy { it.key }
        canLoadMore = result.hasMore
        result
    }
    Scaffold(containerColor = livingScreenColor(), contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = { DiscoverBackBar(shelf.title, onBack) }) { padding ->
        LazyVerticalGrid(columns = GridCells.Adaptive(105.dp), modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(15.dp)) {
            val visible = entries.filter { mediaKind.isBlank() || it.kind == mediaKind }
            items(visible, key = { it.key }) { title -> DiscoverPoster(title, Modifier.animateItem()) { onOpenTitle(title) } }
            item(span = { GridItemSpan(maxLineSpan) }) {
                if (loaded.loading || loaded.error != null || visible.isEmpty() && !canLoadMore) LoadMessage(loaded, "No titles in this collection yet.")
                else if (canLoadMore) OutlinedButton(onClick = { page++ }, modifier = Modifier.fillMaxWidth()) { Text("Load more") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverTitleScreen(
    kind: String,
    id: Int,
    watchlist: List<DiscoverTitle>,
    loadDetails: suspend (String, Int) -> TmdbMediaFullDetails,
    loadRelated: suspend (String, Int) -> DiscoverPage,
    onToggleWatchlist: (DiscoverTitle) -> Unit,
    onSearch: (String) -> Unit,
    onOpenTitle: (DiscoverTitle) -> Unit,
    onBack: () -> Unit
) {
    val key = "$kind:$id"
    val metadata = loadDiscover(true, key) { loadDetails(kind, id) }
    val related = loadDiscover(metadata.value != null, key) { loadRelated(kind, id) }
    val details = metadata.value
    Scaffold(containerColor = livingScreenColor(), contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = { DiscoverBackBar(details?.title ?: "Discover", onBack) }) { padding ->
        if (details == null) {
            Column(Modifier.fillMaxSize().padding(padding), horizontalAlignment = Alignment.CenterHorizontally) {
                if (metadata.error != null) {
                    Box(Modifier.fillMaxWidth().padding(24.dp)) { LoadMessage(metadata) }
                } else DiscoverTitleLoading()
            }
        } else {
            val year = details.releaseDate.take(4)
            val local = DiscoverTitle(id, kind, details.title, details.originalTitle, year, details.posterUrl,
                details.backdropUrl, details.overview, details.voteAverage, details.originalLanguage)
            val saved = watchlist.any { it.key == key }
            LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)) {
                item(key = "trailer") {
                    DiscoverTrailerBanner(details.title, details.backdropUrl.ifBlank { details.posterUrl }, details.posterUrl, details.videos)
                }
                item {
                    var entered by rememberSaveable(key) { mutableStateOf(false) }
                    LaunchedEffect(key) { entered = true }
                    AnimatedVisibility(entered, enter = fadeIn(tween(220)) + slideInVertically(tween(240)) { it / 14 },
                        exit = fadeOut(tween(120))) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(details.title, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
                                style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
                            val labels = listOf(year, details.certification,
                                if (kind == "tv" && details.numberOfSeasons > 0) details.numberOfSeasons.toString() + " seasons"
                                else if (details.runtimeMinutes > 0) details.runtimeMinutes.toString() + " min" else "",
                                if (details.voteCount > 0) "★ " + String.format(Locale.US, "%.1f", details.voteAverage) else "")
                            if (labels.any { it.isNotBlank() }) Text(labels.filter { it.isNotBlank() }.joinToString("  ·  "),
                                modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Button(onClick = {
                                    val title = details.title
                                    onSearch(if (kind == "movie" && year.isNotBlank()) "$title $year" else title)
                                }, modifier = Modifier.weight(1f).testTag("discover_find_torrents")) {
                                    Icon(Icons.Default.Search, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Find torrents")
                                }
                                OutlinedIconButton(onClick = { onToggleWatchlist(local) }) {
                                    Icon(if (saved) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                        if (saved) "Remove from watchlist" else "Add to watchlist")
                                }
                            }
                            if (details.genres.isNotEmpty()) Text(details.genres.joinToString(" · "), color = MaterialTheme.colorScheme.primary)
                            if (details.tagline.isNotBlank()) Text(details.tagline, fontWeight = FontWeight.SemiBold)
                            if (details.overview.isNotBlank()) Text(details.overview, style = MaterialTheme.typography.bodyLarge)
                            if (details.cast.isNotEmpty()) CatalogCredit("Cast", details.cast.take(10).joinToString { it.name })
                            if (details.directorsOrCreators.isNotEmpty()) CatalogCredit(if (kind == "tv") "Created by" else "Directed by",
                                details.directorsOrCreators.joinToString())
                            if (details.writers.isNotEmpty()) CatalogCredit("Writers", details.writers.take(6).joinToString())
                            if (details.spokenLanguages.isNotEmpty()) CatalogCredit("Languages", details.spokenLanguages.joinToString())
                            if (details.originCountries.isNotEmpty()) CatalogCredit("Origin", details.originCountries.joinToString())
                        }
                    }
                }
                if (details.seasons.isNotEmpty()) item {
                    ShelfHeader("Seasons")
                    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(details.seasons.filter { it.episodeCount > 0 }.distinctBy { it.seasonNumber }, key = { it.seasonNumber }) { season ->
                            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
                                Column(Modifier.padding(12.dp)) {
                                    Text(season.name, style = MaterialTheme.typography.titleSmall)
                                    Text(season.episodeCount.toString() + " episodes", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
                item {
                    ShelfHeader("More like this")
                    val matches = related.value?.titles.orEmpty().filter { it.key != key }
                    if (matches.isNotEmpty()) PosterRow(matches, onOpenTitle)
                    else Box(Modifier.padding(horizontal = 20.dp)) { LoadMessage(related, "No related titles found.") }
                }
            }
        }
    }
}

@Composable
private fun DiscoverTitleLoading() {
    val shimmer = rememberInfiniteTransition(label = "detail_skeleton")
    val opacity by shimmer.animateFloat(.58f, 1f, infiniteRepeatable(tween(650), RepeatMode.Reverse), label = "detail_placeholder")
    val color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = opacity)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val bannerHeight = (maxWidth * (9f / 16f)).coerceIn(200.dp, 425.dp)
        val posterWidth = (maxWidth * .29f).coerceIn(90.dp, 134.dp)
        val halfPoster = posterWidth * .75f
        Box(Modifier.fillMaxWidth().height(bannerHeight + halfPoster)) {
            Box(Modifier.fillMaxWidth().height(bannerHeight).background(color))
            Box(Modifier.align(Alignment.TopCenter).offset(y = bannerHeight - halfPoster)
                .size(posterWidth, halfPoster * 2f).background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(14.dp)))
        }
    }
    Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.fillMaxWidth(.58f).height(28.dp).background(color, RoundedCornerShape(8.dp)))
        Box(Modifier.fillMaxWidth(.37f).height(13.dp).background(color, RoundedCornerShape(6.dp)))
        Box(Modifier.fillMaxWidth().height(45.dp).background(color, RoundedCornerShape(20.dp)))
        Text("Loading title details", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun CatalogCredit(label: String, text: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DiscoverBackBar(title: String, onBack: () -> Unit) {
    TopAppBar(title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = livingScreenColor()), navigationIcon = {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
    })
}

private data class DiscoverLoad<T>(val value: T?, val loading: Boolean, val error: String?, val retry: () -> Unit)

@Composable
private fun <T> loadDiscover(
    enabled: Boolean,
    id: String,
    input: Any? = null,
    refreshGeneration: Int = 0,
    load: suspend () -> T
): DiscoverLoad<T> {
    var retries by remember(id) { mutableIntStateOf(0) }
    var data by remember(id, input) { mutableStateOf<T?>(null) }
    var error by remember(id, input) { mutableStateOf<String?>(null) }
    var loading by remember(id, input) { mutableStateOf(enabled) }
    LaunchedEffect(enabled, id, input, retries, refreshGeneration) {
        if (!enabled) return@LaunchedEffect
        loading = true
        error = null
        try { data = load() }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) { error = failure.message ?: "Could not load from TMDB." }
        finally { loading = false }
    }
    return DiscoverLoad(data, loading, error) { retries++ }
}

@Composable
private fun LoadMessage(state: DiscoverLoad<*>, empty: String = "") {
    when {
        state.loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
        state.error != null -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(state.error, style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = state.retry) { Text("Retry") }
        }
        empty.isNotBlank() -> Text(empty, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
