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
        widgets.rendered(7, "old-hash", periodic = true)
        assertThat(widgets.restore(intArrayOf(7, 8), intArrayOf(8, 9))).isEqualTo(setOf(8, 9))
        assertThat(widgets.records())
            .isEqualTo(mapOf(8 to WidgetRecord("clock", periodic = true), 9 to WidgetRecord("weather")))
    }

    @Test
    fun `an invalid restore mapping changes nothing`() = runBlocking {
        widgets.bind(7, "clock", periodic = true)
        widgets.bind(8, "weather", periodic = false)
        val before = widgets.records()
        assertThat(widgets.restore(intArrayOf(7, 8), intArrayOf(9))).isNull()
        assertThat(widgets.restore(intArrayOf(7, 8), intArrayOf(9, 9))).isNull()
        assertThat(widgets.restore(intArrayOf(7, 7), intArrayOf(9, 10))).isNull()
        assertThat(widgets.restore(intArrayOf(7), intArrayOf(0))).isNull()
        assertThat(widgets.records()).isEqualTo(before)
    }

    @Test
    fun `a restore cannot overwrite an unrelated destination across providers`() = runBlocking {
        widgets.bind(7, "clock", periodic = true)
        widgets.bind(9, "weather", periodic = false)
        val before = widgets.records()
        assertThat(widgets.restore(intArrayOf(7), intArrayOf(9))).isNull()
        assertThat(widgets.records()).isEqualTo(before)
    }

    @Test
    fun `a missing source does not create a binding or replace an existing destination`() = runBlocking {
        widgets.bind(9, "weather", periodic = false)
        assertThat(widgets.restore(intArrayOf(7, 8), intArrayOf(9, 10))).isEmpty()
        assertThat(widgets.records()).isEqualTo(mapOf(9 to WidgetRecord("weather")))
    }
}
