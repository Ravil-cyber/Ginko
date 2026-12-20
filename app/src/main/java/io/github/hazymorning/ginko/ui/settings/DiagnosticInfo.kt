package io.github.hazymorning.ginko.ui.settings

import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.view.Display
import androidx.webkit.WebViewCompat
import io.github.hazymorning.ginko.R
import io.github.hazymorning.ginko.render.RenderLog
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Plain text for bug reports: versions, device, and how the last renders went; no template content. */
internal object DiagnosticInfo {
    private val TIME = DateTimeFormatter.ofPattern("HH:mm:ss")

    fun text(context: Context, renders: List<RenderLog.Entry>): String = buildString {
        val webView = WebViewCompat.getCurrentWebViewPackage(context)
        val powerSave = context.getSystemService(PowerManager::class.java).isPowerSaveMode
        appendLine("Ginko ${context.getString(R.string.app_version)} (${context.packageName})")
        appendLine(
            "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}",
        )
        appendLine("WebView ${webView?.let { "${it.packageName} ${it.versionName}" } ?: "missing"}")
        appendLine("Battery saver ${if (powerSave) "on" else "off"}")
        appendLine()
        if (renders.isEmpty()) {
            append("No renders since the app started.")
        } else {
            append("Last renders, newest first:")
            renders.asReversed().forEach { append('\n').append(describe(it)) }
        }
    }

    private fun describe(entry: RenderLog.Entry): String {
        val trace = entry.trace
        val time = TIME.format(Instant.ofEpochMilli(entry.timeMillis).atZone(ZoneId.systemDefault()))
        val theme = if (entry.dark) "dark" else "light"
        val session = if (entry.reused) "reused session" else "new session"
        val details =
            buildList {
                trace.readyMillis?.let { add("ready: $it ms") }
                trace.captureMillis?.let {
                    add("capture: $it ms")
                    add("window draws: ${trace.windowDraws}")
                    add("display frames: ${trace.frames}")
                    add("display: ${state(trace.displayState)}")
                    if (trace.displayPaused) add("display paused")
                    if (trace.displayStopped) add("display stopped")
                }
            }
        val summary = "$time ${entry.widthPx}x${entry.heightPx} $theme, $session: ${result(entry)}"
        return if (details.isEmpty()) summary else "$summary; ${details.joinToString(", ")}"
    }

    private fun result(entry: RenderLog.Entry) = when (entry.result) {
        RenderLog.Result.DISPLAY -> "frame from the display"
        RenderLog.Result.DIRECT -> "drawn directly"
        RenderLog.Result.NOT_READY -> "page not ready"
        RenderLog.Result.NOT_DRAWN -> "page not drawn"
        RenderLog.Result.NO_FRAME -> "no frame of the ready page, direct drawing failed"
        RenderLog.Result.RENDERER_GONE -> "renderer gone"
        RenderLog.Result.NO_WEBVIEW -> "no usable WebView"
        RenderLog.Result.EXCEPTION -> "exception ${entry.exception}"
    }

    private fun state(state: Int) = when (state) {
        Display.STATE_ON -> "on"
        Display.STATE_OFF -> "off"
        else -> "state $state"
    }
}
