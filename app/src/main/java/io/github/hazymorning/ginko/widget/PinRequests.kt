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
import java.util.UUID

class PinRequests(
    private val context: Context,
    private val templates: TemplateRepository,
    private val widgets: WidgetStore,
    private val scheduler: UpdateScheduler,
) {
    private var pending: Pending? = null

    val supported: Boolean get() = AppWidgetManager.getInstance(context).isRequestPinAppWidgetSupported

    fun request(templateId: String, columns: Int = 2, rows: Int = 2): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        if (!manager.isRequestPinAppWidgetSupported) return false
        val type = WidgetProviderCatalog.provider(columns, rows) ?: return false
        val provider = ComponentName(context, type)
        // Mutable so the system can add the widget id; receiver not exported.
        // A unique identifier prevents a later request from rewriting an outstanding callback.
        val requestId = UUID.randomUUID().toString()
        val callback =
            PendingIntent.getBroadcast(
                context,
                0,
                ActionReceiver.pinned(context, templateId, provider.className, requestId),
                PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_MUTABLE,
            )
        val requested =
            try {
                manager.requestPinAppWidget(provider, null, callback)
            } catch (_: IllegalStateException) {
                // The app is no longer in the foreground.
                false
            } catch (_: IllegalArgumentException) {
                false
            }
        if (requested) {
            pending = Pending(templateId, provider, requestId, SystemClock.elapsedRealtime())
        } else {
            callback.cancel()
        }
        return requested
    }

    /** Some launchers open the configuration for a pinned widget too. */
    fun recentRequest(widgetId: Int): String? {
        val request = pending ?: return null
        if (SystemClock.elapsedRealtime() - request.at >= MAX_AGE_MILLIS) {
            pending = null
            return null
        }
        if (AppWidgetManager.getInstance(context).getAppWidgetInfo(widgetId)?.provider != request.provider) return null
        pending = null
        return request.templateId
    }

    fun completeRequest(requestId: String) {
        if (pending?.requestId == requestId) pending = null
    }

    suspend fun bindPinned(widgetId: Int, templateId: String, provider: String): Boolean {
        val info = AppWidgetManager.getInstance(context).getAppWidgetInfo(widgetId) ?: return false
        if (info.provider != ComponentName(context.packageName, provider)) return false
        if (widgetId !in WidgetProvider.placedWidgetIds(context)) return false
        if (widgets.record(widgetId) != null) return true
        val source = templates.source(templateId) ?: return false
        if (!widgets.bindIfAbsent(widgetId, templateId, TemplateFeatures.of(source).needsPeriodicUpdates)) return true
        // Replaces "Tap to set up" from an update that came before the binding.
        AppWidgetManager.getInstance(context).updateAppWidget(widgetId, WidgetViews.loading(context))
        RenderWorker.enqueue(context, intArrayOf(widgetId), force = true)
        scheduler.reconcile()
        return true
    }

    private class Pending(val templateId: String, val provider: ComponentName, val requestId: String, val at: Long)

    private companion object {
        const val MAX_AGE_MILLIS = 5 * 60 * 1000L
    }
}
