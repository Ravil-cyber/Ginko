package io.github.hazymorning.ginko.update

import android.content.Context
import android.hardware.display.DisplayManager
import android.view.Display
import io.github.hazymorning.ginko.R
import io.github.hazymorning.ginko.ha.HaDocument
import io.github.hazymorning.ginko.render.GridCells
import io.github.hazymorning.ginko.render.PageMessage
import io.github.hazymorning.ginko.render.PixelMapping
import io.github.hazymorning.ginko.render.RenderError
import io.github.hazymorning.ginko.render.RenderErrorText
import io.github.hazymorning.ginko.render.RenderPermissions
import io.github.hazymorning.ginko.render.RenderRequest
import io.github.hazymorning.ginko.render.RenderResult
import io.github.hazymorning.ginko.render.WidgetRenderer
import io.github.hazymorning.ginko.render.WidgetSize
import io.github.hazymorning.ginko.sources.WidgetData
import io.github.hazymorning.ginko.template.TemplateFeatures
import io.github.hazymorning.ginko.widget.BitmapBudget
import io.github.hazymorning.ginko.widget.WidgetFrame

class FrameRenderer(private val context: Context, private val renderer: WidgetRenderer) {
    sealed interface Result {
        data class Rendered(val frames: List<WidgetFrame>, val blocked: Set<String>) : Result

        data class Failed(val message: String) : Result
    }

    /** Without [bothThemes], GinkoApp must re-render on night mode changes. */
    suspend fun render(
        document: HaDocument,
        sizes: List<WidgetSize>,
        features: TemplateFeatures,
        night: Boolean,
        bothThemes: Boolean,
        permissions: RenderPermissions,
        data: WidgetData,
        gridCells: List<GridCells>? = null,
    ): Result {
        fun request(size: WidgetSize, dark: Boolean, index: Int) = RenderRequest(
            document.html,
            size,
            dark,
            features.async,
            permissions,
            data = data,
            homeAssistant = document.homeAssistant,
            gridCells = gridCells?.get(index),
        )
        val density = context.resources.displayMetrics.density
        val imageBytes =
            sizes.map {
                BitmapBudget.imageBytes(
                    PixelMapping.dpToPx(it.widthDp, density),
                    PixelMapping.dpToPx(it.heightDp, density),
                )
            }
        val plans = BitmapBudget.plan(imageBytes, bothThemes, screenBudget())
        val currentDark = features.themed && night
        val blocked = mutableSetOf<String>()
        val frames =
            plans.map { plan ->
                val size = sizes[plan.sizeIndex]
                val current = renderer.render(request(size, currentDark, plan.sizeIndex))
                blocked += current.blocked
                if (current !is RenderResult.Success) {
                    return Result.Failed(
                        errorMessage(current as RenderResult.Failure),
                    )
                }
                val other =
                    if (plan.withOtherTheme) {
                        when (val result = renderer.render(request(size, !currentDark, plan.sizeIndex))) {
                            is RenderResult.Success -> result.bitmap
                            is RenderResult.Failure -> return Result.Failed(errorMessage(result))
                        }
                    } else {
                        null
                    }
                WidgetFrame(
                    size = size,
                    light = if (currentDark) other else current.bitmap,
                    dark = if (currentDark) current.bitmap else other,
                    elements = current.elements,
                )
            }
        return Result.Rendered(frames, blocked)
    }

    private fun errorMessage(failure: RenderResult.Failure): String {
        val error = RenderErrorText.of(context, failure.error)
        // Page errors can only explain a page that never got ready.
        if (failure.error !is RenderError.Timeout) return error
        val pageError = failure.messages.firstOrNull { it.level == PageMessage.Level.ERROR } ?: return error
        // Failed requests have no line.
        val detail =
            if (pageError.line > 0) {
                context.getString(R.string.render_error_script, pageError.text, pageError.line)
            } else {
                pageError.text
            }
        return error + "\n" + detail
    }

    private fun screenBudget(): Long {
        val mode = context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).mode
        return BitmapBudget.limitBytes(mode.physicalWidth, mode.physicalHeight)
    }
}
