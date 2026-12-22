package io.github.hazymorning.ginko.widget

/** Stable component identities; the original 2 × 2 entry remains resizable. */
object WidgetProviderCatalog {
    private val bySpan: Map<Pair<Int, Int>, Class<out WidgetProvider>> = mapOf(
        (1 to 1) to Widget1x1Provider::class.java,
        (2 to 1) to Widget2x1Provider::class.java,
        (2 to 2) to WidgetProvider::class.java,
        (3 to 2) to Widget3x2Provider::class.java,
        (4 to 1) to Widget4x1Provider::class.java,
        (4 to 2) to WideWidgetProvider::class.java,
        (4 to 4) to LargeWidgetProvider::class.java,
        (5 to 1) to Widget5x1Provider::class.java,
        (5 to 2) to Widget5x2Provider::class.java,
        (5 to 4) to Widget5x4Provider::class.java,
    )

    val providers: List<Class<out WidgetProvider>> = bySpan.values.toList()

    fun provider(columns: Int, rows: Int): Class<out WidgetProvider>? = bySpan[columns to rows]

    fun fixedCells(className: String): Pair<Int, Int>? = bySpan.entries
        .firstOrNull { it.value.name == className && it.value != WidgetProvider::class.java }
        ?.key
}
