package io.github.hazymorning.ginko.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.hazymorning.ginko.R
import io.github.hazymorning.ginko.ui.MainActivity
import io.github.hazymorning.ginko.ui.theme.GinkoTheme
import io.github.hazymorning.ginko.update.RenderWorker

class WidgetErrorActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val widgetId = intent.getIntExtra(EXTRA_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val templateId = intent.getStringExtra(EXTRA_TEMPLATE_ID)
        val message = intent.getStringExtra(EXTRA_MESSAGE).orEmpty()
        val homeAssistant = intent.getBooleanExtra(EXTRA_HOME_ASSISTANT, false)
        setContent {
            GinkoTheme {
                AlertDialog(
                    onDismissRequest = ::finish,
                    title = { Text(stringResource(R.string.widget_error_title)) },
                    text = { Text(message, Modifier.verticalScroll(rememberScrollState())) },
                    confirmButton = {
                        TextButton(onClick = {
                            RenderWorker.enqueue(this, intArrayOf(widgetId), force = true)
                            finish()
                        }) { Text(stringResource(R.string.widget_error_retry)) }
                    },
                    dismissButton = {
                        Row {
                            if (homeAssistant) {
                                TextButton(onClick = { open(MainActivity.settingsIntent(this@WidgetErrorActivity)) }) {
                                    Text(stringResource(R.string.settings_title))
                                }
                            }
                            if (templateId != null) {
                                TextButton(onClick = {
                                    open(
                                        MainActivity.editorIntent(
                                            this@WidgetErrorActivity,
                                            templateId,
                                            message,
                                            widgetId,
                                        ),
                                    )
                                }) { Text(stringResource(R.string.widget_error_edit)) }
                            }
                        }
                    },
                )
            }
        }
    }

    /** NEW_TASK puts it in the app's task, not this dialog's own. */
    private fun open(intent: Intent) {
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    companion object {
        private const val EXTRA_WIDGET_ID = "widgetId"
        private const val EXTRA_TEMPLATE_ID = "templateId"
        private const val EXTRA_MESSAGE = "message"
        private const val EXTRA_HOME_ASSISTANT = "homeAssistant"

        fun intent(
            context: Context,
            widgetId: Int,
            templateId: String?,
            message: String,
            homeAssistant: Boolean,
        ): Intent = Intent(context, WidgetErrorActivity::class.java)
            .putExtra(EXTRA_WIDGET_ID, widgetId)
            .putExtra(EXTRA_TEMPLATE_ID, templateId)
            .putExtra(EXTRA_MESSAGE, message)
            .putExtra(EXTRA_HOME_ASSISTANT, homeAssistant)
    }
}
