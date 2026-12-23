package io.github.hazymorning.ginko.render

import android.graphics.Bitmap
import io.github.hazymorning.ginko.sources.WidgetData
import kotlinx.serialization.Serializable

data class WidgetSize(val widthDp: Float, val heightDp: Float)

data class RenderPermissions(
    val internetHosts: Set<String> = emptySet(),
    val homeAssistant: Boolean = false,
    val location: Boolean = false,
    val calendar: Boolean = false,
)

data class RenderRequest(
    val html: String,
    val size: WidgetSize,
    val dark: Boolean,
    val async: Boolean,
    val permissions: RenderPermissions = RenderPermissions(),
    val inspect: Boolean = false,
    val data: WidgetData = WidgetData.NONE,
    val homeAssistant: Boolean = false,
    val gridCells: GridCells? = null,
)

sealed interface RenderResult {
    val messages: List<PageMessage>

    /** Missing permissions, as TemplatePermissions keys. */
    val blocked: Set<String>

    data class Success(
        val bitmap: Bitmap,
        val elements: List<ActionElement>,
        override val messages: List<PageMessage>,
        override val blocked: Set<String> = emptySet(),
        val nodes: List<SourceNode> = emptyList(),
        /** Sides at which visible text is cut off; checked only with [RenderRequest.inspect]. */
        val cut: Set<Side> = emptySet(),
    ) : RenderResult

    data class Failure(
        val error: RenderError,
        override val messages: List<PageMessage>,
        override val blocked: Set<String> = emptySet(),
    ) : RenderResult
}

sealed interface RenderError {
    data class Timeout(val seconds: Long) : RenderError

    data object NotDrawn : RenderError

    data object CaptureFailed : RenderError

    data object RendererCrashed : RenderError

    data class WebViewUnavailable(val detail: String) : RenderError
}

enum class Side { LEFT, TOP, RIGHT, BOTTOM }

data class PageMessage(val level: Level, val text: String, val source: String, val line: Int) {
    enum class Level { LOG, WARNING, ERROR }
}

data class ActionElement(val bounds: PxRect, val label: String?, val data: Map<String, String>)

data class SourceNode(
    /** Index into `SourceElements.Annotated.tags`. */
    val source: Int,
    val parent: Int?,
    val bounds: PxRect,
    val inline: Boolean,
)

data class PxRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
    val area: Long get() = width.toLong() * height

    fun contains(x: Int, y: Int): Boolean = x in left until right && y in top until bottom

    fun contains(other: PxRect): Boolean =
        other.left >= left && other.top >= top && other.right <= right && other.bottom <= bottom
}

@Serializable
internal data class ReadyReport(
    val token: Long,
    val elements: List<MeasuredElement>,
    val blocked: List<String> = emptyList(),
    val nodes: List<MeasuredNode> = emptyList(),
    val viewport: MeasuredViewport = MeasuredViewport(),
    val cut: List<String> = emptyList(),
)

@Serializable
internal data class MeasuredViewport(val width: Float = 0f, val height: Float = 0f)

@Serializable
internal data class MeasuredNode(
    val source: Int,
    val parent: Int = -1,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val inline: Boolean = false,
)

@Serializable
internal data class MeasuredElement(
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val label: String? = null,
    val data: Map<String, String> = emptyMap(),
)
