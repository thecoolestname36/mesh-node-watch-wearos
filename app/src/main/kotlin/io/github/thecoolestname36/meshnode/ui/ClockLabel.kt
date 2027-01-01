// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TimeTextDefaults
import io.github.thecoolestname36.meshnode.R
import io.github.thecoolestname36.meshnode.time.Count
import kotlinx.coroutines.delay

/** How much further down a page begins while a stopwatch or a timer shows below the clock. */
internal val LocalBelowClock = compositionLocalOf { 0.dp }

/** The height of a label, and the room to the next. */
internal val LABEL_ROW = 23.dp

/**
 * The time of day, as a button like the one for the menu. Below it are a stopwatch and a timer, side by side, or one of them in the
 * middle. All open the same menu.
 */
@Composable
fun ClockLabel(stopwatch: Count?, timer: Count?, onClick: () -> Unit) {
    val time = TimeTextDefaults.rememberTimeSource(TimeTextDefaults.timeFormat()).currentTime()
    val isAlone = stopwatch == null && timer == null
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            // Larger than it looks, because fingers are.
            Modifier.defaultMinSize(minWidth = 84.dp, minHeight = if (isAlone) 32.dp else 54.dp)
                .clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onClick)
                .clearAndSetSemantics {
                    contentDescription = listOfNotNull(
                        "Clock, $time",
                        stopwatch?.let { "stopwatch" },
                        timer?.let { if (it.isDone(System.currentTimeMillis())) "time is up" else "timer" },
                    ).joinToString()
                }
                .padding(top = 3.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Label(time)
            if (!isAlone) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    stopwatch?.let { Label(textOf(it).value, R.drawable.ic_stopwatch, inkOf(it)) }
                    timer?.let { TimerLabel(it) }
                }
            }
        }
    }
}

/** A timer that is done flashes, until the user does something about it. */
@Composable
private fun TimerLabel(timer: Count) {
    val text by textOf(timer)
    val isDone = timer.isDone(System.currentTimeMillis()) // asked again with each new text
    val isLit by flashes(isDone)
    when {
        isLit -> Label(text, R.drawable.ic_timer, Look.Ground, ground = Look.Connecting, edge = Look.Connecting)
        isDone -> Label(text, R.drawable.ic_timer, Look.Connecting, edge = Look.Connecting)
        else -> Label(text, R.drawable.ic_timer, inkOf(timer))
    }
}

private fun inkOf(count: Count) = if (count.since == null) Look.Colours.outline else Look.Text

@Composable
private fun Label(
    text: String,
    @DrawableRes icon: Int? = null,
    ink: Color = Look.Text,
    ground: Color = Look.Black,
    edge: Color = Look.Node,
) = Row(
    Modifier.height(LABEL_ROW - 3.dp).background(ground, CircleShape).border(1.5.dp, edge, CircleShape).padding(horizontal = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(3.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    if (icon != null) Icon(painterResource(icon), null, Modifier.size(12.dp), ink)
    SteadyText(text, ink, MaterialTheme.typography.labelMedium)
}

/** A time whose width does not change with its digits, only with how many there are. */
@Composable
internal fun SteadyText(text: String, colour: Color, style: TextStyle) {
    val even = style.copy(fontFeatureSettings = "tnum") // digits of the same width, where the font has them
    val measurer = rememberTextMeasurer()
    // All digits at once: to try the whole text with each of them took a tenth of the time until the app showed anything.
    val widest = remember(even, measurer) {
        val digits = measurer.measure("0123456789", even)
        ('0'..'9').maxBy { digits.getBoundingBox(it - '0').width }
    }
    val pattern = text.map { if (it.isDigit()) widest else it }.joinToString("")
    val width = remember(pattern, even, measurer) { measurer.measure(pattern, even).size.width }
    // From the left, so that only what changes can move.
    Text(text, Modifier.width(with(LocalDensity.current) { width.toDp() }), color = colour, maxLines = 1, softWrap = false, style = even)
}

/** What [count] shows at the moment. It wakes the app only when that changes, and not while nobody can see it. */
@Composable
internal fun textOf(count: Count): State<String> {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    return produceState(count.text(System.currentTimeMillis()), count, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val now = System.currentTimeMillis()
                value = count.text(now)
                delay(count.untilNext(now) ?: break)
            }
        }
    }
}

@Composable
private fun flashes(isOn: Boolean): State<Boolean> {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    return produceState(isOn, isOn, lifecycle) {
        value = isOn
        if (isOn) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    delay(600)
                    value = !value
                }
            }
        }
    }
}
