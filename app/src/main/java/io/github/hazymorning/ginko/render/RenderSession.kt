package io.github.hazymorning.ginko.render

import android.annotation.SuppressLint
import android.app.Presentation
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.AndroidRuntimeException
import android.view.Display
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.annotation.VisibleForTesting
import androidx.core.graphics.applyCanvas
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toDrawable
import androidx.core.net.toUri
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import io.github.hazymorning.ginko.R
import io.github.hazymorning.ginko.ha.HaImages
import io.github.hazymorning.ginko.template.TemplatePermissions
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** Renders on a private VirtualDisplay, and in software where that display delivers no frame. */
internal class RenderSession private constructor(
    val widthPx: Int,
    val heightPx: Int,
    val dark: Boolean,
    private val density: Float,
    private val frames: Frames,
    @get:VisibleForTesting internal val virtualDisplay: VirtualDisplay,
    private val displayEvents: DisplayEvents,
    private val presentation: Presentation,
    private val webView: WebView,
) {
    @Volatile
    private var document = ""

    @Volatile
    private var permissions = RenderPermissions()

    @Volatile
    private var appIconTargets = emptySet<String>()

    @Volatile
    private var deadline = 0L

    private val refused: MutableSet<String> = ConcurrentHashMap.newKeySet()

    private var unloaded: CompletableDeferred<Unit>? = null
    private val messages = mutableListOf<PageMessage>()
    private var readySignal: CompletableDeferred<ReadySignal>? = null
    private var currentToken = 0L
    private var windowDraws = 0

    var healthy = true
        private set

    /** How far the last render got. */
    var trace = Trace()
        private set

    /** For the diagnostic info; [captureMillis] and the counts cover the capture, from the ready page on. */
    data class Trace(
        val readyMillis: Long? = null,
        val captureMillis: Long? = null,
        val windowDraws: Int = 0,
        val frames: Int = 0,
        val displayState: Int = Display.STATE_UNKNOWN,
        val displayPaused: Boolean = false,
        val displayStopped: Boolean = false,
    )

    sealed interface Outcome {
        /** [direct]: drawn in software, as the display delivered no frame. */
        data class Captured(val bitmap: Bitmap, val report: ReadyReport, val direct: Boolean) : Outcome

        data object NotReady : Outcome

        data object NotDrawn : Outcome

        data object NoFrame : Outcome

        data object RendererGone : Outcome
    }

    sealed interface Opening {
        data class Opened(val session: RenderSession) : Opening

        data class Unavailable(val detail: String) : Opening
    }

    private sealed interface ReadySignal {
        data class Ready(val report: ReadyReport) : ReadySignal

        data object RendererGone : ReadySignal
    }

    val pageMessages: List<PageMessage> get() = messages.toList()

    fun blocked(report: ReadyReport?): Set<String> = refused +
        report
            ?.blocked
            .orEmpty()
            .mapNotNull { TemplatePermissions.hostOf(it.toUri())?.let(TemplatePermissions::internet) }

    suspend fun render(
        html: String,
        token: Long,
        readyTimeoutMillis: Long,
        pagePermissions: RenderPermissions,
    ): Outcome {
        trace = Trace()
        // The renderer may have died while open() drew the blank page.
        if (!healthy) return Outcome.RendererGone
        document = html
        appIconTargets = AppIconTargets.of(html)
        permissions = pagePermissions
        currentToken = token
        val loading = SystemClock.uptimeMillis()
        var signal = load(readyTimeoutMillis)
        if (signal is ReadySignal.Ready && !startedAtSize(signal.report)) signal = load(readyTimeoutMillis)
        val report =
            when (signal) {
                null -> return Outcome.NotReady
                is ReadySignal.Ready -> signal.report
                ReadySignal.RendererGone -> return Outcome.RendererGone
            }
        trace = Trace(readyMillis = SystemClock.uptimeMillis() - loading)
        return capture(report)
    }

    private suspend fun load(readyTimeoutMillis: Long): ReadySignal? {
        messages.clear()
        refused.clear()
        // All templates share one origin.
        WebStorage.getInstance().deleteOrigin(PageRequests.ORIGIN)
        clearCookies()
        awaitSize()
        val ready = CompletableDeferred<ReadySignal>()
        readySignal = ready
        deadline = SystemClock.uptimeMillis() + readyTimeoutMillis
        webView.loadUrl(PageRequests.DOCUMENT_URL)
        return withTimeoutOrNull(readyTimeoutMillis) { ready.await() }
    }

    /** Pages loaded before the first layout see an empty viewport. */
    private suspend fun awaitSize() {
        if (webView.isLaidOut && webView.width > 0 && webView.height > 0) return
        withTimeoutOrNull(LAYOUT_TIMEOUT_MILLIS) {
            suspendCancellableCoroutine { continuation ->
                // isLaidOut is still false while listeners run.
                val listener =
                    object : View.OnLayoutChangeListener {
                        override fun onLayoutChange(
                            view: View,
                            left: Int,
                            top: Int,
                            right: Int,
                            bottom: Int,
                            oldLeft: Int,
                            oldTop: Int,
                            oldRight: Int,
                            oldBottom: Int,
                        ) {
                            if (right <= left || bottom <= top) return
                            view.removeOnLayoutChangeListener(this)
                            continuation.resume(Unit)
                        }
                    }
                webView.addOnLayoutChangeListener(listener)
                continuation.invokeOnCancellation { webView.removeOnLayoutChangeListener(listener) }
            }
        }
    }

    private fun page() = PageRequests.Page(document, permissions, appIconTargets, deadline)

    private fun startedAtSize(report: ReadyReport): Boolean =
        PixelMapping.viewportFits(report.viewport.width, report.viewport.height, widthPx, heightPx, density)

    suspend fun idle(): Boolean {
        readySignal?.cancel()
        permissions = RenderPermissions()
        appIconTargets = emptySet()
        val done = CompletableDeferred<Unit>()
        unloaded = done
        webView.loadUrl(BLANK_PAGE)
        return withTimeoutOrNull(UNLOAD_TIMEOUT_MILLIS) { done.await() } != null
    }

    private fun clearCookies() {
        val cookies = CookieManager.getInstance()
        val names =
            cookies
                .getCookie(PageRequests.DOCUMENT_URL)
                ?.split(';')
                ?.map { it.substringBefore('=').trim() }
                ?.filter(String::isNotEmpty)
                .orEmpty()
        // Secure is needed to expire __Host- cookies.
        for (name in names) {
            for (path in COOKIE_PATHS) cookies.setCookie(PageRequests.ORIGIN, "$name=; Max-Age=0; Path=$path; Secure")
        }
    }

    /** Ends the renderer if a script keeps it busy; every page shares it, so true means every session died. */
    suspend fun stopIfStuck(): Boolean {
        if (!healthy) return false
        val answered =
            withTimeoutOrNull(PROBE_TIMEOUT_MILLIS) {
                suspendCancellableCoroutine { continuation ->
                    webView.evaluateJavascript("0") { continuation.resume(Unit) }
                }
            }
        return answered == null && webView.webViewRenderProcess?.terminate() == true
    }

    fun release() {
        readySignal?.cancel()
        presentation.dismiss()
        // destroy() only after removal from the view hierarchy.
        webView.destroy()
        virtualDisplay.release()
        frames.close()
    }

    /** The newest frame drawn after the page was ready, else the page drawn directly, else the stage that failed. */
    @SuppressLint("RequiresFeature") // VISUAL_STATE_CALLBACK is checked in open().
    private suspend fun capture(report: ReadyReport): Outcome {
        val started = SystemClock.uptimeMillis()
        val drawsBefore = windowDraws
        val framesBefore = frames.received.value
        // Whether the renderer has a frame of the ready page.
        var visible = false
        // Images received when the ready page was first drawn; null if it never was.
        var redrawn: Long? = null
        withTimeoutOrNull(CAPTURE_TIMEOUT_MILLIS) {
            suspendCancellableCoroutine { continuation ->
                WebViewCompat.postVisualStateCallback(webView, currentToken) { continuation.resume(Unit) }
            }
            visible = true
            redraw()
            val drawn = frames.received.value
            redrawn = drawn
            // One lost draw must not fail the capture: draw again until a frame arrives.
            while (withTimeoutOrNull(REDRAW_MILLIS) { frames.received.first { it > drawn } } == null) redraw()
            // An older frame may arrive first; wait for the display to settle.
            withTimeoutOrNull(SETTLE_LIMIT_MILLIS) {
                while (true) {
                    val seen = frames.received.value
                    withTimeoutOrNull(SETTLE_MILLIS) { frames.received.first { it > seen } } ?: break
                }
            }
        }
        val drawn = redrawn
        val image = frames.latest?.takeIf { drawn != null && frames.received.value > drawn }
        // A dead renderer still answers the visual state callback, and the WebView then draws only its background.
        val outcome =
            when {
                !healthy -> Outcome.RendererGone

                image != null -> Outcome.Captured(image.toBitmap(), report, direct = false)

                !visible -> Outcome.NotDrawn

                // On some devices, the display delivers no frames.
                else -> drawDirectly()?.let { Outcome.Captured(it, report, direct = true) } ?: Outcome.NoFrame
            }
        trace =
            trace.copy(
                captureMillis = SystemClock.uptimeMillis() - started,
                windowDraws = windowDraws - drawsBefore,
                frames = (frames.received.value - framesBefore).toInt(),
                displayState = virtualDisplay.display.state,
                displayPaused = displayEvents.paused,
                displayStopped = displayEvents.stopped,
            )
        return outcome
    }

    /**
     * Draws the page in software, which Chromium deprecates: slower, and without what only the GPU draws, such as
     * canvas drawings, WebGL and video. Null if the WebView was never laid out.
     */
    private fun drawDirectly(): Bitmap? {
        if (!webView.isLaidOut) return null
        return createBitmap(widthPx, heightPx).applyCanvas {
            translate(-webView.scrollX.toFloat(), -webView.scrollY.toFloat())
            webView.draw(this)
        }
    }

    /** Invalidates the page; resumes once the next frame has handed it to the render thread. */
    private suspend fun redraw() {
        suspendCancellableCoroutine { continuation ->
            webView.invalidate()
            // Runs before that frame's traversal; Dispatchers.Main resumes after it.
            webView.postOnAnimation { continuation.resume(Unit) }
        }
    }

    private var packed: ByteBuffer? = null

    private fun Image.toBitmap(): Bitmap {
        val plane = planes[0]
        val rowBytes = width * BYTES_PER_PIXEL
        val source = plane.buffer
        val pixels =
            if (plane.rowStride == rowBytes) {
                source
            } else {
                val target =
                    packed?.takeIf { it.capacity() == rowBytes * height }
                        ?: ByteBuffer.allocateDirect(rowBytes * height).also { packed = it }
                target.clear()
                for (row in 0 until height) {
                    source.limit(row * plane.rowStride + rowBytes)
                    source.position(row * plane.rowStride)
                    target.put(source)
                }
                target.rewind()
                target
            }
        return createBitmap(width, height).apply { copyPixelsFromBuffer(pixels) }
    }

    // WEB_MESSAGE_LISTENER is checked in open().
    @SuppressLint("RequiresFeature")
    private fun listenForReady() {
        WebViewCompat.addWebMessageListener(webView, PageDocument.BRIDGE_NAME, setOf(PageRequests.ORIGIN)) {
                _,
                message,
                _,
                isMainFrame,
                _,
            ->
            // Templates can post ArrayBuffers too; reading those as text throws.
            if (isMainFrame && message.type == WebMessageCompat.TYPE_STRING) message.data?.let(::onReady)
        }
    }

    // DOCUMENT_START_SCRIPT is checked in open().
    @SuppressLint("RequiresFeature")
    private fun guardPages(script: String) {
        WebViewCompat.addDocumentStartJavaScript(webView, script, setOf(PageRequests.ORIGIN))
    }

    private fun onReady(json: String) {
        val report =
            try {
                JSON.decodeFromString<ReadyReport>(json)
            } catch (_: SerializationException) {
                // Templates can post to the bridge too.
                return
            }
        if (report.token == currentToken) readySignal?.complete(ReadySignal.Ready(report))
    }

    private fun addMessage(message: PageMessage) {
        if (messages.size < MAX_MESSAGES) messages += message
    }

    private inner class PageClient(private val requests: PageRequests) : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true

        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
            requests.intercept(request)

        override fun onPageFinished(view: WebView, url: String) {
            if (url == BLANK_PAGE) unloaded?.complete(Unit)
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            addMessage(
                PageMessage(PageMessage.Level.ERROR, "${error.description}: ${request.url}", request.url.toString(), 0),
            )
        }

        override fun onReceivedHttpError(
            view: WebView,
            request: WebResourceRequest,
            errorResponse: WebResourceResponse,
        ) {
            addMessage(
                PageMessage(
                    PageMessage.Level.ERROR,
                    "HTTP ${errorResponse.statusCode}: ${request.url}",
                    request.url.toString(),
                    0,
                ),
            )
        }

        // Returning false would kill the app process with the renderer.
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            healthy = false
            readySignal?.complete(ReadySignal.RendererGone)
            return true
        }
    }

    /** The display's frames, newest in [latest]. */
    private class Frames(private val reader: ImageReader, handler: Handler) {
        var latest: Image? = null
            private set
        val received = MutableStateFlow(0L)

        init {
            reader.setOnImageAvailableListener({ take() }, handler)
        }

        private fun take() {
            val image = reader.acquireLatestImage() ?: return
            latest?.close()
            latest = image
            received.value += 1
        }

        fun close() {
            reader.setOnImageAvailableListener(null, null)
            latest?.close()
            latest = null
            reader.close()
        }
    }

    private class DisplayEvents : VirtualDisplay.Callback() {
        var paused = false
        var stopped = false

        override fun onPaused() {
            paused = true
        }

        override fun onResumed() {
            paused = false
        }

        override fun onStopped() {
            stopped = true
        }
    }

    private inner class PageChromeClient : WebChromeClient() {
        override fun onConsoleMessage(consoleMessage: ConsoleMessage): Boolean {
            val level =
                when (consoleMessage.messageLevel()) {
                    ConsoleMessage.MessageLevel.ERROR -> PageMessage.Level.ERROR
                    ConsoleMessage.MessageLevel.WARNING -> PageMessage.Level.WARNING
                    else -> PageMessage.Level.LOG
                }
            addMessage(
                PageMessage(level, consoleMessage.message(), consoleMessage.sourceId(), consoleMessage.lineNumber()),
            )
            return true
        }
    }

    companion object {
        private const val DISPLAY_NAME = "ginko-render"

        private const val MAX_IMAGES = 3
        private const val CAPTURE_TIMEOUT_MILLIS = 3_000L
        private const val REDRAW_MILLIS = 250L
        private const val LAYOUT_TIMEOUT_MILLIS = 1_000L
        private const val SETTLE_MILLIS = 80L
        private const val SETTLE_LIMIT_MILLIS = 250L
        private const val BLANK_PAGE = "about:blank"
        private const val UNLOAD_TIMEOUT_MILLIS = 1_000L
        private const val PROBE_TIMEOUT_MILLIS = 1_000L
        private val COOKIE_PATHS = listOf("/", "/widget", "/widget/", "/widget/index.html")
        private const val MAX_MESSAGES = 100
        private const val BYTES_PER_PIXEL = 4
        private val JSON = Json { ignoreUnknownKeys = true }

        @SuppressLint("SetJavaScriptEnabled") // Templates need JS; sandboxed below.
        suspend fun open(
            context: Context,
            widthPx: Int,
            heightPx: Int,
            dark: Boolean,
            appIcons: AppIcons,
            homeAssistantImages: HaImages,
        ): Opening {
            val imageReader = ImageReader.newInstance(widthPx, heightPx, PixelFormat.RGBA_8888, MAX_IMAGES)
            val main = Handler(Looper.getMainLooper())
            // Before the display exists: it replaces a frame nobody took without notifying the reader, so a missed
            // first frame would keep the reader silent for good.
            val frames = Frames(imageReader, main)
            val displayEvents = DisplayEvents()
            var virtualDisplay: VirtualDisplay? = null
            var presentation: Presentation? = null
            var webView: WebView? = null

            fun discard() {
                presentation?.dismiss()
                webView?.destroy()
                virtualDisplay?.release()
                frames.close()
            }
            try {
                // No flags: a private display, which needs no MediaProjection.
                virtualDisplay =
                    context.getSystemService(DisplayManager::class.java).createVirtualDisplay(
                        DISPLAY_NAME,
                        widthPx,
                        heightPx,
                        context.resources.displayMetrics.densityDpi,
                        imageReader.surface,
                        0,
                        displayEvents,
                        main,
                    )
                // The theme's isLightTheme sets prefers-color-scheme.
                val theme =
                    if (dark) R.style.Theme_Ginko_Render_Dark else R.style.Theme_Ginko_Render_Light
                presentation = Presentation(context, virtualDisplay.display, theme)
                val window = checkNotNull(presentation.window)
                window.setBackgroundDrawable(Color.TRANSPARENT.toDrawable())
                window.setFormat(PixelFormat.TRANSLUCENT)
                window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                window.addFlags(WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED)
                window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)

                val view =
                    try {
                        WebView(presentation.context)
                    } catch (missing: AndroidRuntimeException) {
                        discard()
                        return Opening.Unavailable(missing.message.orEmpty())
                    }
                webView = view
                if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
                    discard()
                    return Opening.Unavailable(WebViewFeature.WEB_MESSAGE_LISTENER)
                }
                if (!WebViewFeature.isFeatureSupported(WebViewFeature.VISUAL_STATE_CALLBACK)) {
                    discard()
                    return Opening.Unavailable(WebViewFeature.VISUAL_STATE_CALLBACK)
                }
                if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                    discard()
                    return Opening.Unavailable(WebViewFeature.DOCUMENT_START_SCRIPT)
                }
                val session =
                    RenderSession(
                        widthPx,
                        heightPx,
                        dark,
                        context.resources.displayMetrics.density,
                        frames,
                        virtualDisplay,
                        displayEvents,
                        presentation,
                        view,
                    )
                view.setBackgroundColor(Color.TRANSPARENT)
                view.isVerticalScrollBarEnabled = false
                view.isHorizontalScrollBarEnabled = false
                view.overScrollMode = View.OVER_SCROLL_NEVER
                view.settings.apply {
                    javaScriptEnabled = true
                    allowFileAccess = false
                    allowContentAccess = false
                    // 1 CSS px = 1 dp, ignoring font scale and viewport meta tags.
                    textZoom = FULL_TEXT_ZOOM
                    useWideViewPort = false
                    loadWithOverviewMode = false
                    setSupportZoom(false)
                    setGeolocationEnabled(false)
                    // Without it, trimming memory takes back the tile memory that the first draw below grants.
                    offscreenPreRaster = true
                }
                val requests =
                    PageRequests(
                        appIcons,
                        WebViewAssetLoader.AssetsPathHandler(context),
                        homeAssistantImages,
                        page = session::page,
                        onBlocked = { session.refused += it },
                    )
                view.webViewClient = session.PageClient(requests)
                session.guardPages(PageGuard.script(context))
                view.webChromeClient = session.PageChromeClient()
                session.listenForReady()
                view.viewTreeObserver.addOnDrawListener { session.windowDraws++ }
                presentation.setContentView(
                    view,
                    ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
                )
                presentation.show()
                // WebView gives its renderer tile memory only once it draws with a page loaded, and a template
                // committed before that can be captured blank: load and draw a blank page first. The draw only
                // needs the load started, so a timeout here is harmless.
                session.idle()
                withTimeoutOrNull(REDRAW_MILLIS) { session.redraw() }
                return Opening.Opened(session)
            } catch (failure: Throwable) {
                discard()
                throw failure
            }
        }

        private const val FULL_TEXT_ZOOM = 100
    }
}
