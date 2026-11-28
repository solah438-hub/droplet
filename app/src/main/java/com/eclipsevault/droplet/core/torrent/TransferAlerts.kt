package com.eclipsevault.droplet.core.torrent

private val hashPlaceholder = Regex("(?:[a-f0-9]{40}|[a-f0-9]{64}|[a-z2-7]{32})", RegexOption.IGNORE_CASE)

internal fun transferAlertName(infoHash: String, vararg names: String?): String? =
    names.firstNotNullOfOrNull { candidate ->
        candidate?.trim()?.takeIf {
            it.isNotEmpty() && !it.equals(infoHash, ignoreCase = true) && !hashPlaceholder.matches(it)
        }
    }

// The payload counter excludes data found during a disk check or restored from resume data.
internal fun isTransferCompletion(
    hasMetadata: Boolean,
    finished: Boolean,
    wantedBytes: Long,
    completedBytes: Long,
    downloadedPayload: Long
): Boolean = hasMetadata && finished && wantedBytes > 0 &&
    completedBytes >= wantedBytes && downloadedPayload > 0
