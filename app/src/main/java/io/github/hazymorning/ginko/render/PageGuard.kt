package io.github.hazymorning.ginko.render

import android.content.Context

/** Removes markup that reaches the network past interception and CSP. */
internal object PageGuard {
    const val SCRIPT_ASSET = "page-guard.js"

    @Volatile
    private var script: String? = null

    fun script(context: Context): String = script ?: context.assets
        .open(SCRIPT_ASSET)
        .use { it.readBytes().decodeToString() }
        .also { script = it }

    private val HINTS = setOf("preconnect", "dns-prefetch", "prerender")

    /** Windows of frames, objects and embeds have unguarded DOM functions; xmp parses like iframe. */
    private val FRAMES =
        mapOf(
            "iframe" to "xmp",
            "frame" to "x-frame",
            "frameset" to "x-frameset",
            "fencedframe" to "x-fencedframe",
            "object" to "x-object",
            "embed" to "x-embed",
        )

    /** Every tag counts, even in scripts, styles and comments. */
    fun markup(html: String): String {
        val result = StringBuilder(html.length)
        var copied = 0
        var open = html.indexOf('<')
        while (open >= 0) {
            val next = html.indexOf('<', open + 1)
            // Every scan stops at the next "<", so each character is read about once.
            val end = if (next < 0) html.length else next
            val closing = html.startsWith("</", open)
            val nameStart = open + if (closing) 2 else 1
            if (nameStart < end && html[nameStart].isAsciiLetter()) {
                val afterName = nameEnd(html, nameStart, end)
                val name = html.substring(nameStart, afterName).asciiLowercase()
                val replacement =
                    when {
                        name in FRAMES -> FRAMES.getValue(name)

                        closing -> null

                        name == "link" && hasAttribute(html, afterName, end, "rel", ::isHint) -> "meta"

                        name == "script" && hasAttribute(html, afterName, end, "type", ::isRules) ->
                            // Of duplicate attributes, the first wins.
                            "script type=\"text/plain\""

                        else -> null
                    }
                if (replacement != null) {
                    result.append(html, copied, nameStart).append(replacement)
                    copied = afterName
                }
            }
            open = next
        }
        return result.append(html, copied, html.length).toString()
    }

    /** Character references could hide a hint. */
    private fun isHint(rel: String): Boolean = '&' in rel || rel.split(*SPACES).any { it.asciiLowercase() in HINTS }

    private fun isRules(type: String): Boolean = '&' in type || "speculationrules" in type.asciiLowercase()

    /** A tag that does not close before [end], the next "<", could hide the attribute, so it counts as having it. */
    private fun hasAttribute(html: String, from: Int, end: Int, wanted: String, test: (String) -> Boolean): Boolean {
        var index = from
        while (true) {
            while (index < end && (html[index].isSpace() || html[index] == '/')) index++
            if (index >= end) return true
            if (html[index] == '>') return false
            // A leading "=" is part of the name, as in the HTML tokenizer.
            val nameStart = index++
            while (index < end && !html[index].isSpace() && html[index] !in "/>=") index++
            val name = html.substring(nameStart, index).asciiLowercase()
            while (index < end && html[index].isSpace()) index++
            var value = ""
            if (index < end && html[index] == '=') {
                index++
                while (index < end && html[index].isSpace()) index++
                val quote = if (index < end) html[index] else null
                if (quote == '"' || quote == '\'') {
                    index++
                    val valueStart = index
                    while (index < end && html[index] != quote) index++
                    if (index >= end) return true
                    value = html.substring(valueStart, index)
                    index++
                } else {
                    val valueStart = index
                    while (index < end && !html[index].isSpace() && html[index] != '>') index++
                    value = html.substring(valueStart, index)
                }
            }
            if (name == wanted && test(value)) return true
        }
    }

    private fun nameEnd(html: String, from: Int, end: Int): Int {
        var index = from
        while (index < end && !html[index].isSpace() && html[index] != '/' && html[index] != '>') index++
        return index
    }

    private val SPACES = charArrayOf('\t', '\n', '\u000C', '\r', ' ')

    private fun Char.isSpace(): Boolean = this in SPACES

    private fun Char.isAsciiLetter(): Boolean = this in 'a'..'z' || this in 'A'..'Z'

    private fun String.asciiLowercase(): String = map { if (it in 'A'..'Z') it + ('a' - 'A') else it }.joinToString("")
}
