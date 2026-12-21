package io.github.hazymorning.ginko.ui

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import io.github.hazymorning.ginko.graph
import io.github.hazymorning.ginko.ui.editor.EditorScreen
import io.github.hazymorning.ginko.ui.settings.HaLoginScreen
import io.github.hazymorning.ginko.ui.settings.PrivacyScreen
import io.github.hazymorning.ginko.ui.settings.SettingsScreen
import io.github.hazymorning.ginko.ui.templates.TemplateListScreen
import io.github.hazymorning.ginko.ui.theme.GinkoTheme
import io.github.hazymorning.ginko.update.RenderWorker
import io.github.hazymorning.ginko.widget.AppLink
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

class MainActivity : ComponentActivity() {
    private val requested = MutableStateFlow<Route?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val graph = graph
        graph.trackScreen(lifecycle)
        if (savedInstanceState == null) {
            graph.scope.launch {
                graph.templates.installBuiltIns()
                // May start the live service, allowed only in the foreground.
                graph.scheduler.reconcile()
            }
            RenderWorker.enqueue(this, widgetIds = null, force = false)
            requested.value = routeOf(intent)
        }
        setContent {
            GinkoTheme {
                val route by requested.collectAsStateWithLifecycle()
                AppNavigation(route) { requested.value = null }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        requested.value = routeOf(intent)
    }

    private fun routeOf(intent: Intent): Route? {
        val templateId = intent.getStringExtra(EXTRA_TEMPLATE_ID)
        val link = intent.dataString?.let(AppLink::of)
        return when {
            templateId != null -> EditorRoute(
                templateId,
                intent.getStringExtra(EXTRA_MESSAGE),
                intent.getIntExtra(EXTRA_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID),
            )

            link == AppLink.SETTINGS || link == AppLink.PLACE -> SettingsRoute(place = link == AppLink.PLACE)

            intent.getBooleanExtra(EXTRA_SETTINGS, false) -> SettingsRoute()

            else -> null
        }
    }

    companion object {
        private const val EXTRA_TEMPLATE_ID = "templateId"
        private const val EXTRA_MESSAGE = "message"
        private const val EXTRA_WIDGET_ID = "widgetId"
        private const val EXTRA_SETTINGS = "settings"

        /** Opens the editor showing [message], with the preview at the size of the widget [widgetId]. */
        fun editorIntent(context: Context, templateId: String, message: String, widgetId: Int): Intent =
            Intent(context, MainActivity::class.java)
                .putExtra(EXTRA_TEMPLATE_ID, templateId)
                .putExtra(EXTRA_MESSAGE, message)
                .putExtra(EXTRA_WIDGET_ID, widgetId)
                .addFlags(REUSE_FLAGS)

        fun settingsIntent(context: Context): Intent =
            Intent(context, MainActivity::class.java).putExtra(EXTRA_SETTINGS, true).addFlags(REUSE_FLAGS)

        private const val REUSE_FLAGS = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
    }
}

private sealed interface Route

@Serializable
private data object TemplateListRoute : Route

@Serializable
private data class EditorRoute(
    val templateId: String,
    val widgetError: String? = null,
    val widgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID,
) : Route

private const val LATER_WIDGET_ERROR = "laterWidgetError"
private const val LATER_WIDGET_ID = "laterWidgetId"

@Serializable
private data class SettingsRoute(val place: Boolean = false) : Route

@Serializable
private data class HaLoginRoute(val url: String)

@Serializable
private data object PrivacyRoute

@Composable
private fun AppNavigation(requested: Route?, onConsumed: () -> Unit) {
    val navController = rememberNavController()
    NavHost(
        navController,
        startDestination = TemplateListRoute,
        enterTransition = ScreenTransitions.enter,
        exitTransition = ScreenTransitions.exit,
        popEnterTransition = ScreenTransitions.popEnter,
        popExitTransition = ScreenTransitions.popExit,
    ) {
        composable<TemplateListRoute> {
            TemplateListScreen(
                onOpenEditor = { navController.navigate(EditorRoute(it)) },
                onOpenSettings = { navController.navigate(SettingsRoute()) },
            )
        }
        composable<EditorRoute> { entry ->
            val route = entry.toRoute<EditorRoute>()
            val laterError by entry.savedStateHandle
                .getStateFlow<String?>(LATER_WIDGET_ERROR, null)
                .collectAsStateWithLifecycle()
            val laterWidget by entry.savedStateHandle
                .getStateFlow(LATER_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
                .collectAsStateWithLifecycle()
            EditorScreen(
                templateId = route.templateId,
                widgetError = route.widgetError,
                widgetId = route.widgetId,
                laterWidgetError = laterError,
                laterWidgetId = laterWidget,
                onLaterWidgetShown = {
                    entry.savedStateHandle[LATER_WIDGET_ERROR] = null
                    entry.savedStateHandle[LATER_WIDGET_ID] = AppWidgetManager.INVALID_APPWIDGET_ID
                },
                onBack = { navController.popBackStack() },
                canAddToHomeScreen = true,
            )
        }
        composable<SettingsRoute> { entry ->
            SettingsScreen(
                openPlace = entry.toRoute<SettingsRoute>().place,
                onBack = { navController.popBackStack() },
                onSignIn = { url -> navController.navigate(HaLoginRoute(url)) },
                onOpenPrivacy = { navController.navigate(PrivacyRoute) },
            )
        }
        composable<PrivacyRoute> {
            PrivacyScreen(onBack = { navController.popBackStack() })
        }
        composable<HaLoginRoute> { entry ->
            HaLoginScreen(
                url = entry.toRoute<HaLoginRoute>().url,
                // No-op if the user already went back.
                onDone = { navController.popBackStack<HaLoginRoute>(inclusive = true) },
                onBack = { navController.popBackStack() },
            )
        }
    }
    LaunchedEffect(requested) {
        if (requested == null) return@LaunchedEffect
        val editorRoute = requested as? EditorRoute
        val openEditor =
            navController.currentBackStackEntry?.takeIf { entry ->
                editorRoute != null &&
                    entry.destination.hasRoute<EditorRoute>() &&
                    entry.toRoute<EditorRoute>().templateId == editorRoute.templateId
            }
        if (editorRoute != null && openEditor != null) {
            // A second editor on top could overwrite unsaved changes.
            openEditor.savedStateHandle[LATER_WIDGET_ERROR] = editorRoute.widgetError
            openEditor.savedStateHandle[LATER_WIDGET_ID] = editorRoute.widgetId
        } else {
            navController.navigate(requested) { launchSingleTop = requested is SettingsRoute }
        }
        onConsumed()
    }
}
