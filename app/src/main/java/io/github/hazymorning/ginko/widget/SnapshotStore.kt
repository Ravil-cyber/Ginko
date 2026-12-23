package io.github.hazymorning.ginko.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import io.github.hazymorning.ginko.render.ActionElement
import io.github.hazymorning.ginko.render.PxRect
import io.github.hazymorning.ginko.render.WidgetSize
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

class SnapshotStore(context: Context) {
    private val lock = Mutex()
    private val root = File(context.noBackupFilesDir, "snapshots")

    suspend fun save(widgetId: Int, templateId: String, frames: List<WidgetFrame>) = io {
        val target = directory(widgetId)
        val staging = File(root, "$widgetId.staging").apply { deleteRecursively() }
        staging.mkdirs()
        val stored =
            frames.mapIndexed { index, frame ->
                frame.light?.let { write(it, File(staging, "$index-light.png")) }
                frame.dark?.let { write(it, File(staging, "$index-dark.png")) }
                StoredFrame(
                    widthDp = frame.size.widthDp,
                    heightDp = frame.size.heightDp,
                    light = frame.light != null,
                    dark = frame.dark != null,
                    elements = frame.elements.map(StoredElement::of),
                )
            }
        File(staging, INDEX).writeText(JSON.encodeToString(StoredSnapshot.serializer(), StoredSnapshot(stored, templateId)))
        target.deleteRecursively()
        check(staging.renameTo(target)) { "Could not store snapshot of widget $widgetId" }
    }

    suspend fun load(widgetId: Int, templateId: String): List<WidgetFrame>? = io {
        val directory = directory(widgetId)
        val index = File(directory, INDEX).takeIf(File::isFile) ?: return@io null
        val snapshot =
            try {
                JSON.decodeFromString(StoredSnapshot.serializer(), index.readText())
            } catch (_: SerializationException) {
                return@io null
            }
        // Old snapshots and images belonging to another template cannot safely supply tap actions.
        if (snapshot.templateId != templateId) return@io null
        snapshot.frames.mapIndexed { position, frame ->
            val light =
                if (frame.light) {
                    read(
                        File(directory, "$position-light.png"),
                    ) ?: return@io null
                } else {
                    null
                }
            val dark =
                if (frame.dark) {
                    read(
                        File(directory, "$position-dark.png"),
                    ) ?: return@io null
                } else {
                    null
                }
            WidgetFrame(
                size = WidgetSize(frame.widthDp, frame.heightDp),
                light = light,
                dark = dark,
                elements = frame.elements.map(StoredElement::toElement),
            )
        }
    }

    suspend fun delete(widgetIds: Collection<Int>) = io {
        widgetIds.forEach {
            directory(it).deleteRecursively()
            File(root, "$it.staging").deleteRecursively()
        }
    }

    private suspend fun <T> io(block: () -> T): T = lock.withLock {
        withContext(Dispatchers.IO) { block() }
    }

    private fun directory(widgetId: Int) = File(root, widgetId.toString())

    private fun write(bitmap: Bitmap, file: File) {
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun read(file: File): Bitmap? = BitmapFactory.decodeFile(file.path)

    @Serializable
    private data class StoredSnapshot(val frames: List<StoredFrame>, val templateId: String? = null)

    @Serializable
    private data class StoredFrame(
        val widthDp: Float,
        val heightDp: Float,
        val light: Boolean,
        val dark: Boolean,
        val elements: List<StoredElement>,
    )

    @Serializable
    private data class StoredElement(
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int,
        val label: String?,
        val data: Map<String, String>,
    ) {
        fun toElement() = ActionElement(PxRect(left, top, right, bottom), label, data)

        companion object {
            fun of(element: ActionElement) = StoredElement(
                element.bounds.left,
                element.bounds.top,
                element.bounds.right,
                element.bounds.bottom,
                element.label,
                element.data,
            )
        }
    }

    private companion object {
        const val INDEX = "snapshot.json"
        val JSON = Json { ignoreUnknownKeys = true }
    }
}
