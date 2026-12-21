package io.github.hazymorning.ginko.widget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.icu.text.BreakIterator
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.RemoteViews
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.hazymorning.ginko.R
import io.github.hazymorning.ginko.render.WidgetSize
import kotlin.math.ceil
import kotlin.math.floor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetMessageTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val tap = PendingIntent.getActivity(context, 0, Intent(), PendingIntent.FLAG_IMMUTABLE)

    // How a home screen picks among sized views.
    private val pick =
        RemoteViews::class.java
            .getDeclaredMethod("getRemoteViewsToApply", Context::class.java, SizeF::class.java)
            .apply { isAccessible = true }

    @Test
    fun english() = checkAll()

    @Test
    @Config(qualifiers = "de-420dpi")
    fun german() = checkAll()

    @Test
    @Config(qualifiers = "de-xxhdpi")
    fun largeFont() {
        RuntimeEnvironment.setFontScale(1.3f)
        checkAll()
    }

    @Test
    @Config(qualifiers = "de")
    fun largestFont() {
        RuntimeEnvironment.setFontScale(2f)
        checkAll()
    }

    @Test
    fun largeWidgetsShowIconAndFullSizeText() {
        for (text in MESSAGES.map { context.getString(it) }) {
            val shown =
                show(views().message(text, R.drawable.ic_touch_app, tap, listOf(WidgetSize(351f, 159f))), 351, 159)
            val view = shown.findViewById<TextView>(R.id.widget_message_text)
            assertEquals(text, sp(14f), view.textSize, 0.5f)
            assertEquals(text, View.VISIBLE, shown.findViewById<View>(R.id.widget_message_icon).visibility)
        }
    }

    @Test
    fun tinyWidgetsShowTheIconAlone() {
        val text = context.getString(MESSAGES.first())
        val shown = show(views().message(text, R.drawable.ic_touch_app, tap, listOf(WidgetSize(40f, 40f))), 40, 40)
        assertEquals(null, shown.findViewById<TextView>(R.id.widget_message_text))
        assertEquals(text, shown.contentDescription)
    }

    @Test
    fun loadingTakesOverTheViewsOfAMessage() {
        val text = context.getString(R.string.widget_tap_to_set_up)
        val shown = show(views().message(text, R.drawable.ic_touch_app, tap, listOf(WidgetSize(40f, 40f))), 40, 40)
        assertTrue(shown.hasOnClickListeners())
        // Home screens reuse the views of a layout for the next views in it.
        WidgetViews.loading(context).reapply(context, shown)
        assertEquals(context.getString(R.string.widget_loading), shown.contentDescription)
        assertFalse(shown.hasOnClickListeners())
    }

    @Test
    fun manyReportedSizesStayWithinTheLimit() {
        val sizes = (1..20).map { WidgetSize(60f + it * 15, 50f + it * 10) }
        views().message(context.getString(MESSAGES.last()), R.drawable.ic_error_circle, tap, sizes)
    }

    private fun checkAll() {
        val views = views()
        val density = context.resources.displayMetrics.density
        for (text in MESSAGES.map { context.getString(it) }) {
            val between = views.message(text, R.drawable.ic_touch_app, tap, emptyList())
            for ((widthDp, heightDp) in SIZES) {
                // Launchers report a widget's size from its pixels.
                val width = floor(widthDp * density).toInt()
                val height = floor(heightDp * density).toInt()
                val size = WidgetSize(width / density, height / density)
                val label = "'$text' at ${size.widthDp}×${size.heightDp}"
                val reported = views.message(text, R.drawable.ic_touch_app, tap, listOf(size))
                val shown = show(reported, width, height)
                checkWhole(shown, text, label)
                // At the size the launcher reports, the message comes in the form chosen for it.
                val form = MessageFit(context, text).largest(SizeF(ceil(size.widthDp), ceil(size.heightDp)))
                assertEquals(label, form?.layout ?: R.layout.widget_message_icon, shown.getTag(LAYOUT_TAG))
                form?.let { assertEquals(label, sp(it.textSp), shown.findText().textSize, 0.5f) }
                // And whole wherever else a home screen may show it, as in a widget a few pixels smaller.
                for (less in 1..3) {
                    checkWhole(
                        show(reported, width - less, height - less),
                        text,
                        "$label, $less px less",
                    )
                }
                checkWhole(show(between, width, height), text, "$label, not reported")
            }
        }
    }

    /** The text, if shown, in whole words, all of it, inside the widget. */
    private fun checkWhole(shown: View, text: String, label: String) {
        val view = shown.findViewById<TextView>(R.id.widget_message_text) ?: return
        val layout = view.layout
        val lines = layout.lineCount
        assertEquals(label, text, view.text.toString())
        assertTrue(label, lines <= view.maxLines)
        assertEquals(label, 0, layout.getEllipsisCount(lines - 1))
        val breaks = BreakIterator.getLineInstance().also { it.setText(text) }
        for (line in 0 until lines - 1) assertTrue("$label: line $line", breaks.isBoundary(layout.getLineEnd(line)))
        assertTrue(label, layout.height <= view.height - view.compoundPaddingTop - view.compoundPaddingBottom)
        val bounds = Rect(0, 0, view.width, view.height)
        (shown as ViewGroup).offsetDescendantRectToMyCoords(view, bounds)
        assertTrue("$label: $bounds", bounds.top >= 0 && bounds.bottom <= shown.height)
        assertTrue("$label: $bounds", bounds.left >= 0 && bounds.right <= shown.width)
        shown.findViewById<View>(R.id.widget_message_icon)?.let { icon ->
            val iconBounds = Rect(0, 0, icon.width, icon.height)
            shown.offsetDescendantRectToMyCoords(icon, iconBounds)
            assertTrue("$label: icon $iconBounds", iconBounds.top >= 0)
        }
    }

    /** [views] in a widget of [width] × [height] px, as a home screen picks and lays them out. */
    private fun show(views: RemoteViews, width: Int, height: Int): View {
        val density = context.resources.displayMetrics.density
        val chosen = pick.invoke(views, context, SizeF(width / density, height / density)) as RemoteViews
        val parent = FrameLayout(context)
        val shown = chosen.apply(context, parent)
        shown.setTag(LAYOUT_TAG, chosen.layoutId)
        parent.addView(
            shown,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
        )
        parent.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
        )
        parent.layout(0, 0, width, height)
        return shown
    }

    private fun View.findText(): TextView = findViewById(R.id.widget_message_text)

    private fun views() = WidgetViews(context, ActionIntents(context, DefaultApps(context)))

    private fun sp(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, context.resources.displayMetrics)

    private companion object {
        val LAYOUT_TAG = R.id.widget_message

        val MESSAGES =
            listOf(
                R.string.widget_tap_to_set_up,
                R.string.widget_needs_permission,
                R.string.needs_home_assistant,
                R.string.widget_error_tap,
            )

        /** Widgets of one to four columns and one to three rows on common grids, and a few sizes in between. */
        val SIZES: List<Pair<Float, Float>> =
            listOf(
                // Cell and gap widths, then heights: 360 dp and 412 dp phones, five columns, a tablet.
                floatArrayOf(56.97f, 25.03f, 55.24f, 26.76f),
                floatArrayOf(66f, 29f, 64f, 31f),
                floatArrayOf(52.8f, 23.2f, 51.2f, 24.8f),
                floatArrayOf(88.93f, 39.07f, 86.23f, 41.77f),
            ).flatMap { (cell, gap, rowCell, rowGap) ->
                (1..4).flatMap { columns ->
                    (1..3).map { rows ->
                        (columns * cell + (columns - 1) * gap) to (rows * rowCell + (rows - 1) * rowGap)
                    }
                }
            } + listOf(40f to 40f, 90f to 46f, 100f to 52f, 65f to 67f, 200f to 80f, 120f to 300f)
    }
}
