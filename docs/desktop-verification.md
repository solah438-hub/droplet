# Droplet for Windows feature review

This checklist maps Android workflows to Droplet PC for Windows x64 and identifies which flows were exercised. Windows uses the same libtorrent4j release as Android.

| Workflow | Windows implementation | Verification |
| --- | --- | --- |
| Magnet, hash, file and URL intake | Add dialog, clipboard, QR image import, drag-and-drop, Windows associations and single-instance activation | Native metadata intake and persistence exercised. Explorer and browser associations need an installed Windows session. |
| File preview and torrent creation | Metadata inspection, destination and category, individual file priorities, paused or sequential add, v1/v2/hybrid creation and export | Native metadata creation, export, paused intake, priority changes, and reopening the queue exercised. |
| Transfer queue and swarm | Pause/resume, retry, recheck, force-start, ordering, batch actions, speeds, scheduling, seeding limits, stalled recovery, tracker actions, and verified v1 piece merging | A local seeder and downloader transferred an original fixture and verified every byte. Extended queue behavior, swarm merging, and public peer discovery need additional scenario testing. |
| Search and diagnostics | Public search, Torznab and Stremio endpoints, list and grid results, filters, related searches, peers, bans, and piece pages | Torznab parsing and hash deduplication are covered by integration tests. Public index availability and swarm behavior vary by network. |
| Storage, automation, and backup | Drive and category destinations, incomplete folder, move/relink, file tools, storage usage and cleanup, RSS, watch folders, direct downloads, backup and restore, CSV analytics | Local HTTP and RSS fixtures exercised title matching, auto-add, watch-folder import, and direct download. Drive-removal and shell dialogs need hardware testing. |
| Network and power | Interface and VPN policy, DHT/PEX/local discovery, UPnP, uTP, encryption, proxy, IP filters, timed profiles, AC and battery thresholds, metered data, and sleep prevention | Overnight time-window logic exercised. VPN, network cost, proxy, and battery behavior need Windows hardware and network testing. |
| Discover and media | Cached TMDB artwork and collections, watchlist, recommendations, season data, file mapping, subtitle providers, VLC playlists, and trailers in the default browser | Integration checks cover serving cached artwork over loopback. The packaged UI checks keep unchanged Discover rows mounted and verify that the trailer button invokes the browser action. |
| Appearance and Windows controls | Resizable panes, themed context menus, keyboard shortcuts, Living Theme previews, a title-bar tray button, and optional close-to-tray | Packaged UI checks cover native context and key events, the position of the tray button, focus-based pausing, and applying a theme. |
| Android-to-Windows handoff | Pinned HTTPS, direct send from Android Search, per-phone queue scopes, and mobile home-screen controls | Integration tests check that saved credentials reconnect after restart, revoked credentials are rejected, queue permissions are enforced, and Stop preserves downloaded files. |
| GitHub updates | Stable release lookup, in-app release notes, expected asset path, SHA-256 and size check, and installer launch after client exit | Release validation checks newer, same-version, and rejected-host fixtures. A test installer checks that launch waits for the client PID to exit. |

Run `gradlew.bat :desktop:test` for Windows integration fixtures and `gradlew.bat :app:testDebugUnitTest` for the Android suite. Use `DESKTOP_HANDOFF.md` for hands-on pairing checks.

The Windows Living Theme draws cached gradient tiles into a single clipped canvas with a reduced backing resolution. It measures surfaces on layout and scroll changes. The canvas, CSS icon animations, and Discover autoplay pause when the window loses focus. Artwork loads through the loopback HTTP cache, and Discover keeps unchanged shelves mounted. [Canvas rendering guidance](https://web.dev/articles/canvas-performance) · [WebKit compositing guidance](https://trac.webkit.org/wiki/Accelerated%20rendering%20and%20compositing)

## Next update

Advance Jellyfin integration from saved download locations to library discovery and category mapping, completed-file imports with hardlink or copy, naming and subtitle previews, import status, and opening indexed titles. Use Jellyfin’s media-update API first. Add a separately installed server plugin for a Jellyfin admin status view, retry jobs, and server-side hooks.
