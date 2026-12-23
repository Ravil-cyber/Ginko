package io.github.hazymorning.ginko.render

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LauncherGridTest {
    /** Pixel Launcher, 4 columns: 66 × 64 dp cells, 29 and 31 dp apart. */
    private fun widget(columns: Int, rows: Int) = listOf(
        WidgetSize(95f * columns - 29f, 95f * rows - 31f),
        WidgetSize(174f * columns - 24f, 62f * rows - 12f),
    )

    @Test
    fun `widgets of different sizes give the cells and the gaps between them`() {
        val grid = LauncherGrid.measure(listOf(widget(2, 2), widget(2, 1), widget(4, 1)))
        val square = grid.cells(WidgetSize(161f, 159f))
        assertThat(square).isEqualTo(GridCells(2, 2, 66f, 64f, 29f, 31f))
        assertThat(grid.cells(WidgetSize(324f, 112f))).isEqualTo(GridCells(2, 2, 150f, 50f, 24f, 12f))
        assertThat(grid.cells(WidgetSize(256f, 254f)).let { it.columns to it.rows }).isEqualTo(3 to 3)
    }

    @Test
    fun `of the grids that explain the sizes the one closest to a typical grid wins`() {
        val typical = GridAxis(66f, 29f)
        // Two columns and four, not one and two of merged cells.
        val x = LauncherGrid.fit(listOf(161f, 351f), typical)!!
        assertThat(x.cells(161f)).isEqualTo(2)
        assertThat(x.cells(351f)).isEqualTo(4)
        assertThat(x.gap).isWithin(0.01f).of(29f)
        // One column and four, not five with narrow gaps.
        val narrow = LauncherGrid.fit(listOf(66f, 351f), typical)!!
        assertThat(narrow.cells(351f)).isEqualTo(4)
        assertThat(narrow.gap).isWithin(0.01f).of(29f)
        val grid = LauncherGrid.measure(listOf(widget(1, 1), widget(4, 4)))
        assertThat(grid.cells(WidgetSize(351f, 349f)).let { it.columns to it.rows }).isEqualTo(4 to 4)
        assertThat(grid.size(2, 2)).isEqualTo(WidgetSize(161f, 159f))
    }

    @Test
    fun `a direction with one length takes the gap of the other`() {
        val grid = LauncherGrid.measure(listOf(listOf(WidgetSize(161f, 159f)), listOf(WidgetSize(161f, 64f))))
        val cells = grid.cells(WidgetSize(161f, 159f))
        assertThat(cells.columns).isEqualTo(2)
        assertThat(cells.gapX).isEqualTo(31f)
        assertThat(cells.cellWidth).isEqualTo(65f)
    }

    @Test
    fun `without measurements and on free sizes the cells are estimated from the widget`() {
        val alone = LauncherGrid().cells(WidgetSize(161f, 159f))
        assertThat(alone.columns to alone.rows).isEqualTo(2 to 2)
        assertThat(alone.cellWidth * 2 + alone.gapX).isWithin(0.01f).of(161f)
        assertThat(LauncherGrid.fit(listOf(150f, 233f, 371f), GridAxis(66f, 29f))).isNull()
        val free = LauncherGrid.measure(listOf(150f, 233f, 371f).map { listOf(WidgetSize(it, 150f)) })
        assertThat(free.cells(WidgetSize(371f, 150f)).columns).isEqualTo(4)
    }

    @Test
    fun `widget sizes follow the measured grid in each orientation`() {
        val grid = LauncherGrid.measure(listOf(widget(2, 2), widget(2, 1), widget(4, 1)))
        assertThat(grid.size(3, 2)).isEqualTo(WidgetSize(256f, 159f))
        assertThat(grid.knowsLandscape).isTrue()
        assertThat(grid.size(2, 2, landscape = true)).isEqualTo(WidgetSize(324f, 112f))
        val upright = LauncherGrid.measure(listOf(listOf(WidgetSize(161f, 159f)), listOf(WidgetSize(351f, 64f))))
        assertThat(upright.knowsLandscape).isFalse()
        assertThat(LauncherGrid().knowsLandscape).isFalse()
    }

    @Test
    fun `without measurements widget sizes follow a typical grid for the screen`() {
        assertThat(LauncherGrid().size(2, 2)).isEqualTo(WidgetSize(161f, 159f))
        assertThat(LauncherGrid().size(4, 1)).isEqualTo(WidgetSize(351f, 64f))
        val small = LauncherGrid(screenWidthDp = 360f).size(2, 2)
        assertThat(small.widthDp).isWithin(0.01f).of(138.97f)
        assertThat(small.heightDp).isWithin(0.01f).of(137.24f)
        // Six columns on a tablet, each 128 dp from the next.
        val tablet = LauncherGrid(screenWidthDp = 800f).size(1, 1)
        assertThat(tablet.widthDp).isWithin(0.01f).of(88.93f)
        assertThat(tablet.heightDp).isWithin(0.01f).of(86.23f)
    }

    @Test
    fun `five column fallback fits phone width without changing legacy four column defaults`() {
        for (width in listOf(320f, 360f, 412f, 480f)) {
            val legacy = LauncherGrid(screenWidthDp = width)
            val five = LauncherGrid(screenWidthDp = width, phoneColumns = 5)
            assertThat(legacy.size(5, 2).widthDp).isLessThan(width)
            assertThat(five.size(5, 2).widthDp).isLessThan(width)
            assertThat(five.size(4, 2).widthDp).isLessThan(five.size(5, 2).widthDp)
            assertThat(five.size(5, 1).widthDp).isEqualTo(five.size(5, 4).widthDp)
        }
        assertThat(LauncherGrid().size(2, 2)).isEqualTo(WidgetSize(161f, 159f))
    }

    @Test
    fun `five column hint is retained without measurements`() {
        val grid = LauncherGrid.measure(emptyList(), 412f, phoneColumns = 5)
        assertThat(grid.phoneColumns).isEqualTo(5)
        assertThat(grid.cells(grid.size(5, 2)).columns).isEqualTo(5)
    }

    @Test
    fun `known spans calibrate five columns without guessing their count`() {
        val axis = LauncherGrid.calibrateAxis(listOf(1 to 56f, 3 to 208f, 5 to 360f), GridAxis(66f, 29f))
        assertThat(axis).isEqualTo(GridAxis(56f, 20f))
        assertThat(axis!!.length(5)).isEqualTo(360f)
    }

    @Test
    fun `inconsistent spans cannot calibrate the grid`() {
        assertThat(LauncherGrid.calibrateAxis(listOf(2 to 150f, 5 to 150f), GridAxis(66f, 29f))).isNull()
        assertThat(LauncherGrid.calibrateAxis(emptyList(), GridAxis(66f, 29f))).isNull()
    }

    @Test
    fun `five column preview has five columns even on a four column fallback`() {
        val grid = LauncherGrid()
        for (rows in listOf(1, 2, 4)) {
            val size = grid.size(5, rows)
            val cells = grid.cells(size, 5 to rows)
            assertThat(cells.columns).isEqualTo(5)
            assertThat(cells.rows).isEqualTo(rows)
            assertThat(cells.cellWidth * 5 + cells.gapX * 4).isWithin(0.01f).of(size.widthDp)
            assertThat(cells.cellHeight * rows + cells.gapY * (rows - 1)).isWithin(0.01f).of(size.heightDp)
        }
        assertThat(grid.cells(grid.size(4, 2)).columns).isEqualTo(4)
    }

    @Test
    fun `fixed span metadata fits actual measured geometry`() {
        val grid = LauncherGrid.measure(listOf(widget(2, 2), widget(4, 2)))
        val reported = WidgetSize(360f, 155f)
        val cells = grid.cells(reported, 5 to 2)
        assertThat(cells.columns to cells.rows).isEqualTo(5 to 2)
        assertThat(cells.cellWidth * 5 + cells.gapX * 4).isWithin(0.01f).of(360f)
        assertThat(cells.cellHeight * 2 + cells.gapY).isWithin(0.01f).of(155f)
    }
}
