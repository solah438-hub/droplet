package com.eclipsevault.droplet

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.eclipsevault.droplet.core.torrent.TorrentDetailsUi
import com.eclipsevault.droplet.core.torrent.TorrentItemUi
import com.eclipsevault.droplet.core.torrent.TorrentState
import com.eclipsevault.droplet.ui.screens.TorrentPiecesTab
import com.eclipsevault.droplet.ui.theme.DropletTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h800dp")
class TorrentPiecesTabTest {
    @get:Rule val compose = createComposeRule()

    @Test fun mapReachesTheLastPartialPageAndDisclosesCoverage() {
        compose.setContent {
            DropletTheme { TorrentPiecesTab(details(total = 800, mapped = 420), includeBottomFooter = false) }
        }
        compose.onNodeWithText("50% verified").assertIsDisplayed()
        compose.onNodeWithText("Pieces 1–200").assertIsDisplayed()
        compose.onNodeWithContentDescription("Previous piece range").assertIsNotEnabled()
        val next = compose.onNodeWithContentDescription("Next piece range")
        next.performClick()
        compose.onNodeWithText("Pieces 201–400").assertIsDisplayed()
        next.performClick()
        compose.onNodeWithText("Pieces 401–420").assertIsDisplayed()
        compose.onNodeWithText("Map covers the first 420 of 800 pieces.").assertIsDisplayed()
        next.assertIsNotEnabled()
        compose.onNodeWithContentDescription("Previous piece range").performClick()
        compose.onNodeWithText("Pieces 201–400").assertIsDisplayed()
    }

    @Test fun missingMetadataGetsItsOwnState() {
        compose.setContent {
            DropletTheme { TorrentPiecesTab(details(total = 0, mapped = 0), includeBottomFooter = false) }
        }
        compose.onNodeWithText("Piece counts will appear after torrent metadata is available.").assertIsDisplayed()
        compose.onNodeWithContentDescription("Next piece range").assertDoesNotExist()
    }

    private fun details(total: Int, mapped: Int) = TorrentDetailsUi(
        summary = TorrentItemUi(
            infoHash = "test",
            name = "Linux ISO",
            state = TorrentState.PAUSED,
            progress = 0.5f,
            totalSizeBytes = 0,
            downloadedBytes = 0,
            uploadedBytes = 0,
            downloadSpeedBytes = 0,
            uploadSpeedBytes = 0,
            etaSeconds = 0,
            connectedSeeds = 0,
            totalSeeds = 0,
            connectedPeers = 0,
            totalPeers = 0,
            ratio = 0f,
            addedAtMillis = 0,
            savePath = "",
            sequential = false,
            firstLastPiecePriority = false
        ),
        magnetUri = "",
        comment = "",
        createdBy = "",
        creationDateMillis = 0,
        pieceLengthBytes = 262144,
        totalPieces = total,
        completedPieces = total / 2,
        wastedBytes = 0,
        activeTimeSeconds = 0,
        seedingTimeSeconds = 0,
        availability = 0f,
        downloadLimitKiB = 0,
        uploadLimitKiB = 0,
        files = emptyList(),
        trackers = emptyList(),
        peers = emptyList(),
        pieceCompletion = List(mapped) { it < total / 2 },
        pieceAvailability = List(mapped / 2) { it % 4 },
        speedHistory = emptyList()
    )
}
