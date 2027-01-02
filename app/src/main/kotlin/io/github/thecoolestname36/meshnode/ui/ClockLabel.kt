// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.graphics.StrokeCap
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
import androidx.wear.compose.foundation.CurvedAlignment
import androidx.wear.compose.foundation.CurvedLayout
import androidx.wear.compose.foundation.CurvedModifier
import androidx.wear.compose.foundation.CurvedScope
import androidx.wear.compose.foundation.CurvedTextStyle
import androidx.wear.compose.foundation.background
import androidx.wear.compose.foundation.basicCurvedText
import androidx.wear.compose.foundation.curvedComposable
import androidx.wear.compose.foundation.curvedRow
import androidx.wear.compose.foundation.padding
import androidx.wear.compose.foundation.radialSize
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TimeTextDefaults
import io.github.thecoolestname36.meshnode.R
import io.github.thecoolestname36.meshnode.time.Count
import kotlinx.coroutines.delay

/** How thick the outlines along the round edge are. Any thicker, and they would reach the rows of a menu. */
private val THICKNESS = 17.dp

private val OUTLINE = 1.5.dp

private val EDGE = 1.dp

private val ICON = 12.dp

private val SPACE = 3.dp

/** Between an outline and the next one. */
private val GAP = 3.dp

/**
 * The time of day along the round edge, as a button like the one for the menu, with a stopwatch on its left and a timer on its right. Each
 * has an outline of its own: a circle with its icon, which is longer where it holds the time as well. Where rows scroll behind, it stays a
 * circle. All open the same menu.
 */
@Composable
fun ClockLabel(stopwatch: Count?, timer: Count?, isCompact: Boolean, onClick: () -> Unit) {
    val time = TimeTextDefaults.rememberTimeSource(TimeTextDefaults.timeFormat()).currentTime()
    val isShort = isCompact || (stopwatch == null && timer == null)
    val isTimeUp by isTimeUp(timer)
    val isLit by flashes(isTimeUp)
    val stopwatchSide = stopwatch?.let { Side(R.drawable.ic_stopwatch, if (isCompact) null else textOf(it).value, inkOf(it)) }
    // A timer that is done flashes, until the user does something about it.
    val timerSide = timer?.let {
        val text = if (isCompact) null else textOf(it).value
        when {
            isLit -> Side(R.drawable.ic_timer, text, Look.Ground, ground = Look.Connecting, edge = Look.Connecting)
            isTimeUp -> Side(R.drawable.ic_timer, text, Look.Connecting, edge = Look.Connecting)
            else -> Side(R.drawable.ic_timer, text, inkOf(it))
        }
    }
    val style = MaterialTheme.typography.labelMedium
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        CurvedLayout(Modifier.fillMaxSize().padding(EDGE).clearAndSetSemantics {}) {
            // The clock stays in the middle: each side is matched by an unseen copy of itself on the other.
            timerSide?.let { side(it.unseen(), style); gap() }
            stopwatchSide?.let { side(it, style); gap() }
            outline(Look.Node, Look.Black) {
                basicCurvedText(time, CurvedTextStyle(style.copy(color = Look.Text)))
            }
            timerSide?.let { gap(); side(it, style) }
            stopwatchSide?.let { gap(); side(it.unseen(), style) }
        }
        // Larger than it looks, because fingers are.
        Box(
            Modifier.size(width = if (isShort) 104.dp else 176.dp, height = if (isShort) 32.dp else 54.dp)
                .clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onClick)
                .clearAndSetSemantics {
                    contentDescription = listOfNotNull(
                        "Clock, $time",
                        stopwatch?.let { "stopwatch" },
                        timer?.let { if (isTimeUp) "time is up" else "timer" },
                    ).joinToString()
                },
        )
    }
}

/** What the outline of a stopwatch or a timer holds. [text] is null for the icon alone. */
private data class Side(
    @param:DrawableRes val icon: Int,
    val text: String?,
    val ink: Color,
    val ground: Color = Look.Black,
    val edge: Color = Look.Node,
) {
    fun unseen() = copy(ink = Color.Transparent, ground = Color.Transparent, edge = Color.Transparent)
}

private fun CurvedScope.side(side: Side, style: TextStyle) {
    val icon = @Composable { Icon(painterResource(side.icon), null, Modifier.size(ICON), side.ink) }
    if (side.text == null) {
        curvedComposable {
            Box(
                Modifier.size(THICKNESS).background(side.ground, CircleShape).border(OUTLINE, side.edge, CircleShape),
                contentAlignment = Alignment.Center,
            ) { icon() }
        }
    } else {
        outline(side.edge, side.ground) {
            curvedComposable(radialAlignment = CurvedAlignment.Radial.Center) { icon() }
            basicCurvedText(
                side.text, CurvedTextStyle(style.copy(color = side.ink)),
                CurvedModifier.padding(outer = 0.dp, inner = 0.dp, before = SPACE, after = 0.dp),
            )
        }
    }
}

/** A line along the round edge, with round ends, around what [content] puts there. */
private fun CurvedScope.outline(edge: Color, ground: Color, content: CurvedScope.() -> Unit) = curvedRow(
    // The round ends are drawn half the thickness beyond what is in the line, so that much is kept free for them.
    CurvedModifier.padding(radial = 0.dp, angular = THICKNESS / 2).background(edge, StrokeCap.Round)
        .padding(radial = OUTLINE, angular = 0.dp).background(ground, StrokeCap.Round).radialSize(THICKNESS - OUTLINE * 2),
    radialAlignment = CurvedAlignment.Radial.Center,
    contentBuilder = content,
)

private fun CurvedScope.gap() = curvedComposable { Spacer(Modifier.size(GAP)) }

private fun inkOf(count: Count) = if (count.since == null) Look.Colours.outline else Look.Text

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
