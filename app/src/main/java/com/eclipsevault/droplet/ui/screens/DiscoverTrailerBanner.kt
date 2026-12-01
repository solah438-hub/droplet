package com.eclipsevault.droplet.ui.screens

import com.eclipsevault.droplet.ui.icons.DropletIcons
import com.eclipsevault.droplet.ui.icons.DropletIcon as Icon
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.eclipsevault.droplet.core.tmdb.TmdbVideoUi

internal val youtubeVideoId = Regex("[a-zA-Z0-9_-]{11}")

internal fun discoverTrailerKey(videos: List<TmdbVideoUi>): String? =
    videos.asSequence()
        .filter { it.site.equals("YouTube", true) && it.type.equals("Trailer", true) && youtubeVideoId.matches(it.key) }
        .sortedByDescending { it.official }
        .firstOrNull()?.key

@Composable
internal fun DiscoverTrailerBanner(title: String, image: String, poster: String, videos: List<TmdbVideoUi>) {
    val key = remember(videos) { discoverTrailerKey(videos) }
    val context = LocalContext.current
    val palette = MaterialTheme.colorScheme

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val bannerHeight = (maxWidth * (9f / 16f)).coerceIn(200.dp, 425.dp)
        val posterWidth = (maxWidth * .29f).coerceIn(90.dp, 134.dp)
        val posterHeight = posterWidth * 1.5f
        val belowBanner = if (poster.isNotBlank()) posterHeight / 2f else 0.dp
        Box(Modifier.fillMaxWidth().height(bannerHeight + belowBanner)) {
            Box(Modifier.fillMaxWidth().height(bannerHeight).background(palette.surfaceContainerLow)) {
                if (image.isNotBlank()) DiscoverImage(image, Modifier.matchParentSize())
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                    listOf(Color.Black.copy(alpha = .36f), Color.Transparent, palette.background)
                )))
                if (key != null) {
                    FilledTonalButton(
                        onClick = {
                            context.startActivity(DiscoverTrailerActivity.intent(
                                context, key, title, palette.background.toArgb(), palette.onBackground.toArgb()
                            ))
                        },
                        modifier = Modifier.align(Alignment.TopStart).padding(16.dp)
                    ) {
                        Icon(DropletIcons.PlayArrow, null)
                        Spacer(Modifier.width(5.dp))
                        Text("Play trailer")
                    }
                }
            }
            if (poster.isNotBlank()) {
                val shape = RoundedCornerShape(14.dp)
                Surface(
                    modifier = Modifier.align(Alignment.TopCenter).offset(y = bannerHeight - posterHeight / 2f)
                        .size(posterWidth, posterHeight),
                    shape = shape,
                    shadowElevation = 8.dp
                ) {
                    DiscoverImage(poster, Modifier.fillMaxSize().clip(shape))
                }
            }
        }
    }
}
