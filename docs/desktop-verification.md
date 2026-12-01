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
| Discover and media | Locally cached TMDB matches and collections, watchlist, recommendations, title details, trailers, season data, file mapping, subtitle providers, and playlist playback | Entry points reviewed. Live TMDB and subtitle requests require the corresponding credentials. Playback uses the browser’s codecs and system picture-in-picture. |
| Appearance and Windows controls | Resizable panes, compact queue, searchable settings, Windows/dark/light/AMOLED modes, Living Theme motion, tray controls and notifications | Dashboard launched and captured using representative transfers. Launcher widgets are outside the Windows scope. |
| Android-to-Windows handoff | Pinned HTTPS, one-use QR enrollment, independent phone credentials, individual revocation, priority/category handoff, progress, and online-only Send to PC | Two Android-compatible test clients enrolled over real TLS. Replayed tickets and a wrong pin were rejected. A valid client retained access after the other was revoked. A physical Android camera and Windows Firewall path still need testing. |
| GitHub updates | Stable release lookup, in-app release notes, expected asset path, SHA-256 and size check, installer confirmation | Release validation tested with newer, same-version, and rejected-host fixtures. Full installation of a future GitHub update needs a subsequent release. |

Run `gradlew.bat :desktop:test` for Windows integration fixtures and `gradlew.bat :app:testDebugUnitTest` for the Android suite. Use `DESKTOP_HANDOFF.md` for hands-on pairing checks.

## Next update

Advance Jellyfin integration from saved download locations to library discovery and category mapping, completed-file imports with hardlink or copy, naming and subtitle previews, import status, and opening indexed titles. Use Jellyfin’s media-update API first. Add a separately installed server plugin for a Jellyfin admin status view, retry jobs, and server-side hooks.
