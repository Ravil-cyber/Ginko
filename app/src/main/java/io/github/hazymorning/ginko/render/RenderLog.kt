package io.github.hazymorning.ginko.render

/** The last renders of this process, for the diagnostic info; no template content. */
internal class RenderLog {
    enum class Result { DISPLAY, DIRECT, NOT_READY, NOT_DRAWN, NO_FRAME, RENDERER_GONE, NO_WEBVIEW, EXCEPTION }

    data class Entry(
        val timeMillis: Long,
        val widthPx: Int,
        val heightPx: Int,
        val dark: Boolean,
        val reused: Boolean,
        val result: Result,
        val trace: RenderSession.Trace,
        /** For [Result.EXCEPTION]: the exception's class, without its message. */
        val exception: String? = null,
    )

    private val entries = ArrayDeque<Entry>(MAX_ENTRIES)

    @Synchronized
    fun add(entry: Entry) {
        if (entries.size == MAX_ENTRIES) entries.removeFirst()
        entries.addLast(entry)
    }

    @Synchronized
    fun entries(): List<Entry> = entries.toList()

    private companion object {
        const val MAX_ENTRIES = 20
    }
}
