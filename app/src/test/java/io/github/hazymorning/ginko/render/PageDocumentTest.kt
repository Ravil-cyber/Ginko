package io.github.hazymorning.ginko.render

import com.google.common.truth.Truth.assertThat
import io.github.hazymorning.ginko.sources.WidgetData
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Test

class PageDocumentTest {
    private val device =
        DeviceData(
            now = "2026-11-26T12:00:00Z",
            locale = "en-US",
            batteryLevel = 50,
            charging = false,
            nextAlarm = null,
        )

    private fun compose(
        template: String,
        permissions: RenderPermissions = RenderPermissions(),
        inspect: Boolean = false,
    ) = PageDocument.compose(
        template,
        device,
        WidgetSize(100f, 100f),
        false,
        false,
        emptyMap(),
        1,
        permissions,
        inspect,
    )

    @Test
    fun `the bundled font is declared and the data fields are always present`() {
        val document = compose("<p>x</p>")
        assertThat(document).contains("font-family:\"Google Sans Flex\"")
        assertThat(document).contains("/assets/fonts/google-sans-flex.woff2")
        assertThat(document).contains(""""location":null,"weather":null,"events":null""")
        val data = WidgetData(location = buildJsonObject { put("name", "<Berlin>") })
        val withData =
            PageDocument.compose("<p>x</p>", device, WidgetSize(100f, 100f), false, false, emptyMap(), 1, data = data)
        assertThat(withData).contains(""""location":{"name":"\u003cBerlin>"}""")
    }

    @Test
    fun `widget grid places the widget in the home screen grid`() {
        val grid = LauncherGrid.measure(listOf(listOf(WidgetSize(161f, 159f)), listOf(WidgetSize(351f, 64f))))
        val document =
            PageDocument.compose(
                "<p>x</p>",
                device.copy(grid = grid),
                WidgetSize(161f, 159f),
                false,
                false,
                emptyMap(),
                1,
            )
        assertThat(document).contains(
            """"grid":{"columns":2,"rows":2,"cellWidth":66.0,"cellHeight":64.0,"gapX":29.0,"gapY":31.0}""",
        )
        assertThat(document).contains("Object.freeze(widget.grid);")
    }

    @Test
    fun `a doctype counts as leading only after nothing but comments`() {
        assertThat(compose("<!-- a --> <!-- b -->\n<!doctype html><p>x</p>"))
            .startsWith("<!-- a --> <!-- b -->\n<!doctype html>")
        assertThat(compose("<!-- a --> x --><!doctype html><p>x</p>")).startsWith("<!DOCTYPE html>")
    }

    @Test
    fun `the viewport is measured before any template script runs`() {
        val document = compose("<!DOCTYPE html><html><head><script>layout(innerWidth)</script></head></html>")
        val measured = document.indexOf("const viewport = { width: innerWidth, height: innerHeight };")
        assertThat(measured).isGreaterThan(0)
        assertThat(measured).isLessThan(document.indexOf("layout(innerWidth)"))
        assertThat(document).contains("nodes, viewport, cut }")
    }

    @Test
    fun `widget homeAssistant tells whether Home Assistant rendered the document`() {
        assertThat(compose("<p>x</p>")).contains(""""events":null,"homeAssistant":false}""")
        val rendered =
            PageDocument.compose(
                "<p>x</p>",
                device,
                WidgetSize(100f, 100f),
                false,
                false,
                emptyMap(),
                1,
                homeAssistant = true,
            )
        assertThat(rendered).contains(""""events":null,"homeAssistant":true}""")
    }

    @Test
    fun `only editor previews report the marked elements of the source`() {
        assertThat(compose("<p>x</p>")).contains("""inspect":false""")
        val inspected = compose("<p>x</p>", inspect = true)
        assertThat(inspected).contains("""inspect":true""")
        assertThat(inspected).contains("querySelectorAll('[data-ginko-src]')")
    }

    @Test
    fun `without permissions the page reaches nothing but its own origin`() {
        val policy = PageRequests.contentSecurityPolicy(RenderPermissions())
        assertThat(policy).contains("default-src 'none'")
        assertThat(policy).contains("connect-src 'self';")
        assertThat(policy).contains("form-action 'none'")
        assertThat(policy).doesNotContain("https://")
        assertThat(policy).contains("require-trusted-types-for 'script'; trusted-types default")
    }

    @Test
    fun `the template's markup goes through the page guard`() {
        val document = compose("<link rel=preconnect href=https://x.example><iframe></iframe>")
        assertThat(document).contains("<meta rel=preconnect href=https://x.example><xmp></xmp>")
        assertThat(document).doesNotContain("<link rel=preconnect")
    }

    @Test
    fun `allowed hosts are added for loading and connecting`() {
        val policy = PageRequests.contentSecurityPolicy(RenderPermissions(internetHosts = setOf("api.example.com")))
        assertThat(policy).contains("connect-src 'self' https://api.example.com wss://api.example.com")
        assertThat(policy).contains("img-src 'self' data: blob: https://api.example.com")
    }

    @Test
    fun `the policy comes before the template and its scripts`() {
        val document = compose("<!DOCTYPE html><html><head><script>fetch('https://x.example')</script></head></html>")
        val policy = document.indexOf("http-equiv=\"Content-Security-Policy\"")
        assertThat(policy).isGreaterThan(0)
        assertThat(policy).isLessThan(document.indexOf("fetch("))
        assertThat(document).contains("securitypolicyviolation")
        assertThat(document).contains("getComputedStyle(body).borderRadius")
    }

    @Test
    fun `explicit grid metadata overrides ambiguous device inference`() {
        val grid = LauncherGrid()
        val size = grid.size(5, 2)
        val document = PageDocument.compose(
            "<p>x</p>",
            device.copy(grid = grid),
            size,
            false,
            false,
            emptyMap(),
            1,
            gridCells = grid.cells(size, 5 to 2),
        )
        assertThat(document).contains(""""grid":{"columns":5,"rows":2,""")
        assertThat(document).contains("Object.freeze(widget.grid);")
    }
}
