<div align="center">
  <h1>Droplet</h1>
  <p><strong>BitTorrent for Android and Windows</strong></p>
  <p>Manage transfers, inspect the swarm, and play media while it downloads. Send torrents from your phone straight to your PC.</p>
  <p>
    <a href="https://github.com/solah438-hub/droplet/releases/latest"><img alt="Download the latest signed APK on GitHub" src="https://img.shields.io/github/v/release/solah438-hub/droplet?label=Download%20APK&amp;style=for-the-badge&amp;color=087DAD"></a>
    <img alt="Android 7.0 and later" src="https://img.shields.io/badge/Android-7.0%2B-268A5B?style=for-the-badge">
    <a href="https://github.com/solah438-hub/droplet/releases/latest"><img alt="Find the Windows x64 installer on GitHub" src="https://img.shields.io/badge/Windows-x64-375DBF?style=for-the-badge"></a>
  </p>
  <p>
    <a href="#install-and-update">Install</a> ·
    <a href="#screenshots">Screenshots</a> ·
    <a href="#features">Features</a> ·
    <a href="#pair-android-with-windows">Pair devices</a> ·
    <a href="#optional-setup">Optional setup</a> ·
    <a href="#build-locally">Build</a> ·
    <a href="CHANGELOG.md">Changelog</a>
  </p>
  <img src="docs/droplet-banner.png" alt="A glass droplet over a ring of light on dark blue water" width="880">
</div>

## Install and update

### Android

1. Download the signed `Droplet-<version>.apk` from [the latest GitHub release](https://github.com/solah438-hub/droplet/releases/latest).
2. Open the APK on Android. If prompted, allow installation from the app you used to open the file.
3. For future releases, use **Settings → Updates** to check availability, read release notes, download the APK, and confirm installation in Android. Optional daily reminders check about every 24 hours when the device has a network connection.

Magnets, torrent search, and the transfer queue work without a TMDB key. On first install, choose between the standard technical Torrent Details layout and the TMDB Media layout. You can change this preference later in **Settings → Media & playback**.

### Windows

Download `DropletDesktop-<version>-windows-x64.exe` from [the latest GitHub release](https://github.com/solah438-hub/droplet/releases/latest) and run the per-user installer. It bundles its Java runtime and the Windows libtorrent engine. Find updates and release notes under **Settings → Updates**. Droplet verifies the installer’s size and SHA-256 digest against GitHub before offering to open it.

Use the sidebar to open Transfers, Torrent search, Discover, Mobile pairing, or Settings. Select a torrent to open its resizable detail pane. The Windows system tray provides transfer rates and quick pause/resume controls. On a laptop, **Settings → Power** controls AC-only transfers, low-battery pausing, metered limits, active hours, and sleep prevention. Windows playback uses your browser and its supported codecs.

[Windows feature and verification checklist](docs/desktop-verification.md)

## Pair Android with Windows

1. Put the phone and PC on the same local network. In Windows Droplet, open **Mobile pairing**, select the PC’s local address, and choose **Show new QR**. If Windows Firewall prompts you, allow the app on the private network.
2. On Android, open **Settings → Desktop handoff → Scan desktop QR**. Scan the one-use code before it expires. For manual pairing, copy the **Desktop HTTPS address** and choose **Generate access token** on Windows. Enter both values in Android’s Desktop handoff settings. Either method verifies the PC’s TLS identity.
3. Open a torrent preview or an existing torrent’s details, then choose **Send to PC**. Android shows the action while the paired desktop is reachable. The PC uses its own folders and queue and receives the selected priorities and category.
4. Follow transfer progress in Android’s **Desktop handoff** dashboard. To connect another phone, generate a new QR. Each phone receives its own credential and can be revoked independently in Windows.

Manual pairing to third-party HTTPS servers remains available. [API contract and integration checks](DESKTOP_HANDOFF.md)

Discover opens movie and series details inside the Windows app. Use the featured carousel, collection rows, movie and TV filters, title search, and watchlist to browse. The trailer panel includes an Open in YouTube fallback.

## Screenshots

### Windows dashboard

![Droplet for Windows showing the transfer queue, progress and an activity chart](docs/screenshots/desktop-dashboard.png)

### Android

Select any screenshot to view it at full size.

### Transfer management

<p align="center">
  <a href="docs/screenshots/transfer-queue.jpg"><img src="docs/screenshots/transfer-queue.jpg" alt="Torrents home with the live speed pill, state filters, and two transfer cards" width="218"></a>
  <a href="docs/screenshots/transfer-activity.jpg"><img src="docs/screenshots/transfer-activity.jpg" alt="Torrent Activity tab with transfer speeds, peer and seed counts, and a speed history chart" width="218"></a>
  <a href="docs/screenshots/file-priorities.jpg"><img src="docs/screenshots/file-priorities.jpg" alt="Files tab with folder browsing, file search, and per-file priorities" width="218"></a>
</p>

### Discover and appearance

<p align="center">
  <a href="docs/screenshots/discover.jpg"><img src="docs/screenshots/discover.jpg" alt="Discover page with a featured series, curated picks, and a local watchlist" width="218"></a>
  <a href="docs/screenshots/discover-collection.jpg"><img src="docs/screenshots/discover-collection.jpg" alt="Expanded Discover collection with a grid of posters and release years" width="218"></a>
  <a href="docs/screenshots/living-theme.jpg"><img src="docs/screenshots/living-theme.jpg" alt="Living Theme settings with scene, palette, wallpaper motion, and a live preview" width="218"></a>
</p>

### Search and inspect

<p align="center">
  <a href="docs/screenshots/torrent-search.jpg"><img src="docs/screenshots/torrent-search.jpg" alt="Public Torrent Search with source filters and Download and Inspect Files actions" width="218"></a>
  <a href="docs/screenshots/piece-map.jpg"><img src="docs/screenshots/piece-map.jpg" alt="Pieces tab with verified progress, peer availability, and a paged piece map" width="218"></a>
  <a href="docs/screenshots/episodes.jpg"><img src="docs/screenshots/episodes.jpg" alt="Episodes tab with season filters, episode stills, and linked torrent files" width="218"></a>
</p>

Droplet uses the TMDB API and is unaffiliated with TMDB.

## Features

### Add, find, and create torrents

- Open magnet links, info hashes, local `.torrent` files, and direct links to `.torrent` files. Import multiple torrents from Android’s share sheet or paste multiple magnets at once.
- Detect copied magnets, scan QR codes with the camera or from an image, and share existing magnets by QR code. Export `.torrent` metadata when available.
- Inspect files before starting, search and filter the file list, select individual files and priorities, or add the torrent paused.
- Search public results from **Knaben** and **Bitsearch**. Filter by source and minimum size, sort by seeders, size, or title, and download or inspect files from the result. Open search from the **Torrents** menu with or without Discover.
- Create v1, v2, or hybrid torrents from files or folders with custom trackers, web seeds, piece size, and an optional private flag.

### Queue, seeding, and storage

- Pause, resume, retry, force-start, and reorder torrents. Filter by state or category, search by name or hash, batch-select transfers, and assign color-coded categories with optional download folders.
- Configure global and per-torrent bandwidth limits, daily speed caps, sequential download, and first/last-piece priority. Use timed transfer profiles and the Android Quick Settings tile.
- Set share-ratio and seeding-time targets, optional removal after a seed limit, super-seeding, and skip-hash-check mode for existing files.
- Choose internal or compatible removable storage, separate incomplete and completed folders, move completed files automatically, and pause transfers on low storage. Export completed files to Android document-tree destinations.
- Browse files as a tree or a flat list, change priorities, rename files or folders, move storage, relink existing files, and choose whether to delete local data when removing a torrent.

### Torrent details and swarm tools

- Inspect metadata, transfer state, download and upload history, files, trackers, peers, and pieces. **Pieces** shows verification totals and a paged availability map, including the range covered by the available snapshot.
- Open **Transfer Health** for diagnostics. Add, remove, or reannounce trackers, boost peer discovery, connect to a peer manually, and persist IP bans.
- Enable optional stalled-transfer recovery in **Settings → Bandwidth & queue**. Droplet requests fresh peers after sustained inactivity and backs off between attempts.
- Search for related releases and reuse matching, hash-verified v1 pieces between compatible public torrents. Re-adding duplicate torrent metadata can merge trackers.
- Set custom default trackers or use public tracker presets. Control DHT, peer exchange, local discovery, WebTorrent tracker discovery, UPnP, and uTP in network settings.

### Playback and Discover

- Play supported video while it downloads, pick up from a saved position, and use the mini player, episode queue, and subtitle controls. Build and play music playlists from a torrent’s audio files.
- Use TMDB Media details for artwork, ratings, cast, synopsis, trailers, and the **More Info** panel. Browse series by season and link local files to episode entries automatically or by hand.
- Browse featured, trending, new, genre, and country collections in **Discover**. Open a title for trailers and related picks, save it to a local watchlist, or go directly to torrent search. Recommendations draw from your watchlist and completed torrents matched on TMDB.
- Enable optional online subtitle matching and downloads through **OpenSubtitles.com** and **SubDL**.

### Network, power, and privacy

- Bind transfers to a network interface, use the VPN kill switch, configure HTTP or SOCKS proxies, and choose how hostnames, peers, and trackers use the proxy.
- Import an IP filter, enable anonymous mode, configure tracker HTTPS validation, and run port, external IP, VPN, or proxy diagnostics.
- Apply Wi-Fi and metered-data rules, daily data budgets, active hours, charging rules, and low-battery limits. Configure CPU or Wi-Fi wake locks, idle stop, and start on boot.
- Follow live transfers through Android notifications with pause, resume, and shutdown controls. Configure completion and error alerts separately.

### Automation and recovery

- Preview RSS rules, then use regular expressions to auto-add matching entries. Import `.torrent` files from a watch folder and optionally remove the source after import.
- Enable a separate HTTP and HTTPS download queue managed by Android.
- Back up settings, the torrent queue, and file priorities to JSON. Remap download folders during restore.
- Check folder-level disk usage and unavailable downloads in **Storage dashboard**. Review cached files before removing them. **Transfer analytics** shows recent and monthly transfer totals by network type and exports CSV.
- Scan a PC’s QR code or pair manually with a compatible HTTPS server. Send torrent metadata and file priorities, then follow the remote job from Android. [Read the desktop server contract.](DESKTOP_HANDOFF.md)

### Appearance and home-screen widgets

- Choose system, light, dark, or AMOLED appearance, with dynamic color where supported. Switch between compact and expanded torrent cards, search Settings by feature, and use an optional installed-app shortcut in the navigation bar.
- Enable **Living Theme** to preview three vector scenes, adjust wallpaper and card artwork independently, and control motion.
- Add a **2×2 speeds**, **4×2 pinned torrent**, or **4×4 queue** widget from the launcher. These are starting sizes. Resize to reveal a recent speed graph, a pinned progress ring, or more queue rows. All three follow Droplet’s theme and use live data while the transfer service runs. Pause or resume from the widget, or tap its gear to configure pinning and title privacy.

## Optional setup

| Feature | Where to set it up |
| --- | --- |
| **Discover and TMDB Media details** | **Settings → Media & playback** accepts a TMDB v3 API key or API Read Access Token and includes a connection test. Discover opens after you save a credential. Hide it from the bar under **Settings → Navigation shortcut**. |
| **Online subtitles** | In **Settings → Media & playback**, enable Online subtitles and save an OpenSubtitles.com API key, a SubDL key, or both. The player shows online search only while enabled. |
| **Living Theme** | Turn it on under **Settings → Living Theme**. It starts off. |
| **Direct downloads** | Enable it in **Settings → Direct downloads** to show the HTTP and HTTPS queue in the Torrents menu. |
| **Desktop handoff** | Open **Settings → Desktop handoff** and scan the Windows QR code, or pair with another server that implements the [handoff contract](DESKTOP_HANDOFF.md). |

## Build locally

Use JDK 21 and Android SDK Platform **36.1**. Droplet targets Android 16 and runs on Android 7.0 or later.

```bash
./gradlew :app:assembleDebug :app:testDebugUnitTest
```

On Windows, run `gradlew.bat :app:assembleDebug :app:testDebugUnitTest`. Build and dependency settings are in [app/build.gradle.kts](app/build.gradle.kts).

To test and package the Windows client, put the WiX 3 `candle.exe` and `light.exe` tools on PATH and use a Windows x64 JDK 21:

```powershell
.\gradlew.bat :desktop:test :desktop:packageWindows
```

Use `:desktop:installDist` for a development launcher or `:desktop:run` to launch from Gradle. The generated installer is in `desktop/build/installer/`.
On a machine with limited system-drive space, put the source checkout, Gradle user home, project cache, and temporary folder on the build drive. Android’s build output must be on the same drive as its source. Use the optional `dropletAndroidBuildDir` and `dropletDesktopBuildDir` Gradle properties to choose output directories.

<details>
<summary>Publish a signed release</summary>

1. Increase `versionCode` and set a new three-part `versionName` in [app/build.gradle.kts](app/build.gradle.kts). Update the in-app release history and the [changelog](CHANGELOG.md).
2. Set `KEYSTORE_PATH`, `STORE_PASSWORD`, and `KEY_PASSWORD` for the release certificate already used by the installed APK. The configured alias is `upload`.
3. Run `./gradlew :app:testDebugUnitTest :app:assembleRelease`. Verify the resulting signed APK with Android SDK `apksigner verify --print-certs`.
4. Build the Windows package for the same version. Publish a stable GitHub release tagged `v<versionName>` with `Droplet-<versionName>.apk` and `DropletDesktop-<versionName>-windows-x64.exe`. The Android updater checks the APK digest, package name, version code, and signing certificate. Windows checks the installer digest and size.

</details>

---

Created by **Ahmed Solah**. Android uses Kotlin, Jetpack Compose, Room, and DataStore. Windows uses JavaFX with a locally bundled interface. Both use libtorrent4j.

[Release notes](CHANGELOG.md) · [Report an issue](https://github.com/solah438-hub/droplet/issues)
