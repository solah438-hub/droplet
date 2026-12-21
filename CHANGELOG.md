# Changelog

## 1.11.22

- Android replaces the bottom navigation bar with a floating pill, sliding selection and animated touch feedback.
- PC connection recovery now has a shared retry timer, a visible status and a manual restart option. It stops after 2 hours and 32 minutes.
- Droplet PC carries the same working 1.11.21 features under the shared stable version.

## 1.11.21

- Embedded Tailscale on Windows and ARM64 Android with persistent sign-in, private control traffic and QR setup.
- Removed external Tailscale and Funnel setup. Scan the embedded address after upgrading.
- Refined desktop motion, Android dock feedback and pairing screens.

All notable changes to **Droplet** are documented in this file.
The format is based on Semantic Versioning, and codenames honor Maldives heritage and culture.

## 1.11.20 Windows preview - 2026-12-14 — Vaavu Patch 20

- Refresh the Windows queue after a paired phone adds, pauses, resumes, or removes a transfer, even when a previous queue read is still in flight.
- Use a themed in-app handoff notification with a shortcut to the received torrent.

## 1.11.19 Windows preview - 2026-12-14 — Vaavu Patch 19

- Maximize to the monitor work area and snap to the sides when dragging the title bar.
- Refresh the first-launch folder picker, empty queue, and version badge.
- Use a wider, paginated file inspector and preselect the category when searching from a Discover movie or series.
- Add Delete torrent to the context menu, reduce the work needed to open Torrent actions, and show transfer and network metrics in Transfer health.

## 1.11.18 preview - 2026-12-14 — Vaavu Patch 18

- Read the desktop transfer queue directly from the engine so jobs received from Android appear even if the last statistics snapshot is stale.
- Notify the Windows app when a paired phone adds a torrent, including through the background service.
- Fit the torrent details and removal prompt into less space, separate the Mobile pairing controls, and add title-bar torrent search with Ctrl+K.
- Generate a Tailscale QR in Droplet PC and populate the reviewable address and full access token in Droplet Android.
- Enable Preview updates by default when no update preference has been saved.

## 1.11.17 preview - 2026-12-14 — Vaavu Patch 17

- Added a private Tailscale route in Droplet PC and Android. Reuses existing pairings and transfer permissions.
- Added a copyable Tailscale HTTPS address in Windows Mobile pairing and a connection test in Android Desktop handoff.
- Restores the private listener when the Tailscale adapter becomes available after a restart.
- Fixed the Android navigation highlight so a single pill slides between Torrents, Discover, and Settings.
- Redesigned Windows setup and the in-app updater with animated Living Theme backgrounds, a matching Windows 11 setup frame, and clear download, verification, and installation states.

## 1.11.16 Android preview - 2026-12-14 — Vaavu Patch 16

- Replaced the Android bottom navigation with an animated dock that keeps the Discover and app shortcut actions and the download badge.
- Compressed the native libraries in the Android APK.

## 1.11.15 preview - 2026-12-07 — Vaavu Patch 15

- Paired Droplet clients use an encrypted WebRTC data channel for transfers and controls, with authenticated signaling built into Droplet PC.
- Both apps ask once where to save new downloads. The default is Downloads / Droplet. Android publishes completed torrents there through shared storage.

## 1.11.14 preview - 2026-12-02 — Vaavu Patch 14

- Windows fits the window inside the monitor’s usable area and keeps the status row visible when the sidebar needs to scroll.
- Android restores the sliding floating navigation pill and transitions the icon and label colors between tabs.

## 1.11.13 preview - 2026-12-02 — Vaavu Patch 13

- The window reconnects automatically while the Windows service starts. If it is still unavailable, Droplet shows the startup error and offers controls to retry or start the service.
- Windows installs a single Droplet PC shortcut. The compatibility launcher continues to support existing firewall rules.
- Added a themed Windows installer and updater with optional launch after installation or an upgrade. The updater can verify and download releases from the Windows app with the background service enabled.
- Windows skips overlapping transfer refreshes. Android reuses separate connections for local and internet handoff and routes transfer actions over the internet immediately on cellular when an internet address is configured.

## 1.11.12 Windows preview - 2026-12-02

- Opening Droplet PC again from Start or the system tray now restores a minimized window.

## 1.11.11 preview - 2026-12-02 — Vaavu Patch 11

- Replaced the Cloudflare relay in both apps with optional internet access served by Droplet PC.
- Added direct access for public IPv4 and IPv6, plus support for a Windows-only raw TCP tunnel.
- Redesigned Mobile Pairing with local and internet setup steps and a compact QR code that can be enlarged.

## 1.11.10 preview - 2026-12-02 — Vaavu Patch 10

- The hosted relay can use Android’s WebView HTTPS stack on mobile data. Android falls back to the system HTTP engine and standard HTTPS if the browser transport fails.
- Added a browser check for the relay’s health and session-opening requests.

## 1.11.9 preview - 2026-12-02 — Vaavu Patch 9

- Relay tests now have a 25-second deadline. HTTPS requests cancel when their transport deadline expires so a stalled request can’t stop fallback.
- The floating bottom bar keeps its design with larger tap targets, a sliding selection pill, and shorter icon motion. Main tabs use a short fade when switching.

## 1.11.8 preview - 2026-12-02 — Vaavu Patch 8

- Android uses the system’s default network route for relay connections. The mobile-data path tries Android’s HTTP/3-capable engine on supported versions, with standard HTTPS as a fallback.
- Relay diagnostics report DNS lookup failures, TLS failures, connection timeouts, and unexpected responses without exposing pairing data.

## 1.11.7 preview - 2026-12-02 — Vaavu Patch 7

- Android can reach paired PCs over ordinary HTTPS on cellular networks that time out during a WebSocket handshake. The PC’s saved TLS identity and per-phone permissions still apply.
- Android opens fresh relay connections when the active network changes.

## 1.11.6 preview - 2026-12-02 — Vaavu Patch 6

- Android remote access uses a new hosted relay address. **Test remote access** checks it directly and reports whether the phone has saved the relay settings.
- Android **Preview updates** is optional and includes versioned GitHub prereleases in update checks.
- The Windows setup launcher uses the Dusk theme and shows each setup step. Existing setups can switch relay addresses while retaining their pairing.

## [1.11.5] - 2026-12-01 — Vaavu Patch 5

- Replaced interface icons with Lucide vectors. Animate UI motion plays on tap in Android and once per hover on Windows.
- Fixed the lingering Windows Living Theme mask when closing torrent details. Local API keys survive restarts, in-place updates, and credential-free Windows backup restores.
- Android can send a copied magnet or info hash directly to its connected PC, and retry a saved pairing from the Torrents home screen.
- Remote removal adds a separate confirmation option for deleting downloaded PC files. Keeping files is the default.
- Restored the Android Add Torrent button when filters or PC-only queues leave no local cards, and reduced the work done during bottom bar transitions.

## [1.11.4] - 2026-12-01 — Vaavu Patch 4

- Android shows authorized PC transfers on the Torrents home screen, with a PC badge, progress, rates, and transfer controls. Desktop handoff manages the connection.
- Windows restores saved pairing credentials and permissions on startup, including upgrades that change the installed launcher.
- The Windows installer waits for Droplet PC to exit after downloading and verification.
- Minimize to Tray now sits beside Minimize in the Windows title bar. The shared Living Theme animation extends across individual navigation, page, settings, and dialog cards.

## [1.11.3] - 2026-12-01 — Vaavu Patch 3

- Added direct **Send to PC** from Android Torrent Search and Pause, Resume, and Stop controls in Desktop handoff.
- Restricted paired phones to their own PC transfers by default. Added optional full-queue permission per phone.
- Fixed native right-click menus and added Escape, Backspace, and Delete shortcuts on Windows.
- Opened torrent media and playlists in installed VLC and redesigned the Windows Add torrent button.
- Opened Discover trailers in the default browser. Added a tray button and made close-to-tray opt-in.
- Reduced Windows artwork and queue rendering work, kept Discover rows in place, and extended icon motion.
- Added theme previews and the Ember Bloom, Polar Glass, and Solar Eclipse scenes on both clients. Fresh profiles open with Dusk.

## [1.11.2] - 2026-12-01 — Vaavu Patch 2

- Added an explicit Windows Firewall permission flow, adapter selection and recovery, and clearer Android LAN errors. Pair with QR, a copied link, or manual HTTPS credentials.
- Renamed the Windows app Droplet PC. Redesigned the transfer inspector, prompts, actions, dropdowns, and context menus. Added Living Theme overlays, individual transfer-state motion, and animated progress.
- Added Windows torrent search list and grid layouts, five public providers, Torznab and Stremio support, and file-inspection feedback.
- Added named download locations, optional category folder creation, and movie, classic TV, and open-source games RSS presets on Windows.
- Fixed Windows Discover artwork loading and the trailer embed origin. Kept cached artwork and collections on disk and compacted title details.
- Added in-app Windows update download progress and automatic installer launch after verification. Updates keep the existing Windows profile.

## [1.11.1] - 2026-12-01 — Vaavu Patch 1

- Improved Android scanning with a standards-based QR decoder and a larger Windows pairing code.
- Added manual Windows pairing with a copyable HTTPS address and a per-device access token.
- Rebuilt the Windows interface, including the transfer inspector, torrent search, settings, utilities, and in-window Discover title details.
- Used the Android Droplet icon for the Windows app and installer.

## [1.11.0] - 2026-12-01 — Vaavu

- Introduced Droplet for Windows x64 with a native libtorrent engine, desktop transfer dashboard, and in-app GitHub updates.
- Pair multiple Android phones using independent one-use QR codes. Revoke each phone separately.
- Send transfers from Android’s torrent preview or details to a reachable PC, and follow live desktop progress and speeds.

## [1.10.4] - 2026-11-29 — Lhaviyani Patch 4

- Keep torrent matches, full TMDB details, and loaded seasons and episodes on the device between launches.
- Return to the same torrent when swiping back from TMDB Full Details.
- Keep loaded Discover results between launches and pull down to refresh the feed.

## [1.10.3] - 2026-11-29 — Lhaviyani Patch 3

- Notify once per torrent when selected files finish downloading. Skip metadata previews and restored completions.
- Show torrent names in transfer alerts, use clearer error messages, and clear stale alerts left by older versions.

## [1.10.2] - 2026-11-28 — Lhaviyani Patch 2

- Moved Discover trailer playback into a native Android window with YouTube controls, fullscreen support, and a YouTube fallback.
- Restored standard APK packaging.

## [1.10.1] - 2026-11-28 — Lhaviyani Patch 1

- Settings and Discover retain their scroll positions when you return from a child page and start at the top when you re-enter the section.
- Redesigned movie and series details with animated loading, a centered overlapping poster, a higher trailer button, and Living Theme backgrounds.
- Reworked inline trailer playback to keep the banner visible until the player starts. The poster recedes during playback and returns when the trailer closes.

## [1.10.0] - 2026-11-28 — Lhaviyani

- Added optional stalled-transfer recovery with bounded retries, a storage dashboard with reviewed cache cleanup, and local transfer analytics with CSV export.
- Rebuilt Discover with genre shelves, movie and TV filters, an improved featured carousel, and a persistent TMDB cache.
- Removed the expanded Settings header, linked card artwork across the viewport, and smoothed artwork, cards, and browsing transitions.
- Replaced the spinning widget activity indicator with the Droplet mark. Compressed native library entries in the APK without changing their contents.

## [1.9.5] - 2026-11-28 — Baa Patch 5

- Living Theme torrent cards now show distinct artwork for stopped, paused, downloading, completed, and seeding transfers. Download and seeding motion changes smoothly with live speeds.

## [1.9.4] - 2026-11-28 — Baa Patch 4

- Rebuilt all three resizable home-screen widgets with Droplet and Living Theme colors, activity motion, a transfer graph, a pinned progress ring, and a queue that grows with the widget.
- Made animated Living Theme artwork visibly move inside torrent cards and information panels while respecting motion and contrast settings.

## [1.9.3] - 2026-11-28 — Baa Patch 3

- Kept the Droplet title on one line. The live speed pill moves below the toolbar on narrow screens and with larger text.

## [1.9.2] - 2026-11-28 — Baa Patch 2

- Aligned Torrent Search result cards. Size and sort controls now open from Filters, and result actions wrap to fit narrow screens and large text.
- Dismissed the keyboard on search submission so it no longer covers the results.
- Redesigned Torrent Details → Pieces with a verification summary, peer availability legend, and a paged map that shows every piece in the available snapshot.
- Discover prompts for TMDB setup before opening. Hide it under Settings → Navigation shortcut while keeping any configured app shortcut.

## [1.9.1] - 2026-11-28 — Baa Patch 1

- Fixed unreadable text across Living Themes by applying the active text color on transparent screens and translucent surfaces.

## [1.9.0] - 2026-11-28 — Baa

- Added three Android widgets with live transfer updates, pause and resume controls, and per-widget title privacy.
- Improved Living Theme text contrast, including status labels, menu and dialog colors, and text over artwork.

## [1.8.0] - 2026-11-28 — Raa

- Added optional Living Theme with three vector scenes, independent artwork and wallpaper controls, and a preview before applying changes.
- Polished Discover posters and fixed clipped year labels.
- Kept the Torrent Details chooser to first installation and recognized previous confirmations.

## [1.7.0] - 2026-11-28 — Vaadhoo

- Added Discover with a featured carousel, expandable TMDB collections, trailers, a local watchlist, and recommendations based on saved titles and completed torrents.
- Replaced the previous torrent search providers with Knaben and Bitsearch. Search from Discover, a title’s details, or the Torrents menu.
- Redesigned the torrent Activity tab and added a one-time setup prompt for the default Torrent Details view.

## [1.6.0] - 2026-11-28 — Dhoni

- Make TMDB artwork and More Info easier to reach. Accept v3 API keys and read tokens, with a connection test in Media & playback.
- Place Episodes next to Files, distinguish compact and full torrent cards, and animate the launch mark.
- Add searchable Settings categories and a center navigation button for Torrent Search and the optional app shortcut.
- Add Academic Torrents, related-torrent search, and verified piece reuse between compatible queued public torrents.
- Add torrent music playlists, scheduled speed caps, and opt-in OpenSubtitles and SubDL search and downloads.
- Add an opt-in direct download queue for HTTP and HTTPS.

## [1.5.1] - 2026-11-28 — Olhali Patch 1

- Keep the empty-queue actions visible with compact animated vector artwork.
- Refresh the launcher icon and its themed variant.

## [1.5.0] - 2026-11-28 — Olhali

### Added

- Built-in player with saved positions, subtitle controls, a mini player, and episode navigation.
- Transfer Health, RSS rule previews, timed transfer profiles, Quick Settings tile, and Android-side desktop handoff.
- GitHub Release checks, verified APK downloads, and daily update reminders.
- Relinking, transfer retry, metered-data budgets, queue backups, and restore-folder remapping.

### Improved

- Redesigned the splash, illustrations, torrent list, add menu, details, and settings.
- Added direct destinations on compatible removable drives and clearer file deletion controls.

### Fixed

- Closed the Force Start bypass of the VPN rule and deferred public discovery until magnet metadata confirms a public torrent.
- Handle Android's foreground transfer timeout, keep storage paths in sync with libtorrent, and prevent automatic exports from replacing existing files.
- Resolve v2 torrent hashes consistently and check release identity against the current changelog entry.

## [1.4.0] - 2026-11-26 — Fushi Kandu

### Added
- **Storage & File Management**: Visual SAF & filesystem folder picker with free-space readout, automatic SAF export on completion when targeting external `content://` trees, Move Storage relocation for active torrents, separate Incomplete vs. Completed directories with Auto-Move, Low-Disk-Space auto-pause guard, File/Folder renaming, and Files tab Folder Tree vs. Flat List view with search and bulk chips (`All`, `None`, `Videos`).
- **Queue, Seeding & Swarm Controls**: Queue position ordering (`Top`/`Up`/`Down`/`Bottom`), Force Start toggle, Super-Seeding mode, Share Ratio & Seed Time limits with optional auto-remove on limit, Skip Hash Check (`SEED_MODE`), duplicate-torrent tracker merging, Swarm Piece Availability Heatmap, manual `Add Peer (IP:Port)`, and persistent `Ban Peer IP` rules.
- **Adding, Creating & Organizing**: User-defined Categories/Tags (with filter chips, custom colors, optional category save paths, and batch tagging), Batch Multi-Torrent Add & Share (`ACTION_SEND_MULTIPLE` + multi-line magnets), deduplicated Clipboard magnet auto-detect banner, built-in CameraX & image QR Scanner + Magnet QR Code Share modal, Create Torrent from Folders, custom Default Trackers & Open Tracker presets, Watch Folder scanner, RSS Feeds with regex auto-download rules, and In-App Torrent Search (Internet Archive BitTorrent API & user-configured Torznab/Jackett/Prowlarr).
- **Networking, Privacy, Streaming & Lifecycle**: Network/VPN interface binding, reactive VPN Kill Switch, granular Proxy toggles (`proxyHostnames`, `proxyPeerConnections`, `proxyTrackerConnections`) + live Proxy Test, Port Reachability & Network Diagnostics, exposed `validateHttpsTrackers`, local HTTP `200`/`206` Range Streaming Server with piece-deadline lookahead, deep-linked completion/error & active download notifications, WakeLock/WifiLock & Idle Auto-Stop controls, and JSON Backup & Restore.
- **Room Database v4**: Added `MIGRATION_3_4` expanding `torrents` metadata and creating `categories`, `rss_feeds`, `rss_articles`, `watch_imported`, and `banned_peers` tables.

## [1.3.1] - 2026-11-24 — Maalimi Thari

### Added
- Added a **More Info** button inside the TMDB Media panel on `TorrentDetailsScreen` that opens `TmdbMoreInfoFullscreenCard` with comprehensive TMDB movie and TV metadata (full cast with character roles and portraits, writers/producers, collection info, certification, status, runtime/episode runtimes, budget/revenue, spoken languages, origin/production countries, production companies, networks, season breakdowns, keywords, trailers/videos, IMDb & official site links), with explicit Close buttons and a `BackHandler` so swiping back closes only the card.
- Redesigned `DropletSplashOverlay` with a 100% opaque animated ocean-horizon gradient backdrop and `BoxWithConstraints`-adaptive droplet crest matching all phone and tablet screen aspect ratios, plus improved `AnimatedEmptyTorrentsVector`, `AnimatedDropletEmblemVector`, and orientation-aware `AnimatedMediaPlaceholderVector`.

### Improved
- Positioned the Add Torrent FAB directly above `FloatingPillNavBar` with compact separation (`64.dp` above Scaffold insets) and automatic dismissal when touching outside the FAB, tapping the dim scrim, tapping navigation items, or pressing back.
- Upgraded `NavHost`, `TorrentDetailsContent` directional tabs, `TorrentsScreen` list/empty and wide-pane views, and expandable sections in `SettingsCategoryScreen`, `SettingsHubScreen`, and `CreateTorrentScreen` with fast Material 3 Emphasized animations.

## [1.3.0] - 2026-11-24 — Liyelaa Jehun

### Added
- Full Material Design 3 visual overhaul across Torrents, Torrent Details, Create Torrent, Settings Hub, nested Settings categories, and dialogs with tonal surface hierarchy (`surfaceContainerLowest` through `surfaceContainerHighest`) for Light, Dark, and Pure Black AMOLED modes.
- Magnet & InfoHash file-selection staging (`AddMagnetDialog` `"Pick Files"` button and `"Select files before downloading"` toggle, `FetchingMagnetMetadataDialog`, and `TorrentEngine.stageMagnetForFileSelection` with `TorrentFlags.DEFAULT_DONT_DOWNLOAD` so zero payload bytes transfer before confirmation).
- Enhanced `TorrentPreviewDialog` with selected-byte totals, live file search filter, quick filter chips (`All`, `None`, `Videos`, `Largest`), subfolder path hints, and `"Download (N)"` / `"Add Paused (N)"` confirmation.

### Improved
- Replaced standard linear indicators with `DropletAnimatedProgressBar` featuring spring value transitions and subtle shimmer energy during active transfers only.
- Improved WCAG text and icon contrast across Light, Dark, and Pure Black AMOLED modes via `DropletThemeTokens.semantic`.
- Added reactive transparent system status/navigation bars (`enableEdgeToEdge` + `isNavigationBarContrastEnforced = false`) for latest Android, Samsung One UI, and OxygenOS, plus M3 styled `BigTextStyle` foreground and alert notifications.

## [1.2.3] - 2026-11-24 — Bodu Beru

### Fixed
- Fixed paused downloads automatically resuming after pause or app restart by clearing `TorrentFlags.AUTO_MANAGED` and persisting `.resume` state across `pauseTorrent`, `pauseAll`, `setRulePauseReason`, `restorePersistedTorrentsInternal`, and libtorrent alert handlers.
- Fixed adding magnets or `.torrent` files with "Start immediately" unchecked still starting immediately by pre-applying `TorrentFlags.PAUSED` without `TorrentFlags.AUTO_MANAGED` directly on `AddTorrentParams` before `async_add_torrent`.
- Fixed `TorrentService` notification buttons (`Pause All`, `Resume All`, `Shutdown`) failing by switching action `PendingIntent`s to explicit `PendingIntent.getBroadcast` intents handled by `TorrentNotificationReceiver` (`android:exported="false"`).
- Fixed `Shutdown` race where the asynchronous stats collector re-posted the service notification after `stopForeground`, and added paused torrent count status text to the service notification.

## [1.2.2] - 2026-11-23 — Hirigaa Thila

### Fixed
- Fixed Android ICU regex `PatternSyntaxException` in `TorrentMediaParser` (unescaped closing brace/bracket in `LEADING_BRACKET_PREFIX_REGEX` and multi-branch lookbehind alternation) that crashed initialization when opening the Torrent Detail Page in both TMDB Media and Standard modes.
- Skipped `TorrentMediaParser` evaluation in Standard detail mode inside `TorrentDetailsContent` and precompiled all parser normalization regex constants.
- Hardened `TorrentEngine.refreshDetailsSnapshot`, `readFilesSafe`, and `extractBencodedMetaSafe` by verifying `h.inSession()`, `st.hasMetadata()`, and `fs.isValid` and keeping native handles, status, `TorrentInfo`, and bencoded maps alive across `try/finally` reachability fences.

## [1.2.1] - 2026-11-23 — Kandu Oivaali

### Fixed
- Eliminated native SWIG use-after-free (`SEGV_ACCERR`) hazards on `TorrentDetailsScreen` by holding root `Entry.bdecode` objects with reachability fences during bencoded metadata extraction and caching parsed metadata cleanly.
- Replaced `TorrentHandle.peerInfo()`, `fileProgress()`, and `filePriorities()` in `TorrentEngine` with scoped SWIG vectors (`peer_info_vector`, `int64_vector`, `get_file_priorities_ex()`) guarded by handle validity checks, reachability fences, and deterministic `.delete()` cleanup.
- Added `stopWatchingTorrent` in `DropletViewModel` and `TorrentEngine` plus active-hash checks for TMDB lookups so fast back/open transitions never clear or overwrite a newly opened torrent's detail state.
- Added `Formatters.safeUnitFloat` / `Formatters.safeNonNegFloat` guards across `TorrentDetailsScreen`, `DropletComponents`, and `TorrentRepository`, and added zero-dimension draw guards across Compose `Canvas` artwork and charts.
- Deduplicated TMDB season filter keys and converted `EpisodesTab` and episode/file assignment dialogs to `itemsIndexed` composite keys to prevent duplicate-key crashes.

## [1.2.0] - 2026-11-23 — Muraka Vilu

### Added
- Added a first-startup modal dialog to select the Default Torrent Detail Page Mode (`TMDB Media` vs `Standard`) and removed the in-page mode switcher from `TorrentDetailsScreen` so detail mode is configured centrally in Settings.
- Added custom Compose animated vector artwork (`AnimatedVectorArt.kt`) for the app launch splash overlay, empty torrent queue illustration, Settings identity emblem, and TMDB media/episode still placeholders.
- Added `TorrentMediaParser` supporting Scene, P2P, Anime fansub (`[SubsPlease]`), international (`Temporada`/`Saison`/`Stagione`/`Staffel`), multi-episode (`S01E01-E03`, `1x02`), season packs, dated episodes, nested paths, and title-year disambiguation (e.g., `1917`, `Blade Runner 2049`).
- Added the TMDB Series **Episodes** tab (exclusively in `TMDB Media` mode) displaying TMDB episode stills, synopses, season filters, automatic and manual Room-persisted file-to-episode linking (`episode_mappings` v2→v3), queue add/remove controls, and finished episode opening.
- Added a **TMDB API Key** input section in Settings → Appearance & Shortcut with paste, show/hide, save, and clear actions persisted in DataStore.

### Improved
- Reduced page-switching and scrolling UI lag by removing unstable `torrents` dependencies from `TorrentDetailActions` `remember`, eliminating nested `BoxWithConstraints` subcomposition inside `TorrentsScreen`, tuning `NavHost` transition durations, and streamlining per-card animations.

## [1.1.0] - 2026-11-22 — Faru Raalhu

### Added
- Integrated TMDB API support (`TmdbClient` + Room `tmdb_cache`) and redesigned `TorrentDetailsScreen` with a cinematic backdrop, movie poster, rating badge, runtime, genres, cast, and synopsis parsed from torrent names (with manual re-search support).
- Redesigned primary navigation into a floating pill navigation bar over a transparent backdrop, adding scroll footers across all screens so content clears the floating bar cleanly.
- Added customizable Installed App Shortcut button on the navigation bar (replacing RSS Feeds) using Play-policy compliant `<queries>` launcher discovery.
- Added `TorrentRepository` and expanded Room `torrents` schema to persist download progress, sizes, states, and error telemetry across app restarts.
- Added `ACTION_SEND` Sharesheet handling and direct `http://`/`https://` `.torrent` URL download support in addition to magnets, infohashes, and local `.torrent` files.
- Added live Quick Bandwidth Throttle controls and enhanced UDP PeX, DHT bootstrapper, and WebTorrent introducer tracker peer discovery.

### Improved
- Added smooth spring and crossfade animations across torrent cards, progress bars, speed counters, FAB speed dial, and tab/screen transitions.
- Updated `TorrentService` status bar notification icon so it remains static when idle/paused/seeding and animates only during active downloads.

### Fixed
- Confined all `libtorrent4j` `SessionManager`, SWIG handle, and tracker queries to a single-thread dispatcher and explicitly deleted native vectors only after copying data to Kotlin models, preventing `SEGV_ACCERR` crashes on `DefaultDispatch`.
- Enabled POSIX disk I/O (`SessionParams.setPosixDiskIO()`) instead of `mmap` disk I/O and set `android:allowNativeHeapPointerTagging="false"` in `AndroidManifest.xml` for Android ARM64/ndk_translation stability.
- Fixed potential duplicate `LazyColumn` keys in `TorrentDetailsScreen` Files, Trackers, and Peers tabs.

### Removed
- Removed RSS Feeds and all associated database tables, screens, and settings.
- Removed Create Torrent from the primary navigation bar (moved cleanly into the Torrents top menu).
- Removed deprecated legacy tribute section from Settings and navigation routes.

## [1.0.0] - 2026-11-22 — Dhoni Riyaa

### Added
- Initial application creation for **Droplet** (`com.eclipsevault.droplet`), a native Android BitTorrent client powered by `libtorrent4j` and inspired by LibreTorrent.
- Initial Android project configuration with Jetpack Compose, Material Design 3, Room local database, DataStore Preferences, and Navigation Compose.
- Foreground `TorrentService` (`dataSync`) with live notification controls (Pause All, Resume All, Shutdown) and `SessionManager` engine integration.
- Torrent addition flows supporting magnet links, infohashes, `.torrent` file inspection via Storage Access Framework (`OpenDocument`), file selection priorities, and sequential downloading.
- `.torrent` file creation wizard supporting source file/folder selection, trackers, web seeds, piece sizes, private flag, and BitTorrent v1/v2/hybrid formats.
- Detailed torrent inspector with Info, Live State & Speed Chart, Files & Priorities, Trackers, Connected Peers, and Piece Map tabs.
- Network & battery scheduler supporting Wi-Fi/unmetered-only mode, charging-only mode, low-battery auto-pause, proxy configuration, and IP filter (`.dat`) import.
- Samsung One UI-inspired Settings hub with Creator Identity card (Ahmed Solah), Release History timeline, and nested configuration pages.
