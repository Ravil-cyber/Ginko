package io.github.hazymorning.ginko.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import android.util.SizeF
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import io.github.hazymorning.ginko.R
import io.github.hazymorning.ginko.render.LauncherGrid
import io.github.hazymorning.ginko.render.WidgetSize
import org.junit.Test
import org.junit.runner.RunWith
import org.xmlpull.v1.XmlPullParser

@RunWith(AndroidJUnit4::class)
class WidgetSizesTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun configuration(smallestWidthDp: Int, landscape: Boolean) = Configuration().apply {
        smallestScreenWidthDp = smallestWidthDp
        orientation = if (landscape) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT
    }

    @Test
    fun `a phone keeps its home screen upright`() {
        val sizes = listOf(WidgetSize(324f, 112f), WidgetSize(161f, 159f))
        val phone = configuration(smallestWidthDp = 411, landscape = true)

        assertThat(WidgetSizes.turned(phone)).isFalse()
        assertThat(WidgetSizes.shown(sizes, phone)).isEqualTo(WidgetSize(161f, 159f))
    }

    @Test
    fun `a foldable shows the sizes of the screen in use`() {
        // Launchers report sizes for the outer and the inner screen, upright and turned.
        val outer = WidgetSize(161f, 159f)
        val inner = WidgetSize(250f, 230f)
        val outerTurned = WidgetSize(324f, 112f)
        val innerTurned = WidgetSize(400f, 150f)
        val sizes = listOf(outerTurned, inner, outer, innerTurned)

        val folded = configuration(411, landscape = false)
        assertThat(WidgetSizes.onScreen(sizes, folded)).isEqualTo(WidgetSizes.OnScreen(outer, outerTurned))
        assertThat(WidgetSizes.shown(sizes, folded)).isEqualTo(outer)
        val unfolded = configuration(673, landscape = false)
        assertThat(WidgetSizes.onScreen(sizes, unfolded)).isEqualTo(WidgetSizes.OnScreen(inner, innerTurned))
        assertThat(WidgetSizes.shown(sizes, unfolded)).isEqualTo(inner)
        val turned = configuration(673, landscape = true)
        assertThat(WidgetSizes.turned(turned)).isTrue()
        assertThat(WidgetSizes.shown(sizes, turned)).isEqualTo(innerTurned)
        assertThat(WidgetSizes.shown(emptyList(), turned)).isNull()
    }

    @Test
    fun `the grid comes from the screen in use`() {
        // Pixel Launcher's grid on the outer screen; cells of 110 × 100 dp, 30 dp apart, on the inner one.
        fun widget(columns: Int, rows: Int) = listOf(
            WidgetSize(95f * columns - 29f, 95f * rows - 31f),
            WidgetSize(174f * columns - 24f, 62f * rows - 12f),
            WidgetSize(140f * columns - 30f, 130f * rows - 30f),
            WidgetSize(180f * columns - 30f, 110f * rows - 30f),
        )
        val placed = listOf(widget(2, 2), widget(4, 1), widget(1, 3))

        val folded = WidgetSizes.grid(placed, configuration(411, landscape = false))
        assertThat(folded.cells(WidgetSize(351f, 64f)).let { it.columns to it.rows }).isEqualTo(4 to 1)
        assertThat(folded.size(2, 2)).isEqualTo(WidgetSize(161f, 159f))
        val unfolded = WidgetSizes.grid(placed, configuration(673, landscape = false))
        assertThat(unfolded.cells(WidgetSize(530f, 100f)).let { it.columns to it.rows }).isEqualTo(4 to 1)
        assertThat(unfolded.size(2, 2)).isEqualTo(WidgetSize(250f, 230f))
    }

    @Test
    fun `a new widget gets the cells the widget asks the launcher for`() {
        val parser = context.resources.getXml(R.xml.widget_info)
        while (parser.next() != XmlPullParser.START_TAG) continue

        assertThat(parser.getAttributeIntValue(ANDROID, "targetCellWidth", 0)).isEqualTo(WidgetSizes.NEW_COLUMNS)
        assertThat(parser.getAttributeIntValue(ANDROID, "targetCellHeight", 0)).isEqualTo(WidgetSizes.NEW_ROWS)
        val grid = LauncherGrid()
        assertThat(WidgetSizes.newWidget(grid, configuration(411, landscape = false))).isEqualTo(WidgetSize(161f, 159f))
    }

    @Test
    fun `wide and large picker entries declare their own fixed sizes`() {
        for ((resource, rows) in listOf(R.xml.widget_info_wide to 2, R.xml.widget_info_large to 4)) {
            val parser = context.resources.getXml(resource)
            while (parser.next() != XmlPullParser.START_TAG) continue
            assertThat(parser.getAttributeIntValue(ANDROID, "targetCellWidth", 0)).isEqualTo(4)
            assertThat(parser.getAttributeIntValue(ANDROID, "targetCellHeight", 0)).isEqualTo(rows)
            parser.close()
        }
    }

    private fun options(width: Int, height: Int, exact: SizeF): Bundle = Bundle().apply {
        putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, arrayListOf(exact))
        putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, width)
        putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, width)
        putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, height)
        putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, height)
    }

    @Test
    fun `wide provider prefers actual exact size`() {
        val expected = WidgetSize(351f, 159f)
        val reported = WidgetSize(300f, 150f)
        assertThat(WidgetSizes.from(options(320, 150, SizeF(300f, 150f)), expected)).containsExactly(reported)
    }

    @Test
    fun `wide provider falls back to legacy dimensions when exact size is stale`() {
        val expected = WidgetSize(351f, 159f)
        assertThat(WidgetSizes.from(options(320, 150, SizeF(161f, 159f)), expected))
            .containsExactly(WidgetSize(320f, 150f))
    }

    @Test
    fun `large provider estimates requested size when launcher only reports two by two`() {
        val expected = WidgetSize(351f, 349f)
        assertThat(WidgetSizes.from(options(161, 159, SizeF(161f, 159f)), expected)).containsExactly(expected)
        assertThat(WidgetSizes.from(Bundle(), expected)).containsExactly(expected)
    }

    @Test
    fun `original resizable provider keeps exact small sizes`() {
        assertThat(WidgetSizes.from(options(320, 150, SizeF(161f, 159f))))
            .containsExactly(WidgetSize(161f, 159f))
    }

    @Test
    fun `invalid exact sizes fall back to valid legacy dimensions`() {
        assertThat(WidgetSizes.from(options(320, 150, SizeF(0f, 0f))))
            .containsExactly(WidgetSize(320f, 150f))
    }


    @Test
    fun `estimated dimensions are excluded from calibration`() {
        val expected = WidgetSize(356f, 159f)
        assertThat(WidgetSizes.from(Bundle(), expected, allowEstimate = false)).isEmpty()
        assertThat(WidgetSizes.from(options(161, 159, SizeF(161f, 159f)), expected, allowEstimate = false)).isEmpty()
        assertThat(WidgetSizes.from(options(350, 159, SizeF(350f, 159f)), expected, allowEstimate = false))
            .containsExactly(WidgetSize(350f, 159f))
    }

    @Test
    fun `small fixed widget rejects stale oversized options`() {
        val expected = WidgetSize(66f, 64f)
        assertThat(WidgetSizes.from(options(161, 159, SizeF(161f, 159f)), expected)).containsExactly(expected)
    }

    private companion object {
        const val ANDROID = "http://schemas.android.com/apk/res/android"
    }
}
