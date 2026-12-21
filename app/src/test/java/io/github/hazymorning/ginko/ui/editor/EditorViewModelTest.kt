package io.github.hazymorning.ginko.ui.editor

import android.app.Application
import android.appwidget.AppWidgetManager
import android.os.Looper
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import io.github.hazymorning.ginko.graph
import io.github.hazymorning.ginko.template.TemplatePermissions
import java.time.Duration
import java.util.concurrent.CompletableFuture
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class EditorViewModelTest {
    private val application: Application = ApplicationProvider.getApplicationContext()

    /** Never advances the main clock, so the preview's delay never ends. */
    private fun waitFor(condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 10_000
        while (!condition()) {
            check(System.currentTimeMillis() < end) { "Timed out" }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
    }

    private fun template(source: String): String {
        val created = CompletableFuture.supplyAsync {
            runBlocking { application.graph.templates.create("Clock", source) }
        }
        waitFor { created.isDone }
        return created.get().id
    }

    private fun editor(templateId: String, state: SavedStateHandle) =
        EditorViewModel(application, state, templateId, null, AppWidgetManager.INVALID_APPWIDGET_ID).also { editor ->
            waitFor { editor.loaded }
        }

    private fun afterProcessDeath(state: SavedStateHandle): SavedStateHandle =
        SavedStateHandle.createHandle(state.savedStateProvider().saveState(), null)

    @Test
    fun `unsaved code comes back after Android ended the app`() {
        val id = template("<p>saved</p>")
        val state = SavedStateHandle()
        editor(id, state).text.setTextAndPlaceCursorAtEnd("<p>changed</p>")
        val restored = editor(id, afterProcessDeath(state))
        assertThat(restored.text.text.toString()).isEqualTo("<p>changed</p>")
        assertThat(restored.hasChanges).isTrue()
    }

    @Test
    fun `saved code, or code too long to keep, opens as stored`() {
        val id = template("<p>saved</p>")
        val unchanged = SavedStateHandle()
        editor(id, unchanged)
        assertThat(editor(id, afterProcessDeath(unchanged)).text.text.toString()).isEqualTo("<p>saved</p>")
        val tooLong = SavedStateHandle()
        editor(id, tooLong).text.setTextAndPlaceCursorAtEnd("x".repeat(100_001))
        val restored = editor(id, afterProcessDeath(tooLong))
        assertThat(restored.text.text.toString()).isEqualTo("<p>saved</p>")
        assertThat(restored.hasChanges).isFalse()
    }

    @Test
    fun `allowing what a template needs sticks, also when the editor reads the template again right after`() {
        val id = template("<script>show(widget.weather)</script>")
        val editor = editor(id, SavedStateHandle())
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(600))
        waitFor { editor.missingPermissions.isNotEmpty() }
        editor.allowRequested()
        editor.refresh()
        waitFor { stored(id).contains(TemplatePermissions.LOCATION) }
        shadowOf(Looper.getMainLooper()).idle()
        assertThat(editor.missingPermissions).isEmpty()
    }

    @Test
    fun `the preview opens at a new widget's size, and a size picked stays after Android ended the app`() {
        val id = template("<p>saved</p>")
        val state = SavedStateHandle()
        val editor = editor(id, state)
        waitFor { editor.size != null }
        assertThat(editor.size?.kind).isEqualTo(PreviewSize.Kind.NEW_WIDGET)
        assertThat(editor.size?.let { it.columns to it.rows }).isEqualTo(2 to 2)
        // No widget shows the grid turned sideways, so there are no sizes for it.
        assertThat(editor.landscape).isNull()

        editor.selectSize(editor.sizes.first { it.columns == 4 && it.rows == 1 })
        val restored = editor(id, afterProcessDeath(state))
        waitFor { restored.size != null }
        assertThat(restored.size?.let { it.columns to it.rows }).isEqualTo(4 to 1)
    }

    private fun stored(id: String): Set<String> {
        val info = CompletableFuture.supplyAsync { runBlocking { application.graph.templates.info(id) } }
        waitFor { info.isDone }
        return info.get()?.permissions.orEmpty()
    }
}
