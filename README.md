<div align="center">
  <img src="docs/droplet-banner.png" alt="Droplet’s blue glass drop over rippling water" width="880">
  <h1>Droplet</h1>
  <p><strong>BitTorrent for Android and Windows</strong></p>
  <p>Find a release, choose what to download, and see what the swarm is doing.<br>Send a torrent from your phone to Droplet PC and follow it from either device.</p>
  <p>
    <a href="https://github.com/solah438-hub/droplet/releases/latest"><img alt="Download the latest Droplet release" src="https://img.shields.io/github/v/release/solah438-hub/droplet?label=Latest%20release&amp;style=for-the-badge&amp;color=2087ab"></a>
    <img alt="Android 7 and later" src="https://img.shields.io/badge/Android-7.0%2B-178360?style=for-the-badge">
    <img alt="Windows x64" src="https://img.shields.io/badge/Windows-x64-3b65b0?style=for-the-badge">
  </p>
  <p>
    <a href="#android">Android</a> · <a href="#droplet-pc">Droplet PC</a> ·
    <a href="#pair-your-phone-and-pc">Pair devices</a> · <a href="#configure-providers">Providers</a> ·
    <a href="#build-and-verify">Build</a> · <a href="CHANGELOG.md">Changelog</a>
  </p>
</div>

## Get Droplet

| Android | Droplet PC |
| --- | --- |
| Download the signed **Droplet APK** and open it on Android. Android may ask you to allow installation from the app that opened the file. | Download the **Windows x64 installer** and run it. The per-user installer bundles the Java runtime and libtorrent. |
| Use **Settings → Updates** for later releases. Droplet checks the APK’s digest and signing certificate, then lets Android confirm installation. | Use **Settings → Updates → Check for updates → Download and install**. Follow the download in the app. The installer opens after the size and SHA-256 digest have been verified. |
| On first launch, choose the technical or TMDB Media layout for Torrent Details. The choice is available under Media settings later. | Updating retains the settings, API keys, queue, and pairing identities in the existing Windows profile. |

[Download both builds from GitHub Releases](https://github.com/solah438-hub/droplet/releases/latest)

## Android

<p align="center">
  <a href="docs/screenshots/transfer-queue.jpg"><img src="docs/screenshots/transfer-queue.jpg" width="218" alt="Droplet Android transfer queue with live speed and state filters"></a>
  <a href="docs/screenshots/discover.jpg"><img src="docs/screenshots/discover.jpg" width="218" alt="Discover with a featured series, watchlist, and poster rows"></a>
  <a href="docs/screenshots/living-theme.jpg"><img src="docs/screenshots/living-theme.jpg" width="218" alt="Living Theme scene, palette and motion settings"></a>
</p>

- **Transfers on the go.** Add magnets, hashes, links and torrent files from the share sheet, clipboard, camera or gallery. Inspect files and priorities before download. Manage the queue from the app, the transfer notification, a Quick Settings tile, or a widget.
- **Three live widgets.** Start with the 2×2 speed widget, 4×2 pinned torrent, or 4×4 queue. Resize for more information, pause or resume from the launcher, and hide filenames when you want privacy.
- **Media and Discover.** Browse TMDB collections, trailers, recommendations, episodes, and a watchlist. Watch supported files while downloading, resume playback, or build a music playlist from the torrent. Online subtitle matching is optional.
- **Controls for mobile networks.** Set Wi-Fi and mobile-data rules, metered budgets, active hours, charging and battery limits, wake locks, VPN binding, proxies, and completion alerts.
- **Personalize the app.** Use system, light, dark, or AMOLED appearance, dynamic colors, compact cards, Living Theme scenes, and a configurable navigation shortcut.

<details>
<summary>More Android screenshots</summary>

<p align="center">
  <a href="docs/screenshots/torrent-search.jpg"><img src="docs/screenshots/torrent-search.jpg" width="205" alt="Torrent Search providers, filters and file inspection"></a>
  <a href="docs/screenshots/file-priorities.jpg"><img src="docs/screenshots/file-priorities.jpg" width="205" alt="File list and individual priority controls"></a>
  <a href="docs/screenshots/piece-map.jpg"><img src="docs/screenshots/piece-map.jpg" width="205" alt="Verified and available pieces on a paged map"></a>
  <a href="docs/screenshots/episodes.jpg"><img src="docs/screenshots/episodes.jpg" width="205" alt="Season and episode browser with torrent file links"></a>
</p>
</details>

## Droplet PC

<a href="docs/screenshots/desktop-dashboard.png"><img src="docs/screenshots/desktop-dashboard.png" alt="Droplet PC with the transfer queue, progress, and floating torrent detail card"></a>

- **Keep the queue and details in view.** A floating inspector gives you Activity, Files, Episodes, Media, Trackers, Peers, and Pieces. Right-click a torrent, search result, poster, or file for its actions. Escape closes menus and dialogs, Backspace navigates back outside editable fields, and Delete opens the selected transfer’s removal confirmation.
- **Search in a list or grid.** Query public sources in parallel, filter size, sort by seeds, size, or title, and inspect files with visible progress. Add Prowlarr or Jackett through a Torznab API endpoint, or use a Stremio or Torrentio manifest to look up torrent-backed streams.
- **Give each torrent the right folder.** Automatically create category subfolders under the main download folder, or turn that off. Save named destinations for exact local folders or network shares, and choose them when adding or moving a torrent. A Jellyfin library folder can be a saved destination.
- **Discover on a larger screen.** Browse the featured carousel, collections, title details, related picks, seasons, and watchlist. Trailers open in your default browser. Cached TMDB results and artwork are available across restarts. Use **Refresh feed** to request fresh collections. Open torrent media, playlists, and matched subtitles in your installed VLC.
- **Automate and monitor.** Use opt-in film, classic TV, and open-source games RSS presets or add your own feeds. Preview entries, match releases with rules, import from a watch folder, or use the optional direct-download queue. Review storage and analytics, then export CSV.
- **Manage Windows transfers from the tray.** Use the tray button beside the in-app minimize control or opt in to sending Droplet to the tray when closed. Apply laptop battery and AC rules, active hours, speed caps, and idle policies.

<details>
<summary>Droplet PC Torrent Search</summary>
  <a href="docs/screenshots/desktop-search.png"><img src="docs/screenshots/desktop-search.png" alt="Windows Torrent Search with provider filters, list and grid toggles, and aligned Inspect Files and Download buttons"></a>
</details>

## Pair your phone and PC


| 1. Allow the connection | 2. Pair your phone | 3. Send a torrent |
| --- | --- | --- |
| Connect both devices to the same network. In **Droplet PC → Mobile pairing**, choose the Wi-Fi or Ethernet adapter and select **Allow local network**. Approve the Windows prompt. | Open **Android → Settings → Desktop handoff**. Scan the Windows QR, paste the pairing link, or enter the displayed HTTPS address and a generated access token. | Choose **Send to PC** from a torrent preview or details. It appears while the PC is reachable. Follow progress under **PC transfers** on the Android Torrents home screen. |

Each phone gets its own revocable credential. QR codes and pairing links are single-use and expire after three minutes. If the PC’s address changes, use **Update PC address** on Android to reconnect with the saved credential. The Windows firewall rule is limited to Droplet PC on TCP 46327 from the local subnet. Guest Wi-Fi, VPN routing, or an existing firewall block can still prevent access.

**Send to PC** is available in Android Torrent Search while connected. From **Add torrent**, use **Send copied magnet to PC** to queue a magnet or info hash copied to the clipboard. The **PC transfers** section shows progress and speeds and lets the phone pause, resume, or remove authorized transfers. Removing keeps files by default and offers a separate opt-in to delete them. Use **Retry connection** when the saved PC is offline. The PC owner can give a trusted phone full queue access under **Mobile pairing → Paired devices → Permissions**.

Fresh Android and Droplet PC installs start with Living Theme **Dusk**. Preview Dusk, Ember Bloom, Polar Glass, or Solar Eclipse before applying it in Living Theme settings.

[Pairing protocol and diagnostics](DESKTOP_HANDOFF.md)

### Remote access and automatic reconnect

Droplet supports WebRTC for paired phones, with signaling handled by Droplet PC. Preview updates are enabled by default until you choose a channel in Settings. [Latest stable builds](https://github.com/solah438-hub/droplet/releases/latest)

When Android detects a lost PC connection, Droplet retries immediately and then every 5 seconds for 2 minutes, every 5 minutes for the next 30 minutes and every 30 minutes for another 2 hours. After 2 hours and 32 minutes, use **Retry connection** to start again. Droplet remembers the outage across restarts. Android may delay or suspend background work. Missed retries are skipped to avoid bursts.

**Built-in Tailscale** connects Droplet PC and Droplet on ARM64 Android without a separate VPN app. Enable it in **Mobile pairing** on Windows and **Desktop handoff** on Android. Sign in to the same tailnet on both devices, then scan the new Tailscale QR once. [Setup and reboot test](docs/internet-access.md#connect-through-your-private-tailscale-network)

On the first launch after installation or upgrade, choose a folder for new downloads or select **Downloads / Droplet**. Android exports completed torrent files there and retains the working files for seeding. Existing torrents keep their saved locations.

## Transfer tools on both platforms

| Queue and files | Network and swarm | Storage and recovery |
| --- | --- | --- |
| Preview metadata, select individual files, set priorities, add paused, reorder, force-start, and apply sequential or first/last-piece downloads. Create v1, v2 or hybrid torrents and export metadata. | Inspect peers, trackers, and verified pieces. Add or reannounce trackers, boost discovery, ban IPs, and merge compatible verified v1 pieces. Configure DHT, PEX, uTP, UPnP, interfaces, proxies and filters. | Set global and per-torrent bandwidth and seeding limits, schedule speed caps, recover stalled transfers, move or relink files, choose incomplete storage, and back up the queue and preferences. |

## Configure providers

| Feature | Setup |
| --- | --- |
| **TMDB** | Under **Settings → Media & playback** on Android or **Settings → Media** on Windows, enter your TMDB v3 API key or API Read Access Token. Torrent transfers and search work without TMDB. |
| **Online subtitles** | Enable the feature under Media settings and enter an OpenSubtitles.com API key, SubDL API key, or both. |
| **Torrent Search** | Android uses Knaben and Bitsearch. Droplet PC also includes YTS, EZTV, Nyaa.si, The Pirate Bay via apibay, and SolidTorrents. |
| **Torznab on Windows** | Under **Settings → Torrent search**, enter the Prowlarr indexer or Jackett Torznab API endpoint without query parameters. Put the API key in its own field. |
| **Stremio and Torrentio on Windows** | Enter an add-on URL ending in <code>/manifest.json</code>. Search by IMDb movie ID or episode ID, such as <code>tt1234567:1:2</code>, or start a torrent search from a matched Discover title or episode. Torrent-backed results can be added to the queue. |
| **RSS on Windows** | Enable the presets you want under **RSS feeds**. Film and classic TV entries use license labels from the Internet Archive. The games feed uses FOSS Torrents. |

[TMDB API setup](https://developer.themoviedb.org/docs/getting-started) · [OpenSubtitles API](https://opensubtitles.stoplight.io/docs/opensubtitles-api) · [SubDL API](https://subdl.com/developers) · [Prowlarr](https://wiki.servarr.com/en/prowlarr/search) · [Jackett](https://github.com/Jackett/Jackett) · [Stremio add-on protocol](https://github.com/Stremio/stremio-addon-sdk/blob/master/docs/protocol.md) · [Archive BitTorrents](https://archivesupport.zendesk.com/hc/en-us/articles/360004715251-Archive-BitTorrents) · [FOSS Torrents](https://fosstorrents.com/feed/)

## Build and verify

Build the [embedded helpers](tailnet/README.md) before packaging. The Windows and Android builds share a pinned Go module.

Use JDK 21 and Android SDK Platform 36.1. Windows packaging also requires WiX 3 on PATH and the Windows .NET Framework C# compiler.

~~~powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest
.\gradlew.bat :desktop:test :desktop:packageWindows
~~~

Use <code>:desktop:run</code> to start the Windows development launcher. For a build drive, keep the Android source and output on the same drive and use <code>dropletAndroidBuildDir</code> and <code>dropletDesktopBuildDir</code> to relocate the outputs.

<details>
<summary>Release packaging</summary>

1. Update the version in Android, Windows, release history, and the changelog.
2. Run the tests and build both release binaries. Sign the APK with the certificate already trusted by installed builds. Verify it with <code>apksigner verify --print-certs</code>.
3. Build the Windows release with <code>-PdropletMachineInstaller=true</code> for service support. Publish a stable <code>vVERSION</code> GitHub release with <code>Droplet-VERSION.apk</code> and <code>DropletDesktop-VERSION-windows-x64.exe</code>. Both clients verify GitHub’s release SHA-256 digest before updating.

For testing builds, publish a GitHub prerelease tagged <code>vVERSION-preview</code> with the same asset names and a higher Android version code. Each app offers previews through its opt-in update setting.

</details>

---

Created by **Ahmed Solah**. Built with Kotlin, Compose, JavaFX, and libtorrent4j.

[Changelog](CHANGELOG.md) · [Desktop verification](docs/desktop-verification.md) · [Report an issue](https://github.com/solah438-hub/droplet/issues)

Interface vectors are from [Lucide](https://lucide.dev/). Motion is adapted from [Animate UI](https://animate-ui.com/docs/icons/lucide-icons). [Lucide license](licenses/lucide.txt) · [Animate UI license](licenses/animate-ui.txt)

Device handoff uses the WebRTC native libraries on [Android](https://github.com/webrtc-sdk/android) and [Windows](https://github.com/devopvoid/webrtc-java). [WebRTC license](licenses/webrtc.txt) · [WebRTC patent grant](licenses/webrtc-patents.txt)
