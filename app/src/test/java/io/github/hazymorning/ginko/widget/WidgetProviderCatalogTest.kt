package io.github.hazymorning.ginko.widget

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class WidgetProviderCatalogTest {
    @Test
    fun `all supported spans have distinct providers`() {
        val providers = WidgetSizeRegistry.supported.map { (columns, rows) ->
            checkNotNull(WidgetProviderCatalog.provider(columns, rows))
        }
        assertThat(providers.distinct()).hasSize(10)
        assertThat(WidgetProviderCatalog.providers).containsExactlyElementsIn(providers)
    }

    @Test
    fun `legacy component identities and resizing are preserved`() {
        assertThat(WidgetProviderCatalog.provider(2, 2)).isEqualTo(WidgetProvider::class.java)
        assertThat(WidgetProviderCatalog.provider(4, 2)).isEqualTo(WideWidgetProvider::class.java)
        assertThat(WidgetProviderCatalog.provider(4, 4)).isEqualTo(LargeWidgetProvider::class.java)
        assertThat(WidgetProviderCatalog.fixedCells(WidgetProvider::class.java.name)).isNull()
    }

    @Test
    fun `fixed providers resolve their own spans`() {
        for ((columns, rows) in WidgetSizeRegistry.supported.filterNot { it == (2 to 2) }) {
            val provider = checkNotNull(WidgetProviderCatalog.provider(columns, rows))
            assertThat(WidgetProviderCatalog.fixedCells(provider.name)).isEqualTo(columns to rows)
        }
        assertThat(WidgetProviderCatalog.provider(6, 2)).isNull()
        assertThat(WidgetProviderCatalog.fixedCells("unknown")).isNull()
    }
}
