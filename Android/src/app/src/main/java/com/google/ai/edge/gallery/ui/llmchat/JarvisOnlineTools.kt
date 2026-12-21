package com.google.ai.edge.gallery.ui.llmchat

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.ZonedDateTime

object JarvisOnlineTools {

    private fun getJson(address: String): JSONObject {
        val connection =
            URL(address).openConnection() as HttpURLConnection

        connection.connectTimeout = 8000
        connection.readTimeout = 8000
        connection.requestMethod = "GET"

        try {
            if (connection.responseCode != 200) {
                error("Weather service unavailable")
            }

            return JSONObject(
                connection.inputStream.bufferedReader().use {
                    it.readText()
                }
            )
        } finally {
            connection.disconnect()
        }
    }

    suspend fun getContext(question: String): String =
        withContext(Dispatchers.IO) {

            val dateTime = ZonedDateTime.now()

            var context = "Device date and time: $dateTime"

            val weatherRequest = Regex(
                """(?i)^\s*(?:weather\b|(?:what|how|tell me|check|show me|give me).*\bweather\b)"""
            )

            if (!weatherRequest.containsMatchIn(question)) {
                return@withContext context
            }

            val locationMatch = Regex(
                """(?i)\b(?:in|for|at)\s+(.+)$"""
            ).find(question)

            val directMatch = Regex(
                """(?i)^\s*weather\s+(.+)$"""
            ).find(question)

            val city = (locationMatch?.groupValues?.get(1)
                ?: directMatch?.groupValues?.get(1)
                ?: "")
                .replace(
                    Regex("""(?i)\b(today|tomorrow|please|right now)\b"""),
                    ""
                )
                .trim(' ', '?', '.', '!')

            if (city.isBlank()) {
                return@withContext context +
                    "\nAsk the user which city they want weather for."
            }

            try {
                val encodedCity = URLEncoder.encode(city, "UTF-8")

                val location = getJson(
                    "https://geocoding-api.open-meteo.com/v1/search" +
                    "?name=$encodedCity&count=1&language=en&format=json"
                ).optJSONArray("results")

                if (location == null || location.length() == 0) {
                    return@withContext context +
                        "\nLocation not found. Ask for a clearer city name."
                }

                val place = location.getJSONObject(0)
                val latitude = place.getDouble("latitude")
                val longitude = place.getDouble("longitude")

                val weather = getJson(
                    "https://api.open-meteo.com/v1/forecast" +
                    "?latitude=$latitude&longitude=$longitude" +
                    "&current=temperature_2m,apparent_temperature," +
                    "relative_humidity_2m,wind_speed_10m,weather_code" +
                    "&daily=temperature_2m_max,temperature_2m_min," +
                    "precipitation_probability_max,weather_code" +
                    "&forecast_days=2&timezone=auto"
                )

                context += """

                    Live weather from Open-Meteo.
                    Location: ${place.optString("name")},
                    ${place.optString("admin1")},
                    ${place.optString("country")}

                    Current conditions: ${weather.getJSONObject("current")}
                    Daily forecast: ${weather.getJSONObject("daily")}
                    Current units: ${weather.optJSONObject("current_units")}
                    Daily units: ${weather.optJSONObject("daily_units")}

                    Answer using the retrieved data.
                    Do not invent missing weather information.
                """.trimIndent()

            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                context +=
                    "\nWeather lookup failed. Explain that live weather is unavailable."
            }

            return@withContext context
        }
}
