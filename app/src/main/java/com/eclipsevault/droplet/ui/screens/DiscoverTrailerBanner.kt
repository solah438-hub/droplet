package com.eclipsevault.droplet.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.view.View
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.eclipsevault.droplet.core.tmdb.TmdbVideoUi
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

private val youtubeVideoId = Regex("[a-zA-Z0-9_-]{11}")

internal fun discoverTrailerKey(videos: List<TmdbVideoUi>): String? =
    videos.asSequence()
        .filter { it.site.equals("YouTube", true) && it.type.equals("Trailer", true) && youtubeVideoId.matches(it.key) }
        .sortedByDescending { it.official }
        .firstOrNull()?.key

private enum class TrailerDisplay { ARTWORK, STARTING, PLAYING, UNAVAILABLE }

@Composable
internal fun DiscoverTrailerBanner(image: String, poster: String, videos: List<TmdbVideoUi>) {
    val key = remember(videos) { discoverTrailerKey(videos) }
    var display by remember(key) { mutableStateOf(TrailerDisplay.ARTWORK) }
    val context = LocalContext.current
    val palette = MaterialTheme.colorScheme
    val openExternal = {
        if (key != null) {
            display = TrailerDisplay.ARTWORK
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=$key")))
            }.onFailure { display = TrailerDisplay.UNAVAILABLE }
        }
        Unit
    }
    val active = display == TrailerDisplay.STARTING || display == TrailerDisplay.PLAYING
    BackHandler(enabled = active) { display = TrailerDisplay.ARTWORK }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val bannerHeight = (maxWidth * (9f / 16f)).coerceIn(200.dp, 425.dp)
        val posterWidth = (maxWidth * .29f).coerceIn(90.dp, 134.dp)
        val posterHeight = posterWidth * 1.5f
        val posterVisible = poster.isNotBlank() && !active
        val belowBanner by animateDpAsState(if (posterVisible) posterHeight / 2f else 0.dp, tween(200), label = "poster_space")
        Column(Modifier.fillMaxWidth()) {
            Box(Modifier.fillMaxWidth().height(bannerHeight + belowBanner)) {
                Box(Modifier.fillMaxWidth().height(bannerHeight).background(palette.surfaceContainerLow)) {
                    if (key != null && active) {
                        TrailerWebPlayer(
                            key = key,
                            background = palette.surfaceContainerLow,
                            onReady = { if (display == TrailerDisplay.STARTING) display = TrailerDisplay.PLAYING },
                            onFailure = { if (active) display = TrailerDisplay.UNAVAILABLE }
                        )
                    }
                    // The artwork covers the native player until YouTube is ready to show a picture.
                    if (display != TrailerDisplay.PLAYING) {
                        Box(Modifier.matchParentSize().background(palette.surfaceContainerLow)) {
                            if (image.isNotBlank()) DiscoverImage(image, Modifier.matchParentSize())
                            Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = .36f), Color.Transparent, palette.background)
                            )))
                        }
                    }
                    if (key != null && display == TrailerDisplay.ARTWORK) {
                        FilledTonalButton(onClick = { display = TrailerDisplay.STARTING },
                            modifier = Modifier.align(Alignment.TopStart).padding(16.dp)) {
                            Icon(Icons.Default.PlayArrow, null)
                            Spacer(Modifier.width(5.dp))
                            Text("Play trailer")
                        }
                    }
                    if (display == TrailerDisplay.STARTING) {
                        Surface(modifier = Modifier.align(Alignment.Center), shape = MaterialTheme.shapes.large) {
                            Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                Text("Starting trailer")
                            }
                        }
                    }
                    if (active) {
                        FilledTonalIconButton(
                            onClick = { display = TrailerDisplay.ARTWORK },
                            modifier = Modifier.align(Alignment.TopEnd).padding(10.dp)
                        ) { Icon(Icons.Default.Close, "Close trailer") }
                    }
                }
                androidx.compose.animation.AnimatedVisibility(
                    visible = posterVisible,
                    modifier = Modifier.align(Alignment.TopCenter).offset(y = bannerHeight - posterHeight / 2f),
                    enter = fadeIn(tween(180)) + scaleIn(initialScale = .94f),
                    exit = fadeOut(tween(140)) + scaleOut(targetScale = .94f)
                ) {
                    Surface(modifier = Modifier.size(posterWidth, posterHeight),
                        shape = RoundedCornerShape(14.dp), shadowElevation = 8.dp) {
                        DiscoverImage(poster, Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp)))
                    }
                }
            }
            if (key != null && (active || display == TrailerDisplay.UNAVAILABLE)) {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    if (display == TrailerDisplay.UNAVAILABLE) {
                        Text("The inline trailer couldn’t start.", color = palette.onSurfaceVariant)
                        TextButton(onClick = { display = TrailerDisplay.STARTING }) { Text("Retry trailer") }
                    }
                    TextButton(onClick = openExternal) { Text("Open trailer on YouTube") }
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun BoxScope.TrailerWebPlayer(
    key: String,
    background: Color,
    onReady: () -> Unit,
    onFailure: () -> Unit
) {
    val ready by rememberUpdatedState(onReady)
    val failed by rememberUpdatedState(onFailure)
    var webView by remember { mutableStateOf<WebView?>(null) }
    val owner = LocalLifecycleOwner.current
    AndroidView(
        modifier = Modifier.matchParentSize(),
        factory = { context ->
            WebView(context).apply {
                setBackgroundColor(background.toArgb())
                setLayerType(View.LAYER_TYPE_HARDWARE, null)
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.mediaPlaybackRequiresUserGesture = false
                webChromeClient = WebChromeClient()
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                        request.isForMainFrame

                    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                        if (request.isForMainFrame) failed()
                    }

                    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                        failed()
                        return true
                    }
                }
                val origin = "https://${context.packageName}"
                loadDataWithBaseURL("$origin/", discoverTrailerDocument(key, origin), "text/html", "UTF-8", null)
            }.also { webView = it }
        },
        onReset = null,
        onRelease = {
            it.stopLoading()
            it.destroy()
        },
        update = {}
    )
    DisposableEffect(owner, webView) {
        val view = webView
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                view?.evaluateJavascript("window.dropletPlayer?.pauseVideo()", null)
                view?.onPause()
            } else if (event == Lifecycle.Event.ON_RESUME) {
                view?.onResume()
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(webView) {
        val view = webView ?: return@LaunchedEffect
        val first = withTimeoutOrNull(16_000) { awaitTrailerState(view) }
        if (first == "playing" || first == "tap") {
            withTimeoutOrNull(700) {
                suspendCancellableCoroutine<Unit> { nextFrame ->
                    view.postVisualStateCallback(1, object : WebView.VisualStateCallback() {
                        override fun onComplete(requestId: Long) {
                            if (nextFrame.isActive) nextFrame.resume(Unit)
                        }
                    })
                }
            }
            ready()
        } else failed()
    }
}

private suspend fun awaitTrailerState(view: WebView): String {
    while (true) {
        val state = suspendCancellableCoroutine { result ->
            view.evaluateJavascript("window.dropletTrailerState || 'loading'") { value ->
                if (result.isActive) result.resume(value.trim('"'))
            }
        }
        if (state == "playing" || state == "tap" || state == "error") return state
        delay(160)
    }
}

internal fun discoverTrailerDocument(key: String, origin: String): String {
    require(youtubeVideoId.matches(key))
    require(origin.matches(Regex("https://[a-zA-Z0-9_.]+")))
    val url = "https://www.youtube.com/embed/$key?autoplay=1&amp;playsinline=1&amp;enablejsapi=1&amp;fs=0&amp;origin=${Uri.encode(origin)}"
    return """
        <!doctype html><html><head>
        <meta name="viewport" content="width=device-width, initial-scale=1">
        <style>html,body,iframe{width:100%;height:100%;margin:0;border:0;display:block;overflow:hidden;background:#101e2d}</style>
        <script>
          window.dropletTrailerState = 'loading';
          function onYouTubeIframeAPIReady() {
            window.dropletPlayer = new YT.Player('player', {events: {
              onReady: function(event) {
                if (event.target.getPlayerState() === YT.PlayerState.PLAYING) window.dropletTrailerState = 'playing';
                else event.target.playVideo();
              },
              onStateChange: function(event) {
                if (event.data === YT.PlayerState.PLAYING) window.dropletTrailerState = 'playing';
              },
              onAutoplayBlocked: function() { window.dropletTrailerState = 'tap'; },
              onError: function() { window.dropletTrailerState = 'error'; }
            }});
          }
        </script></head><body>
        <iframe id="player" src="$url" title="YouTube trailer" allow="autoplay; encrypted-media; picture-in-picture"
          referrerpolicy="strict-origin-when-cross-origin"></iframe>
        <script src="https://www.youtube.com/iframe_api"></script>
        </body></html>
    """.trimIndent()
}
