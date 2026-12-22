package io.github.hazymorning.ginko.widget

import android.app.PendingIntent
import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.DrawableRes
import io.github.hazymorning.ginko.R
import io.github.hazymorning.ginko.render.ActionElement
import io.github.hazymorning.ginko.render.WidgetSize

data class WidgetFrame(
    val size: WidgetSize,
    val light: Bitmap?,
    val dark: Bitmap?,
    val elements: List<ActionElement>,
) {
    val hotspots: List<Hotspot> get() = Hotspot.from(elements)
}

class WidgetViews(private val context: Context, private val intents: ActionIntents) {
    fun content(widgetId: Int, frames: List<WidgetFrame>, errorTap: PendingIntent?, taps: TapContext): RemoteViews {
        val bySize =
            frames.withIndex().associate { (index, frame) ->
                SizeF(frame.size.widthDp, frame.size.heightDp) to
                    frameViews(widgetId, index, frame, errorTap, taps)
            }
        return bySize.values.singleOrNull() ?: RemoteViews(bySize)
    }

    /**
     * The message, centered: in the largest text that fits whole, with its icon where there is room, else the icon
     * alone. Fitted to each size the launcher reports, and to the sizes between, as while the widget is resized.
     */
    fun message(text: String, @DrawableRes icon: Int, tap: PendingIntent, sizes: List<WidgetSize>): RemoteViews =
        RemoteViews(
            MessageFit(context, text)
                .forms(sizes.map { SizeF(it.widthDp, it.heightDp) })
                .mapValues { (_, form) -> messageViews(form, text, icon, tap) },
        )

    private fun messageViews(form: MessageFit.Form?, text: String, @DrawableRes icon: Int, tap: PendingIntent) =
        RemoteViews(context.packageName, form?.layout ?: R.layout.widget_message_icon).apply {
            if (form?.layout != R.layout.widget_message_text) setImageViewResource(R.id.widget_message_icon, icon)
            if (form == null) {
                setContentDescription(R.id.widget_message, text)
            } else {
                setTextViewText(R.id.widget_message_text, text)
                setTextViewTextSize(R.id.widget_message_text, TypedValue.COMPLEX_UNIT_SP, form.textSp)
                // Should the home screen's font run wider, the text ends in an ellipsis rather than spill.
                setInt(R.id.widget_message_text, "setMaxLines", form.lines)
            }
            setOnClickPendingIntent(R.id.widget_message, tap)
        }

    private fun frameViews(
        widgetId: Int,
        frameIndex: Int,
        frame: WidgetFrame,
        errorTap: PendingIntent?,
        taps: TapContext,
    ): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget)
        val light = frame.light
        val dark = frame.dark
        if (light != null && dark != null) {
            views.setIcon(R.id.widget_image, "setImageIcon", Icon.createWithBitmap(light), Icon.createWithBitmap(dark))
        } else {
            views.setImageViewBitmap(R.id.widget_image, checkNotNull(light ?: dark))
        }
        // Keep the bitmap and absolute-pixel hotspots in the same top-left coordinate space.
        // A launcher may temporarily allocate a different size while options are being delivered.
        val bitmap = checkNotNull(light ?: dark)
        views.setViewLayoutWidth(R.id.widget_image, bitmap.width.toFloat(), PX)
        views.setViewLayoutHeight(R.id.widget_image, bitmap.height.toFloat(), PX)
        val hotspots = frame.hotspots
        HOTSPOT_IDS.forEachIndexed { slot, viewId ->
            val hotspot = hotspots.getOrNull(slot)
            if (hotspot == null) {
                views.setViewVisibility(viewId, View.GONE)
            } else {
                val bounds = hotspot.bounds
                views.setViewVisibility(viewId, View.VISIBLE)
                views.setViewLayoutMargin(viewId, RemoteViews.MARGIN_START, bounds.left.toFloat(), PX)
                views.setViewLayoutMargin(viewId, RemoteViews.MARGIN_TOP, bounds.top.toFloat(), PX)
                views.setViewLayoutWidth(viewId, bounds.width.toFloat(), PX)
                views.setViewLayoutHeight(viewId, bounds.height.toFloat(), PX)
                views.setContentDescription(viewId, hotspot.label)
                views.setOnClickPendingIntent(
                    viewId,
                    intents.forHotspot(
                        widgetId,
                        frameIndex * Hotspot.MAX_PER_WIDGET + slot,
                        hotspot.action,
                        taps,
                    ),
                )
            }
        }
        if (errorTap == null) {
            views.setViewVisibility(R.id.widget_error, View.GONE)
        } else {
            views.setViewVisibility(R.id.widget_error, View.VISIBLE)
            views.setOnClickPendingIntent(R.id.widget_error, errorTap)
        }
        return views
    }

    companion object {
        private const val PX = TypedValue.COMPLEX_UNIT_PX

        /** Until the first render, and for the moment after a template is chosen. */
        fun loading(context: Context): RemoteViews =
            RemoteViews(context.packageName, R.layout.widget_message_icon).apply {
                // Home screens may reuse the views of a message in the same layout, with its icon, text and tap.
                setImageViewResource(R.id.widget_message_icon, R.drawable.ic_widgets_rounded)
                setContentDescription(R.id.widget_message, context.getString(R.string.widget_loading))
                setOnClickPendingIntent(R.id.widget_message, null)
            }

        val HOTSPOT_IDS =
            intArrayOf(
                R.id.hotspot_0,
                R.id.hotspot_1,
                R.id.hotspot_2,
                R.id.hotspot_3,
                R.id.hotspot_4,
                R.id.hotspot_5,
                R.id.hotspot_6,
                R.id.hotspot_7,
                R.id.hotspot_8,
                R.id.hotspot_9,
                R.id.hotspot_10,
                R.id.hotspot_11,
                R.id.hotspot_12,
                R.id.hotspot_13,
                R.id.hotspot_14,
                R.id.hotspot_15,
                R.id.hotspot_16,
                R.id.hotspot_17,
                R.id.hotspot_18,
                R.id.hotspot_19,
                R.id.hotspot_20,
                R.id.hotspot_21,
                R.id.hotspot_22,
                R.id.hotspot_23,
            )
    }
}
