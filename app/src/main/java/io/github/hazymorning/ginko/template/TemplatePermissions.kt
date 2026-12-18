package io.github.hazymorning.ginko.template

import android.net.Uri
import io.github.hazymorning.ginko.render.RenderPermissions
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

object TemplatePermissions {
    const val HOME_ASSISTANT = "home-assistant"
    const val LOCATION = "location"
    const val CALENDAR = "calendar"
    private const val INTERNET = "internet:"
    private const val HA_ACTION = "ha-action:"
    private const val HTTPS_PORT = 443

    private val haAction = Regex("""^ha:([a-z0-9_]+)\.([a-z0-9_]+)$""")

    /** Strict so no entry can inject into the CSP. */
    private val hostEntry = Regex("""^[a-z0-9.-]+(?::[0-9]{1,5})?$""")

    fun internet(hostAndPort: String): String = INTERNET + hostAndPort.lowercase()

    fun hostOf(uri: Uri): String? {
        val host = uri.host?.lowercase()?.takeIf(String::isNotEmpty) ?: return null
        if (uri.scheme != "https" && uri.scheme != "wss") return null
        val port = uri.port
        return (if (port == -1 || port == HTTPS_PORT) host else "$host:$port").takeIf(hostEntry::matches)
    }

    fun requestedBy(source: String): Set<String> {
        val features = TemplateFeatures.of(source)
        return buildSet {
            if (features.homeAssistant || features.homeAssistantImages) add(HOME_ASSISTANT)
            for ((domain, service, data) in literalCalls(source)) {
                // Covers and scenes are checked when a tap asks.
                if (HaActionPolicy.toInspect(data).isNotEmpty()) continue
                HaActionPolicy.approvalKey(domain, service, data)?.let(::add)
            }
            if (features.usesLocation) add(LOCATION)
            if (features.usesCalendar) add(CALENDAR)
        }
    }

    private fun literalCalls(source: String): List<Triple<String, String, JsonObject>> =
        SourceElements.tags(source).filterNot(SourceElements.Tag::dynamic).mapNotNull { tag ->
            val attributes = SourceElements.attributesOf(tag)
            val action = attributes["data-action"]?.trim().orEmpty()
            val (domain, service) = haAction.matchEntire(action)?.destructured ?: return@mapNotNull null
            val data = jsonObject(attributes["data-data"]) ?: return@mapNotNull null
            val entity = attributes["data-entity"]?.trim()?.takeIf(String::isNotEmpty)
            Triple(domain, service, HaActionPolicy.callData(entity, data))
        }

    private fun jsonObject(text: String?): JsonObject? {
        if (text.isNullOrBlank()) return JsonObject(emptyMap())
        return try {
            Json.parseToJsonElement(text) as? JsonObject
        } catch (_: SerializationException) {
            null
        }
    }

    fun forRender(granted: Set<String>): RenderPermissions = RenderPermissions(
        internetHosts =
            granted
                .filter { it.startsWith(INTERNET) }
                .map { it.removePrefix(INTERNET) }
                .filter(hostEntry::matches)
                .toSet(),
        homeAssistant = HOME_ASSISTANT in granted,
        location = LOCATION in granted,
        calendar = CALENDAR in granted,
    )

    fun lacksDataPermission(features: TemplateFeatures, permissions: RenderPermissions): Boolean =
        (features.homeAssistant && !features.homeAssistantOptional && !permissions.homeAssistant) ||
            (features.usesLocation && !permissions.location) ||
            (features.usesCalendar && !permissions.calendar)

    /** Without the permission, the template's Jinja must not even reach Home Assistant. */
    fun rendersWithHomeAssistant(features: TemplateFeatures, permissions: RenderPermissions): Boolean =
        features.homeAssistant && permissions.homeAssistant

    fun keptOnReload(granted: Set<String>): Set<String> = granted.filterTo(mutableSetOf()) { it == HOME_ASSISTANT }

    fun ordered(permissions: Collection<String>): List<String> =
        permissions.sortedWith(compareBy({ kindOf(it)?.let(::kindOrder) ?: Int.MAX_VALUE }, { it }))

    private fun kindOrder(kind: Kind): Int = when (kind) {
        Kind.HomeAssistant -> 0
        Kind.Location -> 1
        Kind.Calendar -> 2
        is Kind.Internet -> 3
        is Kind.Action -> 4
    }

    sealed interface Kind {
        data object HomeAssistant : Kind

        data class Internet(val host: String) : Kind

        data class Action(
            val service: String,
            val entities: List<String>,
            val data: String?,
            val anyValue: HaActionPolicy.AnyValue? = null,
        ) : Kind

        data object Location : Kind

        data object Calendar : Kind
    }

    fun kindOf(permission: String): Kind? = when {
        permission == HOME_ASSISTANT -> Kind.HomeAssistant

        permission == LOCATION -> Kind.Location

        permission == CALENDAR -> Kind.Calendar

        permission.startsWith(INTERNET) -> Kind.Internet(permission.removePrefix(INTERNET))

        permission.startsWith(HA_ACTION) ->
            HaActionPolicy.approvalOf(permission)?.let { Kind.Action(it.service, it.entities, it.data, it.anyValue) }

        else -> null
    }
}
