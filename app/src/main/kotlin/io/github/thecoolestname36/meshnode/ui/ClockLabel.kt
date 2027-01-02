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

private val LABEL_HEIGHT = 20.dp

private val GAP = 3.dp

/** How far the icons beside the clock hang below it, or the round edge would cut them. */
private val ROUND_EDGE = 6.dp

/** Where the rows of a menu begin while there are icons beside the clock. */
internal val BELOW_ICONS = GAP + ROUND_EDGE + LABEL_HEIGHT + GAP

/**
 * The time of day, as a button like the one for the menu, with a stopwatch and a timer. Below it they show their times, side by side, or
 * one of them in the middle. Where rows scroll behind it there is no room for that: then each is only an icon beside the clock, the
 * stopwatch left and the timer right. All open the same menu.
 */
@Composable
fun ClockLabel(stopwatch: Count?, timer: Count?, isCompact: Boolean, onClick: () -> Unit) {
    val time = TimeTextDefaults.rememberTimeSource(TimeTextDefaults.timeFormat()).currentTime()
    val isAlone = stopwatch == null && timer == null
    val isTimeUp by isTimeUp(timer)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            // Larger than it looks, because fingers are.
            Modifier.defaultMinSize(minWidth = 84.dp, minHeight = if (isAlone || isCompact) 32.dp else 54.dp)
                .clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onClick)
                .clearAndSetSemantics {
                    contentDescription = listOfNotNull(
                        "Clock, $time",
                        stopwatch?.let { "stopwatch" },
                        timer?.let { if (isTimeUp) "time is up" else "timer" },
                    ).joinToString()
                }
                .padding(top = GAP),
            verticalArrangement = Arrangement.spacedBy(GAP),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val stopwatchLabel = @Composable {
                stopwatch?.let { Label(if (isCompact) null else textOf(it).value, R.drawable.ic_stopwatch, inkOf(it)) }
            }
            val timerLabel = @Composable { timer?.let { TimerLabel(it, isTimeUp, isCompact) } }
            if (isCompact && !isAlone) {
                // Both places are kept, also for one alone, or the clock would not be in the middle.
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.padding(top = ROUND_EDGE).size(LABEL_HEIGHT)) { stopwatchLabel() }
                    Label(time)
                    Box(Modifier.padding(top = ROUND_EDGE).size(LABEL_HEIGHT)) { timerLabel() }
                }
            } else {
                Label(time)
                if (!isAlone) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        stopwatchLabel()
                        timerLabel()
                    }
                }
            }
        }
    }
}

/** A timer that is done flashes, until the user does something about it. */
@Composable
private fun TimerLabel(timer: Count, isDone: Boolean, isCompact: Boolean) {
    val isLit by flashes(isDone)
    val text = if (isCompact) null else textOf(timer).value
    when {
        isLit -> Label(text, R.drawable.ic_timer, Look.Ground, ground = Look.Connecting, edge = Look.Connecting)
        isDone -> Label(text, R.drawable.ic_timer, Look.Connecting, edge = Look.Connecting)
        else -> Label(text, R.drawable.ic_timer, inkOf(timer))
    }
}

private fun inkOf(count: Count) = if (count.since == null) Look.Colours.outline else Look.Text

@Composable
private fun Label(
    /** Null for the icon alone. */
    text: String?,
    @DrawableRes icon: Int? = null,
    ink: Color = Look.Text,
    ground: Color = Look.Black,
    edge: Color = Look.Node,
) = Row(
    Modifier.height(LABEL_HEIGHT).background(ground, CircleShape).border(1.5.dp, edge, CircleShape)
        .padding(horizontal = if (text == null) 4.dp else 8.dp),
    horizontalArrangement = Arrangement.spacedBy(3.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    if (icon != null) Icon(painterResource(icon), null, Modifier.size(12.dp), ink)
    if (text != null) SteadyText(text, ink, MaterialTheme.typography.labelMedium)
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

/** Whether the time of [timer] is up. Unlike [textOf] it does not wake the app every second. */
@Composable
private fun isTimeUp(timer: Count?): State<Boolean> {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    return produceState(timer?.isDone(System.currentTimeMillis()) == true, timer, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val now = System.currentTimeMillis()
                value = timer?.isDone(now) == true
                // Not all of it at once: a delay stands still while the processor of a dimmed watch sleeps, and would end too late.
                delay(timer?.untilDone(now)?.coerceAtMost(5_000) ?: break)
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
