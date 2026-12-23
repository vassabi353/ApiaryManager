package com.example.apiarymanager.data

import com.example.apiarymanager.R
import androidx.annotation.StringRes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate
import javax.net.ssl.HttpsURLConnection
import kotlin.math.roundToInt

internal data class DailyWeather(
    val date: LocalDate, val low: Int, val high: Int, val rain: Int?, val wind: Int?,
)

internal sealed interface Weather {
    data object Loading : Weather
    data class Forecast(val place: String, val days: List<DailyWeather>) : Weather
    data class Error(@get:StringRes val messageRes: Int) : Weather
}

/** Запрашивает только указанное пользователем место, без доступа к GPS устройства. */
internal class WeatherRepository(private val request: (String) -> JSONObject = ::getJson) {
    suspend fun forecast(location: String): Weather = try {
        load(location)
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        Weather.Error(R.string.weather_offline)
    }

    private suspend fun load(location: String): Weather = withContext(Dispatchers.IO) {
        if (!validLocation(location)) return@withContext Weather.Error(R.string.weather_coordinates)
        val coords = coordinates(location)
        val place: String
        val latitude: Double
        val longitude: Double
        if (coords != null) {
            place = location
            latitude = coords.first
            longitude = coords.second
        } else {
            val name = URLEncoder.encode(location.trim(), "UTF-8")
            val result = request("https://geocoding-api.open-meteo.com/v1/search?name=$name&count=1&language=ru")
                .optJSONArray("results")?.optJSONObject(0)
                ?: return@withContext Weather.Error(R.string.weather_missing)
            latitude = result.getDouble("latitude")
            longitude = result.getDouble("longitude")
            place = listOf("name", "admin1", "country").map { result.optString(it) }
                .filter { it.isNotBlank() }.distinct().joinToString(", ")
        }
        val daily = request(
            "https://api.open-meteo.com/v1/forecast?latitude=$latitude&longitude=$longitude" +
                "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max,wind_speed_10m_max" +
                "&timezone=auto&wind_speed_unit=ms&forecast_days=3"
        ).getJSONObject("daily")
        val dates = daily.getJSONArray("time")
        if (dates.length() == 0) throw IOException("Empty forecast")
        val days = List(dates.length()) { index ->
            DailyWeather(
                LocalDate.parse(dates.getString(index)),
                daily.getJSONArray("temperature_2m_min").getDouble(index).roundToInt(),
                daily.getJSONArray("temperature_2m_max").getDouble(index).roundToInt(),
                daily.optJSONArray("precipitation_probability_max")?.optDouble(index)?.takeIf { it.isFinite() }?.roundToInt(),
                daily.optJSONArray("wind_speed_10m_max")?.optDouble(index)?.takeIf { it.isFinite() }?.roundToInt(),
            )
        }
        Weather.Forecast(place, days)
    }
}

private fun getJson(url: String): JSONObject {
    val connection = URL(url).openConnection() as HttpsURLConnection
    return try {
        connection.connectTimeout = 8000
        connection.readTimeout = 10000
        connection.instanceFollowRedirects = false
        if (connection.responseCode != 200) throw IOException("HTTP ${connection.responseCode}")
        connection.inputStream.bufferedReader().use { JSONObject(it.readText()) }
    } finally {
        connection.disconnect()
    }
}
