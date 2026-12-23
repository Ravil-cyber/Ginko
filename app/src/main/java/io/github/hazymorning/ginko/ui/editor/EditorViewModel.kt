package io.github.hazymorning.ginko.ui.editor

import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Bundle
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.hazymorning.ginko.R
import io.github.hazymorning.ginko.graph
import io.github.hazymorning.ginko.ha.HaDocument
import io.github.hazymorning.ginko.ha.HaEntity
import io.github.hazymorning.ginko.ha.HaErrorText
import io.github.hazymorning.ginko.ha.HaRender
import io.github.hazymorning.ginko.ha.HaResult
import io.github.hazymorning.ginko.render.PageMessage
import io.github.hazymorning.ginko.render.RenderErrorText
import io.github.hazymorning.ginko.render.RenderRequest
import io.github.hazymorning.ginko.render.RenderResult
import io.github.hazymorning.ginko.render.Side
import io.github.hazymorning.ginko.render.SourceNode
import io.github.hazymorning.ginko.render.WidgetSize
import io.github.hazymorning.ginko.template.SourceElements
import io.github.hazymorning.ginko.template.TemplateFeatures
import io.github.hazymorning.ginko.template.TemplatePermissions
import io.github.hazymorning.ginko.widget.ActionProblem
import io.github.hazymorning.ginko.widget.Hotspot
import io.github.hazymorning.ginko.widget.ParsedAction
import io.github.hazymorning.ginko.widget.WidgetSizes
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

sealed interface PreviewState {
    data object Waiting : PreviewState

    data class Rendered(
        val bitmap: Bitmap,
        val size: WidgetSize,
        val hotspots: List<Hotspot>,
        val warnings: List<String>,
        val messages: List<PageMessage>,
        val source: String,
        val tags: List<SourceElements.Tag>,
        val hotspotSources: List<Int?>,
        val nodes: List<SourceNode>,
    ) : PreviewState

    data class Failed(val error: String, val messages: List<PageMessage>) : PreviewState

    data object NeedsHomeAssistant : PreviewState

    data object NeedsPermission : PreviewState
}

sealed interface EditorEvent {
    data class Saved(val widgetCount: Int) : EditorEvent

    data object PinUnsupported : EditorEvent

    data object ActionAssigned : EditorEvent

    data class EntityAssigned(val name: String) : EditorEvent

    data object PreviewOutdated : EditorEvent
}

enum class TargetStatus {
    EDITABLE,
    COMPUTED,
    OUTDATED,
}

class EditorViewModel(
    private val application: Application,
    private val savedState: SavedStateHandle,
    private val templateId: String,
    widgetError: String?,
    openedFor: Int,
) : ViewModel() {
    private val graph = application.graph
    private val events = Channel<EditorEvent>(Channel.BUFFERED)
    val eventFlow = events.receiveAsFlow()

    val text = TextFieldState()
    var name by mutableStateOf("")
        private set
    var loaded by mutableStateOf(false)
        private set
    var missing by mutableStateOf(false)
        private set
    private var savedSource by mutableStateOf("")

    var widgetError by mutableStateOf(widgetError)
        private set

    var conflict by mutableStateOf<PendingSave?>(null)
        private set

    var closeRequested by mutableStateOf(false)
        private set

    private var lastWrite: Job? = null

    var sizes by mutableStateOf<List<PreviewSize>>(emptyList())
        private set
    var size by mutableStateOf<PreviewSize?>(null)
        private set

    /** Whether the sizes are those of a home screen turned sideways, null where that grid is unknown. */
    var landscape by mutableStateOf<Boolean?>(null)
        private set
    private val sizeUpdates = Mutex()

    /** The widget the editor was opened for. */
    private var widgetId: Int = savedState[KEY_WIDGET] ?: openedFor
    var preview by mutableStateOf<PreviewState>(PreviewState.Waiting)
        private set
    var rendering by mutableStateOf(false)
        private set

    var previewDark by mutableStateOf(isNight())
        private set
    var themed by mutableStateOf(false)
        private set

    var granted by mutableStateOf<Set<String>>(emptySet())
        private set

    private var requested by mutableStateOf<Set<String>>(emptySet())

    private var lastBlocked = emptySet<String>()

    val missingPermissions: List<String>
        get() = TemplatePermissions.ordered(requested - granted)

    val hasChanges by derivedStateOf { loaded && !text.text.contentEquals(savedSource) }

    val homeAssistantReady: StateFlow<Boolean> = graph.homeAssistant.configured

    suspend fun entities(): HaResult<List<HaEntity>> = graph.homeAssistant.entities()

    init {
        viewModelScope.launch {
            graph.templatesPrepared.await()
            val info = graph.templates.info(templateId)
            name = info?.name.orEmpty()
            granted = info?.permissions.orEmpty()
            val source = graph.templates.source(templateId)
            if (source == null) {
                missing = true
                return@launch
            }
            val unsaved = savedState.get<Bundle>(KEY_UNSAVED)?.getString(KEY_UNSAVED)
            text.setTextAndPlaceCursorAtEnd(unsaved ?: source)
            text.undoState.clearHistory()
            savedSource = source
            loaded = true
            savedState.setSavedStateProvider(KEY_UNSAVED) {
                val current = text.text.toString()
                val keep = hasChanges && current.length <= MAX_UNSAVED_CHARS
                Bundle().apply { if (keep) putString(KEY_UNSAVED, current) }
            }
            refreshSizes()
            launch {
                graph.widgets.all
                    .map { records -> records.mapValues { it.value.templateId } }
                    .distinctUntilChanged()
                    .drop(1)
                    .collect { refreshSizes() }
            }
            val inputs =
                snapshotFlow {
                    size?.let {
                        PreviewInputs(
                            text.text.toString(),
                            it.size,
                            it.columns,
                            it.rows,
                            landscape == true,
                            previewDark,
                            granted,
                        )
                    }
                }
            var last: PreviewInputs? = null
            inputs.filterNotNull().collectLatest { current ->
                // Waits for a pause in typing; other changes show at once.
                val typing = last != null && last?.source != current.source
                last = current
                if (typing) delay(PREVIEW_DELAY_MILLIS)
                renderPreview(current)
            }
        }
    }

    fun selectSize(selected: PreviewSize) {
        size = selected
        savedState[KEY_SIZE] = intArrayOf(selected.columns, selected.rows)
    }

    fun selectLandscape(turned: Boolean) {
        savedState[KEY_TURNED] = turned
        viewModelScope.launch { refreshSizes() }
    }

    /** Shows the widget [id], as when the editor is opened for it again. */
    fun openFor(id: Int) {
        widgetId = id
        savedState[KEY_WIDGET] = id
        savedState.remove<IntArray>(KEY_SIZE)
        savedState.remove<Boolean>(KEY_TURNED)
        if (loaded) viewModelScope.launch { refreshSizes() }
    }

    fun togglePreviewDark() {
        previewDark = !previewDark
    }

    fun allowRequested() {
        val missing = requested - granted
        if (missing.isEmpty()) return
        granted = granted + missing
        afterWrites { graph.grant(templateId, missing) }
    }

    fun revoke(permission: String) {
        granted = granted - permission
        afterWrites { graph.revoke(templateId, setOf(permission)) }
    }

    fun addToHomeScreen(columns: Int, rows: Int) {
        val source = text.text.toString()
        viewModelScope.launch {
            lastWrite?.join()
            val stored = graph.templates.source(templateId)
            if (stored == null) {
                missing = true
                return@launch
            }
            if (stored != savedSource && stored != source) {
                conflict = PendingSave(source, false)
                return@launch
            }
            if (stored != source) {
                write(source, close = false)
                lastWrite?.join()
                if (graph.templates.source(templateId) != source) return@launch
            }
            if (!graph.pinRequests.request(templateId, columns, rows)) events.trySend(EditorEvent.PinUnsupported)
        }
    }

    fun dismissWidgetError() {
        widgetError = null
    }

    fun showWidgetError(message: String) {
        widgetError = message
    }

    fun insert(snippet: String) {
        text.edit {
            replace(selection.min, selection.max, snippet)
        }
    }

    fun replaceAll(code: String) {
        text.edit {
            replace(0, length, code)
            placeCursorBeforeCharAt(0)
        }
    }

    /** [x], [y] in bitmap pixels. */
    fun targetAt(x: Int, y: Int): PreviewTarget? {
        val rendered = preview as? PreviewState.Rendered ?: return null
        return PreviewTargets.at(x, y, rendered.hotspots, rendered.hotspotSources, rendered.nodes)
    }

    fun targetOfHotspot(index: Int): PreviewTarget? {
        val rendered = preview as? PreviewState.Rendered ?: return null
        return PreviewTargets.ofHotspot(index, rendered.hotspots, rendered.hotspotSources)
    }

    fun shownEntityOf(target: PreviewTarget): String? {
        if (target.hotspot != null) return null
        val rendered = preview as? PreviewState.Rendered ?: return null
        val tag = target.source?.let(rendered.tags::getOrNull) ?: return null
        return TemplateFeatures.entities(tag.text).firstOrNull()
    }

    fun statusOf(target: PreviewTarget): TargetStatus {
        val rendered = preview as? PreviewState.Rendered
        if (rendered == null || rendered.source != text.text.toString()) return TargetStatus.OUTDATED
        val tag = target.source?.let(rendered.tags::getOrNull)
        return if (tag == null || tag.dynamic) TargetStatus.COMPUTED else TargetStatus.EDITABLE
    }

    fun assignAction(target: PreviewTarget, choice: ActionChoice?) {
        val rendered = preview as? PreviewState.Rendered
        val tag = target.source?.let { rendered?.tags?.getOrNull(it) }
        if (statusOf(target) != TargetStatus.EDITABLE || tag == null) {
            events.trySend(EditorEvent.PreviewOutdated)
            return
        }
        val retagged =
            SourceElements.retag(
                tag,
                choice?.attributes.orEmpty(),
                choice?.label?.takeIf(String::isNotBlank),
            )
        text.edit { replace(tag.start, tag.end, retagged) }
        val event =
            if (choice is ActionChoice.HomeAssistant && choice.effect == ActionChoice.HomeAssistant.Effect.SHOW) {
                EditorEvent.EntityAssigned(choice.entity.name)
            } else {
                EditorEvent.ActionAssigned
            }
        events.trySend(event)
    }

    fun save(close: Boolean = false) {
        val source = text.text.toString()
        viewModelScope.launch {
            lastWrite?.join()
            val stored = graph.templates.source(templateId)
            when {
                stored == null -> missing = true
                stored != savedSource && stored != source -> conflict = PendingSave(source, close)
                else -> write(source, close)
            }
        }
    }

    fun overwrite() {
        val pending = conflict ?: return
        conflict = null
        write(pending.source, pending.close)
    }

    fun keepEditing() {
        conflict = null
    }

    /** Picks up what changed while the editor was away: the saved template, if not edited here, and the widgets. */
    fun refresh() {
        if (!loaded) return
        viewModelScope.launch { refreshSizes() }
        viewModelScope.launch {
            lastWrite?.join()
            graph.templates.info(templateId)?.let { granted = it.permissions }
            val stored = graph.templates.source(templateId) ?: return@launch
            if (!hasChanges && stored != savedSource) {
                text.setTextAndPlaceCursorAtEnd(stored)
                text.undoState.clearHistory()
                savedSource = stored
            }
        }
    }

    private fun write(source: String, close: Boolean) {
        if (close) closeRequested = true
        afterWrites {
            graph.templates.save(templateId, source)
            savedSource = source
            events.trySend(EditorEvent.Saved(graph.templateChanged(templateId, source)))
        }
    }

    private fun afterWrites(change: suspend () -> Unit) {
        val previous = lastWrite
        lastWrite =
            graph.scope.launch {
                previous?.join()
                change()
            }
    }

    class PendingSave(val source: String, val close: Boolean)

    private data class PreviewInputs(
        val source: String,
        val size: WidgetSize,
        val columns: Int,
        val rows: Int,
        val landscape: Boolean,
        val dark: Boolean,
        val granted: Set<String>,
    )

    /**
     * Follows the widgets on the home screen: a widget with this template that is new or resized gets shown, else the
     * size picked here stays, else the default.
     */
    private suspend fun refreshSizes() = sizeUpdates.withLock {
        val configuration = application.resources.configuration
        val (grid, reported, records) =
            withContext(Dispatchers.IO) {
                val reported = WidgetSizes.placed(application)
                Triple(WidgetSizes.grid(application, reported), reported, graph.widgets.records())
            }
        val turned = grid.knowsLandscape && (savedState[KEY_TURNED] ?: WidgetSizes.turned(configuration))
        val widgets =
            reported.mapNotNull { (id, sizes) ->
                WidgetSizes.onScreen(sizes, configuration)?.let { onScreen ->
                    PlacedWidget(
                        id,
                        records[id]?.templateId,
                        if (turned) onScreen.turned else onScreen.upright,
                        WidgetSizes.fixedCells(application, id),
                    )
                }
            }
        val found = PreviewSizes.of(grid, turned, widgets, templateId, widgetId)
        // Sizes as the launcher reports them, so that only a widget placed or resized counts, not a new estimate.
        val mine =
            reported
                .filterKeys { id -> id == widgetId || records[id]?.templateId == templateId }
                .mapValues { (_, sizes) -> sizes.sortedWith(compareBy(WidgetSize::widthDp, WidgetSize::heightDp)) }
        val before = savedState.get<Bundle>(KEY_SEEN)?.let(::seenFrom)
        savedState[KEY_SEEN] = seenBundle(mine)
        val changed = before?.let { mine.keys.firstOrNull { id -> !sameSizes(before[id], mine.getValue(id)) } }
        changed
            ?.let { id -> widgets.firstOrNull { it.id == id } }
            ?.let { it.cells(grid) }
            ?.let { (columns, rows) -> savedState[KEY_SIZE] = intArrayOf(columns, rows) }
        val wanted = savedState.get<IntArray>(KEY_SIZE)?.takeIf { it.size == 2 }
        val shown = wanted?.let { (columns, rows) -> found.firstOrNull { it.columns == columns && it.rows == rows } }
        if (shown == null) savedState.remove<IntArray>(KEY_SIZE)
        sizes = found
        landscape = turned.takeIf { grid.knowsLandscape }
        size = shown ?: PreviewSizes.default(found, openedForWidget = widgetId != AppWidgetManager.INVALID_APPWIDGET_ID)
    }

    private suspend fun renderPreview(inputs: PreviewInputs) {
        val source = inputs.source
        val features = TemplateFeatures.of(source)
        themed = features.themed
        val permissions = TemplatePermissions.forRender(inputs.granted)
        val askedBySource = TemplatePermissions.requestedBy(source)
        requested = askedBySource + lastBlocked
        rendering = true
        try {
            if (TemplatePermissions.lacksDataPermission(features, permissions)) {
                preview = PreviewState.NeedsPermission
                return
            }
            val data = graph.widgetData.forTemplate(features, permissions)
            val annotated = SourceElements.annotate(source)
            val rendered = graph.homeAssistant.document(annotated.html, features, permissions.homeAssistant)
            val document =
                when (rendered) {
                    is HaRender.Ready -> rendered.document

                    HaRender.NotConfigured -> {
                        preview = PreviewState.NeedsHomeAssistant
                        return
                    }

                    is HaRender.Failed -> {
                        preview = PreviewState.Failed(HaErrorText.of(application, rendered.error), emptyList())
                        return
                    }
                }
            val dark = features.themed && inputs.dark
            val result =
                graph.renderer.render(
                    RenderRequest(
                        document.html,
                        inputs.size,
                        dark,
                        features.async,
                        permissions,
                        inspect = true,
                        data = data,
                        homeAssistant = document.homeAssistant,
                        gridCells = withContext(Dispatchers.IO) {
                            WidgetSizes.grid(application).cells(inputs.size, inputs.columns to inputs.rows)
                        },
                    ),
                )
            lastBlocked = result.blocked
            requested = askedBySource + result.blocked
            preview =
                when (result) {
                    is RenderResult.Success -> {
                        val hotspots = Hotspot.from(result.elements)
                        PreviewState.Rendered(
                            bitmap = result.bitmap,
                            size = inputs.size,
                            hotspots = hotspots,
                            warnings =
                                listOfNotNull(cutOff(inputs, result.cut)) +
                                    warnings(features, result.elements.size, hotspots, document),
                            messages = result.messages,
                            source = source,
                            tags = annotated.tags,
                            hotspotSources =
                                result.elements.take(hotspots.size).map {
                                    it.data[SourceElements.MARKER_KEY]?.toIntOrNull()
                                },
                            nodes = result.nodes,
                        )
                    }

                    is RenderResult.Failure -> PreviewState.Failed(
                        RenderErrorText.of(application, result.error),
                        result.messages,
                    )
                }
        } finally {
            rendering = false
        }
    }

    private fun warnings(
        features: TemplateFeatures,
        elementCount: Int,
        hotspots: List<Hotspot>,
        document: HaDocument,
    ): List<String> = buildList {
        document.problem?.let { problem ->
            val shown = if (document.homeAssistant) R.string.warning_ha_last_render else R.string.warning_ha_source
            add(application.getString(shown, HaErrorText.of(application, problem)))
        }
        features.invalidRefresh?.let { add(application.getString(R.string.warning_refresh_invalid, it)) }
        if (elementCount > Hotspot.MAX_PER_WIDGET) {
            add(application.getString(R.string.warning_too_many_actions, elementCount, Hotspot.MAX_PER_WIDGET))
        }
        hotspots.forEachIndexed { index, hotspot ->
            val action = hotspot.action as? ParsedAction.Invalid ?: return@forEachIndexed
            add(application.getString(R.string.warning_invalid_action, index + 1, problemText(action.problem)))
        }
    }

    private fun problemText(problem: ActionProblem): String = when (problem) {
        is ActionProblem.UnknownType -> application.getString(R.string.problem_unknown_type, problem.raw)
        ActionProblem.MissingTarget -> application.getString(R.string.problem_missing_target)
        is ActionProblem.UnknownAppRole -> application.getString(R.string.problem_unknown_app_role, problem.name)
        ActionProblem.UriWithoutScheme -> application.getString(R.string.problem_uri_without_scheme)
        ActionProblem.FileUri -> application.getString(R.string.problem_file_uri)
        ActionProblem.MissingIntentAction -> application.getString(R.string.problem_missing_intent_action)
        ActionProblem.ClassWithoutPackage -> application.getString(R.string.problem_class_without_package)
        is ActionProblem.InvalidJson -> application.getString(R.string.problem_invalid_json, problem.attribute)
        ActionProblem.InvalidHomeAssistantService -> application.getString(R.string.problem_ha_service)
        ActionProblem.InvalidHomeAssistantTarget -> application.getString(R.string.problem_ha_target)
        is ActionProblem.TooLarge -> application.getString(R.string.problem_too_large, problem.limitBytes)
    }

    private fun isNight(): Boolean = application.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
        Configuration.UI_MODE_NIGHT_YES

    private fun cutOff(inputs: PreviewInputs, cut: Set<Side>): String? {
        if (cut.isEmpty()) return null
        val sides = SIDES.filter { it.first in cut }.map { application.getString(it.second) }
        val listed =
            sides.reduceIndexed { index, list, side ->
                application.getString(
                    if (index ==
                        sides.lastIndex
                    ) {
                        R.string.side_list_last
                    } else {
                        R.string.side_list
                    },
                    list,
                    side,
                )
            }
        val cells = if (inputs.landscape) R.string.preview_cells_landscape else R.string.preview_cells
        return application.getString(
            R.string.warning_cut_off,
            application.getString(cells, inputs.columns, inputs.rows),
            listed,
        )
    }

    companion object {
        private const val PREVIEW_DELAY_MILLIS = 500L
        private const val KEY_UNSAVED = "unsaved"
        private const val KEY_SIZE = "size"
        private const val KEY_TURNED = "turned"
        private const val KEY_WIDGET = "widget"
        private const val KEY_SEEN = "seen"

        /** dp sizes come from whole pixels, so a size reported again can differ a little. */
        private const val SAME_SIZE_DP = 1.5f

        private fun sameSizes(before: List<WidgetSize>?, now: List<WidgetSize>): Boolean =
            before != null && before.size == now.size &&
                before.zip(now).all { (a, b) ->
                    abs(a.widthDp - b.widthDp) <= SAME_SIZE_DP && abs(a.heightDp - b.heightDp) <= SAME_SIZE_DP
                }

        /** Each widget's sizes as widths and heights, for the saved state. */
        private fun seenBundle(seen: Map<Int, List<WidgetSize>>) = Bundle().apply {
            for ((id, sizes) in seen) {
                putFloatArray(id.toString(), sizes.flatMap { listOf(it.widthDp, it.heightDp) }.toFloatArray())
            }
        }

        private fun seenFrom(bundle: Bundle): Map<Int, List<WidgetSize>> = bundle.keySet().associate { key ->
            val values = bundle.getFloatArray(key) ?: FloatArray(0)
            key.toInt() to List(values.size / 2) { WidgetSize(values[2 * it], values[2 * it + 1]) }
        }

        /** In the order the warning names them. */
        private val SIDES =
            listOf(
                Side.LEFT to R.string.side_left,
                Side.RIGHT to R.string.side_right,
                Side.TOP to R.string.side_top,
                Side.BOTTOM to R.string.side_bottom,
            )

        /** Saved state shares a ~1 MB Binder transaction. */
        private const val MAX_UNSAVED_CHARS = 100_000

        fun factory(templateId: String, widgetError: String?, widgetId: Int) = viewModelFactory {
            initializer {
                EditorViewModel(
                    checkNotNull(this[APPLICATION_KEY]),
                    createSavedStateHandle(),
                    templateId,
                    widgetError,
                    widgetId,
                )
            }
        }
    }
}
