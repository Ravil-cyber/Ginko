package io.github.hazymorning.ginko.update

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import io.github.hazymorning.ginko.R
import io.github.hazymorning.ginko.graph
import io.github.hazymorning.ginko.ha.HaLiveTemplates
import io.github.hazymorning.ginko.template.TemplateFeatures
import io.github.hazymorning.ginko.template.TemplatePermissions
import io.github.hazymorning.ginko.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class LiveUpdateService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val events =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.action) {
                    Intent.ACTION_SCREEN_ON -> resume()
                    Intent.ACTION_SCREEN_OFF -> pause()
                    Intent.ACTION_TIME_TICK -> if (active) tick()
                }
            }
        }
    private var active = false

    private val requests = CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job]))
    private var homeAssistantJob: Job? = null
    private var followedTemplates = emptySet<String>()

    private val followLock = Mutex()

    private var homeAssistantRejected = false

    override fun onCreate() {
        super.onCreate()
        running = true
        val type =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else {
                0
            }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(), type)
        val filter =
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_TIME_TICK)
            }
        ContextCompat.registerReceiver(this, events, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        if (getSystemService(PowerManager::class.java).isInteractive) resume()
        // A sticky restart can come after the service is no longer needed.
        scope.launch {
            if (!graph.settings.current().liveUpdates || graph.scheduler.periodicWidgetIds().isEmpty()) stopSelf()
        }
        scope.launch {
            graph.settings.settings
                .map { it.homeAssistant }
                .distinctUntilChanged()
                .drop(1)
                .collect {
                    homeAssistantRejected = false
                    if (active) followHomeAssistant(restart = true)
                }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onBind(intent: Intent): IBinder? = null

    override fun onDestroy() {
        running = false
        unregisterReceiver(events)
        pause()
        scope.cancel()
        super.onDestroy()
    }

    private fun resume() {
        active = true
        val graph = graph
        requests.launch {
            graph.renderer.setKeepSession(true)
            followHomeAssistant(restart = false)
            graph.updater.update(graph.scheduler.periodicWidgetIds(), force = false)
        }
    }

    private fun pause() {
        active = false
        requests.coroutineContext.cancelChildren()
        homeAssistantJob?.cancel()
        homeAssistantJob = null
        followedTemplates = emptySet()
        val graph = graph
        // Runs in the app scope: the service scope may already be cancelled.
        graph.scope.launch { graph.renderer.setKeepSession(false) }
    }

    private fun tick() {
        val graph = graph
        requests.launch {
            followHomeAssistant(restart = false)
            graph.updater.update(graph.scheduler.periodicWidgetIds(), force = false, tick = true)
        }
    }

    private suspend fun followHomeAssistant(restart: Boolean) = followLock.withLock { follow(restart) }

    private suspend fun follow(restart: Boolean) {
        val graph = graph
        val templates =
            graph.scheduler
                .periodicWidgetIds()
                .mapNotNull { widgetId ->
                    val templateId = graph.widgets.record(widgetId)?.templateId ?: return@mapNotNull null
                    val source = graph.templates.source(templateId) ?: return@mapNotNull null
                    val info = graph.templates.info(templateId)
                    val permissions = TemplatePermissions.forRender(info?.permissions.orEmpty())
                    source.takeIf { TemplatePermissions.rendersWithHomeAssistant(TemplateFeatures.of(it), permissions) }
                }.toSet()
        val following = homeAssistantJob?.isActive == true || homeAssistantRejected
        if (!restart && templates == followedTemplates && following) return
        homeAssistantJob?.cancelAndJoin()
        followedTemplates = templates
        if (templates.isEmpty() || !active) return
        homeAssistantJob =
            scope.launch {
                val end =
                    graph.homeAssistant.live.follow(templates) { template ->
                        graph.homeAssistant.changed(template)
                        requests.launch { graph.updater.homeAssistantChanged(widgetsShowing(template)) }
                    }
                homeAssistantRejected = end == HaLiveTemplates.End.UNAUTHORIZED
            }
    }

    private suspend fun widgetsShowing(template: String): List<Int> {
        val graph = graph
        return graph.scheduler.periodicWidgetIds().filter { widgetId ->
            graph.widgets.record(widgetId)?.let { graph.templates.source(it.templateId) } == template
        }
    }

    private fun notification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                getString(R.string.live_updates_channel),
                NotificationManager.IMPORTANCE_MIN,
            ),
        )
        val open =
            PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE,
            )
        return NotificationCompat
            .Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.live_updates_notification))
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "live_updates"
        private const val NOTIFICATION_ID = 1

        @Volatile
        var running = false
            private set
    }
}
