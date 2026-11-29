package com.eclipsevault.droplet

import android.app.Application
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.eclipsevault.droplet.core.tmdb.TmdbEpisodeUi
import com.eclipsevault.droplet.core.tmdb.TmdbFullLookupState
import com.eclipsevault.droplet.core.tmdb.TmdbMediaFullDetails
import com.eclipsevault.droplet.core.tmdb.TmdbMediaUi
import com.eclipsevault.droplet.core.tmdb.TmdbSeasonSummary
import com.eclipsevault.droplet.core.tmdb.DiscoverPage
import com.eclipsevault.droplet.core.tmdb.DiscoverTitle
import com.eclipsevault.droplet.data.db.DropletDatabase
import com.eclipsevault.droplet.data.db.TmdbCacheEntity
import com.eclipsevault.droplet.data.repository.TorrentRepository
import com.eclipsevault.droplet.ui.components.TmdbMoreInfoFullscreenCard
import com.eclipsevault.droplet.ui.screens.DiscoverScreen
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class TorrentTmdbCacheTest {
    @get:Rule val compose = createComposeRule()

    private val episode = TmdbEpisodeUi(100, 2, 1, "First episode", "", "", "", 40, 8.0)
    private val series = TmdbMediaUi(
        id = 100, mediaType = "TV Series", title = "Sample series", tagline = "", overview = "",
        posterUrl = "", backdropUrl = "", releaseDate = "2021", runtimeMinutes = 40,
        voteAverage = 8.0, voteCount = 4, genres = listOf("Drama"), cast = emptyList(),
        directorOrCreator = "", queryUsed = "Sample series", detectedSeason = 2,
        detectedEpisode = 1, seasons = listOf(TmdbSeasonSummary(2, "Second season", 10)),
        initialEpisodes = listOf(episode)
    )
    private val full = TmdbMediaFullDetails(
        id = series.id, mediaType = series.mediaType, title = series.title,
        originalTitle = series.title, originalLanguage = "en", tagline = "", overview = "Saved overview",
        status = "", certification = "", posterUrl = "", backdropUrl = "", releaseDate = "2021",
        lastAirDate = "", runtimeMinutes = 40, episodeRunTimes = listOf(40),
        voteAverage = 8.0, voteCount = 4, popularity = 0.0, budget = 0, revenue = 0,
        numberOfSeasons = 2, numberOfEpisodes = 20, inProduction = false, collectionName = "",
        homepage = "", imdbId = "", genres = listOf("Drama"), keywords = emptyList(),
        spokenLanguages = emptyList(), originCountries = emptyList(), productionCountries = emptyList(),
        productionCompanies = emptyList(), networks = emptyList(), directorsOrCreators = emptyList(),
        writers = emptyList(), producers = emptyList(), cast = emptyList(), seasons = emptyList(), videos = emptyList()
    )

    @Test fun torrentMatchAndSeasonSurviveClosingTheDatabase() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "torrent-tmdb-cache-test.db"
        context.deleteDatabase(name)
        try {
            fun open() = Room.databaseBuilder(context, DropletDatabase::class.java, name).build()
            val first = open()
            try {
                first.tmdbCacheDao().upsert(
                    TmdbCacheEntity(
                        infoHash = "legacy", tmdbId = series.id, mediaType = series.mediaType,
                        title = series.title, tagline = "", overview = "", posterUrl = "", backdropUrl = "",
                        releaseDate = "2021", runtimeMinutes = 40, voteAverage = 8.0, voteCount = 4,
                        genresCsv = "Drama", castCsv = "", director = "", queryUsed = series.queryUsed,
                        fetchedAtMillis = 1L
                    )
                )
                val repository = TorrentRepository(first)
                assertTrue(repository.getCachedTmdb("legacy")!!.needsSeriesDetails)
                repository.cacheTmdb("legacy", series)
                repository.cacheTmdbSeason(series.id, 3, listOf(episode.copy(seasonNumber = 3)))
                repository.cacheFullTmdb(series.id, series.mediaType, full)
            } finally {
                first.close()
            }
            val reopened = open()
            try {
                val repository = TorrentRepository(reopened)
                val match = repository.getCachedTmdb("legacy")!!
                assertEquals(series, match.media)
                assertFalse(match.needsSeriesDetails)
                assertEquals(listOf(episode.copy(seasonNumber = 3)), repository.getCachedTmdbSeason(series.id, 3))
                assertEquals(full, repository.getCachedFullTmdb(series.id, "tv"))
            } finally {
                reopened.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
        Unit
    }

    @Test fun systemBackClosesFullDetailsBeforeItCanLeaveTorrent() {
        val media = mutableStateOf<TmdbMediaUi?>(null)
        var torrentBackCount = 0
        compose.setContent {
            MaterialTheme {
                BackHandler { torrentBackCount++ }
                Text("Torrent details")
                TmdbMoreInfoFullscreenCard(media.value, TmdbFullLookupState.Idle, { _, _ -> }, { media.value = null })
            }
        }
        compose.runOnIdle { media.value = series }
        compose.onNodeWithTag("tmdb_more_info_card").assertIsDisplayed()
        compose.runOnIdle { ShadowDialog.getLatestDialog().onBackPressed() }
        compose.onNodeWithTag("tmdb_more_info_card").assertDoesNotExist()
        compose.onNodeWithText("Torrent details").assertIsDisplayed()
        compose.runOnIdle { assertEquals(0, torrentBackCount) }
    }

    @Test fun pullingDownRefreshesDiscoverAndReloadsTheSavedFeed() {
        var refreshes = 0
        val first = DiscoverTitle(1, "movie", "Saved", backdrop = "sample")
        val updated = first.copy(id = 2, title = "Refreshed")
        compose.setContent {
            MaterialTheme {
                DiscoverScreen(
                    credentialRevision = 1,
                    shelves = emptyList(),
                    watchlist = emptyList(),
                    load = { _, _, _ -> DiscoverPage(listOf(if (refreshes == 0) first else updated)) },
                    refresh = { refreshes++ },
                    onOpenTitle = {},
                    onOpenShelf = { _, _ -> },
                    onSearch = {}
                )
            }
        }
        compose.onNodeWithText("Saved").assertIsDisplayed()
        compose.onNodeWithTag("discover_feed").performTouchInput { swipeDown() }
        compose.onNodeWithText("Refreshed").assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, refreshes) }
    }
}
