package io.github.hazymorning.ginko.sources

import android.content.Context
import androidx.annotation.StringRes
import io.github.hazymorning.ginko.R
import io.github.hazymorning.ginko.ha.HaDocument
import io.github.hazymorning.ginko.template.BuiltInTemplate
import io.github.hazymorning.ginko.template.TemplateFeatures
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonArrayBuilder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

class SampleData(private val context: Context) {
    class Filled(val data: WidgetData, val sample: Boolean)

    fun fillIn(features: TemplateFeatures, data: WidgetData, now: ZonedDateTime): Filled {
        val noPlace = features.usesLocation && data.location == JsonNull
        val noCalendar = features.usesCalendar && data.events == JsonNull
        if (!noPlace && !noCalendar) return Filled(data, sample = false)
        val filled =
            WidgetData(
                location = if (noPlace) location() else data.location,
                weather = if (noPlace) weather(now) else data.weather,
                events = if (noCalendar) events(now) else data.events,
            )
        return Filled(filled, sample = true)
    }

    suspend fun smartHome(source: String, now: ZonedDateTime): HaDocument? {
        val data = DATA_PART.find(source)?.groups?.get(1) ?: return null
        if (data.value != builtInDataPart()) return null
        return HaDocument(source.replaceRange(data.range, smartHomeJson(now).toString()), homeAssistant = true)
    }

    private var builtInData: String? = null

    private suspend fun builtInDataPart(): String? = builtInData ?: withContext(Dispatchers.IO) {
        val source = context.assets.open(BuiltInTemplate.HOME.assetPath).bufferedReader().use { it.readText() }
        DATA_PART.find(source)?.groupValues?.get(1).also { builtInData = it }
    }

    private fun location(): JsonObject = buildJsonObject {
        put("name", context.getString(R.string.sample_place))
        put("latitude", LATITUDE)
        put("longitude", LONGITUDE)
    }

    private fun weather(now: ZonedDateTime): JsonObject {
        val hour = now.toLocalDateTime().truncatedTo(ChronoUnit.HOURS)
        val today = now.toLocalDate()
        val forecast =
            Forecast(
                place = Place(context.getString(R.string.sample_place), LATITUDE, LONGITUDE),
                // To the second, every thumbnail would miss the preview cache.
                fetchedAt = now.truncatedTo(ChronoUnit.MINUTES).toInstant().toEpochMilli(),
                utcOffsetSeconds = now.offset.totalSeconds,
                current =
                    Forecast.Current(
                        temperature = temperatureAt(now.toLocalDateTime()),
                        apparentTemperature = temperatureAt(now.toLocalDateTime()) - 2,
                        humidity = 64,
                        windSpeed = 9.0,
                        precipitation = 0.0,
                        code = PARTLY_CLOUDY,
                        isDay = isDay(now.toLocalTime()),
                    ),
                hours =
                    RAIN_CHANCE.mapIndexed { index, rain ->
                        val time = hour.plusHours(index.toLong())
                        Forecast.Hour(
                            time = time.format(LOCAL),
                            temperature = temperatureAt(time),
                            code = if (rain >= RAINY) RAIN else PARTLY_CLOUDY,
                            precipitationProbability = rain,
                            isDay = isDay(time.toLocalTime()),
                        )
                    },
                days =
                    DAYS.mapIndexed { index, day ->
                        val date = today.plusDays(index.toLong())
                        Forecast.Day(
                            date = date.toString(),
                            code = day.code,
                            min = day.min,
                            max = day.max,
                            precipitationProbability = day.rain,
                            sunrise = date.atTime(SUNRISE).format(LOCAL),
                            sunset = date.atTime(SUNSET).format(LOCAL),
                        )
                    },
            )
        return OpenMeteo.widgetJson(forecast, now.toInstant()) { condition, isDay ->
            context.getString(if (isDay) condition.dayLabel else condition.nightLabel)
        }
    }

    private fun events(now: ZonedDateTime): JsonArray {
        val today = now.toLocalDate()
        // Next up starts in 20 to 35 minutes, at a quarter hour.
        val next = now.truncatedTo(ChronoUnit.HOURS).plusMinutes((now.minute + 20) / 15 * 15 + 15L)
        val calendar = context.getString(R.string.sample_calendar)
        return buildJsonArray {
            allDay(1, R.string.sample_event_birthday, today, calendar)
            event(2, R.string.sample_event_coffee, next, 45, calendar, R.string.sample_event_coffee_place)
            event(3, R.string.sample_event_yoga, next.plusHours(3), 60, calendar)
            event(4, R.string.sample_event_meeting, today.plusDays(1).atTime(9, 0).atZone(now.zone), 60, calendar)
            event(5, R.string.sample_event_dinner, today.plusDays(2).atTime(19, 30).atZone(now.zone), 120, calendar)
            event(6, R.string.sample_event_dentist, today.plusDays(4).atTime(10, 0).atZone(now.zone), 45, calendar)
        }
    }

    private fun JsonArrayBuilder.allDay(id: Long, @StringRes title: Int, date: LocalDate, calendar: String) =
        addJsonObject {
            put("id", id)
            put("title", context.getString(title))
            put("start", date.toString())
            put("end", date.plusDays(1).toString())
            put("allDay", true)
            put("color", BIRTHDAY_COLOR)
            put("location", null as String?)
            put("calendar", calendar)
        }

    private fun JsonArrayBuilder.event(
        id: Long,
        @StringRes title: Int,
        start: ZonedDateTime,
        minutes: Long,
        calendar: String,
        @StringRes location: Int? = null,
    ) = addJsonObject {
        put("id", id)
        put("title", context.getString(title))
        put("start", iso(start))
        put("end", iso(start.plusMinutes(minutes)))
        put("allDay", false)
        put("color", EVENT_COLOR)
        put("location", location?.let(context::getString))
        put("calendar", calendar)
    }

    private fun smartHomeJson(now: ZonedDateTime): JsonObject = buildJsonObject {
        put("time", iso(now))
        putJsonArray("rooms") {
            ROOMS.forEach { room ->
                addJsonObject {
                    put("id", room.id)
                    put("name", context.getString(room.name))
                }
            }
        }
        putJsonArray("assigned") {}
        putJsonArray("lights") {
            ROOMS.forEach { room ->
                addJsonObject {
                    put("id", "light.${room.id}")
                    put("state", if (room.on) "on" else "off")
                    put("area", room.id)
                    put("group", false)
                }
            }
        }
        putJsonArray("temperatures") { ROOMS.forEach { add(reading(it.temperature, it.id, "°C")) } }
        putJsonArray("humidities") { ROOMS.forEach { add(reading(it.humidity, it.id, "%")) } }
        putJsonArray("power") {}
        putJsonArray("climates") {}
        put("outdoor", temperatureAt(now.toLocalDateTime()))
        put("outdoorHumidity", OUTDOOR_HUMIDITY)
        putJsonArray("contacts") {
            ROOMS.forEach { room ->
                addJsonObject {
                    put("name", context.getString(room.name))
                    put("open", false)
                    put("area", context.getString(room.name))
                    put("kind", "window")
                }
            }
        }
        putJsonArray("media") {
            addJsonObject {
                put("id", "media_player.living_room")
                put("name", context.getString(R.string.sample_room_living))
                put("state", "playing")
                put("title", context.getString(R.string.sample_music))
                put("area", context.getString(R.string.sample_room_living))
            }
        }
        putJsonArray("people") { add("home") }
        put("restore", false)
        putJsonArray("alerts") { add(JsonNull) }
    }

    private fun reading(state: String, area: String, unit: String): JsonObject = buildJsonObject {
        put("state", state)
        put("area", area)
        put("unit", unit)
    }

    private class Room(
        val id: String,
        @param:StringRes val name: Int,
        val temperature: String,
        val humidity: String,
        val on: Boolean,
    )

    private class Day(val code: Int, val min: Double, val max: Double, val rain: Int)

    private companion object {
        val DATA_PART = Regex("""<template id="ha">([\s\S]*?)</template>""")

        val LOCAL: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm")
        const val LATITUDE = 50.11
        const val LONGITUDE = 8.68

        // WMO weather codes.
        const val CLEAR = 0
        const val MAINLY_CLEAR = 1
        const val PARTLY_CLOUDY = 2
        const val OVERCAST = 3
        const val RAIN = 61
        const val SHOWERS = 80

        val SUNRISE: LocalTime = LocalTime.of(7, 30)
        val SUNSET: LocalTime = LocalTime.of(17, 30)

        const val RAINY = 50
        val RAIN_CHANCE = listOf(0, 0, 5, 20, 55, 70, 60, 25, 10, 5, 0, 0, 0, 0, 0, 0, 0, 0, 5, 10, 10, 5, 0, 0)

        val DAYS =
            listOf(
                Day(SHOWERS, 7.0, 15.0, 70),
                Day(OVERCAST, 8.0, 13.0, 20),
                Day(PARTLY_CLOUDY, 6.0, 12.0, 10),
                Day(CLEAR, 4.0, 14.0, 0),
                Day(MAINLY_CLEAR, 6.0, 16.0, 0),
                Day(RAIN, 9.0, 13.0, 80),
                Day(PARTLY_CLOUDY, 7.0, 14.0, 20),
            )

        val ROOMS =
            listOf(
                Room("living_room", R.string.sample_room_living, "21.5", "48", on = true),
                Room("kitchen", R.string.sample_room_kitchen, "20.5", "55", on = false),
                Room("bedroom", R.string.sample_room_bedroom, "18.5", "51", on = false),
                Room("office", R.string.sample_room_office, "21", "46", on = true),
            )

        const val OUTDOOR_HUMIDITY = 72

        const val BIRTHDAY_COLOR = "#e67c73"
        const val EVENT_COLOR = "#039be5"

        fun isDay(time: LocalTime): Boolean = !time.isBefore(SUNRISE) && time.isBefore(SUNSET)

        fun temperatureAt(time: LocalDateTime): Double {
            val hours = time.hour + time.minute / 60.0
            val celsius = 10 + 5 * sin((hours - 9) / 24 * 2 * PI)
            return (celsius * 2).roundToInt() / 2.0
        }

        fun iso(time: ZonedDateTime): String =
            DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(time.toOffsetDateTime().truncatedTo(ChronoUnit.SECONDS))
    }
}
