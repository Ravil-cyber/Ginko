package io.github.hazymorning.ginko.widget

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.LooperMode

@RunWith(AndroidJUnit4::class)
@LooperMode(LooperMode.Mode.INSTRUMENTATION_TEST)
class SnapshotStoreTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val snapshots = SnapshotStore(app)

    @Test
    fun `snapshot metadata must match the bound template`() = runBlocking {
        snapshots.save(71, "clock", emptyList())
        assertThat(snapshots.load(71, "clock")).isNotNull()
        assertThat(snapshots.load(71, "weather")).isNull()
        snapshots.delete(listOf(71))
        assertThat(snapshots.load(71, "clock")).isNull()
    }

    @Test
    fun `legacy cache without a template owner cannot supply actions`() = runBlocking {
        val directory = File(app.noBackupFilesDir, "snapshots/72").apply { mkdirs() }
        File(directory, "snapshot.json").writeText("""{"frames":[]}""")
        assertThat(snapshots.load(72, "clock")).isNull()
        snapshots.delete(listOf(72))
    }
}
