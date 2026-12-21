package io.github.hazymorning.ginko.widget

import android.content.Context
import android.content.res.Configuration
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

    private companion object {
        const val ANDROID = "http://schemas.android.com/apk/res/android"
    }
}
