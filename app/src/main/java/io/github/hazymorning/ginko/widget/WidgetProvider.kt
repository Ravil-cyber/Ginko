package io.github.hazymorning.ginko.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import io.github.hazymorning.ginko.graph
import io.github.hazymorning.ginko.update.RenderWorker
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

open class WidgetProvider : AppWidgetProvider() {
    companion object {
        fun placedWidgetIds(context: Context): List<Int> {
            val manager = AppWidgetManager.getInstance(context)
            return WidgetProviderCatalog.providers
                .flatMap { manager.getAppWidgetIds(ComponentName(context, it)).toList() }
                .distinct()
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        RenderWorker.enqueue(context, appWidgetIds, force = true)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        // Rebuild the resized widget even if a launcher reports the same size after it changes.
        RenderWorker.enqueue(context, intArrayOf(appWidgetId), force = true)
        // Other widgets can use the new size to refine their grid.
        val others = placedWidgetIds(context).filterNot { it == appWidgetId }
        if (others.isNotEmpty()) RenderWorker.enqueue(context, others.toIntArray(), force = false)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        val graph = context.graph
        launchAsync(graph.scope) {
            graph.widgets.remove(appWidgetIds.toList())
            graph.snapshots.delete(appWidgetIds.toList())
            graph.scheduler.reconcile()
        }
    }

    override fun onRestored(context: Context, oldWidgetIds: IntArray, newWidgetIds: IntArray) {
        val graph = context.graph
        launchAsync(graph.scope) {
            graph.widgets.restore(oldWidgetIds, newWidgetIds)
            RenderWorker.enqueue(context, newWidgetIds, force = true)
        }
    }
}

/** Separate picker entries avoid resizing a 2 × 2 bitmap on launchers that misreport resize options. */
class WideWidgetProvider : WidgetProvider()

class LargeWidgetProvider : WidgetProvider()

class Widget1x1Provider : WidgetProvider()

class Widget2x1Provider : WidgetProvider()

class Widget3x2Provider : WidgetProvider()

class Widget4x1Provider : WidgetProvider()

class Widget5x1Provider : WidgetProvider()

class Widget5x2Provider : WidgetProvider()

class Widget5x4Provider : WidgetProvider()

fun BroadcastReceiver.launchAsync(scope: CoroutineScope, block: suspend () -> Unit) {
    val pending = goAsync()
    scope.launch {
        try {
            block()
        } catch (_: IOException) {
            // A full disk must not end the process.
        } finally {
            pending.finish()
        }
    }
}
