<div align="center">
  <img src="docs/droplet-banner.png" alt="A glass droplet over dark blue water" width="740">
  <h1>Droplet</h1>
  <p>A BitTorrent client for Android with an on-device queue, built-in playback, and flexible storage.</p>
  <p>
    <a href="https://github.com/solah438-hub/droplet/releases/latest"><img alt="Latest GitHub release" src="https://img.shields.io/github/v/release/solah438-hub/droplet?label=Download%20APK"></a>
    <img alt="Android 7.0 and later" src="https://img.shields.io/badge/Android-7.0%2B-3DDC84">
    <img alt="Kotlin and Jetpack Compose" src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF">
  </p>
</div>

## Download

Download the signed APK from [GitHub Releases](https://github.com/solah438-hub/droplet/releases/latest). On later releases, open **Settings → Updates** to read the release notes, download the APK, and confirm installation through Android. The optional daily reminder checks for an available release approximately every 24 hours when a network connection is available.

## Features

| Area | What you can do |
| --- | --- |
| **Add and organize** | Open magnets and `.torrent` files, paste links, scan QR codes, choose files, and organize transfers by category. |
| **Download and seed** | Manage queue order, rates, ratio and time limits, network rules, metered-data budgets, and temporary profiles. |
| **Store and recover** | Move or relink files, use compatible removable drives, and restore the torrent queue and file priorities from JSON. |
| **Watch and find** | Stream in the built-in player, resume playback, play torrent music playlists, browse TMDB collections and trailers in Discover, and search public torrents with Knaben and Bitsearch. |
| **Automate** | Preview RSS rules, import from a watch folder, and send selected transfers to a compatible desktop or NAS. |

The [desktop integration contract](DESKTOP_HANDOFF.md) describes the server required for handoff.

## Discover

Add your TMDB credential under **Settings → Media & playback** to browse films and series. Save titles with the bookmark button. The local watchlist and completed torrents that Droplet matches on TMDB seed the recommendations row. **Find torrents** opens public search, which works with or without a TMDB key.

## Home-screen widgets

> Open your launcher’s widget picker and find **Droplet**. Choose transfer speeds (2×2), a pinned torrent (4×2), or the queue (4×4). Open the widget’s gear to change its privacy or pin a torrent. Live values come from Droplet’s running transfer service, and the status shows the last refresh time.

## Optional features

- Open **Settings → Living Theme** to preview a custom palette, static or animated wallpaper, and independent card and panel artwork. The feature starts off.
- Enable **Online subtitles** in **Settings → Media & playback**, then add an OpenSubtitles.com or SubDL key. The video player exposes online search only when enabled.
- Enable **Direct downloads** in **Settings → Direct downloads** to queue HTTP and HTTPS links through Android’s download manager.
- Set daily **Scheduled speed caps** in **Settings → Bandwidth & queue**. They respect any tighter global or profile cap.
- Find related releases or reuse hash-matched v1 pieces from other public torrents under **Torrent details → Trackers**.

## Build locally

Use JDK 21 and Android SDK Platform **36.1**. Droplet targets Android 16 and runs on Android 7.0 or later.

```bash
./gradlew :app:assembleDebug :app:testDebugUnitTest
```

On Windows, run `gradlew.bat :app:assembleDebug :app:testDebugUnitTest`. Add a TMDB key in **Settings → Media & playback** or set `TMDB_API_KEY` in a local `.env` file if you want media metadata. Core torrent features work without an API key.

## Publish an update

1. Increase `versionCode` and set a new three-part `versionName` in [the app build file](app/build.gradle.kts). Update the release history and changelog.
2. Set `KEYSTORE_PATH`, `STORE_PASSWORD`, and `KEY_PASSWORD` for the release certificate used by the installed APK. The configured alias is `upload`.
3. Run `./gradlew :app:testDebugUnitTest :app:assembleRelease` and verify the APK with Android SDK `apksigner verify --print-certs`.
4. Publish a stable GitHub Release tagged `v<versionName>`. Upload the signed APK as `Droplet-<versionName>.apk`. The updater checks the GitHub asset SHA-256 digest, Android package name, version code, and signing certificate.

## Project

Created by Ahmed Solah. Built with Kotlin, Jetpack Compose, Room, and libtorrent4j.

[Changelog](CHANGELOG.md) · [Report an issue](https://github.com/solah438-hub/droplet/issues)
