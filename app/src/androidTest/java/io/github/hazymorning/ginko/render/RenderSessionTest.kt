package io.github.hazymorning.ginko.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.media.ImageReader
import android.os.Handler
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import io.github.hazymorning.ginko.graph
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RenderSessionTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val density = context.resources.displayMetrics.density
    private val widthPx = PixelMapping.dpToPx(WIDTH_DP, density)
    private val heightPx = PixelMapping.dpToPx(HEIGHT_DP, density)

    /** On Android 12, a reader that missed the display's first frame never heard of another one. */
    @Test
    fun capturesFromTheDisplay() = runBlocking(Dispatchers.Main) {
        val session = open()
        try {
            val outcome = render(session)

            assertThat(outcome).isInstanceOf(RenderSession.Outcome.Captured::class.java)
            assertWithMessage(session.trace.toString()).that((outcome as RenderSession.Outcome.Captured).direct)
                .isFalse()
            assertPage(outcome.bitmap)
        } finally {
            session.release()
        }
    }

    /** Android draws the page, but its frames never reach the session. */
    @Test
    fun drawsDirectlyWhenDisplayDeliversNoFrame() = runBlocking(Dispatchers.Main) {
        val session = open()
        val decoy = ImageReader.newInstance(widthPx, heightPx, PixelFormat.RGBA_8888, DECOY_IMAGES)
        var lost = 0
        decoy.setOnImageAvailableListener(
            { reader ->
                reader.acquireLatestImage()?.close()
                lost++
            },
            Handler(Looper.getMainLooper()),
        )
        try {
            session.virtualDisplay.setSurface(decoy.surface)
            val outcome = render(session)

            assertWithMessage("frames sent elsewhere: $lost").that(outcome)
                .isInstanceOf(RenderSession.Outcome.Captured::class.java)
            assertThat(lost).isGreaterThan(0)
            assertThat(session.trace.windowDraws).isGreaterThan(0)
            assertThat(session.trace.frames).isEqualTo(0)
            assertThat((outcome as RenderSession.Outcome.Captured).direct).isTrue()
            assertPage(outcome.bitmap)
        } finally {
            session.release()
            decoy.close()
        }
    }

    private suspend fun open(): RenderSession {
        val graph = context.graph
        val opening =
            RenderSession.open(context, widthPx, heightPx, dark = false, graph.appIcons, graph.homeAssistant.images)
        assertThat(opening).isInstanceOf(RenderSession.Opening.Opened::class.java)
        return (opening as RenderSession.Opening.Opened).session
    }

    private suspend fun render(session: RenderSession) = session.render(
        html =
            PageDocument.compose(
                template = TEMPLATE,
                device = DeviceData.read(context),
                size = WidgetSize(WIDTH_DP, HEIGHT_DP),
                dark = false,
                async = false,
                cssVariables = SystemColors.cssVariables(context, dark = false),
                token = TOKEN,
            ),
        token = TOKEN,
        readyTimeoutMillis = READY_TIMEOUT_MILLIS,
        pagePermissions = RenderPermissions(),
    )

    private fun assertPage(bitmap: Bitmap) {
        assertThat(bitmap.width).isEqualTo(widthPx)
        assertThat(bitmap.height).isEqualTo(heightPx)
        val box = bitmap.getPixel(PixelMapping.dpToPx(BOX_X_DP, density), PixelMapping.dpToPx(BOX_Y_DP, density))
        assertThat(Color.alpha(box)).isEqualTo(255)
        assertThat(abs(Color.red(box) - 0)).isAtMost(COLOR_TOLERANCE)
        assertThat(abs(Color.green(box) - 128)).isAtMost(COLOR_TOLERANCE)
        assertThat(abs(Color.blue(box) - 0)).isAtMost(COLOR_TOLERANCE)
        assertThat(Color.alpha(bitmap.getPixel(1, bitmap.height - 2))).isEqualTo(0)
    }

    private companion object {
        const val WIDTH_DP = 120f
        const val HEIGHT_DP = 80f
        const val BOX_X_DP = 35f
        const val BOX_Y_DP = 35f
        const val READY_TIMEOUT_MILLIS = 5_000L
        const val TOKEN = 1L
        const val DECOY_IMAGES = 2
        const val COLOR_TOLERANCE = 8

        val TEMPLATE =
            """
            <!DOCTYPE html>
            <html><head><style>
              html, body { margin: 0; height: 100%; }
              #box { position: absolute; left: 10px; top: 20px; width: 50px; height: 30px; background: rgb(0, 128, 0); }
            </style></head><body><div id="box"></div></body></html>
            """.trimIndent()
    }
}
