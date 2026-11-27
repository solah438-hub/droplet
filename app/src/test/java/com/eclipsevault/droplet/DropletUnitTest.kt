package com.eclipsevault.droplet

import com.eclipsevault.droplet.core.AppIdentity
import com.eclipsevault.droplet.core.Formatters
import com.eclipsevault.droplet.core.backup.BackupManager
import com.eclipsevault.droplet.core.qr.QrCodeCodec
import com.eclipsevault.droplet.core.rss.RssManager
import com.eclipsevault.droplet.core.search.TorrentSearchClient
import com.eclipsevault.droplet.core.tmdb.ParsedMediaKind
import com.eclipsevault.droplet.core.tmdb.TmdbClient
import com.eclipsevault.droplet.core.tmdb.TorrentMediaParser
import com.eclipsevault.droplet.core.torrent.TorrentFilter
import com.eclipsevault.droplet.data.db.BannedPeerEntity
import com.eclipsevault.droplet.data.db.CategoryEntity
import com.eclipsevault.droplet.data.db.RssFeedEntity
import com.eclipsevault.droplet.data.settings.DropletSettings
import com.eclipsevault.droplet.data.settings.TorrentDetailMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DropletUnitTest {
    @Test
    fun formatters_renderExpectedUnits() {
        assertEquals("0 B", Formatters.formatBytes(0L))
        assertEquals("512 B", Formatters.formatBytes(512L))
        assertEquals("1.00 KiB", Formatters.formatBytes(1024L))
        assertEquals("1.00 MiB", Formatters.formatBytes(1024L * 1024L))
        assertEquals("1.00 MiB/s", Formatters.formatSpeed(1024L * 1024L))
        assertEquals("0 B/s", Formatters.formatSpeed(-5L))
        assertEquals("∞", Formatters.formatEta(-1L))
        assertEquals("Done", Formatters.formatEta(0L))
        assertEquals("1m 30s", Formatters.formatEta(90L))
        assertEquals("1h 1m", Formatters.formatEta(3665L))
    }

    @Test
    fun formatters_normalizeMagnetAndHashes() {
        val hex40 = "0123456789abcdef0123456789abcdef01234567"
        assertEquals("magnet:?xt=urn:btih:$hex40", Formatters.normalizeMagnetOrHash(hex40))

        val base32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
        assertEquals("magnet:?xt=urn:btih:$base32", Formatters.normalizeMagnetOrHash(base32))

        val magnet = "magnet:?xt=urn:btih:$hex40&dn=Ubuntu"
        assertEquals(magnet, Formatters.normalizeMagnetOrHash("  $magnet  "))

        assertNull(Formatters.normalizeMagnetOrHash("invalid-link"))
        assertNull(Formatters.normalizeMagnetOrHash(""))
    }

    @Test
    fun appIdentity_matchesUniversalAndProjectStandards() {
        assertEquals("Droplet", AppIdentity.APP_NAME)
        assertEquals("Ahmed Solah", AppIdentity.CREATOR_NAME)
        val current = AppIdentity.releaseHistory.single { it.isCurrent }
        assertEquals(current.codename, AppIdentity.VERSION_CODENAME)
        assertEquals(current.versionName, AppIdentity.VERSION_NAME)
        assertEquals(current.versionCode, AppIdentity.VERSION_CODE)
        assertEquals("com.eclipsevault.droplet", AppIdentity.PACKAGE_NAME)
        assertTrue(AppIdentity.releaseHistory.size >= 9)
        assertTrue(AppIdentity.releaseHistory.first().isCurrent)
        assertEquals(1, AppIdentity.releaseHistory.count { it.isCurrent })
        assertEquals("1.0.0", AppIdentity.releaseHistory.last().versionName)
        val distinctCodenames = AppIdentity.releaseHistory.map { it.codename }.distinct()
        assertEquals(AppIdentity.releaseHistory.size, distinctCodenames.size)
    }

    @Test
    fun defaultSettings_areSafeAndComplete() {
        val defaults = DropletSettings()
        assertTrue(defaults.enableDht)
        assertTrue(defaults.enablePex)
        assertTrue(defaults.enableLsd)
        assertTrue(defaults.enableWebTorrentDiscovery)
        assertFalse(defaults.wifiOnly)
        assertFalse(defaults.detailModeOnboarded)
        assertEquals("", defaults.tmdbApiKey)
        assertEquals(0, defaults.maxDownloadSpeedKiB)
        assertEquals(0, defaults.maxUploadSpeedKiB)
        assertEquals("", defaults.customAppPackage)
        assertEquals(TorrentDetailMode.MEDIA, defaults.detailMode)
        assertEquals(2, TorrentDetailMode.entries.size)
        assertTrue(TorrentFilter.entries.isNotEmpty())
    }

    @Test
    fun tmdbParser_extractsCleanTitleAndYearFromReleaseNames() {
        val (title1, year1) = TmdbClient.parseMediaQueryFromTorrentName("Dune.Part.Two.2024.1080p.WEB-DL.x264-GROUP.mkv")
        assertEquals("Dune Part Two", title1)
        assertEquals(2024, year1)

        val (title2, year2) = TmdbClient.parseMediaQueryFromTorrentName("[Subs] Severance S02E01 2160p HDR")
        assertEquals("Severance", title2)
        assertNull(year2)

        val (title3, year3) = TmdbClient.parseMediaQueryFromTorrentName("The_Matrix_(1999)_BluRay_1080p")
        assertEquals("The Matrix", title3)
        assertEquals(1999, year3)
    }

    @Test
    fun worldwideParser_handlesYearTitlesAnimeInternationalAndPacks() {
        val bladeRunner = TorrentMediaParser.parse("Blade.Runner.2049.2017.2160p.UHD.BluRay.x265-TERMiNAL")
        assertEquals("Blade Runner 2049", bladeRunner.cleanTitle)
        assertEquals(2017, bladeRunner.year)
        assertEquals(ParsedMediaKind.MOVIE, bladeRunner.mediaHint)

        val movie1917 = TorrentMediaParser.parse("1917.2019.1080p.BluRay.DDP5.1.x264")
        assertEquals("1917", movie1917.cleanTitle)
        assertEquals(2019, movie1917.year)
        assertEquals(ParsedMediaKind.MOVIE, movie1917.mediaHint)

        val anime = TorrentMediaParser.parse("[SubsPlease] Frieren - 14 (1080p) [ABC123].mkv")
        assertEquals("Frieren", anime.cleanTitle)
        assertEquals(ParsedMediaKind.SERIES, anime.mediaHint)
        assertEquals(1, anime.seasonNumber)
        assertEquals(14, anime.episodeNumber)

        val multiEp = TorrentMediaParser.parse("www.Site.to - Dark.Matter.2024.S01E01-E02.1080p.ATVP.WEB-DL")
        assertEquals("Dark Matter", multiEp.cleanTitle)
        assertEquals(2024, multiEp.year)
        assertEquals(ParsedMediaKind.SERIES, multiEp.mediaHint)
        assertEquals(1, multiEp.seasonNumber)
        assertEquals(1, multiEp.episodeNumber)
        assertEquals(2, multiEp.endEpisodeNumber)

        val seasonPack = TorrentMediaParser.parse(
            "Breaking.Bad.Season.3.Complete.1080p.BluRay",
            filePaths = listOf(
                "Breaking.Bad.S03/Breaking.Bad.3x05.Mas.mkv",
                "Breaking.Bad.S03/Sample/sample.mkv"
            )
        )
        assertEquals("Breaking Bad", seasonPack.cleanTitle)
        assertEquals(ParsedMediaKind.SERIES, seasonPack.mediaHint)
        assertEquals(3, seasonPack.seasonNumber)
        assertTrue(seasonPack.isSeasonPack)

        val intl = TorrentMediaParser.parse("La Casa de Papel Temporada 2 Capitulo 4 1080p")
        assertEquals("La Casa de Papel", intl.cleanTitle)
        assertEquals(ParsedMediaKind.SERIES, intl.mediaHint)
        assertEquals(2, intl.seasonNumber)
        assertEquals(4, intl.episodeNumber)

        val epFromFile = TorrentMediaParser.parseEpisodeFromFilePath("Show/Season 4/Episode 09 - Finale.mkv")
        assertEquals(4, epFromFile?.seasonNumber)
        assertEquals(9, epFromFile?.episodeNumber)
        assertNull(TorrentMediaParser.parseEpisodeFromFilePath("Show/Sample/sample-s01e01.mkv"))
    }

    @Test
    fun tmdbClient_customApiKeyOverridesBuildConfig() {
        val client = TmdbClient()
        client.setCustomApiKey("  custom_key_12345  ")
        assertTrue(client.isConfigured())
        assertEquals("custom_key_12345", client.effectiveApiKey())
    }

    @Test
    fun formatters_sanitizeNaNAndOutOfRangeTelemetryFloats() {
        assertEquals(0f, Formatters.safeUnitFloat(Float.NaN), 0.0001f)
        assertEquals(0f, Formatters.safeUnitFloat(Float.POSITIVE_INFINITY), 0.0001f)
        assertEquals(0f, Formatters.safeUnitFloat(-0.5f), 0.0001f)
        assertEquals(1f, Formatters.safeUnitFloat(1.4f), 0.0001f)
        assertEquals(0.42f, Formatters.safeUnitFloat(0.42f), 0.0001f)

        assertEquals(0f, Formatters.safeNonNegFloat(Float.NaN), 0.0001f)
        assertEquals(0f, Formatters.safeNonNegFloat(Float.NEGATIVE_INFINITY), 0.0001f)
        assertEquals(0f, Formatters.safeNonNegFloat(-3.2f), 0.0001f)
        assertEquals(2.75f, Formatters.safeNonNegFloat(2.75f), 0.0001f)
    }

    @Test
    fun sessionStatsUi_supportsSafeErrorFallbackState() {
        val initial = com.eclipsevault.droplet.core.torrent.SessionStatsUi()
        assertFalse(initial.isRunning)
        assertNull(initial.engineError)

        val failed = com.eclipsevault.droplet.core.torrent.SessionStatsUi(
            isRunning = false,
            engineError = "Torrent engine unavailable"
        )
        assertFalse(failed.isRunning)
        assertEquals("Torrent engine unavailable", failed.engineError)
    }

    @Test
    fun parser_handlesCurlyBracesAndSquareBracketTagsSafely() {
        val parsed = TorrentMediaParser.parse("{Fansub} [1080p] Spirited.Away.2001.BluRay.x264")
        assertEquals("Spirited Away", parsed.cleanTitle)
        assertEquals(2001, parsed.year)
        assertEquals(ParsedMediaKind.MOVIE, parsed.mediaHint)
    }

    @Test
    fun torrentService_notificationActionsAreDistinctAndScoped() {
        val actions = listOf(
            com.eclipsevault.droplet.service.TorrentService.ACTION_PAUSE_ALL,
            com.eclipsevault.droplet.service.TorrentService.ACTION_RESUME_ALL,
            com.eclipsevault.droplet.service.TorrentService.ACTION_SHUTDOWN
        )
        assertEquals(3, actions.distinct().size)
        assertTrue(actions.all { it.startsWith("com.eclipsevault.droplet.") })
    }

    @Test
    fun sessionStatsUi_tracksPausedCountAccurately() {
        val pausedStats = com.eclipsevault.droplet.core.torrent.SessionStatsUi(
            isRunning = true,
            activeCount = 0,
            downloadingCount = 0,
            pausedCount = 2
        )
        assertEquals(2, pausedStats.pausedCount)
        assertEquals(0, pausedStats.activeCount)
    }

    @Test
    fun parsedTorrentFilePreview_supportsStagedMagnetMetadataSelection() {
        val torrentPreview = com.eclipsevault.droplet.core.torrent.ParsedTorrentFilePreview(
            name = "Sample Release",
            infoHash = "0123456789abcdef0123456789abcdef01234567",
            totalSizeBytes = 1024L,
            comment = "",
            creator = "libtorrent4j",
            pieceSizeBytes = 16384,
            files = listOf(
                com.eclipsevault.droplet.core.torrent.TorrentFileItem(
                    index = 0,
                    name = "movie.mkv",
                    path = "Sample/movie.mkv",
                    sizeBytes = 1024L,
                    downloadedBytes = 0L,
                    priority = com.eclipsevault.droplet.core.torrent.FilePriorityLevel.NORMAL
                )
            ),
            rawBytes = ByteArray(0),
            isStagedMagnet = true,
            magnetUri = "magnet:?xt=urn:btih:0123456789abcdef0123456789abcdef01234567"
        )
        assertTrue(torrentPreview.isStagedMagnet)
        assertTrue(torrentPreview.magnetUri.startsWith("magnet:?xt=urn:btih:"))
        assertEquals(1, torrentPreview.files.size)
        assertEquals("Sample/movie.mkv", torrentPreview.files.first().path)
    }

    @Test
    fun tmdbFullDetails_retainsExtendedCastCompaniesAndSeasons() {
        val details = com.eclipsevault.droplet.core.tmdb.TmdbMediaFullDetails(
            id = 42,
            mediaType = "TV Series",
            title = "Severance",
            originalTitle = "Severance",
            originalLanguage = "EN",
            tagline = "We are all one.",
            overview = "Mark leads a team of office workers.",
            status = "Returning Series",
            certification = "TV-MA",
            posterUrl = "",
            backdropUrl = "",
            releaseDate = "2022-02-18",
            lastAirDate = "2025-03-20",
            runtimeMinutes = 50,
            episodeRunTimes = listOf(45, 55),
            voteAverage = 8.4,
            voteCount = 2100,
            popularity = 95.3,
            budget = 0L,
            revenue = 0L,
            numberOfSeasons = 2,
            numberOfEpisodes = 19,
            inProduction = true,
            collectionName = "",
            homepage = "https://tv.apple.com",
            imdbId = "tt11280740",
            genres = listOf("Drama", "Mystery"),
            keywords = listOf("workplace", "memory"),
            spokenLanguages = listOf("English"),
            originCountries = listOf("US"),
            productionCountries = listOf("United States of America"),
            productionCompanies = listOf(
                com.eclipsevault.droplet.core.tmdb.TmdbCompanyUi("Red Hour", "US", "")
            ),
            networks = listOf(
                com.eclipsevault.droplet.core.tmdb.TmdbCompanyUi("Apple TV+", "US", "")
            ),
            directorsOrCreators = listOf("Dan Erickson"),
            writers = listOf("Dan Erickson"),
            producers = listOf("Ben Stiller"),
            cast = listOf(
                com.eclipsevault.droplet.core.tmdb.TmdbCastUi("Adam Scott", "Mark Scout", "")
            ),
            seasons = listOf(
                com.eclipsevault.droplet.core.tmdb.TmdbSeasonFullUi(1, "Season 1", "2022-02-18", 9, "", "", 8.3)
            ),
            videos = listOf(
                com.eclipsevault.droplet.core.tmdb.TmdbVideoUi("Official Trailer", "YouTube", "Trailer", "abc123", true)
            )
        )
        val state = com.eclipsevault.droplet.core.tmdb.TmdbFullLookupState.Loaded(details)
        assertEquals("tt11280740", state.details.imdbId)
        assertEquals("TV-MA", state.details.certification)
        assertEquals("Mark Scout", state.details.cast.first().character)
        assertEquals("Apple TV+", state.details.networks.first().name)
        assertEquals(2, state.details.numberOfSeasons)
    }

    @Test
    fun qrCodeCodec_roundTripsMagnetUriThroughGrayscaleMatrix() {
        val magnet = "magnet:?xt=urn:btih:0123456789abcdef0123456789abcdef01234567&dn=Ubuntu+ISO"
        val matrix = QrCodeCodec.encode(magnet)
        val quiet = 4
        val scale = 8
        val imgDim = (matrix.size + quiet * 2) * scale
        val luma = ByteArray(imgDim * imgDim) { 255.toByte() }
        for (my in 0 until matrix.size) {
            for (mx in 0 until matrix.size) {
                if (matrix.get(mx, my)) {
                    val startX = (mx + quiet) * scale
                    val startY = (my + quiet) * scale
                    for (dy in 0 until scale) {
                        val rowOffset = (startY + dy) * imgDim
                        for (dx in 0 until scale) {
                            luma[rowOffset + startX + dx] = 0
                        }
                    }
                }
            }
        }
        val decoded = QrCodeCodec.decodeFromGrayscale(luma, imgDim, imgDim)
        assertEquals(magnet, decoded)
    }

    @Test
    fun rssManager_parsesRssAndFiltersRegexRules() {
        val manager = RssManager()
        val xml = """
            <rss version="2.0">
              <channel>
                <title>Release Feed</title>
                <item>
                  <title>Linux.Distro.2026.1080p.ISO</title>
                  <link>https://example.org/distro.torrent</link>
                  <enclosure url="magnet:?xt=urn:btih:0123456789abcdef0123456789abcdef01234567" type="application/x-bittorrent" />
                </item>
              </channel>
            </rss>
        """.trimIndent()
        val parsed = manager.parseFeedXml(feedId = 7L, xml = xml)
        assertEquals("Release Feed", parsed.feedTitle)
        assertEquals(1, parsed.articles.size)
        assertTrue(parsed.articles.first().torrentOrMagnetUrl.startsWith("magnet:?xt=urn:btih:"))

        assertTrue(manager.matchesFilters("Linux.Distro.1080p.x265", "1080p", "CAM|TS"))
        assertFalse(manager.matchesFilters("Sample.CAM.x264", "1080p|x264", "CAM|TS"))
        assertFalse(manager.matchesFilters("Linux.Distro.720p", "1080p", ""))
    }

    @Test
    fun torrentSearchClient_parsesTorznabXmlAttributes() {
        val client = TorrentSearchClient()
        val xml = """
            <rss version="2.0" xmlns:torznab="http://torznab.com/schemas/2015/feed">
              <channel>
                <item>
                  <title>Debian 12 Netinst</title>
                  <enclosure url="https://tracker.test/debian.torrent" length="629145600" type="application/x-bittorrent" />
                  <torznab:attr name="seeders" value="42" />
                  <torznab:attr name="peers" value="50" />
                  <torznab:attr name="magneturl" value="magnet:?xt=urn:btih:abcdef0123456789abcdef0123456789abcdef01" />
                </item>
              </channel>
            </rss>
        """.trimIndent()
        val results = client.parseTorznabXml(xml)
        assertEquals(1, results.size)
        val first = results.first()
        assertEquals("Debian 12 Netinst", first.title)
        assertTrue(first.isMagnet)
        assertEquals(629145600L, first.sizeBytes)
        assertEquals(42, first.seeders)
        assertEquals(8, first.leechers)
    }

    @Test
    fun backupManager_roundTripsJsonSnapshotCleanly() {
        val jsonStr = BackupManager.exportToJson(
            settings = DropletSettings(
                watchFolderEnabled = true,
                watchFolderIntervalMinutes = 30,
                seedRatioLimit = 2.5f,
                meteredLimitMiB = 1_024
            ),
            categories = listOf(CategoryEntity("Linux", "#2F80ED", "/storage/emulated/0/Download/Linux")),
            torrents = emptyList(),
            episodeMappings = emptyList(),
            rssFeeds = listOf(
                RssFeedEntity(id = 1L, title = "Open Feed", url = "https://example.org/rss.xml", autoDownload = true)
            ),
            bannedPeers = listOf(BannedPeerEntity("198.51.100.12", "Fake blocks")),
            torrentBytesProvider = { null }
        )
        val parsed = BackupManager.parseBackupJson(jsonStr).getOrThrow()
        assertTrue(parsed.settings.watchFolderEnabled)
        assertEquals(30, parsed.settings.watchFolderIntervalMinutes)
        assertEquals(2.5f, parsed.settings.seedRatioLimit, 0.001f)
        assertEquals(1_024, parsed.settings.meteredLimitMiB)
        assertEquals("Linux", parsed.categories.single().name)
        assertEquals("Open Feed", parsed.rssFeeds.single().title)
        assertEquals("198.51.100.12", parsed.bannedPeers.single().ip)
    }
}
