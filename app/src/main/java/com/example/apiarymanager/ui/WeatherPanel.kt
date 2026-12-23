package com.example.apiarymanager.ui

import com.example.apiarymanager.R
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.example.apiarymanager.data.Weather

@Composable
internal fun WeatherPanel(weather: Weather?, request: () -> Unit) {
    Panel {
        Heading(stringResource(R.string.weather))
        when (weather) {
            null -> Text(stringResource(R.string.weather_privacy),
                style = MaterialTheme.typography.bodySmall)
            Weather.Loading -> {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(stringResource(R.string.weather_loading))
            }
            is Weather.Error -> Text(stringResource(weather.messageRes), color = MaterialTheme.colorScheme.error)
            is Weather.Forecast -> {
                Text(weather.place)
                weather.days.forEach { day ->
                    HorizontalDivider()
                    Heading(LocalContext.current.formatDate(day.date.toEpochDay()))
                    Text(stringResource(R.string.temperature, day.low, day.high))
                    day.rain?.let { Text(stringResource(R.string.rain, it)) }
                    day.wind?.let { Text(stringResource(R.string.wind, it)) }
                }
                Text(stringResource(R.string.weather_source), style = MaterialTheme.typography.bodySmall)
            }
        }
        if (weather != Weather.Loading) {
            OutlinedButton(onClick = request) {
                Text(when (weather) {
                    null -> stringResource(R.string.forecast)
                    is Weather.Error -> stringResource(R.string.retry)
                    else -> stringResource(R.string.refresh_weather)
                })
            }
        }
    }
}
