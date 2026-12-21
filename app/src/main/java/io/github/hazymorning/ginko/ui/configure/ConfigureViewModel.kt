package io.github.hazymorning.ginko.ui.configure

import android.app.Application
import android.appwidget.AppWidgetManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.hazymorning.ginko.R
import io.github.hazymorning.ginko.graph
import io.github.hazymorning.ginko.render.WidgetSize
import io.github.hazymorning.ginko.template.TemplateFeatures
import io.github.hazymorning.ginko.template.TemplateInfo
import io.github.hazymorning.ginko.update.RenderWorker
import io.github.hazymorning.ginko.widget.WidgetSizes
import io.github.hazymorning.ginko.widget.WidgetViews
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface ConfigureEvent {
    data class OpenEditor(val templateId: String) : ConfigureEvent

    data class Applied(val liveUpdates: Boolean) : ConfigureEvent
}

class ConfigureViewModel(private val application: Application, private val widgetId: Int) : ViewModel() {
    private val graph = application.graph
    private val events = Channel<ConfigureEvent>(Channel.BUFFERED)
    val eventFlow = events.receiveAsFlow()

    /** The widget's size, which the previews show. */
    val size: WidgetSize =
        application.resources.configuration.let { configuration ->
            val options = AppWidgetManager.getInstance(application).getAppWidgetOptions(widgetId)
            WidgetSizes.shown(WidgetSizes.from(options), configuration)
                ?: WidgetSizes.newWidget(WidgetSizes.grid(application), configuration)
        }

    val templates: StateFlow<List<TemplateInfo>> =
        graph.templates.templates.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            emptyList(),
        )

    val otherUses: StateFlow<Map<String, Int>> =
        graph.widgets.all
            .map { records ->
                records
                    .filterKeys { it != widgetId }
                    .values
                    .groupingBy { it.templateId }
                    .eachCount()
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), emptyMap())

    var configured by mutableStateOf(false)
        private set
    var selected by mutableStateOf<String?>(null)
        private set
    var applying by mutableStateOf(false)
        private set

    init {
        viewModelScope.launch {
            val current = graph.widgets.record(widgetId)?.templateId
            configured = current != null
            selected = current ?: graph.pinRequests.recentRequest()
        }
    }

    fun select(templateId: String) {
        selected = templateId
    }

    fun edit() {
        val templateId = selected ?: return
        events.trySend(ConfigureEvent.OpenEditor(templateId))
    }

    fun editCopy() {
        val templateId = selected ?: return
        viewModelScope.launch {
            val copy = graph.templates.duplicate(templateId) ?: return@launch
            selected = copy.id
            events.send(ConfigureEvent.OpenEditor(copy.id))
        }
    }

    fun createTemplate() {
        viewModelScope.launch {
            val template = graph.templates.createFromSkeleton(application.getString(R.string.template_new_name))
            selected = template.id
            events.send(ConfigureEvent.OpenEditor(template.id))
        }
    }

    fun apply() {
        val templateId = selected ?: return
        if (applying) return
        applying = true
        viewModelScope.launch {
            val source = graph.templates.source(templateId)
            if (source == null) {
                selected = null
                applying = false
                return@launch
            }
            val periodic = TemplateFeatures.of(source).needsPeriodicUpdates
            graph.widgets.bind(widgetId, templateId, periodic)
            // A new widget may show "Tap to set up" until its first render.
            if (!configured) {
                AppWidgetManager.getInstance(application).updateAppWidget(widgetId, WidgetViews.loading(application))
            }
            RenderWorker.enqueue(application, intArrayOf(widgetId), force = true)
            // May start the live service, allowed only in the foreground.
            graph.scheduler.reconcile()
            events.send(ConfigureEvent.Applied(periodic && graph.settings.current().liveUpdates))
        }
    }

    companion object {
        private const val STOP_TIMEOUT_MILLIS = 5_000L

        fun factory(widgetId: Int) =
            viewModelFactory { initializer { ConfigureViewModel(checkNotNull(this[APPLICATION_KEY]), widgetId) } }
    }
}
