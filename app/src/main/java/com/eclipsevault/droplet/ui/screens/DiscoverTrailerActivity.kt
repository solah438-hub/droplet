package com.eclipsevault.droplet.ui.screens

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.text.TextUtils
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.addCallback
import androidx.activity.enableEdgeToEdge
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

class DiscoverTrailerActivity : ComponentActivity() {
    private lateinit var root: FrameLayout
    private lateinit var content: LinearLayout
    private lateinit var videoHost: FrameLayout
    private lateinit var status: TextView
    private var player: WebView? = null
    private var fullscreen: FrameLayout? = null
    private var fullscreenCallback: WebChromeClient.CustomViewCallback? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val video = intent.getStringExtra(EXTRA_VIDEO)?.takeIf(youtubeVideoId::matches) ?: run {
            finish()
            return
        }
        val heading = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "Trailer" }
        val background = intent.getIntExtra(EXTRA_BACKGROUND, Color.BLACK)
        val foreground = intent.getIntExtra(EXTRA_FOREGROUND, Color.WHITE)
        val bars = if (ColorUtils.calculateLuminance(background) > .5) {
            SystemBarStyle.light(background, Color.BLACK)
        } else SystemBarStyle.dark(background)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        root = FrameLayout(this).apply { setBackgroundColor(background) }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)
        }
        val toolbar = LinearLayout(this).apply {
            gravity = android.view.Gravity.CENTER_VERTICAL
            addView(Button(context).apply {
                text = "Close"
                setOnClickListener { finish() }
            })
            addView(TextView(context).apply {
                text = heading
                setTextColor(foreground)
                textSize = 17f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(Button(context).apply {
                text = "YouTube"
                contentDescription = "Open trailer on YouTube"
                setOnClickListener { openYouTube(video) }
            })
        }
        status = TextView(this).apply {
            setTextColor(foreground)
            gravity = android.view.Gravity.CENTER
            text = "Loading trailer…"
        }
        videoHost = FrameLayout(this).apply { setBackgroundColor(background) }
        content.addView(toolbar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        content.addView(status, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        content.addView(videoHost, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        root.addView(content)
        ViewCompat.setOnApplyWindowInsetsListener(content) { view, insets ->
            val barsInsets = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(barsInsets.left, barsInsets.top, barsInsets.right, barsInsets.bottom)
            insets
        }
        setContentView(root)
        onBackPressedDispatcher.addCallback(this) {
            if (fullscreen != null) closeFullscreen() else finish()
        }
        loadPlayer(video, background)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun loadPlayer(video: String, background: Int) {
        val view = runCatching { WebView(this) }.getOrElse {
            showPlaybackError()
            return
        }
        player = view
        view.tag = WEB_VIEW_TAG
        view.setBackgroundColor(background)
        view.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            mediaPlaybackRequiresUserGesture = false
        }
        view.webChromeClient = object : WebChromeClient() {
            override fun onShowCustomView(customView: View, callback: CustomViewCallback) {
                if (fullscreen != null) {
                    callback.onCustomViewHidden()
                    return
                }
                val overlay = FrameLayout(this@DiscoverTrailerActivity).apply {
                    setBackgroundColor(Color.BLACK)
                    addView(customView, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
                }
                fullscreenCallback = callback
                fullscreen = overlay
                content.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                root.addView(overlay, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
                WindowCompat.getInsetsController(window, root).hide(WindowInsetsCompat.Type.systemBars())
            }

            override fun onHideCustomView() = closeFullscreen()
        }
        view.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                request.isForMainFrame

            override fun onPageFinished(view: WebView, url: String) {
                if (player === view && status.text.startsWith("Loading")) status.visibility = View.GONE
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame && player === view) showPlaybackError()
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                closeFullscreen()
                if (player === view) {
                    releasePlayer()
                    showPlaybackError()
                }
                return true
            }
        }
        videoHost.addView(view, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        val origin = "https://$packageName"
        view.loadDataWithBaseURL("$origin/", discoverTrailerDocument(video, origin), "text/html", "UTF-8", null)
    }

    private fun closeFullscreen() {
        val overlay = fullscreen ?: return
        val callback = fullscreenCallback
        fullscreen = null
        fullscreenCallback = null
        overlay.removeAllViews()
        root.removeView(overlay)
        content.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        WindowCompat.getInsetsController(window, root).show(WindowInsetsCompat.Type.systemBars())
        callback?.onCustomViewHidden()
    }

    private fun openYouTube(video: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=$video"))) }
            .onSuccess { finish() }
            .onFailure { Toast.makeText(this, "No app could open YouTube.", Toast.LENGTH_SHORT).show() }
    }

    private fun showPlaybackError() {
        status.text = "The trailer couldn’t load. Open it on YouTube."
        status.visibility = View.VISIBLE
    }

    override fun onResume() {
        super.onResume()
        player?.onResume()
    }

    override fun onPause() {
        player?.evaluateJavascript("window.dropletPlayer?.pauseVideo()", null)
        player?.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        closeFullscreen()
        releasePlayer()
        super.onDestroy()
    }

    private fun releasePlayer() {
        val view = player ?: return
        player = null
        videoHost.removeView(view)
        view.destroy()
    }

    companion object {
        internal const val WEB_VIEW_TAG = "discover_trailer_native_player"
        private const val EXTRA_VIDEO = "trailer_video"
        private const val EXTRA_TITLE = "trailer_title"
        private const val EXTRA_BACKGROUND = "trailer_background"
        private const val EXTRA_FOREGROUND = "trailer_foreground"

        internal fun intent(context: Context, video: String, title: String, background: Int, foreground: Int): Intent =
            Intent(context, DiscoverTrailerActivity::class.java)
                .putExtra(EXTRA_VIDEO, video)
                .putExtra(EXTRA_TITLE, title)
                .putExtra(EXTRA_BACKGROUND, background)
                .putExtra(EXTRA_FOREGROUND, foreground)
    }
}

internal fun discoverTrailerDocument(key: String, origin: String): String {
    require(youtubeVideoId.matches(key))
    require(origin.matches(Regex("https://[a-zA-Z0-9_.]+")))
    val url = "https://www.youtube.com/embed/$key?autoplay=1&amp;playsinline=1&amp;enablejsapi=1&amp;controls=1&amp;fs=1&amp;origin=${Uri.encode(origin)}"
    return """
        <!doctype html><html><head>
        <meta name="viewport" content="width=device-width, initial-scale=1">
        <style>html,body,iframe{width:100%;height:100%;margin:0;border:0;display:block;overflow:hidden;background:#101e2d}</style>
        <script>
          function onYouTubeIframeAPIReady() {
            window.dropletPlayer = new YT.Player('player');
          }
        </script></head><body>
        <iframe id="player" src="$url" title="YouTube trailer" allowfullscreen
          allow="autoplay; encrypted-media; fullscreen; picture-in-picture"
          referrerpolicy="strict-origin-when-cross-origin"></iframe>
        <script src="https://www.youtube.com/iframe_api"></script>
        </body></html>
    """.trimIndent()
}
