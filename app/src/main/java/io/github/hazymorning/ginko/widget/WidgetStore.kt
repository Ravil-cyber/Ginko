package io.github.hazymorning.ginko.widget

import android.content.Context
import io.github.hazymorning.ginko.data.jsonDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable

@Serializable
data class WidgetRecord(val templateId: String, val renderedHash: String? = null, val periodic: Boolean = false)

@Serializable
internal data class WidgetCatalog(val widgets: Map<Int, WidgetRecord> = emptyMap())

class WidgetStore(context: Context) {
    private val store = jsonDataStore(context, "widgets.json", WidgetCatalog.serializer(), WidgetCatalog())

    val all: Flow<Map<Int, WidgetRecord>> = store.data.map { it.widgets }

    suspend fun record(widgetId: Int): WidgetRecord? = store.data.first().widgets[widgetId]

    suspend fun records(): Map<Int, WidgetRecord> = store.data.first().widgets

    suspend fun idsUsing(templateId: String): List<Int> = store.data
        .first()
        .widgets
        .filterValues { it.templateId == templateId }
        .keys
        .toList()

    suspend fun bind(widgetId: Int, templateId: String, periodic: Boolean) =
        edit { it + (widgetId to WidgetRecord(templateId, periodic = periodic)) }

    /** A late pin callback must not overwrite a template explicitly chosen during configuration. */
    suspend fun bindIfAbsent(widgetId: Int, templateId: String, periodic: Boolean): Boolean {
        var inserted = false
        edit { widgets ->
            inserted = widgetId !in widgets
            if (inserted) widgets + (widgetId to WidgetRecord(templateId, periodic = periodic)) else widgets
        }
        return inserted
    }

    suspend fun setPeriodic(templateId: String, periodic: Boolean) = edit { widgets ->
        widgets.mapValues { (_, record) ->
            record.takeUnless { it.templateId == templateId } ?: record.copy(periodic = periodic)
        }
    }

    suspend fun rendered(widgetId: Int, hash: String, periodic: Boolean) = edit { widgets ->
        val record = widgets[widgetId] ?: return@edit widgets
        widgets + (widgetId to record.copy(renderedHash = hash, periodic = periodic))
    }

    suspend fun invalidate(widgetId: Int) = edit { widgets ->
        val record = widgets[widgetId] ?: return@edit widgets
        widgets + (widgetId to record.copy(renderedHash = null))
    }

    suspend fun remove(widgetIds: Collection<Int>) = edit { it - widgetIds.toSet() }

    /**
     * New ids can repeat old ones. Move all known records in one transaction, or keep the old
     * catalog intact if the mapping is malformed or would overwrite an unrelated record.
     */
    suspend fun restore(oldIds: IntArray, newIds: IntArray): Set<Int>? {
        if (oldIds.size != newIds.size || oldIds.isEmpty() ||
            oldIds.any { it <= 0 } || newIds.any { it <= 0 } ||
            oldIds.toSet().size != oldIds.size || newIds.toSet().size != newIds.size
        ) return null
        val old = oldIds.toSet()
        var restored: Set<Int>? = null
        edit { widgets ->
            val moved = oldIds.zip(newIds).mapNotNull { (from, to) ->
                widgets[from]?.let { to to it.copy(renderedHash = null) }
            }
            if (moved.any { (to, _) -> to in widgets && to !in old }) return@edit widgets
            restored = moved.map { it.first }.toSet()
            widgets - old + moved
        }
        return restored
    }

    private suspend fun edit(change: (Map<Int, WidgetRecord>) -> Map<Int, WidgetRecord>) {
        store.updateData { it.copy(widgets = change(it.widgets)) }
    }
}
