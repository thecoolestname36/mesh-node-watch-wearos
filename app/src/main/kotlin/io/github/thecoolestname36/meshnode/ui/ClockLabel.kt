// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.wear.compose.foundation.CurvedLayout
import androidx.wear.compose.foundation.CurvedModifier
import androidx.wear.compose.foundation.angularSizeDp
import androidx.wear.compose.foundation.background
import androidx.wear.compose.foundation.curvedBox
import androidx.wear.compose.foundation.curvedComposable
import androidx.wear.compose.foundation.curvedRow
import androidx.wear.compose.foundation.padding
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TimeTextDefaults
import androidx.wear.compose.material3.curvedText
import io.github.thecoolestname36.meshnode.R
import io.github.thecoolestname36.meshnode.time.Count
import kotlinx.coroutines.delay

/** One of the labels along the upper edge. */
private class Label(val text: String, @param:DrawableRes val icon: Int? = null, val ink: Color = Look.Text, val ground: Color = Look.Black) {
    /** Takes the same room, and shows nothing. */
    fun ghost() = Label(text, icon, Color.Transparent, Color.Transparent)
}

/**
 * The time of day, always in the middle. A stopwatch is to its left and a timer to its right, each in a label of its own. All open
 * the same menu.
 */
@Composable
fun ClockLabel(stopwatch: Count?, timer: Count?, onClick: () -> Unit) {
    val time = TimeTextDefaults.rememberTimeSource(TimeTextDefaults.timeFormat()).currentTime()
    val clock = Label(time)
    val left = stopwatch?.let { Label(textOf(it).value, R.drawable.ic_stopwatch, if (it.since == null) Look.Colours.outline else Look.Text) }
    val right = timer?.let { labelOf(it) }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        // Each line is the same on both sides of its middle, whatever the labels say, so there the clock stays.
        Line(if (left == null) listOf(clock) else listOf(left, clock, left.ghost()))
        if (right != null) Line(listOf(right.ghost(), clock.ghost(), right))
        val isAlone = left == null && right == null
        Box(
            // As far as the labels reach.
            Modifier.size(width = if (isAlone) 80.dp else 210.dp, height = if (isAlone) 30.dp else 54.dp)
                .clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onClick)
                .clearAndSetSemantics {
                    contentDescription = listOfNotNull(
                        "Clock, $time",
                        stopwatch?.let { "stopwatch" },
                        timer?.let { if (it.isDone(System.currentTimeMillis())) "time is up" else "timer" },
                    ).joinToString()
                },
        )
    }
}

/** A timer that is done flashes, until the user does something about it. */
@Composable
private fun labelOf(timer: Count): Label {
    val text by textOf(timer)
    val isDone = timer.isDone(System.currentTimeMillis()) // asked again with each new text
    val isLit by flashes(isDone)
    return when {
        isLit -> Label(text, R.drawable.ic_timer, Look.Ground, Look.Connecting)
        isDone -> Label(text, R.drawable.ic_timer, Look.Connecting)
        else -> Label(text, R.drawable.ic_timer, if (timer.since == null) Look.Colours.outline else Look.Text)
    }
}

@Composable
private fun Line(labels: List<Label>) = if (LocalConfiguration.current.isScreenRound) Curved(labels) else Straight(labels)

@Composable
private fun Curved(labels: List<Label>) {
    val style = TimeTextDefaults.timeTextStyle()
    CurvedLayout(Modifier.fillMaxSize()) {
        labels.forEachIndexed { place, label ->
            if (place > 0) curvedBox(CurvedModifier.angularSizeDp(24.dp)) { } // the round ends are not counted, and need most of it
            curvedRow(
                CurvedModifier.padding(outer = 2.dp, inner = 0.dp, before = 0.dp, after = 0.dp).background(label.ground, StrokeCap.Round)
                    .padding(radial = 0.5.dp, angular = 0.dp),
            ) {
                if (label.icon != null) curvedComposable { Icon(painterResource(label.icon), null, Modifier.padding(end = 2.dp).size(13.dp), label.ink) }
                curvedText(label.text, color = label.ink, style = style)
            }
        }
    }
}

/** For a screen that is not round, like that of a phone. */
@Composable
private fun Straight(labels: List<Label>) = Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    labels.forEach { label ->
        Row(
            Modifier.background(label.ground, CircleShape).padding(horizontal = 8.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (label.icon != null) Icon(painterResource(label.icon), null, Modifier.size(13.dp), label.ink)
            Text(label.text, color = label.ink, style = MaterialTheme.typography.labelMedium)
        }
    }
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
