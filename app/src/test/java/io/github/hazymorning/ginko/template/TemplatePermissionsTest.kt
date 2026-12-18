package io.github.hazymorning.ginko.template

import com.google.common.truth.Truth.assertThat
import io.github.hazymorning.ginko.render.RenderPermissions
import org.junit.Test

class TemplatePermissionsTest {
    private fun action(service: String, vararg entities: String) =
        "ha-action:$service@${entities.sorted().joinToString(",")}"

    @Test
    fun `the source asks for Home Assistant and the actions on its elements, with their targets`() {
        val source = """<div data-action="ha:light.toggle" data-entity="light.a">{{ states('light.a') }}</div>"""
        assertThat(TemplatePermissions.requestedBy(source))
            .containsExactly(TemplatePermissions.HOME_ASSISTANT, action("light.toggle", "light.a"))
        assertThat(TemplatePermissions.requestedBy("""<img src="/ha/api/camera_proxy/camera.door">"""))
            .containsExactly(TemplatePermissions.HOME_ASSISTANT)
        assertThat(TemplatePermissions.requestedBy("<p>Hello</p>")).isEmpty()
    }

    @Test
    fun `the calls on elements come with their targets and data, escaped or not`() {
        val source =
            """<b data-action="ha:light.turn_on" data-data='{"entity_id": ["light.b", "light.a"]}'></b>""" +
                """<b data-action="ha:light.turn_off" data-entity="all" """ +
                """data-data="{&quot;transition&quot;: 2}"></b>""" +
                """<b data-action="ha:light.turn_off" data-data='{"area_id": "kitchen"}'></b>""" +
                """<b data-action="ha:script.morning"></b>"""
        assertThat(TemplatePermissions.requestedBy(source)).containsExactly(
            action("light.turn_on", "light.a", "light.b"),
            """ha-action:light.turn_off@all#{"transition":2}""",
        )
    }

    @Test
    fun `secure actions, covers and actions a script or Jinja sets are never asked for in advance`() {
        val source =
            """<b data-action="ha:lock.unlock" data-entity="lock.door"></b>""" +
                """<b data-action="ha:alarm_control_panel.alarm_disarm" data-entity="alarm_control_panel.home"></b>""" +
                """<b data-action="ha:valve.open_valve" data-entity="valve.water"></b>""" +
                """<b data-action="ha:cover.toggle" data-entity="cover.blinds"></b>""" +
                """<b data-action="ha:homeassistant.toggle" data-entity="cover.garage_door"></b>""" +
                """<b data-action="ha:switch.toggle" data-entity="{{ entities[0] }}"></b>""" +
                """<b data-action="ha:fan.toggle" data-data="not json"></b>""" +
                """<script>tile.dataset.action = 'ha:switch.toggle'</script>"""
        assertThat(TemplatePermissions.requestedBy(source)).containsExactly(TemplatePermissions.HOME_ASSISTANT)
    }

    @Test
    fun `place, weather and events are permissions of their own`() {
        val weatherSource = "<script>show(widget.weather)</script>"
        val eventsSource = "<script>for (const e of widget.events || []) {}</script>"
        val weather = TemplateFeatures.of(weatherSource)
        val events = TemplateFeatures.of(eventsSource)
        assertThat(TemplatePermissions.requestedBy(weatherSource)).containsExactly(TemplatePermissions.LOCATION)
        assertThat(TemplatePermissions.requestedBy("<script>show(widget.location.name)</script>"))
            .containsExactly(TemplatePermissions.LOCATION)
        assertThat(TemplatePermissions.requestedBy(eventsSource)).containsExactly(TemplatePermissions.CALENDAR)
        assertThat(weather.needsPeriodicUpdates).isTrue()
        assertThat(events.needsPeriodicUpdates).isTrue()

        val none = TemplatePermissions.forRender(emptySet())
        val both = TemplatePermissions.forRender(setOf(TemplatePermissions.LOCATION, TemplatePermissions.CALENDAR))
        assertThat(TemplatePermissions.lacksDataPermission(weather, none)).isTrue()
        assertThat(TemplatePermissions.lacksDataPermission(events, none)).isTrue()
        assertThat(TemplatePermissions.lacksDataPermission(weather, both)).isFalse()
        assertThat(TemplatePermissions.lacksDataPermission(events, both)).isFalse()
        assertThat(TemplatePermissions.lacksDataPermission(TemplateFeatures.of("<p>x</p>"), none)).isFalse()
        assertThat(
            TemplatePermissions.kindOf(TemplatePermissions.LOCATION),
        ).isEqualTo(TemplatePermissions.Kind.Location)
        assertThat(
            TemplatePermissions.kindOf(TemplatePermissions.CALENDAR),
        ).isEqualTo(TemplatePermissions.Kind.Calendar)
        assertThat(TemplatePermissions.keptOnReload(setOf(TemplatePermissions.LOCATION, TemplatePermissions.CALENDAR)))
            .isEmpty()
    }

    @Test
    fun `Home Assistant is used only with the permission, and only required Home Assistant blocks a template`() {
        val optionalSource = """<meta name="widget-home-assistant" content="optional"><template>{{ 1 }}</template>"""
        val optional = TemplateFeatures.of(optionalSource)
        val required = TemplateFeatures.of("<p>{{ 1 }}</p>")
        val none = TemplatePermissions.forRender(emptySet())
        val granted = TemplatePermissions.forRender(setOf(TemplatePermissions.HOME_ASSISTANT))
        assertThat(TemplatePermissions.lacksDataPermission(optional, none)).isFalse()
        assertThat(TemplatePermissions.lacksDataPermission(required, none)).isTrue()
        assertThat(TemplatePermissions.rendersWithHomeAssistant(optional, none)).isFalse()
        assertThat(TemplatePermissions.rendersWithHomeAssistant(optional, granted)).isTrue()
        assertThat(TemplatePermissions.rendersWithHomeAssistant(required, none)).isFalse()
        assertThat(TemplatePermissions.rendersWithHomeAssistant(required, granted)).isTrue()
        assertThat(TemplatePermissions.rendersWithHomeAssistant(TemplateFeatures.of("<p>x</p>"), granted)).isFalse()
        assertThat(TemplatePermissions.requestedBy(optionalSource)).containsExactly(TemplatePermissions.HOME_ASSISTANT)
        val withWeather =
            TemplateFeatures.of(
                """<meta name="widget-home-assistant" content="optional">{{ 1 }}<script>widget.weather</script>""",
            )
        assertThat(TemplatePermissions.lacksDataPermission(withWeather, granted)).isTrue()
    }

    @Test
    fun `only well-formed hosts reach the page`() {
        val granted =
            setOf(
                TemplatePermissions.HOME_ASSISTANT,
                TemplatePermissions.internet("api.example.com"),
                TemplatePermissions.internet("cdn.example.com:8443"),
                TemplatePermissions.internet("evil.example; script-src *"),
                action("light.toggle", "light.a"),
            )
        assertThat(TemplatePermissions.forRender(granted)).isEqualTo(
            RenderPermissions(internetHosts = setOf("api.example.com", "cdn.example.com:8443"), homeAssistant = true),
        )
    }

    @Test
    fun `a reloaded template keeps only reading Home Assistant`() {
        val granted =
            setOf(
                TemplatePermissions.HOME_ASSISTANT,
                TemplatePermissions.internet("api.example.com"),
                action("light.toggle", "light.a"),
            )
        assertThat(TemplatePermissions.keptOnReload(granted)).containsExactly(TemplatePermissions.HOME_ASSISTANT)
    }

    @Test
    fun `permissions are told apart for display`() {
        assertThat(TemplatePermissions.kindOf(TemplatePermissions.HOME_ASSISTANT))
            .isEqualTo(TemplatePermissions.Kind.HomeAssistant)
        assertThat(TemplatePermissions.kindOf(TemplatePermissions.internet("Api.Example.com")))
            .isEqualTo(TemplatePermissions.Kind.Internet("api.example.com"))
        assertThat(TemplatePermissions.kindOf(action("light.toggle", "light.b", "light.a")))
            .isEqualTo(TemplatePermissions.Kind.Action("light.toggle", listOf("light.a", "light.b"), null))
        assertThat(TemplatePermissions.kindOf("ha-action:script.morning")).isNull()
        assertThat(TemplatePermissions.kindOf("something")).isNull()
    }

    @Test
    fun `a stepper's approval is one for every number, on the element and in the list`() {
        val source =
            """<b data-action="ha:climate.set_temperature" data-entity="climate.living_room" """ +
                """data-data='{"temperature": 21.5}'></b>""" +
                """<b data-action="ha:climate.set_temperature" data-entity="climate.living_room" """ +
                """data-data='{"temperature": 22}'></b>"""
        val warm = """ha-action:climate.set_temperature@climate.living_room#{"temperature":"*"}"""
        assertThat(TemplatePermissions.requestedBy(source)).containsExactly(warm)
        assertThat(TemplatePermissions.kindOf(warm)).isEqualTo(
            TemplatePermissions.Kind.Action(
                "climate.set_temperature",
                listOf("climate.living_room"),
                null,
                HaActionPolicy.AnyValue.TEMPERATURE,
            ),
        )
    }

    @Test
    fun `permissions are listed by kind, then alphabetically`() {
        val listed =
            TemplatePermissions.ordered(
                listOf(
                    action("switch.toggle", "switch.a"),
                    "something",
                    TemplatePermissions.internet("cdn.example.com"),
                    TemplatePermissions.CALENDAR,
                    action("light.toggle", "light.a"),
                    TemplatePermissions.internet("api.example.com"),
                    TemplatePermissions.LOCATION,
                    TemplatePermissions.HOME_ASSISTANT,
                ),
            )
        assertThat(listed)
            .containsExactly(
                TemplatePermissions.HOME_ASSISTANT,
                TemplatePermissions.LOCATION,
                TemplatePermissions.CALENDAR,
                TemplatePermissions.internet("api.example.com"),
                TemplatePermissions.internet("cdn.example.com"),
                action("light.toggle", "light.a"),
                action("switch.toggle", "switch.a"),
                "something",
            ).inOrder()
    }
}
