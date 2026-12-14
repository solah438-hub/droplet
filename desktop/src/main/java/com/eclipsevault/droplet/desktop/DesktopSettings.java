package com.eclipsevault.droplet.desktop;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

final class DesktopSettings {
    String downloadFolder = Path.of(System.getProperty("user.home"), "Downloads", "Droplet").toString();
    boolean downloadFolderConfirmed;
    String incompleteFolder = "";
    String watchFolder = "";
    boolean removeImported;
    String listenInterface = "";
    int listenPort = 6881;
    int downKiB;
    int upKiB;
    int activeDownloads = 4;
    int activeSeeds = 4;
    int connections = 200;
    int lowSpaceMiB = 512;
    int scheduledDownKiB;
    int scheduledUpKiB;
    String speedHours = "";
    String activeHours = "";
    boolean keepSeeding = true;
    double seedRatio;
    int seedMinutes;
    boolean removeAtSeedLimit;
    boolean dht = true;
    boolean pex = true;
    boolean lsd = true;
    boolean upnp = true;
    boolean utp = true;
    boolean validateTrackers = true;
    boolean anonymous;
    boolean acOnly;
    int minimumBattery = 15;
    boolean keepAwake;
    boolean recoverStalled;
    String defaultTrackers = "";
    String proxyHost = "";
    String proxyType = "none";
    int proxyPort = 1080;
    String proxyUser = "";
    String proxyPassword = "";
    boolean proxyTrackers = true;
    boolean proxyPeers = true;
    boolean proxyHostnames = true;
    boolean notifyComplete = true;
    boolean notifyErrors = true;
    String theme = "System";
    boolean dynamicColor;
    boolean compact;
    boolean mediaView = true;
    boolean livingTheme;
    String livingScene = "Tide";
    static final java.util.Set<String> LIVING_SCENES = java.util.Set.of(
        "Tide", "Aurora", "Dusk", "Ember Bloom", "Polar Glass", "Solar Eclipse");
    boolean motion = true;
    String tmdbKey = "";
    boolean discover = true;
    boolean subtitles;
    String opensubtitlesKey = "";
    String subdlKey = "";
    boolean directDownloads;
    boolean pairEnabled;
    String pairAddress = "";
    String internetAccess = "off";
    boolean startAtSignIn;
    boolean closeToTray;
    boolean idleStop;
    boolean vpnOnly;
    boolean wifiOnly;
    int meteredMiB;
    int activeTotal = 8;
    boolean sequential;
    boolean autoTrackers;
    boolean magnetClipboard = true;
    boolean randomPort;
    boolean webTrackers = true;
    String encryption = "Enabled";
    String ipFilter = "";
    String profile = "";
    long profileUntil;
    String rssUrl = "";
    String rssRule = "";
    boolean rssAutoAdd;
    java.util.List<FeedRule> feeds = new java.util.ArrayList<>();
    boolean dailyUpdates = true;
    boolean previewUpdates = true;
    Map<String, String> categories = defaultCategories();
    Map<String, String> downloadLocations = new LinkedHashMap<>();
    boolean autoCategoryFolders = true;
    String torznabUrl = "";
    String torznabKey = "";
    String stremioManifest = "";
    boolean searchGrid;

    void retainCredentialsFrom(DesktopSettings current) {
        tmdbKey = current.tmdbKey;
        opensubtitlesKey = current.opensubtitlesKey;
        subdlKey = current.subdlKey;
        if (!current.torznabKey.isBlank()) {
            torznabUrl = current.torznabUrl;
            torznabKey = current.torznabKey;
        } else torznabKey = "";
        stremioManifest = current.stremioManifest;
        proxyPassword = proxyHost.equals(current.proxyHost) && proxyPort == current.proxyPort &&
            proxyUser.equals(current.proxyUser) && proxyType.equals(current.proxyType) ? current.proxyPassword : "";
    }

    static Map<String, String> defaultCategories() {
        var result = new LinkedHashMap<String, String>();
        for (String name : java.util.List.of("Movies", "TV Shows", "Music", "Games", "Software", "Books")) {
            result.put(name, "");
        }
        return result;
    }

    Path downloadPath(String category) {
        Path root = Path.of(downloadFolder);
        String custom = categories.get(category);
        if (custom == null) return root;
        if (!custom.isBlank()) return Path.of(custom);
        if (!autoCategoryFolders) return root;
        if (category.isBlank() || category.equals(".") || category.endsWith(".") || category.endsWith(" ") ||
            category.matches(".*[<>:\\\"/\\\\|?*\\p{Cntrl}].*") ||
            category.matches("(?i)(CON|PRN|AUX|NUL|COM[1-9¹²³]|LPT[1-9¹²³])(\\..*)?")) {
            throw new IllegalArgumentException("Enter a valid folder name for category " + category);
        }
        return root.resolve(category);
    }
    Map<String, String> episodeLinks = new LinkedHashMap<>();
    record FeedRule(String url, String expression, boolean automatic, Boolean enabled) {
        FeedRule(String url, String expression, boolean automatic) { this(url, expression, automatic, true); }
        boolean active() { return !Boolean.FALSE.equals(enabled); }
        @Override public String toString() { return url + (automatic ? "  ·  auto-add" : ""); }
    }
}
