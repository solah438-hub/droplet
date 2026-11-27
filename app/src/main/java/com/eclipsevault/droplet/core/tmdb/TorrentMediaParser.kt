package com.eclipsevault.droplet.core.tmdb

enum class ParsedMediaKind {
    MOVIE,
    SERIES,
    UNKNOWN
}

data class ParsedTorrentMedia(
    val cleanTitle: String,
    val year: Int? = null,
    val mediaHint: ParsedMediaKind = ParsedMediaKind.UNKNOWN,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val endEpisodeNumber: Int? = null,
    val isSeasonPack: Boolean = false
)

data class ParsedEpisodeInfo(
    val seasonNumber: Int,
    val episodeNumber: Int,
    val endEpisodeNumber: Int? = null,
    val sourceLabel: String = ""
)

/**
 * Worldwide BitTorrent release name parser supporting Scene, P2P, Anime fansubs,
 * multi-language tags, season packs, dated episodes, and nested episode file paths.
 */
object TorrentMediaParser {

    private val VIDEO_EXTENSIONS = setOf(
        "mkv", "mp4", "avi", "mov", "m4v", "wmv", "ts", "m2ts", "webm", "flv", "mpg", "mpeg", "vob", "ogm"
    )

    private val MEDIA_EXT_REGEX = Regex(
        "\\.(mkv|mp4|avi|mov|m4v|wmv|ts|m2ts|iso|webm|flv|mpg|mpeg|srt|ass|ssa|sub|idx|nfo|txt)$",
        RegexOption.IGNORE_CASE
    )

    // Bracketed fansub/site prefixes at the start e.g. [SubsPlease], [YTS.MX], (www.site.com), 【Anime】
    private val LEADING_BRACKET_PREFIX_REGEX = Regex(
        "^\\s*(?:\\[[^\\]]+\\]|\\((?:www\\.[^)]+|[^)]*(?:\\.[a-z]{2,4}|rip|raws|subs|hevc|1080|720|2160)[^)]*)\\)|【[^】]+】|\\{[^}]+\\})\\s*",
        RegexOption.IGNORE_CASE
    )

    private val LEADING_DOMAIN_PREFIX_REGEX = Regex(
        "^\\s*(?:www\\.)?[a-z0-9-]+\\.(?:com|net|org|to|me|tv|cc|io|mx|ws|club)\\s*[-–—:|]+\\s*",
        RegexOption.IGNORE_CASE
    )

    // Standard SxxEyy, Sxx.Eyy, Sxx Eyy, Sxx-Eyy, multi-episode S01E01E02 or S01E01-E03
    private val SXX_EXX_REGEX = Regex(
        "(?:^|[\\s._\\[(-])S(\\d{1,2})[\\s._-]*E(\\d{1,3})(?:[\\s._-]*(?:E|-)E?(\\d{1,3}))?(?=$|[\\s._\\])-])",
        RegexOption.IGNORE_CASE
    )

    // 1x02 / 01x02 / 1x02-03
    private val CROSS_EP_REGEX = Regex(
        "(?:^|[\\s._\\[(-])(\\d{1,2})x(\\d{1,3})(?:-(\\d{1,3}))?(?=$|[\\s._\\])-])",
        RegexOption.IGNORE_CASE
    )

    // Season 1 Episode 2 / Saison 1 Ep 2 / Temporada 1 Capitulo 2 / Staffel / Stagione
    private val WORD_SEASON_EP_REGEX = Regex(
        "(?:^|[\\s._\\[(-])(?:Season|Saison|Temporada|Stagione|Staffel|Series)\\s*(\\d{1,2})(?:[\\s._-]*(?:[EÉ]pisod[eo]|Cap(?:[ií]tulo|itolo)?\\.?|Ep\\.?|Folge|E)\\s*(\\d{1,3}))?(?=$|[\\s._\\])-])",
        RegexOption.IGNORE_CASE
    )

    // Season range packs: S01-S05, Season 1-4, Complete Series
    private val SEASON_PACK_REGEX = Regex(
        "(?:^|[\\s._\\[(-])(?:S(\\d{1,2})(?:\\s*-\\s*S?(\\d{1,2}))?|Complete\\s+(?:Series|Season)|All\\s+Seasons|Full\\s+Series)(?=$|[\\s._\\])-])",
        RegexOption.IGNORE_CASE
    )

    // Standalone episode markers: Ep 05, E05, Episode 12, Episodio 3, Capitulo 4
    private val STANDALONE_EP_REGEX = Regex(
        "(?:^|[\\s._\\[(-])(?:(?:[EÉ]pisode|[EÉ]pisodio|Episodio|Cap(?:[ií]tulo|itolo)?\\.?|Ep\\.?|Folge)[\\s._-]*|E)(\\d{1,3})(?=$|[\\s._\\])-])",
        RegexOption.IGNORE_CASE
    )

    // Anime fansub dashed numbering: "Show Name - 05 [1080p]" or "Show Name - 12v2 (720p)"
    private val ANIME_DASH_EP_REGEX = Regex(
        "\\s+-\\s+(\\d{1,3})(?:v\\d)?(?=\\s*(?:\\[|\\(|$|(?:2160|1080|720|480)p))",
        RegexOption.IGNORE_CASE
    )

    // Daily/dated episodes e.g. 2024.05.14 or 2024-05-14
    private val DATED_EP_REGEX = Regex(
        "(?:^|[\\s._-])(19\\d{2}|20\\d{2})[._-](0[1-9]|1[0-2])[._-](0[1-9]|[12]\\d|3[01])(?=$|[\\s._-])"
    )

    private val YEAR_TOKEN_REGEX = Regex("\\b(19\\d{2}|20[0-3]\\d)\\b")

    private val ANY_BRACKETED_TAG_REGEX = Regex(
        "\\[(?:[^\\]]*?(?:1080|720|2160|480|x264|x265|hevc|h264|h265|av1|aac|flac|opus|web|bluray|bdrip|remux|10bit|hdr|yts|rarbg|subs|raws|eng|dual|multi)[^\\]]*)\\]",
        RegexOption.IGNORE_CASE
    )

    private val PAREN_TECH_REGEX = Regex(
        "\\((?!19\\d{2}|20[0-3]\\d)[^)]*\\)"
    )

    private val TECH_BOUNDARY_TOKENS = Regex(
        "\\b(?:" +
            "2160p|1080p|1080i|720p|576p|480p|360p|4k|uhd|fhd|hd|sd|" +
            "bluray|blu-?ray|bdrip|brrip|bdremux|remux|web-?dl|webdl|webrip|web|hdrip|hdtv|pdtv|dvdrip|dvd9|dvd5|dvd|" +
            "amzn|nf|netflix|dsnp|hmax|atvp|hulu|pmtp|pcok|stan|crav|bili|" +
            "x264|x265|h\\.?264|h\\.?265|hevc|avc|av1|vp9|xvid|divx|mpeg2|vc-?1|10bit|8bit|hi10p|" +
            "hdr10\\+?|hdr|dovi|dolby\\s*vision|dv|hlg|sdr|3d|hsbs|hou|" +
            "aac(?:\\d\\.?\\d)?|ac3|eac3|e-?ac-?3|ddp(?:\\d\\.?\\d)?|dd\\+?|dts(?:-?hd(?:\\.ma)?)?|dts-?x|truehd|atmos|flac|opus|mp3|lpcm|pcm|" +
            "proper|repack|rerip|internal|extended|unrated|theatrical|directors?\\s*cut|final\\s*cut|criterion|imax|hybrid|uncensored|" +
            "multi|dual(?:\\s*audio)?|vostfr|subbed|dubbed|esub|hc|hardsub|eng|ita|fra|fre|esp|spa|ger|deu|rus|hin|jap|jpn|kor|chi|ara|latino|" +
            "yts(?:\\.mx|\\.lt|\\.ag)?|yify|rarbg|sparks|etrg|psa|qxr|tgx|eztv|ettv|ntb|flux|syncopy|fgt|evo|ion10|megusta|galaxyrg|subsplease|erai-raws" +
            ")\\b",
        RegexOption.IGNORE_CASE
    )

    private val TRAILING_GROUP_REGEX = Regex("\\s+-[a-z0-9]{2,14}\\s*$", RegexOption.IGNORE_CASE)
    private val TRAILING_PUNCT_REGEX = Regex("[(\\[\\-–—:|.\\s]+$")
    private val MULTI_SPACE_REGEX = Regex("\\s+")
    private val DOT_UNDERSCORE_RUN_REGEX = Regex("[._]+")
    private val DOT_NON_DIGIT_PAIR_REGEX = Regex("(?<=\\D)\\.(?=\\D)")
    private val DOT_DIGIT_TO_NON_DIGIT_REGEX = Regex("(?<=\\d)\\.(?=\\D)")
    private val DOT_NON_DIGIT_TO_DIGIT_REGEX = Regex("(?<=\\D)\\.(?=\\d)")
    private val DOT_TWO_DIGIT_PREFIX_REGEX = Regex("(?<=\\d{2})\\.(?=\\d)")
    private val DOT_TWO_DIGIT_SUFFIX_REGEX = Regex("(?<=\\d)\\.(?=\\d{2})")

    fun isVideoFile(fileNameOrPath: String): Boolean {
        val ext = fileNameOrPath.substringAfterLast('.', "").lowercase()
        return ext in VIDEO_EXTENSIONS
    }

    fun isSampleOrExtraFile(fileNameOrPath: String): Boolean {
        val lower = fileNameOrPath.lowercase()
        return lower.contains("/sample/") ||
            lower.contains("\\sample\\") ||
            lower.startsWith("sample.") ||
            lower.contains("-sample.") ||
            lower.contains("/featurettes/") ||
            lower.contains("/extras/") ||
            lower.contains("/trailers/")
    }

    fun parse(torrentName: String, filePaths: List<String> = emptyList()): ParsedTorrentMedia {
        if (torrentName.isBlank()) return ParsedTorrentMedia(cleanTitle = "")

        val preCleaned = stripLeadingTagsAndExt(torrentName)
        var working = normalizeSeparatorsForParsing(preCleaned)

        // Check series markers on torrent name first, then across video files if ambiguous
        val primaryEp = extractSeriesSignal(working)
        val fileEpSignals = if (primaryEp == null && filePaths.isNotEmpty()) {
            filePaths.asSequence()
                .filter { isVideoFile(it) && !isSampleOrExtraFile(it) }
                .mapNotNull { parseEpisodeFromFilePath(it) }
                .toList()
        } else {
            emptyList()
        }

        var mediaHint = ParsedMediaKind.UNKNOWN
        var season: Int? = null
        var episode: Int? = null
        var endEpisode: Int? = null
        var isSeasonPack = false
        var cutIndex = working.length

        if (primaryEp != null) {
            mediaHint = ParsedMediaKind.SERIES
            season = primaryEp.seasonNumber
            episode = primaryEp.episodeNumber
            endEpisode = primaryEp.endEpisodeNumber
            isSeasonPack = primaryEp.isPackOnly
            cutIndex = minOf(cutIndex, primaryEp.matchStart)
        } else {
            // Check dated show pattern (only treat as series when not clearly a movie year at end)
            val dated = DATED_EP_REGEX.find(working)
            if (dated != null) {
                mediaHint = ParsedMediaKind.SERIES
                cutIndex = minOf(cutIndex, dated.range.first)
            } else if (fileEpSignals.isNotEmpty()) {
                mediaHint = ParsedMediaKind.SERIES
                isSeasonPack = fileEpSignals.size > 1
                season = fileEpSignals.firstOrNull()?.seasonNumber
                if (fileEpSignals.size == 1) {
                    episode = fileEpSignals.first().episodeNumber
                    endEpisode = fileEpSignals.first().endEpisodeNumber
                }
            }
        }

        val titleAndYearZone = working.substring(0, cutIndex).trim()
        val afterSeriesZone = if (cutIndex < working.length) working.substring(cutIndex) else ""

        // Extract release year carefully:
        // Pick the last year match before tech tags (so "Blade Runner 2049 2017 1080p" gets year=2017 & title="Blade Runner 2049",
        // and "1917 2019 1080p" gets year=2019 & title="1917").
        var year: Int? = null
        var titleCut = titleAndYearZone.length
        val firstTechInTitle = TECH_BOUNDARY_TOKENS.find(titleAndYearZone)?.range?.first ?: titleAndYearZone.length
        val preTechSlice = titleAndYearZone.substring(0, firstTechInTitle).trimEnd()

        val yearMatches = YEAR_TOKEN_REGEX.findAll(preTechSlice).toList()
        val candidateYear = when {
            yearMatches.size >= 2 -> yearMatches.last()
            yearMatches.size == 1 -> {
                val m = yearMatches.first()
                val textBefore = preTechSlice.substring(0, m.range.first).trim()
                // Only strip as release year if there is actually a title before it!
                // Otherwise "1917" with no other year keeps "1917" as the title.
                if (textBefore.isNotEmpty()) m else null
            }
            else -> null
        }

        if (candidateYear != null) {
            year = candidateYear.groupValues[1].toIntOrNull()
            titleCut = minOf(titleCut, candidateYear.range.first)
        } else {
            titleCut = minOf(titleCut, firstTechInTitle)
            // If series had year after episode or inside season pack e.g. "Show (2022) S01" wasn't caught above, check afterSeriesZone
            val trailingYear = YEAR_TOKEN_REGEX.find(afterSeriesZone)
            if (trailingYear != null && year == null) {
                year = trailingYear.groupValues[1].toIntOrNull()
            }
        }

        if (mediaHint == ParsedMediaKind.UNKNOWN) {
            val hasTech = TECH_BOUNDARY_TOKENS.containsMatchIn(working) || year != null
            if (hasTech || filePaths.count { isVideoFile(it) && !isSampleOrExtraFile(it) } == 1) {
                mediaHint = ParsedMediaKind.MOVIE
            }
        }

        var cleanTitle = titleAndYearZone.substring(0, titleCut)
        // Strip remaining trailing release metadata/punctuation
        cleanTitle = cleanTitle
            .replace(ANY_BRACKETED_TAG_REGEX, " ")
            .replace(PAREN_TECH_REGEX, " ")
            .replace(TECH_BOUNDARY_TOKENS, " ")
            .replace(TRAILING_GROUP_REGEX, "")
            .replace(TRAILING_PUNCT_REGEX, "")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()

        // If title somehow collapsed to empty (e.g., all tokens stripped), preserve raw prefix safely
        if (cleanTitle.isBlank()) {
            cleanTitle = preCleaned
                .replace(DOT_UNDERSCORE_RUN_REGEX, " ")
                .replace(MULTI_SPACE_REGEX, " ")
                .trim()
                .take(48)
        }

        return ParsedTorrentMedia(
            cleanTitle = cleanTitle,
            year = year,
            mediaHint = mediaHint,
            seasonNumber = season,
            episodeNumber = episode,
            endEpisodeNumber = endEpisode,
            isSeasonPack = isSeasonPack
        )
    }

    fun parseEpisodeFromFilePath(filePath: String, defaultSeason: Int? = null): ParsedEpisodeInfo? {
        val fileName = filePath.substringAfterLast('/').substringAfterLast('\\')
        if (!isVideoFile(fileName) || isSampleOrExtraFile(filePath)) return null

        val normalizedFull = normalizeSeparatorsForParsing(
            filePath.replace(MEDIA_EXT_REGEX, "").replace('/', ' ').replace('\\', ' ')
        )
        val normalizedFile = normalizeSeparatorsForParsing(
            stripLeadingTagsAndExt(fileName)
        )

        // 1. SxxEyy on filename or path
        SXX_EXX_REGEX.find(normalizedFile)?.let { m ->
            val s = m.groupValues[1].toIntOrNull() ?: return@let
            val e = m.groupValues[2].toIntOrNull() ?: return@let
            val endE = m.groupValues[3].toIntOrNull()
            return ParsedEpisodeInfo(s, e, endE, m.value.trim())
        }
        SXX_EXX_REGEX.find(normalizedFull)?.let { m ->
            val s = m.groupValues[1].toIntOrNull() ?: return@let
            val e = m.groupValues[2].toIntOrNull() ?: return@let
            val endE = m.groupValues[3].toIntOrNull()
            return ParsedEpisodeInfo(s, e, endE, m.value.trim())
        }

        // 2. 1x02 format
        CROSS_EP_REGEX.find(normalizedFile)?.let { m ->
            val s = m.groupValues[1].toIntOrNull() ?: return@let
            val e = m.groupValues[2].toIntOrNull() ?: return@let
            val endE = m.groupValues[3].toIntOrNull()
            return ParsedEpisodeInfo(s, e, endE, m.value.trim())
        }

        // Extract season context from parent directories (e.g., "Show/Season 2/Episode 04.mkv")
        val parentSeason = WORD_SEASON_EP_REGEX.find(normalizedFull)?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?: SEASON_PACK_REGEX.find(normalizedFull)?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?: defaultSeason

        // 3. Spelled out Season X Episode Y
        WORD_SEASON_EP_REGEX.find(normalizedFile)?.let { m ->
            val s = m.groupValues[1].toIntOrNull() ?: parentSeason ?: 1
            val e = m.groupValues[2].toIntOrNull()
            if (e != null) return ParsedEpisodeInfo(s, e, null, m.value.trim())
        }

        // 4. Standalone Episode / Ep 05
        STANDALONE_EP_REGEX.find(normalizedFile)?.let { m ->
            val e = m.groupValues[1].toIntOrNull() ?: return@let
            if (e in 1..999) {
                return ParsedEpisodeInfo(parentSeason ?: 1, e, null, m.value.trim())
            }
        }

        // 5. Anime dashed "- 05"
        ANIME_DASH_EP_REGEX.find(normalizedFile)?.let { m ->
            val e = m.groupValues[1].toIntOrNull() ?: return@let
            if (e in 1..1999) {
                return ParsedEpisodeInfo(parentSeason ?: 1, e, null, "- $e")
            }
        }

        return null
    }

    private data class SeriesSignal(
        val seasonNumber: Int?,
        val episodeNumber: Int?,
        val endEpisodeNumber: Int?,
        val isPackOnly: Boolean,
        val matchStart: Int
    )

    private fun extractSeriesSignal(normalized: String): SeriesSignal? {
        SXX_EXX_REGEX.find(normalized)?.let { m ->
            return SeriesSignal(
                seasonNumber = m.groupValues[1].toIntOrNull(),
                episodeNumber = m.groupValues[2].toIntOrNull(),
                endEpisodeNumber = m.groupValues[3].toIntOrNull(),
                isPackOnly = false,
                matchStart = m.range.first
            )
        }
        CROSS_EP_REGEX.find(normalized)?.let { m ->
            return SeriesSignal(
                seasonNumber = m.groupValues[1].toIntOrNull(),
                episodeNumber = m.groupValues[2].toIntOrNull(),
                endEpisodeNumber = m.groupValues[3].toIntOrNull(),
                isPackOnly = false,
                matchStart = m.range.first
            )
        }
        WORD_SEASON_EP_REGEX.find(normalized)?.let { m ->
            val s = m.groupValues[1].toIntOrNull()
            val e = m.groupValues[2].toIntOrNull()
            return SeriesSignal(
                seasonNumber = s,
                episodeNumber = e,
                endEpisodeNumber = null,
                isPackOnly = (e == null),
                matchStart = m.range.first
            )
        }
        SEASON_PACK_REGEX.find(normalized)?.let { m ->
            val s = m.groupValues[1].toIntOrNull()
            return SeriesSignal(
                seasonNumber = s,
                episodeNumber = null,
                endEpisodeNumber = null,
                isPackOnly = true,
                matchStart = m.range.first
            )
        }
        ANIME_DASH_EP_REGEX.find(normalized)?.let { m ->
            val e = m.groupValues[1].toIntOrNull()
            return SeriesSignal(
                seasonNumber = 1,
                episodeNumber = e,
                endEpisodeNumber = null,
                isPackOnly = false,
                matchStart = m.range.first
            )
        }
        return null
    }

    private fun stripLeadingTagsAndExt(raw: String): String {
        var s = raw.replace(MEDIA_EXT_REGEX, "").trim()
        repeat(3) {
            val next = s
                .replace(LEADING_BRACKET_PREFIX_REGEX, "")
                .replace(LEADING_DOMAIN_PREFIX_REGEX, "")
                .trim()
            if (next == s) return@repeat
            s = next
        }
        return s
    }

    private fun normalizeSeparatorsForParsing(input: String): String {
        // Protect decimal audio numbers like 5.1 / 7.1 / 2.0, while converting release dots/underscores (including 2049.2017) to spaces
        return input
            .replace('_', ' ')
            .replace(DOT_NON_DIGIT_PAIR_REGEX, " ")
            .replace(DOT_DIGIT_TO_NON_DIGIT_REGEX, " ")
            .replace(DOT_NON_DIGIT_TO_DIGIT_REGEX, " ")
            .replace(DOT_TWO_DIGIT_PREFIX_REGEX, " ")
            .replace(DOT_TWO_DIGIT_SUFFIX_REGEX, " ")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
    }
}
