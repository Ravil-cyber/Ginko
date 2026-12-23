package io.github.hazymorning.ginko.render

import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import io.github.hazymorning.ginko.R
import io.github.hazymorning.ginko.ha.HaErrorText
import io.github.hazymorning.ginko.ha.HaRender
import io.github.hazymorning.ginko.ha.HomeAssistant
import io.github.hazymorning.ginko.sources.SampleData
import io.github.hazymorning.ginko.sources.WidgetDataSource
import io.github.hazymorning.ginko.template.TemplateFeatures
import io.github.hazymorning.ginko.template.TemplatePermissions
import io.github.hazymorning.ginko.template.TemplateRepository
import io.github.hazymorning.ginko.widget.WidgetSizes
import java.time.ZonedDateTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed interface TemplatePreview {
    data class Image(val bitmap: Bitmap, val sample: Boolean = false) : TemplatePreview

    data object NeedsHomeAssistant : TemplatePreview

    data object NeedsPermission : TemplatePreview

    data class Failed(val message: String) : TemplatePreview
}

class TemplatePreviews(
    private val context: Context,
    private val templates: TemplateRepository,
    private val templatesPrepared: Deferred<*>,
    private val homeAssistant: HomeAssistant,
    private val renderer: WidgetRenderer,
    private val widgetData: WidgetDataSource,
) {
    private val samples = SampleData(context)

    private val cache =
        object : LruCache<String, TemplatePreview>(CACHE_BYTES) {
            override fun sizeOf(key: String, value: TemplatePreview): Int =
                (value as? TemplatePreview.Image)?.bitmap?.allocationByteCount ?: 1
        }

    suspend fun preview(
        templateId: String,
        size: WidgetSize,
        dark: Boolean,
        span: Pair<Int, Int>? = null,
    ): TemplatePreview? = try {
        render(templateId, size, dark, span)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (unexpected: RuntimeException) {
        TemplatePreview.Failed(context.getString(R.string.widget_fault, unexpected.toString()))
    }

    private suspend fun render(
        templateId: String,
        size: WidgetSize,
        dark: Boolean,
        span: Pair<Int, Int>?,
    ): TemplatePreview? {
        templatesPrepared.await()
        val info = templates.info(templateId) ?: return null
        val source = templates.source(templateId) ?: return null
        val features = TemplateFeatures.of(source)
        val permissions = TemplatePermissions.forRender(info.permissions)
        if (TemplatePermissions.lacksDataPermission(features, permissions)) return TemplatePreview.NeedsPermission
        val now = ZonedDateTime.now()
        val filled = samples.fillIn(features, widgetData.forTemplate(features, permissions), now)
        val data = filled.data
        val themedDark = dark && features.themed
        val minute = if (features.needsPeriodicUpdates) System.currentTimeMillis() / MINUTE_MILLIS else 0
        val gridCells =
            if (span != null || features.usesGrid) {
                withContext(Dispatchers.IO) { WidgetSizes.grid(context).cells(size, span) }
            } else {
                null
            }
        val key =
            "$templateId/${source.hashCode()}/${info.permissions.hashCode()}/" +
                "${size.widthDp}x${size.heightDp}/$themedDark/$minute/${data.version}/$gridCells"
        cache.get(key)?.let { return it }
        val rendered =
            when (val result = homeAssistant.document(source, features, permissions.homeAssistant)) {
                is HaRender.Ready -> result.document
                HaRender.NotConfigured -> return TemplatePreview.NeedsHomeAssistant
                is HaRender.Failed -> return TemplatePreview.Failed(HaErrorText.of(context, result.error))
            }
        val notSetUp = features.homeAssistant && !rendered.homeAssistant && rendered.problem == null
        val homeSample = if (notSetUp) samples.smartHome(source, now) else null
        val document = homeSample ?: rendered
        val request =
            RenderRequest(
                document.html,
                size,
                themedDark,
                features.async,
                permissions,
                data = data,
                homeAssistant = document.homeAssistant,
                gridCells = gridCells,
            )
        return when (val result = renderer.render(request)) {
            is RenderResult.Success ->
                TemplatePreview.Image(result.bitmap, sample = filled.sample || homeSample != null).also {
                    cache.put(key, it)
                }

            is RenderResult.Failure -> TemplatePreview.Failed(RenderErrorText.of(context, result.error))
        }
    }

    private companion object {
        const val CACHE_BYTES = 16 * 1024 * 1024
        const val MINUTE_MILLIS = 60_000L
    }
}
