package io.github.hazymorning.ginko.widget

/** Supported cell spans, shared by preview and future fixed provider selection. */
object WidgetSizeRegistry {
    val supported: List<Pair<Int, Int>> = listOf(
        1 to 1,
        2 to 1,
        2 to 2,
        3 to 2,
        4 to 1,
        4 to 2,
        4 to 4,
        5 to 1,
        5 to 2,
        5 to 4,
    )

    fun supports(columns: Int, rows: Int): Boolean = (columns to rows) in supported
}
