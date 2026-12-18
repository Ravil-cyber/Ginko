package io.github.hazymorning.ginko.render

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.io.File
import org.junit.Test

class PageGuardTest {
    @Test
    fun `link hints become meta elements, which do nothing`() {
        assertThat(PageGuard.markup("""<link rel=preconnect href="https://x.example/">"""))
            .isEqualTo("""<meta rel=preconnect href="https://x.example/">""")
        assertThat(PageGuard.markup("""<LINK REL="DNS-Prefetch" href=//x.example>"""))
            .isEqualTo("""<meta REL="DNS-Prefetch" href=//x.example>""")
        assertThat(PageGuard.markup("""<link href=x rel="stylesheet prerender">""")).startsWith("<meta ")
        assertThat(PageGuard.markup("<link/rel=preconnect>")).isEqualTo("<meta/rel=preconnect>")
        assertThat(PageGuard.markup("<link rel=\"\tpreconnect\n\">")).startsWith("<meta ")
    }

    @Test
    fun `a character reference in rel counts as a hint, as it could spell one`() {
        assertThat(PageGuard.markup("""<link rel="pre&#99;onnect" href="https://x.example/">""")).startsWith("<meta ")
    }

    @Test
    fun `other links stay as they are`() {
        val stylesheet = """<link rel="stylesheet" href="/assets/a.css"><link rel=icon href=x.png>"""
        assertThat(PageGuard.markup(stylesheet)).isEqualTo(stylesheet)
        assertThat(PageGuard.markup("""<link rel="stylesheet" data-x='rel=preconnect'>"""))
            .isEqualTo("""<link rel="stylesheet" data-x='rel=preconnect'>""")
    }

    @Test
    fun `tags count everywhere, also in scripts and comments, where changing them does no harm`() {
        assertThat(PageGuard.markup("<script>const a = '<link rel=preconnect href=//x>';</script>"))
            .isEqualTo("<script>const a = '<meta rel=preconnect href=//x>';</script>")
        // "<!-->" ends a comment at once in a browser; the link after it is real.
        assertThat(
            PageGuard.markup("<!--><link rel=preconnect href=//x>-->"),
        ).isEqualTo("<!--><meta rel=preconnect href=//x>-->")
        assertThat(PageGuard.markup("<svg><style><p><link rel=preconnect href=//x></style></svg>"))
            .isEqualTo("<svg><style><p><meta rel=preconnect href=//x></style></svg>")
    }

    @Test
    fun `a tag that runs into the next one could hide a hint or speculation rules, so it counts as having them`() {
        assertThat(PageGuard.markup("<link <x rel=preconnect href=//x>")).startsWith("<meta ")
        assertThat(PageGuard.markup("""<link href="<" rel=preconnect>""")).startsWith("<meta ")
        assertThat(PageGuard.markup("<script/a=<x type=speculationrules>")).startsWith("<script type=\"text/plain\"")
    }

    @Test(timeout = 10_000)
    fun `crafted markup takes linear time`() {
        val units = listOf("<a", "<link ", "<link/a=", "<link a=\"", "<script/a=")
        for (unit in units) {
            PageGuard.markup(unit.repeat(200_000))
        }
    }

    @Test
    fun `frames, objects and embeds become elements without a window, an iframe's content staying text`() {
        assertThat(PageGuard.markup("""<iframe srcdoc="<link rel=preconnect href=//x>"></iframe>"""))
            .isEqualTo("""<xmp srcdoc="<meta rel=preconnect href=//x>"></xmp>""")
        assertThat(PageGuard.markup("<IFRAME></IFRAME><frameset><frame></frameset><fencedframe></fencedframe>"))
            .isEqualTo("<xmp></xmp><x-frameset><x-frame></x-frameset><x-fencedframe></x-fencedframe>")
        assertThat(PageGuard.markup("""<object data="about:blank"></object><embed src="about:blank">"""))
            .isEqualTo("""<x-object data="about:blank"></x-object><x-embed src="about:blank">""")
    }

    @Test
    fun `speculation rules become plain text`() {
        assertThat(PageGuard.markup("""<script type="speculationrules">{"prefetch": []}</script>"""))
            .isEqualTo("""<script type="text/plain" type="speculationrules">{"prefetch": []}</script>""")
        assertThat(PageGuard.markup("<script>speculationrules</script><script type=module></script>"))
            .isEqualTo("<script>speculationrules</script><script type=module></script>")
    }

    @Test
    fun `the guard script removes WebRTC and holds the only Trusted Types policy`() {
        val script = File("src/main/assets/${PageGuard.SCRIPT_ASSET}").readText()
        assertThat(script).contains("['RTCPeerConnection', 'webkitRTCPeerConnection', 'RTCDataChannel']")
        assertThat(script).contains("trustedTypes.createPolicy('default'")
    }

    @Test
    fun `markup without anything to guard is unchanged`() {
        val ordinary = """<!doctype html><p class="a">x < y</p><img src=a.png><a href="#">b</a> <3 <"""
        assertThat(PageGuard.markup(ordinary)).isEqualTo(ordinary)
        for (template in File("src/main/assets/templates").listFiles { file -> file.extension == "html" }!!) {
            val source = template.readText()
            assertWithMessage(template.name).that(PageGuard.markup(source)).isEqualTo(source)
        }
    }
}
