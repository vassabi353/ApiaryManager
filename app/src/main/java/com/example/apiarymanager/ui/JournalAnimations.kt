package com.example.apiarymanager.ui

import com.example.apiarymanager.R
import androidx.compose.ui.res.stringResource
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.*

@Composable
internal fun Swarm(strength: Int, previous: Int) {
    val population = remember { Animatable(previous.toFloat()) }
    LaunchedEffect(strength) { population.animateTo(strength.toFloat(), tween(650)) }
    val flight = rememberInfiniteTransition(label = "swarm")
    val phase by flight.animateFloat(0f, 2f * PI.toFloat(),
        infiniteRepeatable(tween(3600, easing = LinearEasing)), label = "flight")
    val description = stringResource(R.string.swarm_count, strength)
    val colors = MaterialTheme.colorScheme
    Column {
        Row {
            Text(stringResource(R.string.strength), Modifier.weight(1f))
            Text(stringResource(R.string.strength_score, strength), color = colors.primary)
        }
        Canvas(Modifier.fillMaxWidth().height(40.dp).semantics {
            contentDescription = description
        }) {
            val step = size.width / 10
            val r = min(step / 4.5f, 7.dp.toPx())
            repeat(10) { i ->
                val x = step * (i + .5f)
                val y = center.y + if (i % 2 == 0) -r / 2 else r / 2
                val growth = (population.value - i).coerceIn(0f, 1f)
                if (growth < 1f) drawCircle(colors.outline.copy(alpha = .4f * (1f - growth)), r * .38f, Offset(x, y))
                if (growth <= 0f) return@repeat
                val t = phase + 2.4f * i
                translate(x + r * .34f * cos(t), y + r * .53f * sin(t * 2)) {
                    scale(growth * r, Offset.Zero) {
                        val wing = colors.tertiary.copy(alpha = .58f)
                        drawCircle(wing, .59f, Offset(-.48f, -.8f + .14f * sin(t * 9)))
                        drawCircle(wing, .53f, Offset(.37f, -.83f))
                        drawOval(colors.primary, Offset(-1.3f, -.7f), Size(2.4f, 1.52f))
                        repeat(2) { index ->
                            val stripe = -.59f + index * .72f
                            drawLine(colors.onPrimary, Offset(stripe, -.54f), Offset(stripe, .66f), .29f)
                        }
                        drawCircle(colors.onSurface, .6f, Offset(.92f, -.03f))
                        drawCircle(colors.surface, .14f, Offset(1.11f, -.15f))
                    }
                }
            }
        }
    }
}

@Composable
internal fun DayMarks(planned: Boolean, done: Boolean, modifier: Modifier) {
    var entered by remember { mutableStateOf(false) }
    if (!entered && !planned && !done) return
    LaunchedEffect(Unit) { entered = true }
    val dot by animateFloatAsState(if (planned && entered) 1f else 0f, tween(290), label = "planned")
    val tick by animateFloatAsState(if (done && entered) 1f else 0f, tween(290), label = "completed")
    val description = stringResource(when {
        planned && done -> R.string.day_mixed
        planned -> R.string.day_planned
        else -> R.string.day_done
    })
    val colors = MaterialTheme.colorScheme
    Canvas(modifier.size(24.dp, 9.dp).semantics {
        if (planned || done) contentDescription = description
    }) {
        val x = center.x
        val y = center.y
        drawCircle(colors.primary, y * .63f * dot, Offset(x - tick * y, y))
        if (tick > 0) {
            val origin = Offset(x + dot * y, y)
            scale(tick, origin) {
                val elbow = origin + Offset(-y * .22f, y * .57f)
                drawLine(colors.tertiary, origin - Offset(y, y * .12f), elbow, 2.dp.toPx(), StrokeCap.Round)
                drawLine(colors.tertiary, elbow, origin + Offset(y, -y * .65f), 2.dp.toPx(), StrokeCap.Round)
            }
        }
    }
}
