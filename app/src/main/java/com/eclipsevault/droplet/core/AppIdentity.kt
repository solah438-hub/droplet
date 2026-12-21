package com.eclipsevault.droplet.core

import com.eclipsevault.droplet.BuildConfig

object AppIdentity {
    const val APP_NAME = "Droplet"
    const val CREATOR_NAME = "Ahmed Solah"
    const val VERSION_CODENAME = "Vaavu Patch 22"
    const val CREATION_DATE = "2026-11-22"
    val VERSION_NAME: String = BuildConfig.VERSION_NAME
    val VERSION_CODE: Int = BuildConfig.VERSION_CODE
    val PACKAGE_NAME: String = BuildConfig.APPLICATION_ID

    val releaseHistory: List<ReleaseEntry> = listOf(
        ReleaseEntry(
            versionName = "1.11.22", versionCode = 45, releaseDate = "2026-12-21", codename = "Vaavu Patch 22", isCurrent = true,
            categories = listOf(ReleaseCategory(ReleaseCategoryType.FIXED, listOf(
                "New floating navigation pill with a continuous sliding highlight and touch feedback.",
                "Retry lost PC connections immediately, then at longer intervals for up to 2 hours and 32 minutes."
            )))
        ),
        ReleaseEntry(
            versionName = "1.11.21", versionCode = 44, releaseDate = "2026-12-21", codename = "Vaavu Patch 21", isCurrent = false,
            categories = listOf(ReleaseCategory(ReleaseCategoryType.FIXED, listOf(
                "Sign in to built-in Tailscale on ARM64 phones and scan the new Droplet PC QR once.",
                "Reconnect across networks while keeping the system VPN slot free.",
                "Updated navigation motion and desktop handoff controls."
            )))
        ),
        ReleaseEntry(
            versionName = "1.11.18", versionCode = 43, releaseDate = "2026-12-14", codename = "Vaavu Patch 18", isCurrent = false,
            categories = listOf(ReleaseCategory(ReleaseCategoryType.FIXED, listOf(
                "Scan a Tailscale pairing code and review the address and access token before connecting.",
                "Enable Preview updates by default when no update preference has been saved."
            )))
        ),
        ReleaseEntry(
            versionName = "1.11.17", versionCode = 42, releaseDate = "2026-12-14", codename = "Vaavu Patch 17", isCurrent = false,
            categories = listOf(ReleaseCategory(ReleaseCategoryType.FIXED, listOf(
                "Connect to a paired PC over your existing private Tailscale network.",
                "Test the saved Tailscale address and control PC transfers over mobile data.",
                "Slide the bottom navigation highlight between selected tabs."
            )))
        ),
        ReleaseEntry(
            versionName = "1.11.16", versionCode = 41, releaseDate = "2026-12-14", codename = "Vaavu Patch 16", isCurrent = false,
            categories = listOf(ReleaseCategory(ReleaseCategoryType.FIXED, listOf(
                "Rebuilt the animated navigation dock with a sliding marker and animated icons.",
                "Compressed the APK’s native libraries while retaining all supported architectures."
            )))
        ),
        ReleaseEntry(
            versionName = "1.11.15", versionCode = 40, releaseDate = "2026-12-07", codename = "Vaavu Patch 15", isCurrent = false,
            categories = listOf(ReleaseCategory(ReleaseCategoryType.FIXED, listOf(
                "Connect to paired PCs over a direct WebRTC data channel.",
                "Choose a download folder once or save completed files in Downloads / Droplet."
            )))
        ),
        ReleaseEntry(
            versionName = "1.11.14", versionCode = 39, releaseDate = "2026-12-02", codename = "Vaavu Patch 14", isCurrent = false,
            categories = listOf(ReleaseCategory(ReleaseCategoryType.FIXED, listOf(
                "Restore the sliding selection animation in the floating navigation bar."
            )))
        ),
        ReleaseEntry(
            versionName = "1.11.13", versionCode = 38, releaseDate = "2026-12-02", codename = "Vaavu Patch 13", isCurrent = false,
            categories = listOf(ReleaseCategory(ReleaseCategoryType.FIXED, listOf(
                "Keep separate connections for local and internet PC access. Use the internet address immediately when sending or controlling transfers on mobile data."
            )))
        ),
        ReleaseEntry(
            versionName = "1.11.11", versionCode = 37, releaseDate = "2026-12-02", codename = "Vaavu Patch 11", isCurrent = false,
            categories = listOf(ReleaseCategory(ReleaseCategoryType.FIXED, listOf(
                "Connect to a paired PC at its own internet HTTPS address."
            )))
        ),
        ReleaseEntry(
            versionName = "1.11.9", versionCode = 35, releaseDate = "2026-12-02", codename = "Vaavu Patch 9", isCurrent = false,
            categories = listOf(ReleaseCategory(ReleaseCategoryType.FIXED, listOf(
                "Test remote access now ends within 25 seconds, including when a relay request stalls.",
                "The bottom bar has larger touch targets, a sliding selection pill, and shorter icon animations."
            )))
        ),
        ReleaseEntry(
            versionName = "1.11.8", versionCode = 34, releaseDate = "2026-12-02", codename = "Vaavu Patch 8", isCurrent = false,
            categories = listOf(ReleaseCategory(ReleaseCategoryType.FIXED, listOf(
                "Uses Android’s default routing and can try HTTP/3 for the mobile-data relay.",
                "Shows whether a relay connection failed during DNS, TLS, or the HTTPS request."
            )))
        ),
        ReleaseEntry(
            versionName = "1.11.7", versionCode = 33, releaseDate = "2026-12-02", codename = "Vaavu Patch 7", isCurrent = false,
            categories = listOf(ReleaseCategory(ReleaseCategoryType.FIXED, listOf(
                "Remote access over mobile data can use standard HTTPS when a cellular network cannot open the WebSocket connection.",
                "Rebuilds the relay connection when Android switches between Wi-Fi and mobile data."
            )))
        ),
        ReleaseEntry(
            versionName = "1.11.6", versionCode = 32, releaseDate = "2026-12-02", codename = "Vaavu Patch 6", isCurrent = false,
            categories = listOf(ReleaseCategory(ReleaseCategoryType.FIXED, listOf(
                "Hosted remote access uses a new relay address. Desktop handoff can test the relay directly.",
                "Enable Preview updates to receive testing releases in the app."
            )))
        ),
        ReleaseEntry(
            versionName = "1.11.5", versionCode = 31, releaseDate = "2026-12-01", codename = "Vaavu Patch 5", isCurrent = false,
            categories = listOf(ReleaseCategory(ReleaseCategoryType.NEW, listOf(
                "Lucide icons animate on touch throughout the app.",
                "Removing a PC torrent can also delete its downloaded files after you confirm."
            )))
        ),
        ReleaseEntry(
            versionName = "1.11.4", versionCode = 30, releaseDate = "2026-12-01", codename = "Vaavu Patch 4", isCurrent = false,
            categories = listOf(ReleaseCategory(ReleaseCategoryType.NEW, listOf(
                "View and control authorized PC transfers from the Torrents home screen."
            )))
        ),
        ReleaseEntry(
            versionName = "1.11.3", versionCode = 29, releaseDate = "2026-12-01", codename = "Vaavu Patch 3", isCurrent = false,
            categories = listOf(ReleaseCategory(ReleaseCategoryType.NEW, listOf(
                "Send torrents directly to Droplet PC from Torrent Search.",
                "Follow and control the desktop transfers your phone can access.",
                "Preview and apply new Living Theme scenes. Dusk is enabled on fresh installs."
            )))
        ),
        ReleaseEntry(
            versionName = "1.11.2", versionCode = 28, releaseDate = "2026-12-01", codename = "Vaavu Patch 2", isCurrent = false,
            categories = listOf(ReleaseCategory(ReleaseCategoryType.FIXED, listOf(
                "Improved Windows pairing with a more compact QR payload, tap-to-focus, and camera zoom.",
                "Added local network setup on Windows and clearer connection errors on Android.",
                "Reconnect with the existing credential when the PC’s address changes."
            )))
        ),
        ReleaseEntry(
            versionName = "1.11.1", versionCode = 27, releaseDate = "2026-12-01", codename = "Vaavu Patch 1", isCurrent = false,
            categories = listOf(ReleaseCategory(ReleaseCategoryType.FIXED, listOf(
                "Improved QR scanning for pairing with the Windows app.",
                "Added manual pairing using the Windows HTTPS address and full access token."
            )))
        ),
        ReleaseEntry(
            versionName = "1.11.0", versionCode = 26, releaseDate = "2026-12-01", codename = "Vaavu", isCurrent = false,
            categories = listOf(ReleaseCategory(ReleaseCategoryType.NEW, listOf(
                "Pair with Droplet for Windows by scanning its QR code.",
                "Send a torrent to a reachable PC directly from its file preview or details.",
                "Follow desktop transfer speeds and progress from Android."
            )))
        ),
        ReleaseEntry(
            versionName = "1.10.4", versionCode = 25, releaseDate = "2026-11-29", codename = "Lhaviyani Patch 4", isCurrent = false,
            categories = listOf(ReleaseCategory(ReleaseCategoryType.FIXED, listOf(
                "Saved torrent matches, full TMDB details, and loaded episodes are available after restarting Droplet.",
                "Swiping back in TMDB Full Details returns to the same torrent.",
                "Discover keeps loaded results between launches. Pull down to refresh the feed."
            )))
        ),
        ReleaseEntry(
            versionName = "1.10.3", versionCode = 24, releaseDate = "2026-11-29", codename = "Lhaviyani Patch 3", isCurrent = false,
            categories = listOf(ReleaseCategory(ReleaseCategoryType.FIXED, listOf(
                "Download alerts fire once per torrent and show its name when available.",
                "Restored torrents and metadata previews no longer trigger completion alerts."
            )))
        ),
        ReleaseEntry(
            versionName = "1.10.2", versionCode = 23, releaseDate = "2026-11-28", codename = "Lhaviyani Patch 2", isCurrent = false,
            categories = listOf(ReleaseCategory(ReleaseCategoryType.FIXED, listOf(
                "Moved Discover trailers to a dedicated Android player with video controls, fullscreen support, and a YouTube fallback.",
                "Restored standard APK packaging."
            )))
        ),
        ReleaseEntry(
            versionName = "1.10.1", versionCode = 22, releaseDate = "2026-11-28", codename = "Lhaviyani Patch 1", isCurrent = false,
            categories = listOf(ReleaseCategory(ReleaseCategoryType.FIXED, listOf(
                "Settings and Discover keep their scroll positions while opening child pages.",
                "Rebuilt Discover title loading and inline trailer playback, with a centered poster and Living Theme backgrounds."
            )))
        ),
        ReleaseEntry(
            versionName = "1.10.0", versionCode = 21, releaseDate = "2026-11-28", codename = "Lhaviyani", isCurrent = false,
            categories = listOf(
                ReleaseCategory(ReleaseCategoryType.NEW, listOf(
                    "Storage dashboard with cleanup preview, daily and monthly transfer analytics with CSV export, and optional stalled-transfer recovery."
                )),
                ReleaseCategory(ReleaseCategoryType.IMPROVED, listOf(
                    "Rebuilt Discover with browsing filters and persistent TMDB caching.",
                    "Smoothed torrent artwork transitions, linked Settings artwork across cards, and removed the widget spinner."
                ))
            )
        ),
        ReleaseEntry(
            versionName = "1.9.5", versionCode = 20, releaseDate = "2026-11-28", codename = "Baa Patch 5", isCurrent = false,
            categories = listOf(ReleaseCategory(ReleaseCategoryType.IMPROVED, listOf(
                "Living Theme torrent artwork reflects transfer state and responds smoothly to download and upload speeds."
            )))
        ),
        ReleaseEntry(
            versionName = "1.9.4", versionCode = 19, releaseDate = "2026-11-28", codename = "Baa Patch 4", isCurrent = false,
            categories = listOf(
                ReleaseCategory(ReleaseCategoryType.IMPROVED, listOf(
                    "Redesigned the three resizable home-screen widgets with Droplet colors, Living Theme artwork, a speed graph, and a pinned progress ring."
                )),
                ReleaseCategory(ReleaseCategoryType.FIXED, listOf(
                    "Made animated Living Theme artwork visibly move inside torrent cards and information panels."
                ))
            )
        ),
        ReleaseEntry(
            versionName = "1.9.3", versionCode = 18, releaseDate = "2026-11-28", codename = "Baa Patch 3", isCurrent = false,
            categories = listOf(ReleaseCategory(ReleaseCategoryType.FIXED,
                listOf("Kept the Droplet title on one line as download and upload speeds change.")))
        ),
        ReleaseEntry(
            versionName = "1.9.2", versionCode = 17, releaseDate = "2026-11-28", codename = "Baa Patch 2", isCurrent = false,
            categories = listOf(ReleaseCategory(ReleaseCategoryType.FIXED,
                listOf(
                    "Aligned Torrent Search result cards, collapsed filters to show more results, and made result actions wrap on narrow screens.",
                    "Redesigned the Pieces tab with verification totals and a paged availability map.",
                    "Discover explains TMDB setup when a key is missing and can be hidden from navigation."
                )))
        ),
        ReleaseEntry(
            versionName = "1.9.1", versionCode = 16, releaseDate = "2026-11-28", codename = "Baa Patch 1", isCurrent = false,
            categories = listOf(ReleaseCategory(ReleaseCategoryType.FIXED,
                listOf("Fixed unreadable text on transparent screens and translucent surfaces across the app.")))
        ),
        ReleaseEntry(
            versionName = "1.9.0", versionCode = 15, releaseDate = "2026-11-28", codename = "Baa", isCurrent = false,
            categories = listOf(
                ReleaseCategory(ReleaseCategoryType.NEW, listOf("Three Android home-screen widgets for active transfers, pinned torrent progress and the queue with pause and resume controls.")),
                ReleaseCategory(ReleaseCategoryType.FIXED, listOf("Strengthened Living Theme text contrast across palettes, wallpaper and translucent surfaces."))
            )
        ),
        ReleaseEntry(
            versionName = "1.8.0", versionCode = 14, releaseDate = "2026-11-28", codename = "Raa", isCurrent = false,
            categories = listOf(
                ReleaseCategory(ReleaseCategoryType.NEW, listOf("Optional Living Theme with three vector scenes, a live preview, and separate wallpaper and surface motion controls.")),
                ReleaseCategory(ReleaseCategoryType.FIXED, listOf("Polished Discover posters and fixed year clipping.", "Restrict Torrent Details setup to first installation."))
            )
        ),
        ReleaseEntry(
            versionName = "1.7.0",
            versionCode = 13,
            releaseDate = "2026-11-28",
            codename = "Vaadhoo",
            isCurrent = false,
            categories = listOf(
                ReleaseCategory(ReleaseCategoryType.NEW, listOf("Discover movies and series with expandable TMDB collections, trailers, a local watchlist, and recommendations from completed torrents.")),
                ReleaseCategory(ReleaseCategoryType.IMPROVED, listOf("Search public torrents using Knaben and Bitsearch.", "Redesigned transfer Activity and refreshed first-launch detail mode setup."))
            )
        ),
        ReleaseEntry(
            versionName = "1.6.0",
            versionCode = 12,
            releaseDate = "2026-11-28",
            codename = "Dhoni",
            isCurrent = false,
            categories = listOf(
                ReleaseCategory(ReleaseCategoryType.FIXED, listOf("Restored TMDB artwork and More Info visibility, improved credential handling, and made full and compact torrent cards distinct.")),
                ReleaseCategory(ReleaseCategoryType.IMPROVED, listOf("Moved Episodes next to Files and rebuilt Settings around searchable categories.", "Added Torrent Search to the center navigation and animated the launch icon.")),
                ReleaseCategory(ReleaseCategoryType.NEW, listOf("Discover related torrents, reuse matching public v1 swarm pieces, and play music playlists.", "Search Academic Torrents, schedule speed caps, and optionally enable online subtitles and direct downloads."))
            )
        ),
        ReleaseEntry(
            versionName = "1.5.1",
            versionCode = 11,
            releaseDate = "2026-11-28",
            codename = "Olhali Patch 1",
            isCurrent = false,
            categories = listOf(
                ReleaseCategory(
                    type = ReleaseCategoryType.FIXED,
                    items = listOf("Kept empty-queue actions visible with compact animated vector artwork.")
                ),
                ReleaseCategory(
                    type = ReleaseCategoryType.IMPROVED,
                    items = listOf("Refreshed the launcher icon with a new droplet mark and Android themed-icon support.")
                )
            )
        ),
        ReleaseEntry(
            versionName = "1.5.0",
            versionCode = 10,
            releaseDate = "2026-11-28",
            codename = "Olhali",
            isCurrent = false,
            categories = listOf(
                ReleaseCategory(
                    type = ReleaseCategoryType.NEW,
                    items = listOf(
                        "Built-in player, transfer health, RSS rule previews, timed profiles, desktop handoff, and GitHub updates.",
                        "Relink existing files, restore queue order and file priorities, and set a daily metered data limit."
                    )
                ),
                ReleaseCategory(
                    type = ReleaseCategoryType.FIXED,
                    items = listOf("Safer storage moves and exports, VPN enforcement, Android background timeouts, and BitTorrent v2 torrent identity.")
                )
            )
        ),
        ReleaseEntry(
            versionName = "1.4.0",
            versionCode = 9,
            releaseDate = "2026-11-26",
            codename = "Fushi Kandu",
            isCurrent = false,
            categories = listOf(
                ReleaseCategory(
                    type = ReleaseCategoryType.NEW,
                    items = listOf(
                        "Visual Storage & SAF Folder Picker with free-space inspection, separate Incomplete vs. Completed directories, Auto-Move on completion, Move Storage relocation for active torrents, File/Folder renaming, and automated SAF export for external picked folders.",
                        "Low-disk-space protection with configurable MiB threshold and automatic engine pause before storage fills.",
                        "Queue ordering controls (Top, Up, Down, Bottom), Force Start bypass, Super-Seeding mode, Share Ratio & Seed Time caps with optional auto-remove on limit, and Skip Hash Check (seed mode) toggle.",
                        "Built-in HTTP Byte-Range Streaming server (127.0.0.1) with live piece-priority lookahead for streaming incomplete video/audio directly from Files and Episodes tabs.",
                        "User-defined Categories / Tags with color badges, filter chips, optional per-category save paths, and batch category assignment.",
                        "Batch Multi-Torrent Add & Share (ACTION_SEND_MULTIPLE and multi-line magnets), clipboard magnet auto-detect banner, built-in CameraX + image QR Scanner and QR Magnet Share cards, Watch Folder scanner, RSS Feeds with regex auto-download, and real In-App Torrent Search (Internet Archive & custom Torznab).",
                        "Create Torrent from Folders (SAF tree mirroring), open/custom default tracker template injection, Swarm Piece Availability Heatmap, interactive Peers (Add Peer IP:Port & persistent Ban Peer IP), Network/VPN Interface Binding, VPN Kill Switch, granular Proxy controls with live Proxy Test, Port/Network Diagnostics, WakeLock/WifiLock & Idle Auto-Stop power controls, deep-linking notifications, and JSON Backup & Restore."
                    )
                ),
                ReleaseCategory(
                    type = ReleaseCategoryType.IMPROVED,
                    items = listOf(
                        "Files tab now supports Folder Tree vs. Flat List hierarchy, file search, and bulk priority chips (All, None, Videos Only).",
                        "Duplicate torrent additions automatically merge newly supplied trackers and trigger a reannounce rather than failing.",
                        "Expanded Settings hub and nested subpages with One UI-inspired Categories, Watch Folder, RSS Feeds, Diagnostics, and Backup management."
                    )
                )
            )
        ),
        ReleaseEntry(
            versionName = "1.3.1",
            versionCode = 8,
            releaseDate = "2026-11-24",
            codename = "Maalimi Thari",
            isCurrent = false,
            categories = listOf(
                ReleaseCategory(
                    type = ReleaseCategoryType.NEW,
                    items = listOf(
                        "Added 'More Info' button in the TMDB Media panel on Torrent Details opening a full-screen TMDB card with complete movie/TV data (full billed cast with portraits, writers, producers, seasons breakdown, trailers, budget/revenue, production companies/networks, countries, languages, keywords, certifications, and IMDb/TMDB links), featuring an explicit Close button and swipe-back dismissal of only the card.",
                        "Redesigned splash overlay with a 100% opaque animated ocean-horizon vector backdrop, aspect-ratio-adaptive volumetric Droplet crest, orbital P2P constellation, and responsive cinema/empty-queue vector artwork across phone and tablet screen ratios."
                    )
                ),
                ReleaseCategory(
                    type = ReleaseCategoryType.IMPROVED,
                    items = listOf(
                        "Repositioned the Add Torrent FAB directly above the floating pill navigation bar with clean spacing and automatic collapse when touching anywhere else on screen or switching tabs.",
                        "Upgraded all screen, tab, category, settings accordion, list/empty, and dual-pane view changes with fast directional Material 3 Emphasized motion."
                    )
                )
            )
        ),
        ReleaseEntry(
            versionName = "1.3.0",
            versionCode = 7,
            releaseDate = "2026-11-24",
            codename = "Liyelaa Jehun",
            isCurrent = false,
            categories = listOf(
                ReleaseCategory(
                    type = ReleaseCategoryType.NEW,
                    items = listOf(
                        "Material Design 3 Expressive visual overhaul across all screens, cards, navigation pills, dialogs, and buttons with tonal surface elevation and refined Light, Dark, and Pure Black AMOLED palettes.",
                        "Added file-selection support when adding Magnet links and InfoHashes ('Pick Files' or 'Select files before downloading'), staging metadata safely with zero payload traffic until files are confirmed.",
                        "Enhanced torrent file selection sheet with selected size summary, file search bar, quick preset chips (All, None, Videos, Largest), and subfolder path display."
                    )
                ),
                ReleaseCategory(
                    type = ReleaseCategoryType.IMPROVED,
                    items = listOf(
                        "Replaced static progress bars with DropletAnimatedProgressBar featuring spring fill motion and subtle shimmer sweeps during active downloading/checking only.",
                        "Upgraded WCAG text contrast across status badges, speed telemetry, TMDB hero overlays, and Settings timeline panels in both Light and Dark/AMOLED modes.",
                        "Added reactive transparent system status and gesture navigation bars for Android 15/16, Samsung One UI, and OxygenOS, plus M3 BigTextStyle telemetry notifications."
                    )
                )
            )
        ),
        ReleaseEntry(
            versionName = "1.2.3",
            versionCode = 6,
            releaseDate = "2026-11-24",
            codename = "Bodu Beru",
            isCurrent = false,
            categories = listOf(
                ReleaseCategory(
                    type = ReleaseCategoryType.FIXED,
                    items = listOf(
                        "Fixed paused downloads automatically resuming by clearing TorrentFlags.AUTO_MANAGED whenever torrents are paused, restored, rule-paused, or added paused.",
                        "Fixed adding magnets and .torrent files with 'Start immediately' unchecked starting prematurely by configuring AddTorrentParams with PAUSED set and AUTO_MANAGED cleared prior to async_add_torrent.",
                        "Updated TorrentService Pause All, Resume All, and Shutdown notification buttons to dispatch via PendingIntent.getBroadcast and TorrentNotificationReceiver instead of background-restricted getService intents.",
                        "Fixed Shutdown leaving or re-posting the foreground service notification by cancelling service scopes and clearing foreground state before stopping the engine."
                    )
                )
            )
        ),
        ReleaseEntry(
            versionName = "1.2.2",
            versionCode = 5,
            releaseDate = "2026-11-23",
            codename = "Hirigaa Thila",
            isCurrent = false,
            categories = listOf(
                ReleaseCategory(
                    type = ReleaseCategoryType.FIXED,
                    items = listOf(
                        "Fixed Android ICU regex PatternSyntaxException in TorrentMediaParser.LEADING_BRACKET_PREFIX_REGEX (unescaped literal closing brace/bracket) that crashed both TMDB Media and Standard versions of Torrent Details when opening any torrent.",
                        "Split separator normalization lookbehind patterns into single-length expressions and skipped TorrentMediaParser execution entirely when Standard detail mode is active.",
                        "Guarded TorrentDetails native metadata and file storage queries on TorrentHandle.inSession(), TorrentStatus.hasMetadata(), and FileStorage.isValid inside finally reachability fences."
                    )
                )
            )
        ),
        ReleaseEntry(
            versionName = "1.2.1",
            versionCode = 4,
            releaseDate = "2026-11-23",
            codename = "Kandu Oivaali",
            isCurrent = false,
            categories = listOf(
                ReleaseCategory(
                    type = ReleaseCategoryType.FIXED,
                    items = listOf(
                        "Eliminated native SWIG use-after-free crashes when opening Torrent Details by retaining root bencode Entry objects until Kotlin extraction completes and clearing/updating bencoded metadata caches safely.",
                        "Replaced TorrentHandle.peerInfo(), fileProgress(), and filePriorities() calls in TorrentEngine with explicit SWIG vector extraction kept reachable through native copies and deterministically freed in finally blocks.",
                        "Fixed rapid detail-screen dispose races where closing a prior TorrentDetailsScreen could cancel the newly opened torrent's watched state or apply stale TMDB/season results.",
                        "Guarded progress bars, share ratios, availability metrics, and custom Compose Canvas art against NaN/Infinity telemetry and zero-dimension draw passes.",
                        "Deduplicated season chip keys and switched Episodes/assignment LazyColumn items to composite index keys so duplicate TMDB episode numbers never trigger Compose key collisions."
                    )
                )
            )
        ),
        ReleaseEntry(
            versionName = "1.2.0",
            versionCode = 3,
            releaseDate = "2026-11-23",
            codename = "Muraka Vilu",
            isCurrent = false,
            categories = listOf(
                ReleaseCategory(
                    type = ReleaseCategoryType.NEW,
                    items = listOf(
                        "First-startup Default Torrent Detail Page Mode modal allowing selection of TMDB Media or Standard mode on initial launch, with mode switching consolidated inside Settings.",
                        "Custom animated vector artwork for splash screen, empty queue illustration, settings emblem, and media/episode placeholders.",
                        "Worldwide BitTorrent media release parser handling Scene, P2P, Anime fansub ([SubsPlease]), multi-language season/episode tags, season packs, dated shows, and year disambiguation.",
                        "TMDB Series Episodes tab inside TMDB Media detail mode displaying episode stills, synopses, season filters, manual file-to-episode linking, queue toggles, and file open controls.",
                        "Custom TMDB API key field in Settings → Appearance & Shortcut with clipboard paste, visibility toggle, save, and clear."
                    )
                ),
                ReleaseCategory(
                    type = ReleaseCategoryType.IMPROVED,
                    items = listOf(
                        "Eliminated frame drops during screen transitions and scrolling by stabilizing TorrentDetailActions memoization, removing nested BoxWithConstraints subcompositions, and tuning transition curves."
                    )
                )
            )
        ),
        ReleaseEntry(
            versionName = "1.1.0",
            versionCode = 2,
            releaseDate = "2026-11-22",
            codename = "Faru Raalhu",
            isCurrent = false,
            categories = listOf(
                ReleaseCategory(
                    type = ReleaseCategoryType.NEW,
                    items = listOf(
                        "TMDB API integration with smart torrent title parsing to display movie/TV posters, backdrops, synopsis, ratings, genres, and cast inside the redesigned Torrent Details view.",
                        "Floating pill navigation bar over transparent backing with consistent scroll footers across all screens.",
                        "Customizable App Shortcut navigation slot replacing RSS Feeds so you can bind and launch any installed app directly from the nav bar.",
                        "TorrentRepository abstraction persisting torrent metadata, file paths, limits, and live download progress/states across restarts.",
                        "Direct HTTP/HTTPS .torrent URL adding and Android Sharesheet (ACTION_SEND) support for incoming links and files.",
                        "Quick Bandwidth Throttle controls and enhanced UDP PeX, DHT bootstrapper, and WebTorrent introducer tracker peer discovery."
                    )
                ),
                ReleaseCategory(
                    type = ReleaseCategoryType.IMPROVED,
                    items = listOf(
                        "Fluid spring animations on torrent cards, progress bars, speed badges, FAB speed dial, and pill navigation.",
                        "Status bar foreground service icon now stays static when idle/seeding and animates only during active downloads."
                    )
                ),
                ReleaseCategory(
                    type = ReleaseCategoryType.FIXED,
                    items = listOf(
                        "Removed RSS Feeds and Create Torrent from the primary navigation bar (Create Torrent remains accessible from the Torrents menu).",
                        "Serialized all libtorrent4j SessionManager and SWIG calls on a dedicated single-thread dispatcher, enabled POSIX disk I/O, and eliminated SWIG vector pointer use-after-free crashes.",
                        "Disabled native heap pointer tagging on Android 11+ ARM64 devices and fixed duplicate LazyColumn keys in Torrent Details tabs."
                    )
                )
            )
        ),
        ReleaseEntry(
            versionName = "1.0.0",
            versionCode = 1,
            releaseDate = "2026-11-22",
            codename = "Dhoni Riyaa",
            isCurrent = false,
            categories = listOf(
                ReleaseCategory(
                    type = ReleaseCategoryType.NEW,
                    items = listOf(
                        "Initial release of Droplet, a native BitTorrent client powered by libtorrent4j and inspired by LibreTorrent.",
                        "Foreground dataSync TorrentService with live speed/progress notification and Pause All, Resume All, and Shutdown controls.",
                        "Magnet link, infohash, and .torrent file inspection sheet with per-file priority selection and sequential downloading.",
                        "Built-in .torrent creator supporting source file/folder selection, trackers, web seeds, piece sizes, and private flags.",
                        "Network, proxy, IP filter (.dat), bandwidth limits, and battery/Wi-Fi scheduling engine.",
                        "Samsung One UI-inspired Settings hub with Light, Dark, Pure Black AMOLED, and Dynamic Color themes."
                    )
                ),
                ReleaseCategory(
                    type = ReleaseCategoryType.IMPROVED,
                    items = listOf(
                        "Zero-permission Storage Access Framework integration for picking .torrent files, IP filters, and export destinations.",
                        "Adaptive Material Design 3 layout with responsive side navigation on wide screens."
                    )
                )
            )
        )
    )
}

enum class ReleaseCategoryType(val title: String) {
    NEW("Features"),
    IMPROVED("Optimizations"),
    FIXED("Fixes"),
    SECURITY("Security")
}

data class ReleaseCategory(
    val type: ReleaseCategoryType,
    val items: List<String>
)

data class ReleaseEntry(
    val versionName: String,
    val versionCode: Int,
    val releaseDate: String,
    val codename: String,
    val isCurrent: Boolean,
    val categories: List<ReleaseCategory>
)
