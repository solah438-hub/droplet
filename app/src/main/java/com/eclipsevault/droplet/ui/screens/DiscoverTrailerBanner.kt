package com.eclipsevault.droplet.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.eclipsevault.droplet.core.tmdb.TmdbVideoUi

private val videoId = Regex("[a-zA-Z0-9_-]{11}")

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun DiscoverTrailerBanner(image: String, videos: List<TmdbVideoUi>) {
    val trailer = videos.asSequence()
        .filter { it.site.equals("YouTube", true) && it.type.equals("Trailer", true) && videoId.matches(it.key) }
        .sortedByDescending { it.official }.firstOrNull()
    val key = trailer?.key
    var playing by remember(key) { mutableStateOf(false) }
    val context = LocalContext.current
    Column {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color(0xFF101E2D)), contentAlignment = Alignment.Center) {
            if (key != null && playing) {
                val path = "/embed/" + key
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            settings.mediaPlaybackRequiresUserGesture = false
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                                    request.isForMainFrame && !(request.url.scheme == "https" &&
                                        request.url.host == "www.youtube.com" && request.url.path == path)
                            }
                            loadUrl("https://www.youtube.com" + path + "?autoplay=1&playsinline=1",
                                mapOf("Referer" to "https://" + ctx.packageName + "/"))
                        }
                    },
                    onReset = null,
                    onRelease = { it.destroy() },
                    update = {}
                )
            } else {
                if (image.isNotBlank()) AsyncImage(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                if (key != null) FilledTonalButton(onClick = { playing = true }) {
                    Icon(Icons.Default.PlayArrow, null)
                    Spacer(Modifier.width(4.dp))
                    Text("Play trailer")
                }
            }
        }
        if (key != null && playing) TextButton(onClick = {
            playing = false
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=" + key)))
            }
        }, modifier = Modifier.padding(horizontal = 12.dp)) { Text("Open trailer on YouTube") }
    }
}
