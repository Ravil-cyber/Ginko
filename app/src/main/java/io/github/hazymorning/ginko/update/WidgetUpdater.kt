package io.github.hazymorning.ginko.update

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.res.Configuration
import android.os.SystemClock
import android.widget.RemoteViews
import androidx.annotation.DrawableRes
import androidx.webkit.WebViewCompat
import io.github.hazymorning.ginko.R
import io.github.hazymorning.ginko.ha.HaError
import io.github.hazymorning.ginko.ha.HaErrorText
import io.github.hazymorning.ginko.ha.HaRender
import io.github.hazymorning.ginko.ha.HomeAssistant
import io.github.hazymorning.ginko.render.SystemColors
import io.github.hazymorning.ginko.render.WidgetSize
import io.github.hazymorning.ginko.sources.WidgetDataSource
import io.github.hazymorning.ginko.template.TemplateFeatures
import io.github.hazymorning.ginko.template.TemplateInfo
import io.github.hazymorning.ginko.template.TemplatePermissions
import io.github.hazymorning.ginko.template.TemplateRepository
import io.github.hazymorning.ginko.ui.MainActivity
import io.github.hazymorning.ginko.widget.ActionIntents
import io.github.hazymorning.ginko.widget.ConfigureActivity
import io.github.hazymorning.ginko.widget.SnapshotStore
import io.github.hazymorning.ginko.widget.TapContext
import io.github.hazymorning.ginko.widget.WidgetErrorActivity
import io.github.hazymorning.ginko.widget.WidgetFrame
import io.github.hazymorning.ginko.widget.WidgetProvider
import io.github.hazymorning.ginko.widget.WidgetSizes
import io.github.hazymorning.ginko.widget.WidgetStore
import io.github.hazymorning.ginko.widget.WidgetViews
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class WidgetUpdater(
    private val context: Context,
    private val frameRenderer: FrameRenderer,
    private val templates: TemplateRepository,
    private val templatesPrepared: Deferred<*>,
    private val widgets: WidgetStore,
    private val snapshots: SnapshotStore,
    private val views: WidgetViews,
    private val intents: ActionIntents,
    private val scheduler: UpdateScheduler,
    private val homeAssistant: HomeAssistant,
    private val widgetData: WidgetDataSource,
    scope: CoroutineScope,
) {
    private val manager = AppWidgetManager.getInstance(context)
    private val throttle =
        UpdateThrottle<Int>(scope, MIN_INTERVAL_MILLIS, FORCED_INTERVAL_MILLIS, SystemClock::elapsedRealtime) {
                widgetId,
                force,
            ->
            withContext(Dispatchers.Default) {
                try {
                    updateOrShowFault(widgetId, force)
                } catch (_: IOException) {
                    // A full disk must not end the process. The screen may no longer match what is stored.
                    shown.remove(widgetId)
                    unsaved += widgetId
                }
            }
        }

    private val shown = ConcurrentHashMap<Int, Shown>()

    private class Shown(val hash: String, val storedKey: String, val storedAt: Long, val storedHashCurrent: Boolean)

    /** Widgets whose stored hash a failed write may have left stale. */
    private val unsaved: MutableSet<Int> = ConcurrentHashMap.newKeySet()

    private val failures = ConcurrentHashMap<Int, Failure>()

    /** [asMessage]: shown as a message, as no frames were stored to show it on. */
    private class Failure(
        val kind: String,
        val at: Long,
        val count: Int,
        val homeAssistant: Boolean,
        val asMessage: Boolean,
    )

    fun placedWidgetIds(): List<Int> = WidgetProvider.placedWidgetIds(context)

    /** The launcher may reuse IDs during restore; discard any process-local rendering state. */
    fun forget(widgetIds: Collection<Int>) {
        widgetIds.forEach {
            shown.remove(it)
            failures.remove(it)
            unsaved.remove(it)
        }
    }

    suspend fun update(widgetIds: Collection<Int>, force: Boolean, tick: Boolean = false, urgent: Boolean = force) =
        coroutineScope {
            widgetIds
                .filterNot { tick && backingOff(it) }
                .forEach { widgetId -> launch { throttle.request(widgetId, force, urgent) } }
        }

    /** New states can end any error, but a page that just failed waits a minute instead of failing with every one. */
    suspend fun homeAssistantChanged(widgetIds: Collection<Int>) =
        update(widgetIds.filterNot(::pageFailedRecently), force = false)

    private suspend fun updateOrShowFault(widgetId: Int, force: Boolean) {
        try {
            updateNow(widgetId, force)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (unexpected: RuntimeException) {
            // An app bug: show it rather than hang the widget or end the process.
            showFault(widgetId, unexpected)
        }
    }

    private suspend fun updateNow(widgetId: Int, force: Boolean) {
        templatesPrepared.await()
        val record = widgets.record(widgetId)
        val info = record?.let { templates.info(it.templateId) }
        val source = info?.let { templates.source(it.id) }
        if (record == null || info == null || source == null) {
            showMessage(
                widgetId,
                context.getString(R.string.widget_tap_to_set_up),
                R.drawable.ic_touch_app,
                setupTap(widgetId),
            )
            return
        }
        val features = TemplateFeatures.of(source)
        val permissions = TemplatePermissions.forRender(info.permissions)
        if (TemplatePermissions.lacksDataPermission(features, permissions)) {
            showMessage(
                widgetId,
                context.getString(R.string.widget_needs_permission),
                R.drawable.ic_shield,
                permissionTap(widgetId, info.id),
            )
            return
        }
        val rendered = homeAssistant.document(source, features, permissions.homeAssistant, retryNow = force)
        val document =
            when (rendered) {
                is HaRender.Ready -> rendered.document

                HaRender.NotConfigured -> {
                    showMessage(
                        widgetId,
                        context.getString(R.string.needs_home_assistant),
                        R.drawable.ic_home,
                        settingsTap(widgetId),
                    )
                    return
                }

                is HaRender.Failed -> {
                    val message = HaErrorText.of(context, rendered.error)
                    showError(widgetId, info, message, errorKind(rendered.error), homeAssistant = true)
                    return
                }
            }
        val data = widgetData.forTemplate(features, permissions, userAsked = force)
        val sizes = sizes(widgetId)
        // The widget was removed while this update waited.
        if (sizes.isEmpty()) return
        val span = WidgetSizes.fixedCells(context, widgetId)
        val gridCells =
            if (features.usesGrid || span != null) {
                val grid = WidgetSizes.grid(context)
                sizes.map { grid.cells(it, span) }
            } else {
                null
            }
        val night = isNight()
        val bothThemes = features.themed && !(features.needsPeriodicUpdates && LiveUpdateService.running)
        val inputs =
            RenderInputs(
                html = document.html,
                sizes = sizes,
                density = context.resources.displayMetrics.density,
                theme = if (features.themed) themeKey(night.takeUnless { bothThemes }) else null,
                refreshInterval =
                    features.refreshMinutes?.let { RenderInputs.refreshInterval(System.currentTimeMillis(), it) },
                permissions = info.permissions,
                webView = webViewVersion(),
                data = data.version,
                homeAssistant = document.homeAssistant,
                grid = gridCells?.joinToString().orEmpty(),
            )
        val previous = shown[widgetId]?.hash ?: record.renderedHash.takeUnless { widgetId in unsaved }
        if (!force && inputs.hash == previous) return
        when (val rendered =
            frameRenderer.render(document, sizes, features, night, bothThemes, permissions, data, gridCells)
        ) {
            is FrameRenderer.Result.Rendered -> {
                // Restore or reconfiguration may have changed the binding while WebView was drawing.
                if (widgets.record(widgetId)?.templateId != info.id) return
                val unpermitted = rendered.blocked - info.permissions
                val errorTap = if (unpermitted.isEmpty()) null else permissionTap(widgetId, info.id)
                val pushed = pushFrames(widgetId, rendered.frames, night, tapContext(info), errorTap)
                if (pushed == null) {
                    showError(widgetId, info, context.getString(R.string.render_error_too_large))
                } else {
                    failures.remove(widgetId)
                    remember(widgetId, info.id, inputs, pushed, features)
                    if (record.periodic != features.needsPeriodicUpdates) scheduler.reconcile()
                }
            }

            is FrameRenderer.Result.Failed -> showError(widgetId, info, rendered.message)
        }
    }

    /** Persists time-only changes at most every [STORE_INTERVAL_MILLIS]. */
    private suspend fun remember(
        widgetId: Int,
        templateId: String,
        inputs: RenderInputs,
        frames: List<WidgetFrame>,
        features: TemplateFeatures,
    ) {
        val storedKey = inputs.copy(refreshInterval = null).hash
        val now = SystemClock.elapsedRealtime()
        val last = shown[widgetId]
        if (last == null || last.storedKey != storedKey || now - last.storedAt >= STORE_INTERVAL_MILLIS) {
            snapshots.save(widgetId, templateId, frames)
            widgets.rendered(widgetId, inputs.hash, features.needsPeriodicUpdates)
            shown[widgetId] = Shown(inputs.hash, storedKey, now, storedHashCurrent = true)
        } else {
            if (last.storedHashCurrent) widgets.invalidate(widgetId)
            shown[widgetId] = Shown(inputs.hash, storedKey, last.storedAt, storedHashCurrent = false)
        }
    }

    suspend fun shownHash(widgetId: Int): String? = shown[widgetId]?.hash ?: widgets.record(widgetId)?.renderedHash

    /** Unreachable errors name a new local port each time; treat them as one. */
    private fun errorKind(error: HaError): String =
        if (error is HaError.Unreachable) UNREACHABLE else HaErrorText.of(context, error)

    private suspend fun showFault(widgetId: Int, fault: RuntimeException) {
        val message = context.getString(R.string.widget_fault, fault.toString())
        val templateId = widgets.record(widgetId)?.templateId
        val tap =
            intents.forAppScreen(
                widgetId,
                "error",
                WidgetErrorActivity.intent(context, widgetId, templateId, message, homeAssistant = false),
            )
        showMessage(widgetId, context.getString(R.string.widget_error_tap), R.drawable.ic_error_circle, tap)
    }

    private suspend fun showMessage(widgetId: Int, text: String, @DrawableRes icon: Int, tap: PendingIntent) {
        failures.remove(widgetId)
        shown.remove(widgetId)
        push(widgetId, views.message(text, icon, tap, sizes(widgetId)))
        // Last: on a full disk the write fails, and the message must show all the same.
        widgets.invalidate(widgetId)
    }

    private fun pageFailedRecently(widgetId: Int): Boolean {
        val failure = failures[widgetId] ?: return false
        return !failure.homeAssistant && SystemClock.elapsedRealtime() - failure.at < BACKOFF_START_MILLIS
    }

    private fun backingOff(widgetId: Int): Boolean {
        val failure = failures[widgetId] ?: return false
        val steps = (failure.count - 1).coerceIn(0, MAX_BACKOFF_STEPS)
        val wait = (BACKOFF_START_MILLIS shl steps).coerceAtMost(BACKOFF_MAX_MILLIS)
        return SystemClock.elapsedRealtime() - failure.at < wait
    }

    private suspend fun tapContext(info: TemplateInfo) = TapContext(info.id, homeAssistantReady(), info.permissions)

    private fun webViewVersion(): String = WebViewCompat
        .getCurrentWebViewPackage(context)
        ?.longVersionCode
        ?.toString()
        .orEmpty()

    private fun pushFrames(
        widgetId: Int,
        frames: List<WidgetFrame>,
        night: Boolean,
        taps: TapContext,
        errorTap: PendingIntent?,
    ): List<WidgetFrame>? {
        val candidates = listOf(frames, listOf(frames.first().onlyTheme(night)))
        return candidates.firstOrNull { candidate ->
            try {
                push(widgetId, views.content(widgetId, candidate, errorTap, taps))
                true
            } catch (_: IllegalArgumentException) {
                // Over the bitmap budget: the system's screen size can differ from ours.
                false
            }
        }
    }

    private fun WidgetFrame.onlyTheme(night: Boolean): WidgetFrame = when {
        light == null || dark == null -> this
        night -> copy(light = null)
        else -> copy(dark = null)
    }

    private suspend fun showError(
        widgetId: Int,
        info: TemplateInfo,
        message: String,
        kind: String = message,
        homeAssistant: Boolean = false,
    ) {
        if (widgets.record(widgetId)?.templateId != info.id) return
        val last = failures[widgetId]
        val repeated = last?.kind == kind
        // A repeat leaves frames as they are, but fits a message again to the widget and the font size as they are now.
        val frames = if (repeated) null else snapshots.load(widgetId, info.id)
        val asMessage = if (repeated) last.asMessage else frames == null
        val count = if (repeated) last.count + 1 else 1
        failures[widgetId] = Failure(kind, SystemClock.elapsedRealtime(), count, homeAssistant, asMessage)
        shown.remove(widgetId)
        if (!repeated || asMessage) {
            val tap =
                intents.forAppScreen(
                    widgetId,
                    "error",
                    WidgetErrorActivity.intent(context, widgetId, info.id, message, homeAssistant),
                )
            val content =
                if (frames == null) {
                    views.message(
                        context.getString(R.string.widget_error_tap),
                        R.drawable.ic_error_circle,
                        tap,
                        sizes(widgetId),
                    )
                } else {
                    views.content(widgetId, frames, errorTap = tap, tapContext(info))
                }
            push(widgetId, content)
        }
        // Last: on a full disk the write fails, and the error must show all the same. A repeat tries the write again.
        if (!repeated || widgetId in unsaved) widgets.invalidate(widgetId)
    }

    /** Not from a flow, which may not have loaded yet after process start. */
    private suspend fun homeAssistantReady(): Boolean = homeAssistant.connection() != null

    private fun push(widgetId: Int, content: RemoteViews) {
        manager.updateAppWidget(widgetId, content)
    }

    private fun setupTap(widgetId: Int) =
        intents.forAppScreen(widgetId, "setup", ConfigureActivity.reconfigureIntent(context, widgetId))

    private fun settingsTap(widgetId: Int) =
        intents.forAppScreen(widgetId, "settings", MainActivity.settingsIntent(context))

    private fun permissionTap(widgetId: Int, templateId: String) = intents.forAppScreen(
        widgetId,
        "permission",
        MainActivity.editorIntent(context, templateId, context.getString(R.string.permission_needed_message), widgetId),
    )

    private fun isNight(): Boolean =
        context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    private fun themeKey(night: Boolean?): String = night?.let { "night=$it;" }.orEmpty() +
        SystemColors.cssVariables(context, dark = false) + SystemColors.cssVariables(context, dark = true)

    private fun sizes(widgetId: Int): List<WidgetSize> =
        WidgetSizes.forWidget(context, widgetId).ifEmpty { listOfNotNull(defaultSize(widgetId)) }

    /** For launchers that report no size yet: the size a new widget gets. */
    private fun defaultSize(widgetId: Int): WidgetSize? {
        manager.getAppWidgetInfo(widgetId) ?: return null
        return WidgetSizes.newWidget(WidgetSizes.grid(context), context.resources.configuration)
    }

    private companion object {
        const val MIN_INTERVAL_MILLIS = 5_000L
        const val FORCED_INTERVAL_MILLIS = 500L
        const val STORE_INTERVAL_MILLIS = 15 * 60 * 1000L
        const val BACKOFF_START_MILLIS = 60 * 1000L
        const val BACKOFF_MAX_MILLIS = 15 * 60 * 1000L
        const val MAX_BACKOFF_STEPS = 4
        const val UNREACHABLE = "unreachable"
    }
}
