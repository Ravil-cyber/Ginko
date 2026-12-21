package io.github.hazymorning.ginko.widget

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import io.github.hazymorning.ginko.graph
import io.github.hazymorning.ginko.ui.ScreenTransitions
import io.github.hazymorning.ginko.ui.configure.ConfigureScreen
import io.github.hazymorning.ginko.ui.configure.ConfigureViewModel
import io.github.hazymorning.ginko.ui.editor.EditorScreen
import io.github.hazymorning.ginko.ui.theme.GinkoTheme
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

class ConfigureActivity : ComponentActivity() {
    // Set again: onCreate after a recreation reset it to cancelled.
    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            setResult(RESULT_OK, result(widgetId()))
            finish()
        }

    private fun widgetId(): Int =
        intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val widgetId = widgetId()
        // Exported for the launcher: accept only this app's widgets.
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID ||
            widgetId !in WidgetProvider.placedWidgetIds(this)
        ) {
            finish()
            return
        }
        setResult(RESULT_CANCELED, result(widgetId))
        val graph = graph
        graph.trackScreen(lifecycle)
        lifecycleScope.launch { graph.templates.installBuiltIns() }
        setContent {
            GinkoTheme {
                ConfigureNavigation(
                    widgetId = widgetId,
                    onApplied = { liveUpdates -> applied(widgetId, liveUpdates) },
                    onClose = ::finish,
                )
            }
        }
    }

    private fun applied(widgetId: Int, liveUpdates: Boolean) {
        setResult(RESULT_OK, result(widgetId))
        if (liveUpdates &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            finish()
        }
    }

    private fun result(widgetId: Int) = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)

    companion object {
        fun reconfigureIntent(context: Context, widgetId: Int): Intent = Intent(context, ConfigureActivity::class.java)
            .setAction(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
    }
}

@Serializable
private data object ConfigureRoute

@Serializable
private data class EditorRoute(val templateId: String)

@Composable
private fun ConfigureNavigation(widgetId: Int, onApplied: (liveUpdates: Boolean) -> Unit, onClose: () -> Unit) {
    val navController = rememberNavController()
    // Scoped to the activity, so the choice survives a visit to the editor.
    val viewModel: ConfigureViewModel = viewModel(factory = ConfigureViewModel.factory(widgetId))
    NavHost(
        navController,
        startDestination = ConfigureRoute,
        enterTransition = ScreenTransitions.enter,
        exitTransition = ScreenTransitions.exit,
        popEnterTransition = ScreenTransitions.popEnter,
        popExitTransition = ScreenTransitions.popExit,
    ) {
        composable<ConfigureRoute> {
            ConfigureScreen(
                viewModel = viewModel,
                onOpenEditor = { navController.navigate(EditorRoute(it)) },
                onApplied = onApplied,
                onClose = onClose,
            )
        }
        composable<EditorRoute> { entry ->
            EditorScreen(
                templateId = entry.toRoute<EditorRoute>().templateId,
                widgetError = null,
                widgetId = widgetId,
                laterWidgetError = null,
                onLaterWidgetShown = {},
                onBack = { navController.popBackStack() },
            )
        }
    }
}
