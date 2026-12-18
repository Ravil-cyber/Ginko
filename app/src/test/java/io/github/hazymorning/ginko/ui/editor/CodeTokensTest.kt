package io.github.hazymorning.ginko.ui.editor

import com.google.common.truth.Truth.assertThat
import kotlin.random.Random
import org.junit.Test

class CodeTokensTest {
    private val page = """<b class="x">1</b><script>let s = "ab";</script>"""
    private val scanned = CodeTokens.scan(page)

    private fun carriedTo(text: String) = texts(text, CodeTokens.carryOver(scanned, page, text))

    private fun texts(text: String, tokens: List<Token>) = tokens.map { it.kind to text.substring(it.start, it.end) }

    @Test
    fun `an unchanged text keeps its tokens`() {
        assertThat(CodeTokens.carryOver(scanned, page, StringBuilder(page))).isSameInstanceAs(scanned)
    }

    @Test
    fun `tokens before and after an edit keep their characters`() {
        val edited = page.replace("</b><script>", "</b> new <script>")
        assertThat(carriedTo(edited)).isEqualTo(texts(page, scanned))
    }

    @Test
    fun `a token grows and shrinks with an edit inside it`() {
        assertThat(carriedTo(page.replace("\"ab\"", "\"acb\""))).contains(TokenKind.STRING to "\"acb\"")
        assertThat(carriedTo(page.replace("\"ab\"", "\"a\""))).contains(TokenKind.STRING to "\"a\"")
    }

    @Test
    fun `text typed next to a token waits for the next scan`() {
        assertThat(carriedTo(page.replace("let", "letter"))).contains(TokenKind.KEYWORD to "let")
        assertThat(carriedTo("x$page").first()).isEqualTo(TokenKind.TAG to "<b")
    }

    @Test
    fun `tokens inside a deleted part are left out`() {
        val removed = listOf(TokenKind.KEYWORD to "let", TokenKind.STRING to "\"ab\"")
        assertThat(carriedTo(page.replace("let s = \"ab\";", ""))).isEqualTo(texts(page, scanned) - removed)
    }

    @Test
    fun `carried tokens always lie within the text`() {
        val random = Random(7)
        var text = page
        repeat(2_000) {
            val start = random.nextInt(text.length + 1)
            val end = minOf(text.length, start + random.nextInt(8))
            text = text.replaceRange(start, end, "<\"'x".take(random.nextInt(5)))
            for (token in CodeTokens.carryOver(scanned, page, text)) {
                assertThat(token.start).isAtLeast(0)
                assertThat(token.end).isGreaterThan(token.start)
                assertThat(token.end).isAtMost(text.length)
            }
        }
    }

    @Test
    fun `a long string such as an icon path is one token`() {
        val path = "M480-80q" + "1.5-2.5t".repeat(10_000)
        val text = "<script>const d = '$path';</script>"
        val tokens = texts(text, CodeTokens.scan(text))
        assertThat(tokens.filter { it.first == TokenKind.STRING }).containsExactly(TokenKind.STRING to "'$path'")
        assertThat(tokens.count { it.first == TokenKind.NUMBER }).isEqualTo(0)
    }

    @Test
    fun `comment markers inside strings are text, quotes inside comments too`() {
        val text = """<script>go('http://x', 2) /* it's */ f()</script><style>p { content: "/*"; top: 1px }</style>"""
        val tokens = texts(text, CodeTokens.scan(text))
        assertThat(tokens.filter { it.first == TokenKind.COMMENT || it.first == TokenKind.STRING })
            .containsExactly(
                TokenKind.STRING to "'http://x'",
                TokenKind.COMMENT to "/* it's */",
                TokenKind.STRING to "\"/*\"",
            ).inOrder()
    }
}
