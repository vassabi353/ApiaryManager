package com.example.apiarymanager.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.example.apiarymanager.data.Weather

@Composable
internal fun WeatherPanel(weather: Weather?, request: () -> Unit) {
    Panel {
        Heading("Погода на пасеке")
        when (weather) {
            null -> Text("При запросе прогноза местоположение пасеки передаётся Open-Meteo.",
                style = MaterialTheme.typography.bodySmall)
            Weather.Loading -> {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text("Загружаем прогноз…")
            }
            is Weather.Error -> Text(weather.message, color = MaterialTheme.colorScheme.error)
            is Weather.Forecast -> {
                Text(weather.place)
                weather.days.forEach { day ->
                    HorizontalDivider()
                    Heading(formatDate(day.date.toEpochDay()))
                    Text("От ${day.low} до ${day.high} °C")
                    day.rain?.let { Text("Вероятность осадков · $it %") }
                    day.wind?.let { Text("Ветер до $it м/с") }
                }
                Text("Данные Open-Meteo", style = MaterialTheme.typography.bodySmall)
            }
        }
        if (weather != Weather.Loading) {
            OutlinedButton(onClick = request) {
                Text(when (weather) {
                    null -> "Прогноз на 3 дня"
                    is Weather.Error -> "Повторить"
                    else -> "Обновить прогноз"
                })
            }
        }
    }
}
