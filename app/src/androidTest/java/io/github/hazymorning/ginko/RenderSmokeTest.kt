package io.github.hazymorning.ginko

import android.content.Context
import android.graphics.Color
import android.widget.FrameLayout
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import io.github.hazymorning.ginko.render.RenderLog
import io.github.hazymorning.ginko.render.RenderRequest
import io.github.hazymorning.ginko.render.RenderResult
import io.github.hazymorning.ginko.render.WidgetSize
import io.github.hazymorning.ginko.widget.Hotspot
import io.github.hazymorning.ginko.widget.TapContext
import io.github.hazymorning.ginko.widget.WidgetFrame
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RenderSmokeTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val density = context.resources.displayMetrics.density

    @Test
    fun rendersTemplateFromWorkerWithoutActivity() {
        val worker = TestListenableWorkerBuilder<SmokeRenderWorker>(context).build()
        val outcome = runBlocking { worker.doWork() }
        assertThat(outcome).isEqualTo(ListenableWorker.Result.success())
        val result = SmokeRenderWorker.result
        assertThat(result).isInstanceOf(RenderResult.Success::class.java)
        val success = result as RenderResult.Success
        val bitmap = success.bitmap
        // Drawing directly is only for displays that deliver no frame.
        val entry = context.graph.renderer.log.entries().last()
        assertWithMessage(entry.toString()).that(entry.result).isEqualTo(RenderLog.Result.DISPLAY)

        assertThat(bitmap.width).isEqualTo(px(WIDTH_DP))
        assertThat(bitmap.height).isEqualTo(px(HEIGHT_DP))
        // Green only if the script saw widget data and the widget's page size.
        assertColor(bitmap.getPixel(px(35f), px(35f)), Color.rgb(0, 128, 0))
        assertColor(bitmap.getPixel(px(90f), px(40f)), Color.rgb(0, 0, 255))
        assertThat(Color.alpha(bitmap.getPixel(1, bitmap.height - 2))).isEqualTo(0)

        val hotspots = Hotspot.from(success.elements)
        assertThat(hotspots).hasSize(2)
        val box = hotspots.first().bounds
        assertWithinOnePixel(box.left, px(10f))
        assertWithinOnePixel(box.top, px(20f))
        assertWithinOnePixel(box.right, px(60f))
        assertWithinOnePixel(box.bottom, px(50f))

        val graph = context.graph
        val taps = TapContext(templateId = "smoke", homeAssistantReady = false, permissions = emptySet())
        val appTap = graph.actionIntents.forHotspot(SMOKE_WIDGET_ID, 1, hotspots[1].action, taps)
        assertThat(appTap.isActivity).isTrue()

        val frame = WidgetFrame(WidgetSize(WIDTH_DP, HEIGHT_DP), bitmap, null, success.elements)
        val views =
            graph.widgetViews.content(
                SMOKE_WIDGET_ID,
                listOf(frame),
                errorTap = null,
                taps = taps,
            )
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            views.apply(context, FrameLayout(context))
        }
    }

    private fun px(dp: Float) = (dp * density).roundToInt()

    private fun assertWithinOnePixel(actual: Int, expected: Int) {
        assertThat(abs(actual - expected)).isAtMost(1)
    }

    private fun assertColor(actual: Int, expected: Int) {
        assertThat(Color.alpha(actual)).isEqualTo(255)
        assertThat(abs(Color.red(actual) - Color.red(expected))).isAtMost(COLOR_TOLERANCE)
        assertThat(abs(Color.green(actual) - Color.green(expected))).isAtMost(COLOR_TOLERANCE)
        assertThat(abs(Color.blue(actual) - Color.blue(expected))).isAtMost(COLOR_TOLERANCE)
    }

    class SmokeRenderWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
        override suspend fun doWork(): Result {
            result =
                applicationContext.graph.renderer.render(
                    RenderRequest(
                        template(applicationContext.packageName),
                        WidgetSize(WIDTH_DP, HEIGHT_DP),
                        dark = false,
                        async = false,
                    ),
                )
            return Result.success()
        }

        companion object {
            @Volatile
            var result: RenderResult? = null
        }
    }

    private companion object {
        const val WIDTH_DP = 120f
        const val HEIGHT_DP = 80f
        const val SMOKE_WIDGET_ID = 4711
        const val COLOR_TOLERANCE = 8

        /** [packageName] must be installed for the app tap to resolve. */
        fun template(packageName: String) =
            """
            <!DOCTYPE html>
            <html><head><style>
              html, body { margin: 0; height: 100%; }
              div { position: absolute; }
              #box { left: 10px; top: 20px; width: 50px; height: 30px; background: rgb(255, 0, 0); }
              #app { left: 70px; top: 20px; width: 40px; height: 40px; background: rgb(0, 0, 255); }
            </style></head><body>
              <div id="box" data-action="refresh" aria-label="Box"></div>
              <div id="app" data-action="app:$packageName" aria-label="App"></div>
              <script>
                if (widget.width === 120 && Math.abs(innerWidth - widget.width) <= 1 && widget.battery.level >= 0) {
                  document.getElementById('box').style.background = 'rgb(0, 128, 0)';
                }
              </script>
            </body></html>
            """.trimIndent()
    }
}
