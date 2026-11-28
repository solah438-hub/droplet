package com.eclipsevault.droplet.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.eclipsevault.droplet.core.Formatters
import com.eclipsevault.droplet.core.torrent.TorrentDetailsUi
import com.eclipsevault.droplet.ui.components.FloatingNavFooterSpacer
import com.eclipsevault.droplet.ui.theme.DropletThemeTokens
import com.eclipsevault.droplet.ui.theme.MonoTelemetryStyle
import com.eclipsevault.droplet.ui.theme.livingSurfaceColor

private const val PIECE_COLUMNS = 20
private const val PIECES_PER_PAGE = PIECE_COLUMNS * 10

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TorrentPiecesTab(details: TorrentDetailsUi, includeBottomFooter: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val semantic = DropletThemeTokens.semantic
    val total = details.totalPieces.coerceAtLeast(0)
    val verified = details.completedPieces.coerceIn(0, total)
    val mapSize = minOf(details.pieceCompletion.size, total)
    val pageCount = (mapSize + PIECES_PER_PAGE - 1) / PIECES_PER_PAGE
    var requestedPage by rememberSaveable(details.summary.infoHash) { mutableIntStateOf(0) }
    val page = requestedPage.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
    val first = page * PIECES_PER_PAGE
    val end = minOf(first + PIECES_PER_PAGE, mapSize)
    val verifiedColor = semantic.seeding
    val abundantColor = scheme.primary
    val rareColor = semantic.checking
    val missingColor = scheme.outlineVariant
    val unknownColor = scheme.surfaceContainerHighest
    val cardColors = CardDefaults.cardColors(
        containerColor = livingSurfaceColor(scheme.surfaceContainerLow),
        contentColor = scheme.onSurface
    )
    val border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.55f))

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Card(modifier = Modifier.fillMaxWidth(), colors = cardColors, border = border) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Piece verification", style = MaterialTheme.typography.titleMedium)
                if (total == 0) {
                    Text(
                        "Piece counts will appear after torrent metadata is available.",
                        color = scheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium
                    )
                } else {
                    Text("${verified.toLong() * 100 / total}% verified", style = MaterialTheme.typography.headlineSmall)
                    LinearProgressIndicator(
                        progress = { verified.toFloat() / total },
                        modifier = Modifier.fillMaxWidth(),
                        color = verifiedColor
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(24.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PiecesMetric("Verified", "$verified of $total")
                        PiecesMetric("Remaining", (total - verified).toString())
                        if (details.pieceLengthBytes > 0) {
                            PiecesMetric("Piece size", Formatters.formatBytes(details.pieceLengthBytes.toLong()))
                        }
                    }
                }
            }
        }

        if (total > 0) {
            Card(modifier = Modifier.fillMaxWidth(), colors = cardColors, border = border) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Piece map", style = MaterialTheme.typography.titleMedium)
                    if (mapSize == 0) {
                        Text(
                            "Piece map data is unavailable.",
                            color = scheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Pieces ${first + 1}–$end", style = MaterialTheme.typography.titleSmall)
                                if (pageCount > 1) {
                                    Text("Page ${page + 1} of $pageCount", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            if (pageCount > 1) {
                                IconButton(onClick = { requestedPage = page - 1 }, enabled = page > 0) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Previous piece range")
                                }
                                IconButton(onClick = { requestedPage = page + 1 }, enabled = page + 1 < pageCount) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Next piece range")
                                }
                            }
                        }

                        val visibleVerified = details.pieceCompletion.subList(first, end).count { it }
                        val colors = (first until end).map { index ->
                            val peers = details.pieceAvailability.getOrNull(index)
                            when {
                                details.pieceCompletion[index] -> verifiedColor
                                peers == null -> unknownColor
                                peers >= 3 -> abundantColor
                                peers > 0 -> rareColor
                                else -> missingColor
                            }
                        }
                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            PieceRangeGrid(colors, "$visibleVerified of ${end - first} pieces verified in this range")
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PiecesLegend(verifiedColor, "Verified")
                            PiecesLegend(abundantColor, "3+ peers")
                            PiecesLegend(rareColor, "1–2 peers")
                            PiecesLegend(missingColor, "0 peers")
                            if (details.pieceAvailability.size < mapSize) {
                                PiecesLegend(unknownColor, "Availability unknown")
                            }
                        }
                        if (mapSize < total) {
                            Text(
                                "Map covers the first $mapSize of $total pieces.",
                                color = scheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }
        }

        if (includeBottomFooter) FloatingNavFooterSpacer()
    }
}

@Composable
private fun PiecesMetric(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MonoTelemetryStyle)
    }
}

@Composable
private fun PieceRangeGrid(colors: List<Color>, description: String) {
    val rows = (colors.size + PIECE_COLUMNS - 1) / PIECE_COLUMNS
    Canvas(
        modifier = Modifier
            .widthIn(max = 520.dp)
            .fillMaxWidth()
            .aspectRatio(PIECE_COLUMNS.toFloat() / rows)
            .semantics { contentDescription = description }
    ) {
        val pitch = minOf(size.width / PIECE_COLUMNS, size.height / rows)
        val cell = pitch - minOf(2.dp.toPx(), pitch * 0.2f)
        val corner = CornerRadius(cell * 0.22f)
        colors.forEachIndexed { index, color ->
            drawRoundRect(
                color = color,
                topLeft = Offset(index % PIECE_COLUMNS * pitch, index / PIECE_COLUMNS * pitch),
                size = Size(cell, cell),
                cornerRadius = corner
            )
        }
    }
}

@Composable
private fun PiecesLegend(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(modifier = Modifier.size(10.dp).background(color, RoundedCornerShape(2.dp)))
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
