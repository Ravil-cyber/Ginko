package io.github.hazymorning.ginko.ui.editor

import com.google.common.truth.Truth.assertThat
import io.github.hazymorning.ginko.render.LauncherGrid
import io.github.hazymorning.ginko.render.WidgetSize
import io.github.hazymorning.ginko.ui.editor.PreviewSize.Kind
import org.junit.Test

class PreviewSizesTest {
    private val grid = LauncherGrid()

    private fun placed(id: Int, templateId: String?, columns: Int, rows: Int) =
        PlacedWidget(id, templateId, grid.size(columns, rows))

    private fun List<PreviewSize>.cells() = map { "${it.columns}×${it.rows} ${it.kind}" }

    @Test
    fun `without widgets the common sizes show and a new widget's size is first choice`() {
        val sizes = PreviewSizes.of(grid, turned = false, widgets = emptyList(), templateId = "t", widgetId = -1)

        assertThat(sizes.cells())
            .containsExactly("1×1 OTHER", "2×1 OTHER", "2×2 NEW_WIDGET", "3×2 OTHER", "4×1 OTHER", "4×2 OTHER", "4×4 OTHER", "5×1 OTHER", "5×2 OTHER", "5×4 OTHER")
            .inOrder()
        assertThat(PreviewSizes.default(sizes, openedForWidget = false).size).isEqualTo(WidgetSize(161f, 159f))
    }

    @Test
    fun `widgets on the home screen take the place of common sizes with the same cells`() {
        val other = PlacedWidget(3, "other", WidgetSize(250f, 250f))
        val widgets = listOf(placed(1, "t", 3, 2), placed(2, "t", 2, 1), other, placed(4, null, 4, 1))

        val sizes = PreviewSizes.of(grid, turned = false, widgets = widgets, templateId = "t", widgetId = 1)

        assertThat(sizes.cells())
            .containsExactly(
                "1×1 OTHER",
                "2×1 YOUR_WIDGET",
                "2×2 NEW_WIDGET",
                "3×2 THIS_WIDGET",
                "3×3 OTHER",
                "4×1 OTHER",
                "4×2 OTHER",
                "4×4 OTHER",
                "5×1 OTHER",
                "5×2 OTHER",
                "5×4 OTHER",
            ).inOrder()
        assertThat(sizes.single { it.columns == 3 && it.rows == 3 }.size).isEqualTo(other.size)
        assertThat(PreviewSizes.default(sizes, openedForWidget = true).kind).isEqualTo(Kind.THIS_WIDGET)
    }

    @Test
    fun `opened for no widget the smallest one with the template comes first`() {
        val widgets = listOf(placed(1, "t", 1, 4), placed(2, "t", 2, 1), placed(3, "other", 1, 1))

        val sizes = PreviewSizes.of(grid, turned = false, widgets = widgets, templateId = "t", widgetId = -1)

        val chosen = PreviewSizes.default(sizes, openedForWidget = false)
        assertThat(chosen.kind).isEqualTo(Kind.YOUR_WIDGET)
        assertThat(chosen.columns to chosen.rows).isEqualTo(2 to 1)
    }

    @Test
    fun `a widget the launcher has not given a size yet shows at a new widget's size`() {
        val widgets = listOf(placed(1, "t", 4, 2))

        val sizes = PreviewSizes.of(grid, turned = false, widgets = widgets, templateId = "t", widgetId = 2)
        assertThat(PreviewSizes.default(sizes, openedForWidget = true).kind).isEqualTo(Kind.NEW_WIDGET)

        // One with the template at those cells stands in for it.
        val square = PreviewSizes.of(grid, false, listOf(placed(1, "t", 2, 2)), templateId = "t", widgetId = 2)
        assertThat(PreviewSizes.default(square, openedForWidget = true).kind).isEqualTo(Kind.YOUR_WIDGET)
    }

    @Test
    fun `fixed wide provider retains declared cells even if grid estimate differs`() {
        val widget = PlacedWidget(1, "t", WidgetSize(260f, 150f), fixedCells = 4 to 2)
        val sizes = PreviewSizes.of(grid, false, listOf(widget), templateId = "t", widgetId = 1)
        val chosen = PreviewSizes.default(sizes, openedForWidget = true)
        assertThat(chosen.columns to chosen.rows).isEqualTo(4 to 2)
        assertThat(chosen.size).isEqualTo(widget.size)
    }

    @Test
    fun `a turned home screen offers its own sizes`() {
        val measured =
            LauncherGrid.measure(
                listOf(
                    listOf(WidgetSize(161f, 159f), WidgetSize(324f, 112f)),
                    listOf(WidgetSize(161f, 64f), WidgetSize(324f, 50f)),
                ),
            )

        val sizes = PreviewSizes.of(measured, turned = true, widgets = emptyList(), templateId = "t", widgetId = -1)

        assertThat(PreviewSizes.default(sizes, openedForWidget = false).size).isEqualTo(WidgetSize(324f, 112f))
    }

    @Test
    fun `installed five by two uses actual launcher dimensions`() {
        val widget = PlacedWidget(7, "t", WidgetSize(350f, 150f), fixedCells = 5 to 2)
        val sizes = PreviewSizes.of(grid, false, listOf(widget), "t", 7)
        val chosen = PreviewSizes.default(sizes, openedForWidget = true)
        assertThat(chosen.columns to chosen.rows).isEqualTo(5 to 2)
        assertThat(chosen.size).isEqualTo(widget.size)
        assertThat(sizes.count { it.columns == 5 && it.rows == 2 }).isEqualTo(1)
    }
}
