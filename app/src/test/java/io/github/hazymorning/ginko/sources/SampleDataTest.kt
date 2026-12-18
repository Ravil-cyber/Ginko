package io.github.hazymorning.ginko.sources

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import io.github.hazymorning.ginko.template.TemplateFeatures
import java.io.File
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SampleDataTest {
    private val samples = SampleData(ApplicationProvider.getApplicationContext())
    private val now = ZonedDateTime.of(2026, 12, 1, 13, 5, 0, 0, ZoneId.of("Europe/Berlin"))
    private val home = File("src/main/assets/templates/home.html").readText()

    @Test
    fun `the Smart Home card reads its sample as it reads Home Assistant's data`() {
        val document = runBlocking { samples.smartHome(home, now) }!!
        val data = document.html.substringAfter("<template id=\"ha\">").substringBefore("</template>")
        val json = Json.parseToJsonElement(data).jsonObject
        assertThat(document.homeAssistant).isTrue()
        assertThat(json.getValue("time").jsonPrimitive.content).isEqualTo("2026-12-01T13:05:00+01:00")
        assertThat(json.getValue("rooms").jsonArray).isNotEmpty()
        assertThat(json.getValue("lights").jsonArray).isNotEmpty()
    }

    @Test
    fun `a card with its own data part gets no sample`() {
        val changed = home.replace("{%- set gone = ['unavailable', 'unknown'] -%}", "{%- set gone = ['unknown'] -%}")
        assertThat(changed).isNotEqualTo(home)
        assertThat(runBlocking { samples.smartHome(changed, now) }).isNull()
    }

    @Test
    fun `only what is not set up is made up`() {
        val weather = TemplateFeatures.of("widget.weather")
        val place = buildJsonObject { put("name", "Leipzig") }
        val failed = samples.fillIn(weather, WidgetData(location = place), now)
        assertThat(failed.sample).isFalse()
        assertThat(failed.data.weather).isEqualTo(JsonNull)

        val noPlace = samples.fillIn(weather, WidgetData(), now)
        assertThat(noPlace.sample).isTrue()
        assertThat(noPlace.data.weather.jsonObject.getValue("hourly").jsonArray).hasSize(24)
        assertThat(noPlace.data.events).isEqualTo(JsonNull)
    }

    @Test
    fun `the sample stays the same within a minute, so previews stay cached`() {
        val weather = TemplateFeatures.of("widget.weather")
        val early = samples.fillIn(weather, WidgetData(), now.withSecond(10))
        val late = samples.fillIn(weather, WidgetData(), now.withSecond(50))
        assertThat(late.data.version).isEqualTo(early.data.version)
    }
}
