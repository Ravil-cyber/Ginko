package io.github.hazymorning.ginko.template

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import io.github.hazymorning.ginko.graph
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.LooperMode

/** Off the main thread: the app's start-up work uses the same store there, and blocking it could deadlock. */
@RunWith(AndroidJUnit4::class)
@LooperMode(LooperMode.Mode.INSTRUMENTATION_TEST)
class TemplateRepositoryTest {
    private val application: Application = ApplicationProvider.getApplicationContext()
    private val templates = application.graph.templates
    private val tiles = File("src/main/assets/templates/tiles.html").readText()
    private val oldTiles = """<div id="calendar"></div><div id="notes"></div><div id="sky"></div>"""

    @Test
    fun `a template started from a built-in gets its updates`() = runBlocking {
        val info = templates.createFromBuiltIn(BuiltInTemplate.TILES)
        assertThat(info.builtIn).isEqualTo(BuiltInTemplate.TILES.assetPath)
        assertThat(info.builtInHash).isEqualTo(sha256(tiles))
        assertThat(templates.newerBuiltIn(info)).isNull()
    }

    @Test
    fun `an unchanged copy of an earlier version gets the current one`() = runBlocking {
        val copy = templates.create("Kacheln", oldTiles)
        val upgraded = templates.prepare(mapOf(sha256(oldTiles) to BuiltInTemplate.TILES))
        assertThat(upgraded).contains(copy.id)
        assertThat(templates.source(copy.id)).isEqualTo(tiles)
        assertThat(templates.info(copy.id)?.builtIn).isEqualTo(BuiltInTemplate.TILES.assetPath)
    }

    @Test
    fun `a changed copy stays as it is until it is updated`() = runBlocking {
        val changed = oldTiles + "<p>mine</p>"
        val copy = templates.create("Kacheln", changed)
        templates.prepare(mapOf(sha256(oldTiles) to BuiltInTemplate.TILES))
        assertThat(templates.source(copy.id)).isEqualTo(changed)
        assertThat(templates.newerBuiltIn(copy)).isEqualTo(BuiltInTemplate.TILES)

        templates.updateToBuiltIn(copy.id, BuiltInTemplate.TILES)
        assertThat(templates.source(copy.id)).isEqualTo(tiles)
        assertThat(templates.newerBuiltIn(templates.info(copy.id)!!)).isNull()
    }

    @Test
    fun `a template of the user's own has no newer version`() = runBlocking {
        val own = templates.create("Mine", """<div id="status">Hello</div>""")
        assertThat(templates.newerBuiltIn(own)).isNull()
    }

    @Test
    fun `every earlier version names a built-in`() {
        val files = BuiltInTemplate.entries.map { it.assetPath.removePrefix("templates/") }
        val lines = File("src/main/assets/templates/earlier.sha256").readLines().filter { it.isNotBlank() }
        assertThat(lines).isNotEmpty()
        for (line in lines) {
            val (hash, file) = line.split(Regex("\\s+"))
            assertThat(hash).matches("[0-9a-f]{64}")
            assertThat(file).isIn(files)
        }
    }

    private fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
}
