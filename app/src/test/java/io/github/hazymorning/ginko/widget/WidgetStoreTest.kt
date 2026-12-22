package io.github.hazymorning.ginko.widget

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import io.github.hazymorning.ginko.graph
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.LooperMode

/** Off the main thread: the app's start-up work uses the same store there, and blocking it could deadlock. */
@RunWith(AndroidJUnit4::class)
@LooperMode(LooperMode.Mode.INSTRUMENTATION_TEST)
class WidgetStoreTest {
    private val widgets = ApplicationProvider.getApplicationContext<Application>().graph.widgets

    @Test
    fun `a late pin callback cannot overwrite a configured widget`() = runBlocking {
        assertThat(widgets.bindIfAbsent(42, "clock", periodic = true)).isTrue()
        widgets.bind(42, "weather", periodic = false)
        assertThat(widgets.bindIfAbsent(42, "clock", periodic = true)).isFalse()
        assertThat(widgets.record(42)).isEqualTo(WidgetRecord("weather"))
    }

    @Test
    fun `a restore keeps every template when new ids repeat old ones`() = runBlocking {
        widgets.bind(7, "clock", periodic = true)
        widgets.bind(8, "weather", periodic = false)
        widgets.restore(intArrayOf(7, 8), intArrayOf(8, 9))
        assertThat(widgets.records())
            .isEqualTo(mapOf(8 to WidgetRecord("clock", periodic = true), 9 to WidgetRecord("weather")))
    }
}
