package io.github.hazymorning.ginko.widget

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class WidgetSizeRegistryTest {
    @Test
    fun `all ten requested spans are unique and supported`() {
        assertThat(WidgetSizeRegistry.supported).containsExactly(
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
        ).inOrder()
        assertThat(WidgetSizeRegistry.supports(5, 2)).isTrue()
        assertThat(WidgetSizeRegistry.supports(0, 2)).isFalse()
        assertThat(WidgetSizeRegistry.supports(6, 2)).isFalse()
    }
}
