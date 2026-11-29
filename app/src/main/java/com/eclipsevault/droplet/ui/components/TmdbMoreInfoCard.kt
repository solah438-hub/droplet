package com.eclipsevault.droplet.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.eclipsevault.droplet.core.tmdb.TmdbCastUi
import com.eclipsevault.droplet.core.tmdb.TmdbFullLookupState
import com.eclipsevault.droplet.core.tmdb.TmdbMediaFullDetails
import com.eclipsevault.droplet.core.tmdb.TmdbMediaUi
import com.eclipsevault.droplet.core.tmdb.TmdbSeasonFullUi
import com.eclipsevault.droplet.core.tmdb.TmdbVideoUi
import com.eclipsevault.droplet.ui.theme.DropletThemeTokens
import com.eclipsevault.droplet.ui.theme.MonoTelemetryStyle
import java.text.NumberFormat
import java.util.Locale

private val CardEase = CubicBezierEasing(0.2f, 0f, 0f, 1f)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TmdbMoreInfoFullscreenCard(
    baseMedia: TmdbMediaUi?,
    fullState: TmdbFullLookupState,
    onRetry: (Int, String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    TmdbFullDetailsWindow(baseMedia, onClose, modifier) { currentBase ->
        val full = (fullState as? TmdbFullLookupState.Loaded)?.details
            ?.takeIf { it.id == currentBase.id }

        val title = full?.title ?: currentBase.title
        val originalTitle = full?.originalTitle.orEmpty()
        val mediaType = full?.mediaType ?: currentBase.mediaType
        val tagline = full?.tagline?.ifBlank { currentBase.tagline } ?: currentBase.tagline
        val overview = full?.overview?.ifBlank { currentBase.overview } ?: currentBase.overview
        val posterUrl = full?.posterUrl?.ifBlank { currentBase.posterUrl } ?: currentBase.posterUrl
        val backdropUrl = full?.backdropUrl?.ifBlank { currentBase.backdropUrl } ?: currentBase.backdropUrl
        val releaseDate = full?.releaseDate?.ifBlank { currentBase.releaseDate } ?: currentBase.releaseDate
        val runtimeMinutes = full?.runtimeMinutes?.takeIf { it > 0 } ?: currentBase.runtimeMinutes
        val voteAverage = full?.voteAverage?.takeIf { it > 0.0 } ?: currentBase.voteAverage
        val voteCount = full?.voteCount?.takeIf { it > 0 } ?: currentBase.voteCount
        val genres = full?.genres?.takeIf { it.isNotEmpty() } ?: currentBase.genres

        val semantic = DropletThemeTokens.semantic
        val uriHandler = LocalUriHandler.current
        val bg = MaterialTheme.colorScheme.background
        val scrollState = rememberScrollState()

        Surface(
            color = bg,
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .testTag("tmdb_more_info_card")
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(scrollState)
                        .navigationBarsPadding(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Full-bleed hero backdrop with poster & title header
                    Box(modifier = Modifier.fillMaxWidth()) {
                        if (backdropUrl.isNotBlank()) {
                            AsyncImage(
                                model = backdropUrl,
                                contentDescription = "$title backdrop",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(276.dp)
                            )
                        } else {
                            AnimatedMediaPlaceholderVector(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(230.dp)
                            )
                        }

                        // Multi-stop vertical scrim so title & poster have crisp contrast in Light and Dark modes
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(if (backdropUrl.isNotBlank()) 276.dp else 230.dp)
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            bg.copy(alpha = 0.88f),
                                            bg.copy(alpha = 0.94f),
                                            bg
                                        )
                                    )
                                )
                        )

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .statusBarsPadding()
                                .padding(top = 56.dp, start = 20.dp, end = 20.dp, bottom = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Row(
                                modifier = Modifier.widthIn(max = 820.dp).fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                verticalAlignment = Alignment.Bottom
                            ) {
                                Card(
                                    shape = RoundedCornerShape(16.dp),
                                    elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
                                    modifier = Modifier
                                        .width(120.dp)
                                        .aspectRatio(2f / 3f)
                                ) {
                                    if (posterUrl.isNotBlank()) {
                                        AsyncImage(
                                            model = posterUrl,
                                            contentDescription = "$title poster",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        AnimatedMediaPlaceholderVector(modifier = Modifier.fillMaxSize())
                                    }
                                }

                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                            shape = CircleShape
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Icon(
                                                    imageVector = if (mediaType == "TV Series") Icons.Default.Tv else Icons.Default.Movie,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                                Text(
                                                    text = mediaType,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                                )
                                            }
                                        }
                                        if (full?.certification?.isNotBlank() == true) {
                                            Surface(
                                                color = MaterialTheme.colorScheme.secondaryContainer,
                                                shape = CircleShape
                                            ) {
                                                Text(
                                                    text = full.certification,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                )
                                            }
                                        }
                                        if (full?.status?.isNotBlank() == true) {
                                            Surface(
                                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                                shape = CircleShape
                                            ) {
                                                Text(
                                                    text = full.status,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                )
                                            }
                                        }
                                    }

                                    Text(
                                        text = title,
                                        style = MaterialTheme.typography.headlineSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = MaterialTheme.colorScheme.onBackground
                                    )

                                    if (originalTitle.isNotBlank() && !originalTitle.equals(title, ignoreCase = true)) {
                                        Text(
                                            text = "Original title: $originalTitle",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

                                    val metaSummary = buildList {
                                        if (releaseDate.isNotBlank()) add(releaseDate)
                                        if (runtimeMinutes > 0) add("$runtimeMinutes min")
                                        if (full != null && full.mediaType == "TV Series" && full.numberOfSeasons > 0) {
                                            add("${full.numberOfSeasons} Season${if (full.numberOfSeasons > 1) "s" else ""}")
                                        }
                                    }
                                    if (metaSummary.isNotEmpty()) {
                                        Text(
                                            text = metaSummary.joinToString(" • "),
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Structured Full Details Body
                    Column(
                        modifier = Modifier
                            .widthIn(max = 820.dp)
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        // Ratings & Popularity Bar
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                StatPill(
                                    label = "TMDB Score",
                                    value = if (voteAverage.isFinite() && voteAverage > 0.0) {
                                        "★ ${String.format(Locale.US, "%.1f", voteAverage)} / 10"
                                    } else "Unrated",
                                    accent = semantic.checkingOnContainer
                                )
                                StatPill(
                                    label = "Votes",
                                    value = if (voteCount > 0) NumberFormat.getIntegerInstance(Locale.US).format(voteCount) else "—",
                                    accent = MaterialTheme.colorScheme.primary
                                )
                                StatPill(
                                    label = "Popularity",
                                    value = if (full != null && full.popularity.isFinite() && full.popularity > 0.0) {
                                        String.format(Locale.US, "%.1f", full.popularity)
                                    } else "—",
                                    accent = MaterialTheme.colorScheme.secondary
                                )
                            }
                        }

                        if (fullState is TmdbFullLookupState.Loading && full == null) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                    Text(
                                        text = "Fetching extended TMDB cast, production, keywords & trailers...",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        } else if (fullState is TmdbFullLookupState.Error && full == null) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Could not load extended details: ${fullState.message}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(onClick = { onRetry(currentBase.id, currentBase.mediaType) }) {
                                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Retry")
                                    }
                                }
                            }
                        }

                        if (tagline.isNotBlank()) {
                            Text(
                                text = "\"$tagline\"",
                                style = MaterialTheme.typography.titleSmall,
                                fontStyle = FontStyle.Italic,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        if (genres.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                genres.forEach { genre ->
                                    AssistChip(
                                        onClick = {},
                                        label = { Text(genre) }
                                    )
                                }
                            }
                        }

                        if (overview.isNotBlank()) {
                            InfoSectionCard(title = "Synopsis") {
                                Text(
                                    text = overview,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        // Cast section (rich photo cards when full details are loaded, text fallback while loading)
                        val castUiList = full?.cast.orEmpty()
                        if (castUiList.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "Top Billed Cast (${castUiList.size})",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    contentPadding = PaddingValues(vertical = 2.dp)
                                ) {
                                    itemsIndexed(castUiList, key = { i, c -> "${i}_${c.name}" }) { _, member ->
                                        CastMemberCard(member = member)
                                    }
                                }
                            }
                        } else if (currentBase.cast.isNotEmpty()) {
                            InfoSectionCard(title = "Cast") {
                                Text(
                                    text = currentBase.cast.joinToString(", "),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        // Key Crew & Collection
                        val directorsList = full?.directorsOrCreators?.takeIf { it.isNotEmpty() }
                            ?: currentBase.directorOrCreator.takeIf { it.isNotBlank() }?.let(::listOf).orEmpty()
                        val writers = full?.writers.orEmpty()
                        val producers = full?.producers.orEmpty()
                        val collectionName = full?.collectionName.orEmpty()
                        if (directorsList.isNotEmpty() || writers.isNotEmpty() || producers.isNotEmpty() || collectionName.isNotBlank()) {
                            InfoSectionCard(title = "Creative Team & Collection") {
                                if (directorsList.isNotEmpty()) {
                                    TmdbFactRow(
                                        label = if (mediaType == "TV Series") "Created by" else "Director(s)",
                                        value = directorsList.joinToString(", ")
                                    )
                                }
                                if (writers.isNotEmpty()) {
                                    TmdbFactRow("Writers", writers.joinToString(", "))
                                }
                                if (producers.isNotEmpty()) {
                                    TmdbFactRow("Producers", producers.joinToString(", "))
                                }
                                if (collectionName.isNotBlank()) {
                                    TmdbFactRow("Collection", collectionName)
                                }
                            }
                        }

                        // Seasons summary for TV series
                        if (full != null && full.seasons.isNotEmpty()) {
                            InfoSectionCard(title = "Seasons (${full.seasons.size})") {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    full.seasons.forEach { season ->
                                        SeasonDetailRow(season = season)
                                    }
                                }
                            }
                        }

                        // Videos / Trailers
                        if (full != null && full.videos.isNotEmpty()) {
                            InfoSectionCard(title = "Trailers & Videos (${full.videos.size})") {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    full.videos.forEach { video ->
                                        VideoLinkChip(
                                            video = video,
                                            onClick = {
                                                val watchUrl = when {
                                                    video.site.equals("YouTube", ignoreCase = true) ->
                                                        "https://www.youtube.com/watch?v=${video.key}"
                                                    video.site.equals("Vimeo", ignoreCase = true) ->
                                                        "https://vimeo.com/${video.key}"
                                                    else -> null
                                                }
                                                if (watchUrl != null) {
                                                    runCatching { uriHandler.openUri(watchUrl) }
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        // Production, Financial, Release & Language Facts
                        InfoSectionCard(title = "Release, Production & Technical Facts") {
                            TmdbFactRow("TMDB ID", "#${currentBase.id}", monospace = true)
                            if (full?.imdbId?.isNotBlank() == true) {
                                TmdbFactRow("IMDb ID", full.imdbId, monospace = true)
                            }
                            if (full?.originalLanguage?.isNotBlank() == true) {
                                TmdbFactRow("Original Language", full.originalLanguage)
                            }
                            if (releaseDate.isNotBlank()) {
                                TmdbFactRow(
                                    label = if (mediaType == "TV Series") "First Air Date" else "Release Date",
                                    value = releaseDate
                                )
                            }
                            if (full?.lastAirDate?.isNotBlank() == true) {
                                TmdbFactRow("Last Air Date", full.lastAirDate)
                            }
                            if (mediaType == "TV Series" && full != null) {
                                if (full.numberOfSeasons > 0) {
                                    TmdbFactRow("Total Seasons", full.numberOfSeasons.toString())
                                }
                                if (full.numberOfEpisodes > 0) {
                                    TmdbFactRow("Total Episodes", full.numberOfEpisodes.toString())
                                }
                                TmdbFactRow("In Production", if (full.inProduction) "Yes" else "Ended / Wrapped")
                                if (full.episodeRunTimes.isNotEmpty()) {
                                    TmdbFactRow(
                                        "Episode Runtimes",
                                        full.episodeRunTimes.joinToString(", ") { "${it}m" }
                                    )
                                }
                            } else if (runtimeMinutes > 0) {
                                val h = runtimeMinutes / 60
                                val m = runtimeMinutes % 60
                                TmdbFactRow("Runtime", if (h > 0) "$runtimeMinutes min (${h}h ${m}m)" else "$runtimeMinutes min")
                            }
                            if (full != null && full.budget > 0L) {
                                TmdbFactRow("Budget", NumberFormat.getCurrencyInstance(Locale.US).format(full.budget))
                            }
                            if (full != null && full.revenue > 0L) {
                                TmdbFactRow("Box Office Revenue", NumberFormat.getCurrencyInstance(Locale.US).format(full.revenue))
                            }
                            if (full?.spokenLanguages?.isNotEmpty() == true) {
                                TmdbFactRow("Spoken Languages", full.spokenLanguages.joinToString(", "))
                            }
                            if (full?.originCountries?.isNotEmpty() == true) {
                                TmdbFactRow("Origin Country", full.originCountries.joinToString(", "))
                            }
                            if (full?.productionCountries?.isNotEmpty() == true) {
                                TmdbFactRow("Production Countries", full.productionCountries.joinToString(", "))
                            }
                            if (full?.networks?.isNotEmpty() == true) {
                                TmdbFactRow("Networks", full.networks.joinToString(", ") { it.name })
                            }
                            if (full?.productionCompanies?.isNotEmpty() == true) {
                                TmdbFactRow(
                                    "Production Companies",
                                    full.productionCompanies.joinToString(", ") {
                                        if (it.originCountry.isNotBlank()) "${it.name} (${it.originCountry})" else it.name
                                    }
                                )
                            }
                        }

                        if (full?.keywords?.isNotEmpty() == true) {
                            InfoSectionCard(title = "Keywords & Themes (${full.keywords.size})") {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    full.keywords.forEach { kw ->
                                        SuggestionChip(
                                            onClick = {},
                                            label = { Text(kw, style = MaterialTheme.typography.labelSmall) }
                                        )
                                    }
                                }
                            }
                        }

                        // External Links (TMDB, IMDb, Homepage) + Explicit Bottom Close Button
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val slug = if (mediaType == "TV Series") "tv" else "movie"
                                    runCatching { uriHandler.openUri("https://www.themoviedb.org/$slug/${currentBase.id}") }
                                }
                            ) {
                                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Open on TMDB")
                            }
                            if (full?.imdbId?.isNotBlank() == true) {
                                OutlinedButton(
                                    onClick = {
                                        runCatching { uriHandler.openUri("https://www.imdb.com/title/${full.imdbId}") }
                                    }
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("IMDb")
                                }
                            }
                            if (full?.homepage?.isNotBlank() == true) {
                                OutlinedButton(
                                    onClick = { runCatching { uriHandler.openUri(full.homepage) } }
                                ) {
                                    Icon(Icons.Default.Public, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Official Site")
                                }
                            }
                        }

                        FilledTonalButton(
                            onClick = onClose,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("tmdb_more_info_bottom_close_btn")
                        ) {
                            Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Close Full Info Card")
                        }

                        Spacer(modifier = Modifier.height(18.dp))
                    }
                }

                // Floating top-right close bar always reachable regardless of scroll position
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f),
                        shape = CircleShape,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    ) {
                        Text(
                            text = "TMDB Full Details",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }
                    FilledTonalIconButton(
                        onClick = onClose,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
                            contentColor = MaterialTheme.colorScheme.onSurface
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("tmdb_more_info_close_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close TMDB full info card"
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TmdbFullDetailsWindow(
    media: TmdbMediaUi?,
    onClose: () -> Unit,
    modifier: Modifier,
    content: @Composable (TmdbMediaUi) -> Unit
) {
    val transition = updateTransition(media, label = "TMDB full details")
    val displayedMedia = media ?: transition.currentState ?: return
    Dialog(
        onDismissRequest = { if (media != null) onClose() },
        properties = DialogProperties(
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        transition.AnimatedVisibility(
            visible = { it != null },
            enter = fadeIn(tween(180, easing = CardEase)) +
                slideInVertically(tween(240, easing = CardEase)) { it / 8 } +
                scaleIn(initialScale = 0.97f, animationSpec = tween(220, easing = CardEase)),
            exit = fadeOut(tween(150, easing = CardEase)) +
                slideOutVertically(tween(190, easing = CardEase)) { it / 10 } +
                scaleOut(targetScale = 0.97f, animationSpec = tween(180, easing = CardEase)),
            modifier = modifier.fillMaxSize()
        ) {
            content(displayedMedia)
        }
    }
}

@Composable
private fun StatPill(
    label: String,
    value: String,
    accent: Color
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MonoTelemetryStyle,
            fontWeight = FontWeight.Bold,
            color = accent
        )
    }
}

@Composable
private fun InfoSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            content()
        }
    }
}

@Composable
private fun TmdbFactRow(
    label: String,
    value: String,
    monospace: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.42f)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            style = if (monospace) MonoTelemetryStyle else MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(0.58f)
        )
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f))
}

@Composable
private fun CastMemberCard(member: TmdbCastUi) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
        modifier = Modifier.width(108.dp)
    ) {
        Column {
            if (member.profileUrl.isNotBlank()) {
                AsyncImage(
                    model = member.profileUrl,
                    contentDescription = member.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(126.dp)
                )
            } else {
                AnimatedMediaPlaceholderVector(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(126.dp)
                )
            }
            Column(
                modifier = Modifier.padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = member.name,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (member.character.isNotBlank()) {
                    Text(
                        text = member.character,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun SeasonDetailRow(season: TmdbSeasonFullUi) {
    var expanded by remember(season.seasonNumber) { mutableStateOf(false) }
    val semantic = DropletThemeTokens.semantic
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
            .clickable(enabled = season.overview.isNotBlank()) { expanded = !expanded }
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .width(56.dp)
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(10.dp))
            ) {
                if (season.posterUrl.isNotBlank()) {
                    AsyncImage(
                        model = season.posterUrl,
                        contentDescription = season.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    AnimatedMediaPlaceholderVector(modifier = Modifier.fillMaxSize())
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = season.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                val bits = buildList {
                    add("${season.episodeCount} eps")
                    if (season.airDate.isNotBlank()) add(season.airDate)
                    if (season.voteAverage.isFinite() && season.voteAverage > 0.0) {
                        add("★ ${String.format(Locale.US, "%.1f", season.voteAverage)}")
                    }
                }
                Text(
                    text = bits.joinToString(" • "),
                    style = MonoTelemetryStyle,
                    color = semantic.checkingOnContainer
                )
                if (season.overview.isNotBlank()) {
                    Text(
                        text = season.overview,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = if (expanded) Int.MAX_VALUE else 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun VideoLinkChip(
    video: TmdbVideoUi,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Default.PlayArrow,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(16.dp)
            )
            Column {
                Text(
                    text = video.name,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${video.type} • ${video.site}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
        }
    }
}
