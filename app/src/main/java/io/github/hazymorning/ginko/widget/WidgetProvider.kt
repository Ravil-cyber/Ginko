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

class WidgetProvider : AppWidgetProvider() {
    companion object {
        fun placedWidgetIds(context: Context): List<Int> = AppWidgetManager
            .getInstance(context)
            .getAppWidgetIds(ComponentName(context, WidgetProvider::class.java))
            .toList()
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
        // All widgets: a new size can refine the grid that tiles follow.
        RenderWorker.enqueue(context, placedWidgetIds(context).plus(appWidgetId).distinct().toIntArray(), force = false)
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
