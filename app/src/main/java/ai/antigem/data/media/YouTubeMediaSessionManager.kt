package ai.antigem.data.media

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.widget.FrameLayout
import coil.imageLoader
import coil.request.ImageRequest
import ai.antigem.MainActivity
import ai.antigem.R
import ai.antigem.i18n.L
import ai.antigem.ui.browser.BrowserSessionManager
import ai.antigem.ui.components.MarkdownBlock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Singleton manager that retains active YouTube / browser WebView playback across Compose recycling,
 * minimizing, and screen-off states, and maintains the Android MediaSession, Foreground Service,
 * and System/Lockscreen Media Notification with full playback controls (Play, Pause, Next, Previous).
 */
object YouTubeMediaSessionManager {
    private const val TAG = "YouTubeMediaSession"
    private const val CHANNEL_ID = "antigravity_youtube_playback"
    internal const val NOTIFICATION_ID = 8092

    const val ACTION_YT_PLAY = "com.antigem.action.YT_PLAY"
    const val ACTION_YT_PAUSE = "com.antigem.action.YT_PAUSE"
    const val ACTION_YT_NEXT = "com.antigem.action.YT_NEXT"
    const val ACTION_YT_PREV = "com.antigem.action.YT_PREV"
    const val ACTION_YT_STOP = "com.antigem.action.YT_STOP"

    private const val EXTRA_OPEN_BROWSER_TOKEN = "ai.antigem.media.open_browser_token"

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var appContext: Context? = null

    private fun runOnMainThread(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            try { block() } catch (e: Throwable) { Log.e(TAG, "Error on main thread", e) }
        } else {
            mainHandler.post {
                try { block() } catch (e: Throwable) { Log.e(TAG, "Error on main thread", e) }
            }
        }
    }

    @Volatile
    private var activeWebView: WebView? = null
    @Volatile
    private var activeTabId: String? = null
    @Volatile
    private var activeVideoId: String? = null
    @Volatile
    private var activeTitle: String = L.media.youTubeMediaSessionManager.youtubeVideo
    @Volatile
    private var activeArtist: String = "YouTube"
    @Volatile
    private var activeUrl: String? = null
    @Volatile
    private var activeThumbnailUrl: String? = null
    @Volatile
    private var activeDurationMs: Long = 0L
    @Volatile
    private var activePositionMs: Long = 0L
    @Volatile
    private var isPlaying: Boolean = false
    @Volatile
    private var isBrowserMedia: Boolean = false
    @Volatile
    private var openBrowserToken: String? = null

    private var thumbnailBitmap: Bitmap? = null
    private var thumbnailGeneration: Long = 0L
    private var lastMetadataSignature: String? = null
    private var lastTimeSyncElapsedMs: Long = 0L

    private var mediaSession: MediaSession? = null
    private var isReceiverRegistered = false

    private val mediaActionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                ACTION_YT_PLAY -> play()
                ACTION_YT_PAUSE -> pause()
                ACTION_YT_NEXT -> next()
                ACTION_YT_PREV -> previous()
                ACTION_YT_STOP -> release()
                AudioManager.ACTION_AUDIO_BECOMING_NOISY -> if (isPlaying) pause()
            }
        }
    }

    data class ActiveVideoPlayback(
        val videoId: String,
        val title: String,
        val isPlaying: Boolean,
        val positionMs: Long,
        val durationMs: Long,
        val thumbnailUrl: String?,
        val isBrowserMedia: Boolean = false
    )

    private val _playbackState = MutableStateFlow<ActiveVideoPlayback?>(null)
    val playbackState: StateFlow<ActiveVideoPlayback?> = _playbackState.asStateFlow()

    private fun syncPlaybackState() {
        val id = activeVideoId
        if (id == null) {
            _playbackState.value = null
        } else {
            _playbackState.value = ActiveVideoPlayback(
                videoId = id,
                title = activeTitle,
                isPlaying = isPlaying,
                positionMs = activePositionMs,
                durationMs = activeDurationMs,
                thumbnailUrl = activeThumbnailUrl,
                isBrowserMedia = isBrowserMedia
            )
        }
    }

    fun getActiveVideoId(): String? = activeVideoId

    fun isVideoActive(videoId: String): Boolean = !isBrowserMedia && activeVideoId == videoId && activeWebView != null

    fun hasActiveSession(): Boolean = mediaSession != null && activeWebView != null

    fun isCurrentlyPlaying(): Boolean = isPlaying

    fun isTrackedBrowserWebView(webView: WebView): Boolean = isBrowserMedia && activeWebView === webView

    fun handleNotificationIntent(intent: Intent?): Boolean {
        val token = intent?.getStringExtra(EXTRA_OPEN_BROWSER_TOKEN) ?: return false
        intent.removeExtra(EXTRA_OPEN_BROWSER_TOKEN)
        val expected = openBrowserToken ?: return false
        if (!isBrowserMedia || token != expected) return false
        activeTabId?.let { BrowserSessionManager.instance.switchTab(it) }
        return true
    }

    @Volatile
    private var customViewHandler: ((android.view.View, WebChromeClient.CustomViewCallback) -> Unit)? = null
    @Volatile
    private var hideCustomViewHandler: (() -> Unit)? = null

    fun updateCallbacks(
        onCustomView: ((android.view.View, WebChromeClient.CustomViewCallback) -> Unit)?,
        onHideCustomView: (() -> Unit)?
    ) {
        customViewHandler = onCustomView
        hideCustomViewHandler = onHideCustomView
    }

    class KeepAliveWebView(context: Context) : WebView(context) {
        override fun onWindowVisibilityChanged(visibility: Int) {
            // Prevent Chromium from auto-pausing playback when scrolled offscreen or when app is minimized
            super.onWindowVisibilityChanged(android.view.View.VISIBLE)
        }

        override fun onVisibilityChanged(changedView: android.view.View, visibility: Int) {
            super.onVisibilityChanged(changedView, android.view.View.VISIBLE)
        }

        override fun dispatchWindowVisibilityChanged(visibility: Int) {
            super.dispatchWindowVisibilityChanged(android.view.View.VISIBLE)
        }
    }

    @Volatile
    private var parkHolder: FrameLayout? = null

    private fun getOrCreateParkHolder(activity: Activity): FrameLayout {
        val existing = parkHolder
        if (existing != null && existing.parent != null) {
            return existing
        }
        val decorView = activity.window.decorView as? ViewGroup ?: (activity.findViewById(android.R.id.content) as? ViewGroup)
        val holder = FrameLayout(activity).apply {
            layoutParams = ViewGroup.LayoutParams(1, 1)
            visibility = android.view.View.VISIBLE
            alpha = 0f
        }
        decorView?.addView(holder)
        parkHolder = holder
        return holder
    }

    /**
     * Park the active WebView in a tiny invisible container attached to the Window
     * so that Chromium never considers it detached when scrolled offscreen.
     */
    fun parkActivePlayer(context: Context) {
        if (isBrowserMedia) return
        val wv = activeWebView ?: return
        val activity = (context as? Activity)
            ?: (wv.context as? Activity)
            ?: ((context as? android.content.ContextWrapper)?.baseContext as? Activity)
        if (activity != null && !activity.isFinishing && !activity.isDestroyed) {
            try {
                (wv.parent as? ViewGroup)?.removeView(wv)
                val holder = getOrCreateParkHolder(activity)
                if (wv.parent != holder) {
                    holder.addView(wv)
                }
            } catch (e: Exception) {
                Log.d(TAG, "Failed to park active player: ${e.message}")
            }
        }
    }

    /**
     * Obtains or creates a cached WebView for seamless playback without getting destroyed by LazyColumn scrolling.
     */
    @SuppressLint("SetJavaScriptEnabled")
    fun getOrCreatePlayer(
        context: Context,
        video: MarkdownBlock.YouTubeVideo,
        onCustomView: ((android.view.View, WebChromeClient.CustomViewCallback) -> Unit)? = null,
        onHideCustomView: (() -> Unit)? = null
    ): WebView {
        customViewHandler = onCustomView
        hideCustomViewHandler = onHideCustomView

        val current = activeWebView
        if (!isBrowserMedia && current != null && activeVideoId == video.videoId) {
            (current.parent as? ViewGroup)?.removeView(current)
            return current
        }

        // Clean up any previously playing video
        release()

        customViewHandler = onCustomView
        hideCustomViewHandler = onHideCustomView

        val appCtx = context.applicationContext
        activeTabId = null
        activeVideoId = video.videoId
        activeTitle = video.title?.takeIf { it.isNotBlank() } ?: L.media.youTubeMediaSessionManager.youtubeVideo
        activeArtist = "YouTube"
        activeUrl = "https://www.youtube.com/watch?v=${video.videoId}"
        activeThumbnailUrl = video.customThumbnailUrl?.takeIf { it.isNotBlank() }
            ?: "https://img.youtube.com/vi/${video.videoId}/hqdefault.jpg"
        thumbnailBitmap = null
        lastMetadataSignature = null
        thumbnailGeneration++

        initMediaSession(appCtx)
        loadThumbnailAsync(appCtx, activeThumbnailUrl, thumbnailGeneration)

        val webView = KeepAliveWebView(appCtx).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(android.graphics.Color.BLACK)
            isNestedScrollingEnabled = false
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                mediaPlaybackRequiresUserGesture = false
                loadWithOverviewMode = true
                useWideViewPort = true
                allowFileAccess = true
                allowContentAccess = true
            }

            android.webkit.CookieManager.getInstance().setAcceptCookie(true)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            }

            setOnTouchListener { v, event ->
                when (event.action) {
                    android.view.MotionEvent.ACTION_DOWN,
                    android.view.MotionEvent.ACTION_MOVE -> {
                        v.parent?.requestDisallowInterceptTouchEvent(true)
                    }
                    android.view.MotionEvent.ACTION_UP,
                    android.view.MotionEvent.ACTION_CANCEL -> {
                        v.parent?.requestDisallowInterceptTouchEvent(false)
                    }
                }
                false
            }

            webChromeClient = object : WebChromeClient() {
                override fun onShowCustomView(view: android.view.View, callback: CustomViewCallback) {
                    customViewHandler?.invoke(view, callback)
                }

                override fun onHideCustomView() {
                    hideCustomViewHandler?.invoke()
                }
            }

            webViewClient = object : android.webkit.WebViewClient() {
                // as with no client: a page that leaves the player (a "Watch on YouTube" tap) opens in its own app
                override fun shouldOverrideUrlLoading(view: WebView, request: android.webkit.WebResourceRequest): Boolean {
                    if (!request.isForMainFrame) return false
                    runCatching {
                        view.context.startActivity(Intent(Intent.ACTION_VIEW, request.url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                    return true
                }

                // all of the app's WebViews share one renderer: a death left unhandled makes Chromium kill the whole
                // app. This player can't be used again: it is forgotten (the next play builds a new one) and destroyed
                override fun onRenderProcessGone(view: WebView, detail: android.webkit.RenderProcessGoneDetail): Boolean {
                    runOnMainThread {
                        if (activeWebView === view) {
                            activeWebView = null
                            activeVideoId = null
                            release()
                        }
                    }
                    ai.antigem.ui.components.ChatWebViewCache.destroyView(view, rendererAlive = false)
                    return true
                }
            }

            addJavascriptInterface(
                YouTubeMediaJsInterface(
                    onStateChange = { state, currentTimeMs, durationMs ->
                        handlePlayerState(appCtx, state, currentTimeMs, durationMs)
                    },
                    onTimeUpdate = { currentTimeMs, durationMs ->
                        handleTimeUpdate(appCtx, currentTimeMs, durationMs)
                    }
                ),
                "AndroidMedia"
            )

            val embedHtml = buildYouTubeHtml(video.videoId)
            tag = embedHtml
            loadDataWithBaseURL("https://www.youtube-nocookie.com", embedHtml, "text/html", "UTF-8", null)
        }

        activeWebView = webView
        syncPlaybackState()
        return webView
    }

    private fun buildYouTubeHtml(videoId: String): String {
        return """
        <!DOCTYPE html>
        <html>
        <head>
          <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
          <style>
            * { margin: 0; padding: 0; box-sizing: border-box; background: #000; }
            html, body { width: 100%; height: 100%; overflow: hidden; background: #000; }
            #player { width: 100%; height: 100%; border: none; }
          </style>
        </head>
        <body>
          <div id="player"></div>
          <script>
            // Override Page Visibility & Focus APIs to prevent YouTube from auto-pausing on scroll or background
            try {
              Object.defineProperty(document, 'hidden', { get: function() { return false; } });
              Object.defineProperty(document, 'visibilityState', { get: function() { return 'visible'; } });
              Object.defineProperty(document, 'webkitHidden', { get: function() { return false; } });
              Object.defineProperty(document, 'webkitVisibilityState', { get: function() { return 'visible'; } });
            } catch(e) {}

            ['visibilitychange', 'webkitvisibilitychange', 'blur', 'focusout', 'pagehide'].forEach(function(evt) {
              window.addEventListener(evt, function(e) { e.stopImmediatePropagation(); }, true);
              document.addEventListener(evt, function(e) { e.stopImmediatePropagation(); }, true);
            });

            var tag = document.createElement('script');
            tag.src = "https://www.youtube.com/iframe_api";
            var firstScriptTag = document.getElementsByTagName('script')[0];
            firstScriptTag.parentNode.insertBefore(tag, firstScriptTag);

            var player;
            function onYouTubeIframeAPIReady() {
              player = new YT.Player('player', {
                videoId: '$videoId',
                playerVars: {
                  'autoplay': 1,
                  'playsinline': 1,
                  'rel': 0,
                  'modestbranding': 1,
                  'fs': 1,
                  'enablejsapi': 1,
                  'origin': 'https://www.youtube-nocookie.com'
                },
                events: {
                  'onReady': onPlayerReady,
                  'onStateChange': onPlayerStateChange
                }
              });
            }

            var timeInterval;
            function onPlayerReady(event) {
              try {
                var duration = player.getDuration();
                if (window.AndroidMedia) {
                  window.AndroidMedia.onPlayerReady(duration);
                }
              } catch(e) {}
            }

            function onPlayerStateChange(event) {
              try {
                var state = event.data;
                var currentTime = player.getCurrentTime();
                var duration = player.getDuration();
                if (window.AndroidMedia) {
                  window.AndroidMedia.onPlayerStateChange(state, currentTime, duration);
                }
                if (state === 1) {
                  startProgressTracker();
                } else {
                  stopProgressTracker();
                }
              } catch(e) {}
            }

            function startProgressTracker() {
              stopProgressTracker();
              timeInterval = setInterval(function() {
                try {
                  if (player && window.AndroidMedia) {
                    window.AndroidMedia.onTimeUpdate(player.getCurrentTime(), player.getDuration());
                  }
                } catch(e) {}
              }, 1000);
            }

            function stopProgressTracker() {
              if (timeInterval) {
                clearInterval(timeInterval);
                timeInterval = null;
              }
            }
          </script>
        </body>
        </html>
        """.trimIndent()
    }

    private fun initMediaSession(context: Context) {
        appContext = context.applicationContext
        if (mediaSession != null) {
            mediaSession?.isActive = true
            return
        }

        ensureChannelCreated(context)
        registerReceiver(context)

        mediaSession = MediaSession(context.applicationContext, "AntiGemYouTubeMedia").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() {
                    runOnMainThread { play() }
                }

                override fun onPause() {
                    runOnMainThread { pause() }
                }

                override fun onSkipToNext() {
                    runOnMainThread { next() }
                }

                override fun onSkipToPrevious() {
                    runOnMainThread { previous() }
                }

                override fun onSeekTo(pos: Long) {
                    runOnMainThread { seekTo(pos) }
                }

                override fun onStop() {
                    runOnMainThread { release() }
                }

                override fun onMediaButtonEvent(mediaButtonIntent: Intent): Boolean {
                    @Suppress("DEPRECATION")
                    val event = mediaButtonIntent.getParcelableExtra<KeyEvent>(Intent.EXTRA_KEY_EVENT)
                        ?: return super.onMediaButtonEvent(mediaButtonIntent)
                    if (event.action != KeyEvent.ACTION_UP) {
                        return when (event.keyCode) {
                            KeyEvent.KEYCODE_MEDIA_PLAY,
                            KeyEvent.KEYCODE_MEDIA_PAUSE,
                            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                            KeyEvent.KEYCODE_HEADSETHOOK,
                            KeyEvent.KEYCODE_MEDIA_NEXT,
                            KeyEvent.KEYCODE_MEDIA_PREVIOUS,
                            KeyEvent.KEYCODE_MEDIA_STOP -> true
                            else -> super.onMediaButtonEvent(mediaButtonIntent)
                        }
                    }
                    return when (event.keyCode) {
                        KeyEvent.KEYCODE_MEDIA_PLAY -> {
                            runOnMainThread { play() }
                            true
                        }
                        KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                            runOnMainThread { pause() }
                            true
                        }
                        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK -> {
                            runOnMainThread { if (isPlaying) pause() else play() }
                            true
                        }
                        KeyEvent.KEYCODE_MEDIA_NEXT -> {
                            runOnMainThread { next() }
                            true
                        }
                        KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                            runOnMainThread { previous() }
                            true
                        }
                        KeyEvent.KEYCODE_MEDIA_STOP -> {
                            runOnMainThread { release() }
                            true
                        }
                        else -> super.onMediaButtonEvent(mediaButtonIntent)
                    }
                }
            }, mainHandler)
            @Suppress("DEPRECATION")
            setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS or MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS)
            isActive = true
        }
    }

    private fun registerReceiver(context: Context) {
        if (!isReceiverRegistered) {
            val filter = IntentFilter().apply {
                addAction(ACTION_YT_PLAY)
                addAction(ACTION_YT_PAUSE)
                addAction(ACTION_YT_NEXT)
                addAction(ACTION_YT_PREV)
                addAction(ACTION_YT_STOP)
                addAction(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.applicationContext.registerReceiver(mediaActionReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                context.applicationContext.registerReceiver(mediaActionReceiver, filter)
            }
            isReceiverRegistered = true
        }
    }

    private fun wakeBrowserWebView(wv: WebView) {
        appContext?.let { MediaPlaybackService.pulseWakeLock(it) }
        runCatching {
            wv.onResume()
            wv.resumeTimers()
        }
    }

    fun play() {
        runOnMainThread {
            val wv = activeWebView ?: return@runOnMainThread
            if (isBrowserMedia) {
                wakeBrowserWebView(wv)
                wv.evaluateJavascript(
                    """
                    (function() {
                      if (window.__antiGemMediaControl) { window.__antiGemMediaControl('play'); return; }
                      var v = document.querySelector('#movie_player video, video, audio');
                      if (v) { if (v.ended) v.currentTime = 0; v.play(); }
                    })();
                    """.trimIndent(),
                    null
                )
            } else {
                appContext?.let { MediaPlaybackService.pulseWakeLock(it) }
                runCatching {
                    wv.onResume()
                    wv.resumeTimers()
                }
                wv.evaluateJavascript("if (player && player.playVideo) { player.playVideo(); }", null)
            }
        }
    }

    fun pause() {
        runOnMainThread {
            val wv = activeWebView ?: return@runOnMainThread
            if (isBrowserMedia) {
                wv.evaluateJavascript(
                    """
                    (function() {
                      if (window.__antiGemMediaControl) { window.__antiGemMediaControl('pause'); return; }
                      document.querySelectorAll('video, audio').forEach(function(m) { try { m.pause(); } catch(e) {} });
                    })();
                    """.trimIndent(),
                    null
                )
            } else {
                wv.evaluateJavascript("if (player && player.pauseVideo) { player.pauseVideo(); }", null)
            }
        }
    }

    fun next() {
        runOnMainThread {
            val wv = activeWebView ?: return@runOnMainThread
            if (!isBrowserMedia) return@runOnMainThread
            wakeBrowserWebView(wv)
            wv.evaluateJavascript(
                """
                (function() {
                  if (window.__antiGemMediaControl) { window.__antiGemMediaControl('next'); return; }
                  var mp = document.getElementById('movie_player');
                  if (mp && typeof mp.nextVideo === 'function') { mp.nextVideo(); return; }
                  var btn = document.querySelector('.ytp-next-button, .next-button, button[aria-label*="Next" i]');
                  if (btn) btn.click();
                })();
                """.trimIndent(),
                null
            )
        }
    }

    fun previous() {
        runOnMainThread {
            val wv = activeWebView ?: return@runOnMainThread
            if (!isBrowserMedia) return@runOnMainThread
            wakeBrowserWebView(wv)
            wv.evaluateJavascript(
                """
                (function() {
                  if (window.__antiGemMediaControl) { window.__antiGemMediaControl('previous'); return; }
                  var mp = document.getElementById('movie_player');
                  if (mp && typeof mp.previousVideo === 'function') { mp.previousVideo(); return; }
                  var btn = document.querySelector('.ytp-prev-button, .previous-button, button[aria-label*="Previous" i]');
                  if (btn) btn.click();
                })();
                """.trimIndent(),
                null
            )
        }
    }

    fun seekTo(positionMs: Long) {
        runOnMainThread {
            val wv = activeWebView ?: return@runOnMainThread
            val clamped = positionMs.coerceAtLeast(0L)
            val sec = clamped / 1000.0
            activePositionMs = clamped
            if (isBrowserMedia) {
                wakeBrowserWebView(wv)
                wv.evaluateJavascript(
                    """
                    (function() {
                      if (window.__antiGemMediaControl) { window.__antiGemMediaControl('seek', $sec); return; }
                      var v = document.querySelector('#movie_player video, video, audio');
                      if (v) { v.currentTime = $sec; }
                    })();
                    """.trimIndent(),
                    null
                )
            } else {
                wv.evaluateJavascript("if (player && player.seekTo) { player.seekTo($sec, true); }", null)
            }
            updateMediaSessionState(
                if (isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                activePositionMs
            )
            syncPlaybackState()
        }
    }

    fun onBrowserMediaState(
        context: Context,
        webView: WebView,
        tabId: String?,
        state: Int,
        title: String,
        artist: String,
        artworkUrl: String,
        url: String,
        currentTimeMs: Long,
        durationMs: Long
    ) {
        runOnMainThread {
            val previousWebView = activeWebView
            if (previousWebView != null && previousWebView !== webView) {
                // Only let another tab / browser take over when it actually starts playing.
                if (state != 1) return@runOnMainThread
                if (!isBrowserMedia) {
                    destroyChatEmbedOnly()
                } else {
                    runCatching {
                        previousWebView.evaluateJavascript(
                            "if (window.__antiGemMediaControl) window.__antiGemMediaControl('pause');",
                            null
                        )
                    }
                }
            }

            val appCtx = context.applicationContext
            appContext = appCtx
            isBrowserMedia = true
            activeWebView = webView
            activeTabId = tabId
            activeUrl = url
            if (openBrowserToken == null) {
                openBrowserToken = UUID.randomUUID().toString()
            }

            applyBrowserMetadata(appCtx, title, artist, artworkUrl, url)
            initMediaSession(appCtx)
            handlePlayerState(appCtx, state, currentTimeMs, durationMs)
        }
    }

    fun onBrowserTimeUpdate(
        webView: WebView,
        currentTimeMs: Long,
        durationMs: Long,
        title: String,
        artist: String,
        artworkUrl: String,
        url: String
    ) {
        runOnMainThread {
            if (!isBrowserMedia || activeWebView !== webView) return@runOnMainThread
            val ctx = appContext ?: webView.context?.applicationContext ?: return@runOnMainThread
            val metadataChanged = applyBrowserMetadata(ctx, title, artist, artworkUrl, url)
            val durationChanged = durationMs > 0L && kotlin.math.abs(durationMs - activeDurationMs) > 1000L
            handleTimeUpdate(ctx, currentTimeMs, durationMs, forceUpdate = metadataChanged || durationChanged)
            if (metadataChanged) {
                updateNotification(ctx)
            }
        }
    }

    fun onBrowserWebViewClosed(webView: WebView) {
        runOnMainThread {
            if (isBrowserMedia && activeWebView === webView) {
                activeWebView = null
                release()
            }
        }
    }

    fun onBrowserPageNavigatedAway(webView: WebView, newUrl: String?) {
        runOnMainThread {
            if (!isBrowserMedia || activeWebView !== webView) return@runOnMainThread
            val target = newUrl?.trim().orEmpty()
            if (target.isBlank() || target == "about:blank") {
                release()
                return@runOnMainThread
            }
            val oldFamily = hostFamily(activeUrl)
            val newFamily = hostFamily(target)
            if (oldFamily.isNotBlank() && newFamily.isNotBlank() && oldFamily != newFamily) {
                release()
            }
        }
    }

    private fun hostFamily(url: String?): String {
        if (url.isNullOrBlank()) return ""
        val host = runCatching { Uri.parse(url).host?.lowercase() }.getOrNull().orEmpty()
        if (host.isBlank()) return ""
        if (host == "youtu.be" || host == "youtube.com" || host.endsWith(".youtube.com")) return "youtube.com"
        return host.removePrefix("www.").removePrefix("m.")
    }

    private fun cleanBrowserTitle(rawTitle: String): String {
        var t = rawTitle.trim()
        if (t.isBlank() || t == "New Tab" || t == "YouTube" || t == "YouTube Music") return ""
        for (suffix in listOf(" - YouTube Music", " - YouTube")) {
            if (t.endsWith(suffix) && t.length > suffix.length) {
                t = t.removeSuffix(suffix).trim()
            }
        }
        return t
    }

    private fun resolveBrowserArtist(rawArtist: String, url: String): String {
        val trimmed = rawArtist.trim()
        if (trimmed.isNotBlank()) return trimmed
        val host = runCatching { Uri.parse(url).host?.lowercase() }.getOrNull().orEmpty()
        return when {
            host == "music.youtube.com" -> "YouTube Music"
            host == "youtu.be" || host == "youtube.com" || host.endsWith(".youtube.com") -> "YouTube"
            host.isNotBlank() -> host.removePrefix("www.").removePrefix("m.")
            else -> L.common.browser
        }
    }

    private fun applyBrowserMetadata(
        context: Context,
        title: String,
        artist: String,
        artworkUrl: String,
        url: String
    ): Boolean {
        val ytVideoId = extractYouTubeVideoId(url)
        val newVideoId = ytVideoId ?: "browser_media"
        val cleanedTitle = cleanBrowserTitle(title)
        val newTitle = cleanedTitle.ifBlank {
            activeTitle.takeIf { it.isNotBlank() && activeVideoId == newVideoId }
                ?: L.media.youTubeMediaSessionManager.browserVideo
        }
        val newArtist = resolveBrowserArtist(artist, url)
        val newThumb = artworkUrl.trim().takeIf { it.isNotBlank() }
            ?: ytVideoId?.let { "https://img.youtube.com/vi/$it/hqdefault.jpg" }

        val changed = newVideoId != activeVideoId ||
            newTitle != activeTitle ||
            newArtist != activeArtist ||
            newThumb != activeThumbnailUrl

        val thumbChanged = newThumb != activeThumbnailUrl
        activeVideoId = newVideoId
        activeTitle = newTitle
        activeArtist = newArtist
        activeUrl = url
        activeThumbnailUrl = newThumb

        if (thumbChanged) {
            thumbnailBitmap = null
            thumbnailGeneration++
            val gen = thumbnailGeneration
            if (!newThumb.isNullOrBlank()) {
                loadThumbnailAsync(context, newThumb, gen)
            }
        }
        return changed
    }

    private fun extractYouTubeVideoId(url: String): String? {
        if (url.isBlank()) return null
        val reg = Regex("(?:[?&]v=|youtu\\.be/|/embed/|/shorts/|/live/)([a-zA-Z0-9_-]{11})")
        return reg.find(url)?.groupValues?.getOrNull(1)
    }

    private fun handlePlayerState(context: Context, state: Int, currentTimeMs: Long, durationMs: Long) {
        activePositionMs = currentTimeMs.coerceAtLeast(0L)
        if (durationMs > 0L) activeDurationMs = durationMs

        when (state) {
            1 -> { // PLAYING
                isPlaying = true
                lastTimeSyncElapsedMs = SystemClock.elapsedRealtime()
                updateMediaSessionState(PlaybackState.STATE_PLAYING, activePositionMs)
                updateNotification(context)
            }
            2 -> { // PAUSED
                isPlaying = false
                lastTimeSyncElapsedMs = SystemClock.elapsedRealtime()
                updateMediaSessionState(PlaybackState.STATE_PAUSED, activePositionMs)
                updateNotification(context)
            }
            0 -> { // ENDED
                isPlaying = false
                lastTimeSyncElapsedMs = SystemClock.elapsedRealtime()
                if (isBrowserMedia) {
                    // Keep notification + brief WakeLock grace window so YouTube autoplay / playlists
                    // can transition to the next video while minimized or screen-off, and user can still
                    // replay / skip from the notification panel.
                    updateMediaSessionState(PlaybackState.STATE_PAUSED, activePositionMs)
                    updateNotification(context, graceMs = 12_000L)
                } else {
                    updateMediaSessionState(PlaybackState.STATE_STOPPED, activePositionMs)
                    hideNotification(context)
                }
            }
            3 -> { // BUFFERING
                updateMediaSessionState(PlaybackState.STATE_BUFFERING, activePositionMs)
            }
        }
        syncPlaybackState()
    }

    private fun handleTimeUpdate(
        context: Context,
        currentTimeMs: Long,
        durationMs: Long,
        forceUpdate: Boolean = false
    ) {
        activePositionMs = currentTimeMs.coerceAtLeast(0L)
        if (durationMs > 0L) activeDurationMs = durationMs
        val now = SystemClock.elapsedRealtime()
        if (forceUpdate || (isPlaying && now - lastTimeSyncElapsedMs >= 3_000L)) {
            lastTimeSyncElapsedMs = now
            updateMediaSessionState(
                if (isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                activePositionMs
            )
        }
        syncPlaybackState()
    }

    private fun updateMediaSessionState(state: Int, positionMs: Long, forceMetadata: Boolean = false) {
        val session = mediaSession ?: return

        val playbackSpeed = if (state == PlaybackState.STATE_PLAYING) 1.0f else 0.0f
        var actions = PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_SEEK_TO or
            PlaybackState.ACTION_STOP
        if (isBrowserMedia) {
            actions = actions or PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS
        }

        val playbackState = PlaybackState.Builder()
            .setActions(actions)
            .setState(state, positionMs.coerceAtLeast(0L), playbackSpeed)
            .build()
        session.setPlaybackState(playbackState)

        val metaSig = "$activeTitle|$activeArtist|$activeDurationMs|${thumbnailBitmap?.generationId ?: 0}|$isBrowserMedia"
        if (forceMetadata || metaSig != lastMetadataSignature) {
            lastMetadataSignature = metaSig
            val metadataBuilder = MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, activeTitle)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, activeArtist)
                .putString(MediaMetadata.METADATA_KEY_ALBUM, if (isBrowserMedia) L.common.browser else L.common.antigravity)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, activeDurationMs)

            thumbnailBitmap?.let {
                metadataBuilder.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, it)
                metadataBuilder.putBitmap(MediaMetadata.METADATA_KEY_ART, it)
            }
            session.setMetadata(metadataBuilder.build())
        }
    }

    internal fun buildCurrentNotification(context: Context): Notification? {
        val session = mediaSession ?: return null
        ensureChannelCreated(context)

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (isBrowserMedia) {
                openBrowserToken?.let { putExtra(EXTRA_OPEN_BROWSER_TOKEN, it) }
            }
        }
        val contentIntent = PendingIntent.getActivity(
            context,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        fun broadcastAction(action: String, requestCode: Int): PendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            Intent(action).setPackage(context.packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val prevIntent = broadcastAction(ACTION_YT_PREV, 3)
        val playPauseIntent = broadcastAction(if (isPlaying) ACTION_YT_PAUSE else ACTION_YT_PLAY, 1)
        val nextIntent = broadcastAction(ACTION_YT_NEXT, 4)
        val stopIntent = broadcastAction(ACTION_YT_STOP, 2)

        val playPauseIcon = if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        val playPauseTitle = if (isPlaying) L.media.youTubeMediaSessionManager.pause else L.media.youTubeMediaSessionManager.play

        val mediaStyle = Notification.MediaStyle()
            .setMediaSession(session.sessionToken)

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(context, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(context)
        }

        builder
            .setSmallIcon(R.drawable.ic_notif_antigem)
            .setContentTitle(activeTitle)
            .setContentText(activeArtist)
            .setSubText(if (isBrowserMedia) L.common.browser else L.common.antigravity)
            .setContentIntent(contentIntent)
            .setDeleteIntent(stopIntent)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setOngoing(isPlaying)

        if (isBrowserMedia) {
            mediaStyle.setShowActionsInCompactView(0, 1, 2)
            builder
                .addAction(
                    Notification.Action.Builder(
                        Icon.createWithResource(context, android.R.drawable.ic_media_previous),
                        L.media.youTubeMediaSessionManager.previous,
                        prevIntent
                    ).build()
                )
                .addAction(
                    Notification.Action.Builder(
                        Icon.createWithResource(context, playPauseIcon),
                        playPauseTitle,
                        playPauseIntent
                    ).build()
                )
                .addAction(
                    Notification.Action.Builder(
                        Icon.createWithResource(context, android.R.drawable.ic_media_next),
                        L.media.youTubeMediaSessionManager.next,
                        nextIntent
                    ).build()
                )
                .addAction(
                    Notification.Action.Builder(
                        Icon.createWithResource(context, android.R.drawable.ic_menu_close_clear_cancel),
                        L.common.close,
                        stopIntent
                    ).build()
                )
        } else {
            mediaStyle.setShowActionsInCompactView(0, 1)
            builder
                .addAction(
                    Notification.Action.Builder(
                        Icon.createWithResource(context, playPauseIcon),
                        playPauseTitle,
                        playPauseIntent
                    ).build()
                )
                .addAction(
                    Notification.Action.Builder(
                        Icon.createWithResource(context, android.R.drawable.ic_menu_close_clear_cancel),
                        L.common.close,
                        stopIntent
                    ).build()
                )
        }

        builder.setStyle(mediaStyle)

        thumbnailBitmap?.let {
            builder.setLargeIcon(it)
        }

        return builder.build()
    }

    private fun updateNotification(context: Context, graceMs: Long = 0L) {
        val notification = buildCurrentNotification(context) ?: return
        MediaPlaybackService.startOrUpdate(
            context = context,
            notification = notification,
            keepAwake = isPlaying,
            graceMs = graceMs
        )
    }

    private fun hideNotification(context: Context) {
        MediaPlaybackService.stop(context)
    }

    private fun loadThumbnailAsync(context: Context, url: String?, generation: Long) {
        if (url.isNullOrBlank()) return
        scope.launch(Dispatchers.IO) {
            try {
                val loader = context.imageLoader
                val request = ImageRequest.Builder(context)
                    .data(url)
                    .diskCachePolicy(coil.request.CachePolicy.DISABLED)
                    .allowHardware(false)
                    .build()
                val result = loader.execute(request)
                val drawable = result.drawable
                if (drawable is BitmapDrawable) {
                    val bmp = drawable.bitmap
                    withContext(Dispatchers.Main) {
                        if (generation != thumbnailGeneration || activeWebView == null) return@withContext
                        thumbnailBitmap = bmp
                        updateMediaSessionState(
                            if (isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                            activePositionMs,
                            forceMetadata = true
                        )
                        updateNotification(context)
                    }
                }
            } catch (e: Exception) {
                Log.d(TAG, "Thumbnail download for notification skipped: ${e.message}")
            }
        }
    }

    private fun ensureChannelCreated(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Media Playback",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = L.media.youTubeMediaSessionManager.showsPlaybackControlsForVideosIn
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun destroyChatEmbedOnly() {
        parkHolder?.let {
            (it.parent as? ViewGroup)?.removeView(it)
        }
        parkHolder = null

        activeWebView?.let { wv ->
            (wv.parent as? ViewGroup)?.removeView(wv)
            try { wv.destroy() } catch (_: Exception) {}
        }
        activeWebView = null
    }

    fun release() {
        runOnMainThread {
            val ctx = appContext ?: activeWebView?.context
            if (ctx != null) {
                hideNotification(ctx)
                if (isReceiverRegistered) {
                    try {
                        ctx.applicationContext.unregisterReceiver(mediaActionReceiver)
                    } catch (_: Exception) {}
                    isReceiverRegistered = false
                }
            }

            mediaSession?.let {
                it.isActive = false
                it.release()
            }
            mediaSession = null

            if (isBrowserMedia) {
                try {
                    activeWebView?.evaluateJavascript(
                        """
                        (function() {
                          if (window.__antiGemMediaControl) { window.__antiGemMediaControl('pause'); return; }
                          document.querySelectorAll('video, audio').forEach(function(m) { try { m.pause(); } catch(e) {} });
                        })();
                        """.trimIndent(),
                        null
                    )
                } catch (_: Exception) {}
            } else {
                destroyChatEmbedOnly()
            }
            isBrowserMedia = false
            activeWebView = null
            activeTabId = null
            activeVideoId = null
            activeTitle = L.media.youTubeMediaSessionManager.youtubeVideo
            activeArtist = "YouTube"
            activeUrl = null
            activeThumbnailUrl = null
            openBrowserToken = null
            thumbnailBitmap = null
            thumbnailGeneration++
            lastMetadataSignature = null
            isPlaying = false
            activePositionMs = 0L
            activeDurationMs = 0L
            syncPlaybackState()
        }
    }

    class YouTubeMediaJsInterface(
        private val onStateChange: (state: Int, currentTimeMs: Long, durationMs: Long) -> Unit,
        private val onTimeUpdate: (currentTimeMs: Long, durationMs: Long) -> Unit
    ) {
        @JavascriptInterface
        fun onPlayerReady(durationSec: Double) {
            onStateChange(2, 0L, (durationSec * 1000).toLong())
        }

        @JavascriptInterface
        fun onPlayerStateChange(state: Int, currentTimeSec: Double, durationSec: Double) {
            onStateChange(state, (currentTimeSec * 1000).toLong(), (durationSec * 1000).toLong())
        }

        @JavascriptInterface
        fun onTimeUpdate(currentTimeSec: Double, durationSec: Double) {
            onTimeUpdate((currentTimeSec * 1000).toLong(), (durationSec * 1000).toLong())
        }
    }
}
