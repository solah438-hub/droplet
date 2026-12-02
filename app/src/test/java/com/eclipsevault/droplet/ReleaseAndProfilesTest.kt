package com.eclipsevault.droplet

import com.eclipsevault.droplet.core.update.GithubAsset
import com.eclipsevault.droplet.core.update.GithubRelease
import com.eclipsevault.droplet.core.update.updateFor
import com.eclipsevault.droplet.data.settings.DropletSettings
import com.eclipsevault.droplet.data.settings.TransferProfile
import com.eclipsevault.droplet.data.settings.activeTransferProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ReleaseAndProfilesTest {
    private val asset = GithubAsset(
        name = "Droplet-1.10.0.apk",
        url = "https://github.com/solah438-hub/droplet/releases/download/v1.10.0/Droplet-1.10.0.apk",
        digest = "sha256:" + "a".repeat(64),
        size = 1_024
    )
    private val release = GithubRelease("v1.10.0", assets = listOf(asset))

    @Test
    fun stableReleaseRequiresANewerVersionAndMatchingAsset() {
        assertEquals("1.10.0", release.updateFor("1.9.9")?.version)
        assertNotNull(release.updateFor("1.2.0"))
        assertNull(release.updateFor("1.10.0"))
        assertNull(release.updateFor("2.0.0"))
        assertNull(release.copy(prerelease = true).updateFor("1.9.9"))
        assertNull(release.copy(assets = listOf(asset.copy(digest = null))).updateFor("1.9.9"))
        assertNull(release.copy(assets = listOf(asset.copy(url = asset.url.replace("github.com", "example.org")))).updateFor("1.9.9"))
    }

    @Test
    fun previewUpdatesRequireOptInAndTheVersionedPreviewTag() {
        val preview = release.copy(tag = "v1.10.0-preview", prerelease = true, assets = listOf(
            asset.copy(url = asset.url.replace("/v1.10.0/", "/v1.10.0-preview/"))
        ))
        assertNull(preview.updateFor("1.9.9"))
        assertEquals("1.10.0", preview.updateFor("1.9.9", includePreviews = true)?.version)
        assertNull(preview.updateFor("1.10.0", includePreviews = true))
        assertNull(preview.copy(draft = true).updateFor("1.9.9", includePreviews = true))
        assertNull(preview.copy(assets = listOf(asset)).updateFor("1.9.9", includePreviews = true))
    }

    @Test
    fun expiringProfileReturnsToPreviousProfileThenStandardSettings() {
        val settings = DropletSettings(
            transferProfileId = TransferProfile.TRAVEL.name,
            transferProfileExpires = 100L,
            previousTransferProfileId = TransferProfile.BATTERY.name,
            previousTransferProfileExpires = 200L
        )
        assertEquals(TransferProfile.TRAVEL, settings.activeTransferProfile(50L))
        assertEquals(TransferProfile.BATTERY, settings.activeTransferProfile(150L))
        assertNull(settings.activeTransferProfile(200L))
    }
}
