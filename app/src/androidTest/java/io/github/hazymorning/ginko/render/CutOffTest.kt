package io.github.hazymorning.ginko.render

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import io.github.hazymorning.ginko.graph
import io.github.hazymorning.ginko.ha.HaRender
import io.github.hazymorning.ginko.sources.SampleData
import io.github.hazymorning.ginko.sources.WidgetData
import io.github.hazymorning.ginko.template.BuiltInTemplate
import io.github.hazymorning.ginko.template.TemplateFeatures
import io.github.hazymorning.ginko.template.TemplatePermissions
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

/** The editor's check for text that a page cuts off at the widget's edges. */
@RunWith(AndroidJUnit4::class)
class CutOffTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val graph = context.graph

    @Test
    fun findsTextCutAtEachEdge(): Unit = runBlocking {
        assertThat(cut("<p style='position: absolute; margin: 0; left: -30px; top: 20px'>Left edge</p>"))
            .containsExactly(Side.LEFT)
        assertThat(cut("<p style='position: absolute; margin: 0; left: 20px; top: -10px; font-size: 20px'>Top</p>"))
            .containsExactly(Side.TOP)
        assertThat(cut("<p style='margin: 20px; white-space: nowrap'>A line much too long for this widget</p>"))
            .containsExactly(Side.RIGHT)
        assertThat(cut("<p style='margin: 0'>${"Many lines of text. ".repeat(20)}</p>")).containsExactly(Side.BOTTOM)
    }

    @Test
    fun textShortenedOnPurposeIsNotCut() = runBlocking {
        val rows = (1..20).joinToString("") { "<li>Row $it</li>" }
        listOf(
            // An ellipsis, a line clamp, and a list that hides the rows it has no room for.
            "<p style='margin: 20px; white-space: nowrap; overflow: hidden; text-overflow: ellipsis'>" +
                "A line much too long for this widget</p>",
            "<p style='margin: 20px; display: -webkit-box; -webkit-box-orient: vertical; -webkit-line-clamp: 2; " +
                "overflow: hidden'>${"Many lines of text. ".repeat(20)}</p>",
            "<ul style='margin: 0; padding: 0; list-style: none; line-height: 20px; height: 60px; overflow: hidden'>" +
                "$rows</ul>",
            // A label only for screen readers, and text kept out of view.
            "<span style='position: absolute; width: 1px; height: 1px; overflow: hidden; clip: rect(0 0 0 0)'>" +
                "Label</span>",
            "<p style='position: absolute; left: -9999px'>Out of view</p>",
            // Tightly set digits, whose glyph boxes reach past the widget's edge while their ink does not.
            "<p style='margin: 4px; font-size: 48px; line-height: 0.7'>12:45</p>",
        ).forEach { assertWithMessage(it).that(cut(it)).isEmpty() }
    }

    @Test
    fun builtInTemplatesShowTheirTextWhole() = runBlocking {
        val assets = BuiltInTemplate.entries.map { it.assetPath } + SKELETON_ASSET
        for (screen in SCREENS) {
            val grid = LauncherGrid(screenWidthDp = screen)
            for (locale in LOCALES) {
                // The same time, battery and alarm on every run, on a home screen of this width.
                val device =
                    DeviceData(
                        now = NOW.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME),
                        locale = locale.toLanguageTag(),
                        batteryLevel = 80,
                        charging = false,
                        nextAlarm = ALARM.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME),
                        grid = grid,
                    )
                val renderer = WidgetRenderer(context, graph.appIcons, graph.homeAssistant.images) { device }
                for (asset in assets) {
                    val source = context.assets.open(asset).bufferedReader().use { it.readText() }
                    for ((columns, rows) in CELLS) {
                        for (sample in listOf(true, false)) {
                            assertWithMessage(
                                "$asset in $columns × $rows cells on a $screen dp screen in $locale, " +
                                    "sample data $sample",
                            )
                                .that(builtInCut(renderer, source, grid.size(columns, rows), sample))
                                .isEmpty()
                        }
                    }
                }
            }
        }
    }

    /** With sample data, as in the list of templates; without, as a new widget before its data arrives. */
    private suspend fun builtInCut(
        renderer: WidgetRenderer,
        source: String,
        size: WidgetSize,
        sample: Boolean,
    ): Set<Side> {
        val features = TemplateFeatures.of(source)
        val permissions = TemplatePermissions.forRender(TemplatePermissions.requestedBy(source))
        val samples = SampleData(context)
        val data = if (sample) samples.fillIn(features, WidgetData.NONE, NOW).data else WidgetData.NONE
        val rendered = graph.homeAssistant.document(source, features, permissions.homeAssistant)
        check(rendered is HaRender.Ready) { rendered.toString() }
        val notSetUp = features.homeAssistant && !rendered.document.homeAssistant && rendered.document.problem == null
        val document = (if (sample && notSetUp) samples.smartHome(source, NOW) else null) ?: rendered.document
        val request =
            RenderRequest(
                document.html,
                size,
                dark = false,
                async = features.async,
                permissions = permissions,
                inspect = true,
                data = data,
                homeAssistant = document.homeAssistant,
            )
        return success(renderer.render(request)).cut
    }

    private suspend fun cut(body: String): Set<Side> {
        val html = "<!DOCTYPE html><html><body style='margin: 0; font: 16px sans-serif'>$body</body></html>"
        return success(graph.renderer.render(RenderRequest(html, SIZE, dark = false, async = false, inspect = true)))
            .cut
    }

    private fun success(result: RenderResult): RenderResult.Success {
        assertWithMessage(result.toString()).that(result).isInstanceOf(RenderResult.Success::class.java)
        return result as RenderResult.Success
    }

    private companion object {
        const val SKELETON_ASSET = "templates/skeleton.html"
        val SIZE = WidgetSize(160f, 100f)

        /** A small phone and a common one. */
        val SCREENS = listOf(360f, 412f)

        /** English, and German with its longer words. */
        val LOCALES = listOf(Locale.US, Locale.GERMANY)

        /** A Monday morning in December, with an alarm set for the next one. */
        val NOW: ZonedDateTime = ZonedDateTime.of(2026, 12, 21, 9, 41, 0, 0, ZoneId.systemDefault())
        val ALARM: ZonedDateTime = NOW.plusDays(1).withHour(6).withMinute(30)
        val CELLS = listOf(1 to 1, 2 to 1, 2 to 2, 3 to 2, 4 to 1, 4 to 2, 4 to 4)
    }
}
