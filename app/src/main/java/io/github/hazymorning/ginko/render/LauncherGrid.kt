package io.github.hazymorning.ginko.render

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/** One grid direction, in dp. */
data class GridAxis(val cell: Float, val gap: Float) {
    fun cells(length: Float): Int = max(1, ((length + gap) / (cell + gap)).roundToInt())

    fun length(cells: Int): Float = cells * (cell + gap) - gap
}

data class GridCells(
    val columns: Int,
    val rows: Int,
    val cellWidth: Float,
    val cellHeight: Float,
    val gapX: Float,
    val gapY: Float,
)

/**
 * Home screen grid, worked out from the sizes of the placed widgets. Where they show nothing, a typical grid for a
 * screen [screenWidthDp] wide in portrait stands in.
 */
data class LauncherGrid(
    val portrait: Orientation = Orientation(),
    val landscape: Orientation = Orientation(),
    val screenWidthDp: Float = PHONE_WIDTH,
    val phoneColumns: Int = 4,
) {
    data class Orientation(val x: GridAxis? = null, val y: GridAxis? = null) {
        fun mismatch(size: WidgetSize): Float = off(x, size.widthDp) + off(y, size.heightDp)

        private fun off(axis: GridAxis?, length: Float): Float =
            if (axis == null) UNMEASURED else abs(axis.length(axis.cells(length)) - length)
    }

    private val typical = typical(screenWidthDp, phoneColumns)

    /** Whether the widgets showed the grid of the home screen turned sideways. */
    val knowsLandscape: Boolean get() = landscape.x != null && landscape.y != null

    fun cells(size: WidgetSize, span: Pair<Int, Int>? = null): GridCells {
        val orientation = if (landscape.mismatch(size) < portrait.mismatch(size)) landscape else portrait
        val x = orientation.x ?: estimate(size.widthDp, typical.x)
        val y = orientation.y ?: estimate(size.heightDp, typical.y)
        if (span == null) return GridCells(x.cells(size.widthDp), y.cells(size.heightDp), x.cell, y.cell, x.gap, y.gap)
        val (columns, rows) = span
        require(columns > 0 && rows > 0)
        // A declared span is authoritative even when two different launcher grids have similar dp widths.
        // Scale both cell and gap together so their sum exactly covers the rendered viewport.
        val fittedX = forSpan(size.widthDp, columns, x)
        val fittedY = forSpan(size.heightDp, rows, y)
        return GridCells(columns, rows, fittedX.cell, fittedY.cell, fittedX.gap, fittedY.gap)
    }

    private fun forSpan(length: Float, count: Int, axis: GridAxis): GridAxis {
        val ratio = axis.gap / axis.cell
        val cell = length / (count + (count - 1) * ratio)
        return GridAxis(cell, cell * ratio)
    }

    /** Size of a widget [columns] × [rows] cells big. */
    fun size(columns: Int, rows: Int, landscape: Boolean = false): WidgetSize {
        val orientation = if (landscape) this.landscape else portrait
        val x = orientation.x ?: typical.x
        val y = orientation.y ?: typical.y
        // A five-column preview must not extrapolate a four-column phone grid beyond the screen.
        val width = if (columns == 5 && screenWidthDp < LARGE_SCREEN && x.length(columns) > screenWidthDp) {
            typical(screenWidthDp, 5).x.length(columns)
        } else {
            x.length(columns)
        }
        return WidgetSize(width, y.length(rows))
    }

    companion object {
        private const val MAX_CELLS = 8

        private const val MIN_CELL = 48f

        /** dp sizes come from whole pixels, so equal lengths can differ. */
        private const val TOLERANCE = 1.5f
        private const val UNMEASURED = 1_000f

        /** Pixel Launcher: four columns of 66 × 64 dp cells, 29 and 31 dp apart, 95 dp from one to the next. */
        const val PHONE_WIDTH = 412f
        private const val PITCH = 95f
        private const val CELL_WIDTH = 66f
        private const val CELL_HEIGHT = 64f
        private const val EDGES = 32f
        private const val LARGE_SCREEN = 600f

        private class Axes(val x: GridAxis, val y: GridAxis)

        /** Launchers share a screen's width out among four columns, six from 600 dp. */
        private fun typical(screenWidthDp: Float, phoneColumns: Int = 4): Axes {
            val columns = if (screenWidthDp >= LARGE_SCREEN) 6 else phoneColumns
            val pitch = (screenWidthDp - EDGES) / columns
            // Horizontal column count does not establish the launcher's vertical pitch.
            val verticalPitch = (screenWidthDp - EDGES) / if (screenWidthDp >= LARGE_SCREEN) 6 else 4
            return Axes(
                x = GridAxis(pitch * CELL_WIDTH / PITCH, pitch * (PITCH - CELL_WIDTH) / PITCH),
                y = GridAxis(verticalPitch * CELL_HEIGHT / PITCH, verticalPitch * (PITCH - CELL_HEIGHT) / PITCH),
            )
        }

        fun measure(
            widgets: List<List<WidgetSize>>,
            screenWidthDp: Float = PHONE_WIDTH,
            phoneColumns: Int = 4,
        ): LauncherGrid {
            // Narrowest size is portrait, widest is landscape.
            val aspect = { size: WidgetSize -> size.widthDp / size.heightDp }
            val typical = typical(screenWidthDp, phoneColumns)
            val portrait = orientation(widgets.mapNotNull { sizes -> sizes.minByOrNull(aspect) }, typical)
            val turned = widgets.filter { it.size > 1 }.map { sizes -> sizes.minBy(aspect) to sizes.maxBy(aspect) }
            // A widget spans the same cells in both orientations.
            val landscape =
                Orientation(
                    x = withSpans(turned.map { (upright, wide) -> upright.widthDp to wide.widthDp }, portrait.x),
                    y = withSpans(turned.map { (upright, wide) -> upright.heightDp to wide.heightDp }, portrait.y),
                )
            return LauncherGrid(portrait, landscape, screenWidthDp, phoneColumns)
        }

        /** Calibrate only from actual launcher dimensions with known cell counts. */
        fun calibrateAxis(samples: List<Pair<Int, Float>>, fallback: GridAxis): GridAxis? {
            val valid = samples.filter { (span, length) -> span in 1..MAX_CELLS && length.isFinite() && length > 0f }
            if (valid.isEmpty()) return null
            val (short, small) = valid.minBy { it.first }
            val (long, large) = valid.maxBy { it.first }
            val axis = if (short == long) {
                val ratio = fallback.gap / fallback.cell
                val cell = small / (short + (short - 1) * ratio)
                GridAxis(cell, cell * ratio)
            } else {
                val pitch = (large - small) / (long - short)
                val gap = short * pitch - small
                GridAxis(pitch - gap, gap)
            }
            return axis.takeIf {
                it.cell >= 24f && it.gap >= 0f && it.gap <= it.cell &&
                    valid.all { (span, length) -> abs(it.length(span) - length) <= TOLERANCE }
            }
        }

        private fun orientation(sizes: List<WidgetSize>, typical: Axes): Orientation {
            val widths = distinct(sizes.map { it.widthDp })
            val heights = distinct(sizes.map { it.heightDp })
            val x = fit(widths, typical.x)
            val y = fit(heights, typical.y)
            return Orientation(
                x = x ?: widths.singleOrNull()?.let { alone(it, y, typical.x) },
                y = y ?: heights.singleOrNull()?.let { alone(it, x, typical.y) },
            )
        }

        /**
         * Of the grids that fit [lengths] (sorted and distinct), the one closest to [typical]: a 1 × 1 and a 4 × 1
         * widget fit four columns, and as well five with narrow gaps.
         */
        internal fun fit(lengths: List<Float>, typical: GridAxis): GridAxis? {
            if (lengths.size < 2) return null
            val shortest = lengths.first()
            val longest = lengths.last()
            var best: GridAxis? = null
            for (short in 1 until MAX_CELLS) {
                for (long in short + 1..MAX_CELLS) {
                    val pitch = (longest - shortest) / (long - short)
                    val gap = short * pitch - shortest
                    if (gap < -TOLERANCE) continue
                    val axis = GridAxis(pitch - max(gap, 0f), max(gap, 0f))
                    val plausible = axis.cell >= MIN_CELL && axis.gap <= axis.cell
                    val fits = lengths.all { abs(axis.length(axis.cells(it)) - it) <= TOLERANCE }
                    val typicalPitch = typical.cell + typical.gap
                    val closer = best == null || abs(pitch - typicalPitch) < abs(best.cell + best.gap - typicalPitch)
                    if (plausible && fits && closer) best = axis
                }
            }
            return best
        }

        private fun withSpans(lengths: List<Pair<Float, Float>>, portrait: GridAxis?): GridAxis? {
            if (portrait == null) return null
            val spans = lengths.map { (upright, turned) -> portrait.cells(upright) to turned }
            val (fewest, short) = spans.minByOrNull { it.first } ?: return null
            val (most, long) = spans.maxBy { it.first }
            val axis =
                if (fewest == most) {
                    GridAxis((short - (fewest - 1) * portrait.gap) / fewest, portrait.gap)
                } else {
                    val pitch = (long - short) / (most - fewest)
                    val gap = max(fewest * pitch - short, 0f)
                    GridAxis(pitch - gap, gap)
                }
            val fits = spans.all { (cells, length) -> abs(axis.length(cells) - length) <= TOLERANCE }
            return axis.takeIf { fits && it.cell > 0 }
        }

        private fun alone(length: Float, other: GridAxis?, typical: GridAxis): GridAxis {
            if (other != null) {
                val likely =
                    (1..MAX_CELLS)
                        .map { cells -> GridAxis((length - (cells - 1) * other.gap) / cells, other.gap) }
                        .filter { it.cell >= MIN_CELL }
                        .minByOrNull { abs(it.cell - other.cell) }
                if (likely != null) return likely
            }
            return estimate(length, typical)
        }

        /** As many cells as [typical] would give [length], with its share of cell and gap. */
        private fun estimate(length: Float, typical: GridAxis): GridAxis {
            val cells = typical.cells(length)
            val ratio = typical.gap / typical.cell
            val cell = length / (cells + ratio * (cells - 1))
            return GridAxis(cell, cell * ratio)
        }

        private fun distinct(lengths: List<Float>): List<Float> = lengths.sorted().fold(mutableListOf()) {
                kept,
                length,
            ->
            if (kept.isEmpty() || length - kept.last() > TOLERANCE) kept += length
            kept
        }
    }
}
