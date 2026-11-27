package com.eclipsevault.droplet.ui.components

import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.eclipsevault.droplet.R
import com.eclipsevault.droplet.core.AppIdentity
import kotlinx.coroutines.delay

private val LaunchBackground = Color(0xFF030D1A)

@Composable
fun DropletSplashOverlay(visible: Boolean, onDismissFinished: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val reduceMotion = remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }
    LaunchedEffect(visible) {
        if (visible) {
            if (!reduceMotion) delay(700)
            onDismissFinished()
        }
    }

    AnimatedVisibility(
        visible = visible && !reduceMotion,
        enter = fadeIn(tween(100)),
        exit = fadeOut(tween(200)),
        modifier = modifier.fillMaxSize().testTag("droplet_splash")
    ) {
        BoxWithConstraints(Modifier.fillMaxSize().background(LaunchBackground)) {
            val landscape = maxWidth > maxHeight
            Image(
                painterResource(R.drawable.droplet_splash_art),
                contentDescription = null,
                modifier = if (landscape) {
                    Modifier.align(Alignment.CenterStart).fillMaxHeight().aspectRatio(2f / 3f)
                } else Modifier.fillMaxSize(),
                alignment = if (landscape) Alignment.Center else Alignment.TopCenter,
                contentScale = ContentScale.Crop
            )
            if (!landscape) {
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                    0f to Color.Transparent, 0.62f to Color.Transparent, 1f to LaunchBackground
                )))
            }
            Column(
                modifier = Modifier.align(if (landscape) Alignment.Center else Alignment.BottomCenter)
                    .navigationBarsPadding().padding(start = if (landscape) maxWidth / 3 else 0.dp, bottom = if (landscape) 0.dp else maxHeight * 0.17f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(AppIdentity.APP_NAME, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.SemiBold, color = Color.White)
                Text("BitTorrent for Android", style = MaterialTheme.typography.labelLarge, color = Color(0xFF9ADFF5))
            }
        }
    }
}

@Composable
fun AnimatedEmptyTorrentsVector(modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(R.drawable.droplet_empty_art),
        contentDescription = null,
        modifier = modifier.clip(MaterialTheme.shapes.extraLarge),
        contentScale = ContentScale.Crop
    )
}

@Composable
fun AnimatedDropletEmblemVector(modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(R.drawable.droplet_mark),
        contentDescription = null,
        modifier = modifier.clip(CircleShape),
        contentScale = ContentScale.Fit
    )
}

@Composable
fun AnimatedMediaPlaceholderVector(modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(R.drawable.droplet_media_art),
        contentDescription = null,
        modifier = modifier.clip(MaterialTheme.shapes.medium),
        contentScale = ContentScale.Crop
    )
}
