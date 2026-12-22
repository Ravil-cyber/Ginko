package io.github.hazymorning.ginko.ui.editor

import io.github.hazymorning.ginko.render.LauncherGrid
import io.github.hazymorning.ginko.render.WidgetSize
import io.github.hazymorning.ginko.widget.WidgetSizeRegistry
import io.github.hazymorning.ginko.widget.WidgetSizes

/** A size the editor shows the template at, [columns] × [rows] cells of the home screen. */
data class PreviewSize(val size: WidgetSize, val columns: Int, val rows: Int, val kind: Kind) {
    enum class Kind {
        /** The widget the editor was opened for: the one being set up, or the one tapped. */
        THIS_WIDGET,

        /** A widget that shows this template. */
        YOUR_WIDGET,

        /** The size of a new widget. */
        NEW_WIDGET,
        OTHER,
    }

    fun sameCells(other: PreviewSize): Boolean = columns == other.columns && rows == other.rows
}

/** A widget on the home screen, with its template if it has one. */
data class PlacedWidget(
    val id: Int,
    val templateId: String?,
    val size: WidgetSize,
    val fixedCells: Pair<Int, Int>? = null,
) {
    fun cells(grid: LauncherGrid): Pair<Int, Int> = fixedCells ?: grid.cells(size).let { it.columns to it.rows }
}

object PreviewSizes {
    /** Cells of the sizes always offered. */
    private val COMMON = WidgetSizeRegistry.supported

    /**
     * Sizes for the template [templateId], opened for the widget [widgetId]: the widgets on the home screen and common
     * sizes, one for each number of cells, by width.
     */
    fun of(
        grid: LauncherGrid,
        turned: Boolean,
        widgets: List<PlacedWidget>,
        templateId: String,
        widgetId: Int,
    ): List<PreviewSize> {
        fun placed(widget: PlacedWidget, kind: PreviewSize.Kind): PreviewSize {
            val (columns, rows) = widget.cells(grid)
            return PreviewSize(widget.size, columns, rows, kind)
        }

        fun common(cells: Pair<Int, Int>, kind: PreviewSize.Kind): PreviewSize =
            PreviewSize(grid.size(cells.first, cells.second, turned), cells.first, cells.second, kind)

        val others = widgets.filter { it.id != widgetId }
        // Of sizes with the same cells, the first one stays.
        val all =
            widgets.filter { it.id == widgetId }.map { placed(it, PreviewSize.Kind.THIS_WIDGET) } +
                others.filter { it.templateId == templateId }.map { placed(it, PreviewSize.Kind.YOUR_WIDGET) } +
                common(WidgetSizes.NEW_COLUMNS to WidgetSizes.NEW_ROWS, PreviewSize.Kind.NEW_WIDGET) +
                others.filter { it.templateId != templateId }.map { placed(it, PreviewSize.Kind.OTHER) } +
                COMMON.map { common(it, PreviewSize.Kind.OTHER) }
        return all
            .fold(mutableListOf<PreviewSize>()) { kept, size ->
                kept.apply { if (none(size::sameCells)) add(size) }
            }.sortedWith(compareBy(PreviewSize::columns, PreviewSize::rows))
    }

    /**
     * The widget the editor was opened for, else the smallest one with the template, else a new widget's size. A
     * widget whose size the launcher has not told yet is about to be placed, at a new widget's size.
     */
    fun default(sizes: List<PreviewSize>, openedForWidget: Boolean): PreviewSize {
        // A widget with the cells of a new one stands in for it.
        val newWidget = sizes.firstOrNull { it.columns == WidgetSizes.NEW_COLUMNS && it.rows == WidgetSizes.NEW_ROWS }
        return sizes.firstOrNull { it.kind == PreviewSize.Kind.THIS_WIDGET }
            ?: newWidget?.takeIf { openedForWidget }
            ?: sizes.filter {
                it.kind == PreviewSize.Kind.YOUR_WIDGET
            }.minByOrNull { it.size.widthDp * it.size.heightDp }
            ?: newWidget
            ?: sizes.first()
    }
}
