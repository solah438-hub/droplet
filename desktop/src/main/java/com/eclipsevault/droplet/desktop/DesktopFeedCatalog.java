package com.eclipsevault.droplet.desktop;

import java.net.URI;
import java.util.List;

final class DesktopFeedCatalog {
    record Preset(String name, String description, String url) {}

    static final String GAMES = "https://fosstorrents.com/feed/game.xml";
    static final String GAME_TORRENTS = "https://fosstorrents.com/feed/torrents.xml";
    static final List<Preset> PRESETS = List.of(
        new Preset("Archive films", "Feature films with a Creative Commons or public-domain label",
            archive("feature_films")),
        new Preset("Archive classic TV", "Classic TV episodes with a Creative Commons or public-domain label",
            archive("classic_tv")),
        new Preset("FOSS Torrents games", "Open-source games with downloadable torrent files", GAMES)
    );

    private static String archive(String collection) {
        return "https://archive.org/advancedsearch.php?q=collection%3A" + collection +
            "&sort%5B%5D=publicdate+desc&rows=70&output=rss";
    }

    static boolean archivePreset(String url) {
        return PRESETS.stream().limit(2).anyMatch(preset -> preset.url().equals(url));
    }

    static String archiveTorrent(String link, String license, String description) {
        if (!license.matches("https?://creativecommons\\.org/(?:licenses/(?:by|by-sa|by-nd|by-nc|by-nc-sa|by-nc-nd)/|publicdomain/(?:zero|mark)/)[0-9.]+/?") ||
            !description.contains("Archive BitTorrent") ||
            !link.matches("https?://archive\\.org/details/[A-Za-z0-9_][A-Za-z0-9._-]{1,120}/?")) return "";
        String identifier = URI.create(link).getPath().replaceFirst("^/details/|/$", "");
        if (identifier.endsWith("/")) identifier = identifier.substring(0, identifier.length() - 1);
        return "https://archive.org/download/" + identifier + "/" + identifier + "_archive.torrent";
    }
}
