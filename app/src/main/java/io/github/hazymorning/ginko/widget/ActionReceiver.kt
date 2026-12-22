package io.github.hazymorning.ginko.widget

import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import io.github.hazymorning.ginko.R
import io.github.hazymorning.ginko.graph
import io.github.hazymorning.ginko.update.HomeAssistantActionWorker
import io.github.hazymorning.ginko.update.RenderWorker

class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val widgetId = intent.getIntExtra(EXTRA_WIDGET_ID, INVALID_WIDGET_ID)
        when (intent.action) {
            ACTION_REFRESH -> RenderWorker.enqueue(context, intArrayOf(widgetId), force = true)

            ACTION_HOME_ASSISTANT -> {
                val action =
                    WidgetAction.CallHomeAssistant.of(
                        intent.getStringExtra(EXTRA_DOMAIN) ?: return,
                        intent.getStringExtra(EXTRA_SERVICE) ?: return,
                        intent.getStringExtra(EXTRA_ENTITY),
                        intent.getStringExtra(EXTRA_DATA) ?: return,
                    ) ?: return
                val graph = context.graph
                launchAsync(graph.scope) {
                    // The approval may have been withdrawn since the widget was drawn.
                    val templateId = graph.widgets.record(widgetId)?.templateId
                    val permissions = templateId?.let { graph.templates.info(it) }?.permissions.orEmpty()
                    val taps = TapContext(templateId.orEmpty(), homeAssistantReady = true, permissions)
                    if (templateId != null &&
                        ActionIntents.homeAssistantRoute(action, taps) == ActionIntents.HaRoute.DIRECT
                    ) {
                        HomeAssistantActionWorker.enqueue(context, widgetId, templateId, action, confirmed = false)
                    } else {
                        Toast.makeText(context, R.string.hint_action_not_allowed, Toast.LENGTH_SHORT).show()
                        RenderWorker.enqueue(context, intArrayOf(widgetId), force = true)
                    }
                }
            }

            ACTION_PINNED -> {
                val placedId =
                    intent.getIntExtra(
                        AppWidgetManager.EXTRA_APPWIDGET_ID,
                        AppWidgetManager.INVALID_APPWIDGET_ID,
                    )
                val templateId = intent.getStringExtra(EXTRA_TEMPLATE_ID) ?: return
                val provider = intent.getStringExtra(EXTRA_PROVIDER) ?: return
                val requestId = intent.identifier ?: return
                val graph = context.graph
                graph.pinRequests.completeRequest(requestId)
                launchAsync(graph.scope) {
                    if (graph.pinRequests.bindPinned(placedId, templateId, provider)) {
                        Toast.makeText(context, R.string.pin_done, Toast.LENGTH_SHORT).show()
                    }
                }
            }

            ACTION_HINT -> {
                val hint = intent.getStringExtra(EXTRA_HINT)?.let(Hint::valueOf) ?: return
                Toast
                    .makeText(
                        context,
                        message(context, hint, intent.getStringExtra(EXTRA_DETAIL)),
                        Toast.LENGTH_SHORT,
                    ).show()
                // Taps resolve at render time; the missing app may be installed now.
                if (hint != Hint.INVALID_ACTION && hint != Hint.APP_INTERNAL) {
                    RenderWorker.enqueue(context, intArrayOf(widgetId), force = true)
                }
            }
        }
    }

    private fun message(context: Context, hint: Hint, detail: String?): String = when (hint) {
        Hint.INVALID_ACTION -> context.getString(R.string.hint_invalid_action, detail)
        Hint.APP_NOT_INSTALLED -> context.getString(R.string.hint_app_not_installed, detail)
        Hint.NO_DEFAULT_APP -> context.getString(R.string.hint_no_default_app, roleName(context, detail))
        Hint.NO_APP_FOR_LINK -> context.getString(R.string.hint_no_app_for_link, detail)
        Hint.NO_APP_FOR_INTENT -> context.getString(R.string.hint_no_app_for_intent, detail)
        Hint.HOME_ASSISTANT_MISSING -> context.getString(R.string.hint_home_assistant_missing)
        Hint.APP_INTERNAL -> context.getString(R.string.hint_app_internal, detail)
    }

    private fun roleName(context: Context, key: String?): String? =
        key?.let(AppRole::of)?.let { context.getString(it.label) } ?: key

    companion object {
        private const val ACTION_REFRESH = "io.github.hazymorning.ginko.action.REFRESH"
        private const val ACTION_HINT = "io.github.hazymorning.ginko.action.HINT"
        private const val ACTION_HOME_ASSISTANT = "io.github.hazymorning.ginko.action.HOME_ASSISTANT"
        private const val ACTION_PINNED = "io.github.hazymorning.ginko.action.PINNED"
        private const val EXTRA_TEMPLATE_ID = "templateId"
        private const val EXTRA_PROVIDER = "provider"
        private const val EXTRA_DOMAIN = "domain"
        private const val EXTRA_SERVICE = "service"
        private const val EXTRA_ENTITY = "entity"
        private const val EXTRA_DATA = "data"
        private const val EXTRA_WIDGET_ID = "widgetId"
        private const val EXTRA_HINT = "hint"
        private const val EXTRA_DETAIL = "detail"
        private const val INVALID_WIDGET_ID = 0

        fun refresh(context: Context, widgetId: Int): Intent =
            Intent(context, ActionReceiver::class.java).setAction(ACTION_REFRESH).putExtra(EXTRA_WIDGET_ID, widgetId)

        fun homeAssistant(context: Context, widgetId: Int, action: WidgetAction.CallHomeAssistant): Intent =
            Intent(context, ActionReceiver::class.java)
                .setAction(ACTION_HOME_ASSISTANT)
                .putExtra(EXTRA_WIDGET_ID, widgetId)
                .putExtra(EXTRA_DOMAIN, action.domain)
                .putExtra(EXTRA_SERVICE, action.service)
                .putExtra(EXTRA_ENTITY, action.entityId)
                .putExtra(EXTRA_DATA, action.data.toString())

        fun pinned(context: Context, templateId: String, provider: String, requestId: String): Intent =
            Intent(context, ActionReceiver::class.java)
                .setAction(ACTION_PINNED)
                .setIdentifier(requestId)
                .putExtra(EXTRA_TEMPLATE_ID, templateId)
                .putExtra(EXTRA_PROVIDER, provider)

        fun hint(context: Context, widgetId: Int, hint: Hint, detail: String?): Intent =
            Intent(context, ActionReceiver::class.java)
                .setAction(ACTION_HINT)
                .putExtra(EXTRA_WIDGET_ID, widgetId)
                .putExtra(EXTRA_HINT, hint.name)
                .putExtra(EXTRA_DETAIL, detail)
    }
}
