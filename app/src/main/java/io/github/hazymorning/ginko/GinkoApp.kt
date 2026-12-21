package io.github.hazymorning.ginko

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import androidx.core.content.edit
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import io.github.hazymorning.ginko.appupdate.ApkInstaller
import io.github.hazymorning.ginko.appupdate.UpdateController
import io.github.hazymorning.ginko.ha.HaDiscovery
import io.github.hazymorning.ginko.ha.HaHttp
import io.github.hazymorning.ginko.ha.HomeAssistant
import io.github.hazymorning.ginko.ha.LocalNetwork
import io.github.hazymorning.ginko.render.AppIcons
import io.github.hazymorning.ginko.render.SystemColors
import io.github.hazymorning.ginko.render.TemplatePreviews
import io.github.hazymorning.ginko.render.WidgetRenderer
import io.github.hazymorning.ginko.settings.SettingsStore
import io.github.hazymorning.ginko.sources.CalendarEvents
import io.github.hazymorning.ginko.sources.PlaceSearch
import io.github.hazymorning.ginko.sources.WeatherRepository
import io.github.hazymorning.ginko.sources.WidgetDataSource
import io.github.hazymorning.ginko.template.TemplateFeatures
import io.github.hazymorning.ginko.template.TemplateImporter
import io.github.hazymorning.ginko.template.TemplateRepository
import io.github.hazymorning.ginko.update.FrameRenderer
import io.github.hazymorning.ginko.update.PendingWorkKeeper
import io.github.hazymorning.ginko.update.RenderWorker
import io.github.hazymorning.ginko.update.UpdateScheduler
import io.github.hazymorning.ginko.update.WidgetUpdater
import io.github.hazymorning.ginko.widget.ActionIntents
import io.github.hazymorning.ginko.widget.DefaultApps
import io.github.hazymorning.ginko.widget.PinRequests
import io.github.hazymorning.ginko.widget.SnapshotStore
import io.github.hazymorning.ginko.widget.WidgetProvider
import io.github.hazymorning.ginko.widget.WidgetStore
import io.github.hazymorning.ginko.widget.WidgetViews
import java.io.IOException
import java.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toJavaDuration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

open class GinkoApp : Application() {
    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        graph = AppGraph(this)
        // Must run before anything enqueues work; see PendingWorkKeeper.
        PendingWorkKeeper.schedule(this)
        val graph = graph
        // Re-render widgets whose templates an app update changed.
        graph.scope.launch { graph.renderWidgetsUsing(graph.templatesPrepared.await()) }
        checkTheme()
        ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) {
                    graph.updates.setInFront(true)
                    graph.updates.checkAtStart { graph.settings.current().lookForUpdates }
                }

                override fun onStop(owner: LifecycleOwner) = graph.updates.setInFront(false)
            },
        )
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        checkTheme()
    }

    /** Renders the widgets again when the theme changed, also while the app was not running. */
    private fun checkTheme() {
        val current = themeFingerprint()
        graph.scope.launch(Dispatchers.IO) {
            val state = getSharedPreferences(STATE, MODE_PRIVATE)
            val last = state.getString(KEY_THEME, null)
            if (last == current) return@launch
            state.edit { putString(KEY_THEME, current) }
            if (last != null) RenderWorker.enqueue(this@GinkoApp, widgetIds = null, force = false)
        }
    }

    /** Night mode and system colors for templates, and the font that widget messages are laid out for. */
    private fun themeFingerprint(): String {
        val configuration = resources.configuration
        return "night=${configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK};" +
            "font=${configuration.fontScale};weight=${configuration.fontWeightAdjustment};" +
            SystemColors.cssVariables(this, dark = false) + SystemColors.cssVariables(this, dark = true)
    }

    private companion object {
        const val STATE = "state"
        const val KEY_THEME = "theme"
    }
}

class AppGraph(private val context: Context) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val http: OkHttpClient =
        OkHttpClient
            .Builder()
            .connectTimeout(CONNECT_TIMEOUT)
            .readTimeout(READ_TIMEOUT)
            .callTimeout(CALL_TIMEOUT)
            .build()
    val localNetwork =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN) {
            LocalNetwork(enforced = true) {
                context.checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) ==
                    PackageManager.PERMISSION_GRANTED
            }
        } else {
            LocalNetwork(enforced = false) { true }
        }
    val settings = SettingsStore(context)

    /** No redirects: the token must not follow one to another server. */
    private val homeAssistantHttp = HaHttp(http.newBuilder().followRedirects(false).build())
    val homeAssistant = HomeAssistant(settings, homeAssistantHttp, localNetwork, scope)
    val homeAssistantDiscovery = HaDiscovery(context)
    private val defaultApps = DefaultApps(context)
    val appIcons = AppIcons(context.packageManager, defaultApps)
    val renderer = WidgetRenderer(context, appIcons, homeAssistant.images)
    val templates = TemplateRepository(context)
    val weather = WeatherRepository(context, http)
    val calendar = CalendarEvents(context)
    val widgetData = WidgetDataSource(context, settings, weather, calendar)
    val placeSearch = PlaceSearch(http)

    val templatesPrepared: Deferred<List<String>> =
        scope.async {
            try {
                templates.prepare()
            } catch (_: IOException) {
                // A full disk keeps the old copies until a later start instead of crashing every start.
                emptyList()
            }
        }
    val previews = TemplatePreviews(context, templates, templatesPrepared, homeAssistant, renderer, widgetData)
    val importer = TemplateImporter(context.contentResolver, http.newBuilder().followSslRedirects(false).build())
    val widgets = WidgetStore(context)
    val scheduler = UpdateScheduler(context, widgets, settings) { WidgetProvider.placedWidgetIds(context) }
    val pinRequests = PinRequests(context, templates, widgets, scheduler)
    val snapshots = SnapshotStore(context)
    val actionIntents = ActionIntents(context, defaultApps)
    val widgetViews = WidgetViews(context, actionIntents)
    val updater =
        WidgetUpdater(
            context,
            FrameRenderer(context, renderer),
            templates,
            templatesPrepared,
            widgets,
            snapshots,
            widgetViews,
            actionIntents,
            scheduler,
            homeAssistant,
            widgetData,
            scope,
        )
    private val apkInstaller = ApkInstaller(context)

    /** No call timeout for large APKs; no https-to-http redirects. */
    val updates =
        UpdateController(
            http.newBuilder().callTimeout(Duration.ZERO).followSslRedirects(false).build(),
            context.getString(R.string.app_version),
            scope,
            context.cacheDir.resolve("update"),
            apkInstaller::isOurs,
            apkInstaller::install,
        )

    suspend fun grant(templateId: String, permissions: Set<String>) {
        templates.grant(templateId, permissions)
        renderWidgetsUsing(setOf(templateId))
    }

    suspend fun revoke(templateId: String, permissions: Set<String>) {
        templates.revoke(templateId, permissions)
        renderWidgetsUsing(setOf(templateId))
    }

    /** Call while visible: the live service cannot start in the background. */
    suspend fun templateChanged(templateId: String, source: String?): Int {
        val widgetIds = widgets.idsUsing(templateId)
        if (widgetIds.isEmpty()) return 0
        widgets.setPeriodic(templateId, source != null && TemplateFeatures.of(source).needsPeriodicUpdates)
        RenderWorker.enqueue(context, widgetIds.toIntArray(), force = true)
        scheduler.reconcile()
        return widgetIds.size
    }

    suspend fun renderWidgetsUsing(templateIds: Collection<String>) {
        val widgetIds = widgets.records().filterValues { it.templateId in templateIds }.keys
        if (widgetIds.isNotEmpty()) RenderWorker.enqueue(context, widgetIds.toIntArray(), force = true)
    }

    private var startedScreens = 0

    fun trackScreen(lifecycle: Lifecycle) {
        lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) = screensStarted(1)

                override fun onStop(owner: LifecycleOwner) = screensStarted(-1)
            },
        )
    }

    private fun screensStarted(change: Int) {
        val wasVisible = startedScreens > 0
        startedScreens += change
        val visible = startedScreens > 0
        if (visible != wasVisible) scope.launch { renderer.setScreensVisible(visible) }
    }

    private companion object {
        val CONNECT_TIMEOUT = 10.seconds.toJavaDuration()
        val READ_TIMEOUT = 15.seconds.toJavaDuration()
        val CALL_TIMEOUT = 30.seconds.toJavaDuration()
    }
}

val Context.graph: AppGraph get() = (applicationContext as GinkoApp).graph
