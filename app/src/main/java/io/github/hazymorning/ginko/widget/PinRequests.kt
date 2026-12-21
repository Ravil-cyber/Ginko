package io.github.hazymorning.ginko.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
import io.github.hazymorning.ginko.template.TemplateFeatures
import io.github.hazymorning.ginko.template.TemplateRepository
import io.github.hazymorning.ginko.update.RenderWorker
import io.github.hazymorning.ginko.update.UpdateScheduler

class PinRequests(
    private val context: Context,
    private val templates: TemplateRepository,
    private val widgets: WidgetStore,
    private val scheduler: UpdateScheduler,
) {
    private var pending: Pending? = null

    val supported: Boolean get() = AppWidgetManager.getInstance(context).isRequestPinAppWidgetSupported

    fun request(templateId: String): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        if (!manager.isRequestPinAppWidgetSupported) return false
        // Mutable so the system can add the widget id; receiver not exported.
        val callback =
            PendingIntent.getBroadcast(
                context,
                0,
                ActionReceiver.pinned(context, templateId),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
        val provider = ComponentName(context, WidgetProvider::class.java)
        val requested = manager.requestPinAppWidget(provider, null, callback)
        if (requested) pending = Pending(templateId, SystemClock.elapsedRealtime())
        return requested
    }

    /** Some launchers open the configuration for a pinned widget too. */
    fun recentRequest(): String? {
        val request = pending ?: return null
        pending = null
        return request.templateId.takeIf { SystemClock.elapsedRealtime() - request.at < MAX_AGE_MILLIS }
    }

    suspend fun bindPinned(widgetId: Int, templateId: String): Boolean {
        if (widgetId !in WidgetProvider.placedWidgetIds(context)) return false
        if (widgets.record(widgetId) != null) return true
        val source = templates.source(templateId) ?: return false
        widgets.bind(widgetId, templateId, TemplateFeatures.of(source).needsPeriodicUpdates)
        // Replaces "Tap to set up" from an update that came before the binding.
        AppWidgetManager.getInstance(context).updateAppWidget(widgetId, WidgetViews.loading(context))
        RenderWorker.enqueue(context, intArrayOf(widgetId), force = true)
        scheduler.reconcile()
        return true
    }

    private class Pending(val templateId: String, val at: Long)

    private companion object {
        const val MAX_AGE_MILLIS = 5 * 60 * 1000L
    }
}
