// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Dialog
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.OutlinedIconButton
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TextButton
import androidx.wear.compose.material3.TextButtonDefaults
import androidx.wear.compose.material3.TimePicker
import androidx.wear.compose.material3.TimePickerType
import io.github.thecoolestname36.meshnode.R
import io.github.thecoolestname36.meshnode.time.Count
import java.time.LocalTime

/** What opens from the clock: a stopwatch and a timer, to start, pause, reset and remove. */
@Composable
fun ClockMenu(stopwatch: Count?, timer: Count?, onStopwatch: (Count?) -> Unit, onTimer: (Count?) -> Unit, onClose: () -> Unit) {
    var isChoosing by remember { mutableStateOf(false) }
    var isOther by remember { mutableStateOf(false) }
    val start = { minutes: Long, seconds: Long ->
        onTimer(Count(since = System.currentTimeMillis(), length = (minutes * 60 + seconds) * 1000))
        onClose()
    }
    Overlay(rememberScrollState(), hasIcons = stopwatch != null || timer != null, onClose) {
        if (isChoosing) {
            MINUTES.chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)) {
                    row.forEach { minutes ->
                        TextButton(
                            onClick = { start(minutes, 0) },
                            modifier = Modifier.size(width = 56.dp, height = 48.dp),
                            colors = TextButtonDefaults.filledTonalTextButtonColors(),
                            border = Look.Outline,
                        ) { Text("$minutes m", style = MaterialTheme.typography.labelMedium) }
                    }
                }
            }
            MenuRow("Other", R.drawable.ic_timer) { isOther = true }
        } else {
            if (stopwatch == null) {
                MenuRow("Stopwatch", R.drawable.ic_stopwatch) {
                    onStopwatch(Count(since = System.currentTimeMillis()))
                    onClose()
                }
            } else {
                Controls(stopwatch, R.drawable.ic_stopwatch, "stopwatch", onStopwatch)
            }
            if (timer == null) {
                MenuRow("Timer", R.drawable.ic_timer) { isChoosing = true }
            } else {
                Controls(timer, R.drawable.ic_timer, "timer", onTimer)
            }
        }
    }
    Dialog(visible = isOther, onDismissRequest = { isOther = false }) {
        TimePicker(
            initialTime = LocalTime.of(0, 10),
            timePickerType = TimePickerType.HoursMinutesSeconds24H,
            onTimePicked = { time ->
                isOther = false
                if (time.toSecondOfDay() > 0) start(time.hour * 60L + time.minute, time.second.toLong())
            },
        )
    }
}

@Composable
private fun MenuRow(text: String, @DrawableRes icon: Int, onClick: () -> Unit) = Button(
    onClick,
    Modifier.fillMaxWidth(),
    colors = ButtonDefaults.buttonColors(containerColor = Look.Black, contentColor = Look.Text),
    border = Look.Outline,
    icon = { Icon(painterResource(icon), null, Modifier.size(20.dp), Look.Text) },
) { Text(text) }

/** One that is there, with all that can be done about it in reach of one press. */
@Composable
private fun Controls(count: Count, @DrawableRes icon: Int, name: String, onChange: (Count?) -> Unit) {
    val text by textOf(count)
    val isDone = count.isDone(System.currentTimeMillis()) // asked again with each new text
    val shape = RoundedCornerShape(26.dp)
    Column(
        Modifier.fillMaxWidth().background(Look.Black, shape).border(Look.Outline, shape).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val ink = if (isDone) Look.Connecting else Look.Text
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(icon), null, Modifier.size(18.dp), ink)
            val style = MaterialTheme.typography.titleLarge
            if (isDone) Text("Time is up", color = ink, style = style) else SteadyText(text, ink, style)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (!isDone) {
                val isPaused = count.since == null
                Action(if (isPaused) R.drawable.ic_play_arrow else R.drawable.ic_pause, if (isPaused) "Go on, $name" else "Pause $name") {
                    onChange(count.toggled(System.currentTimeMillis()))
                }
            }
            Action(R.drawable.ic_restart_alt, "Reset $name") { onChange(count.restarted(System.currentTimeMillis())) }
            Action(R.drawable.ic_close, "Remove $name") { onChange(null) }
        }
    }
}

@Composable
private fun Action(@DrawableRes icon: Int, says: String, onClick: () -> Unit) =
    OutlinedIconButton(onClick, Modifier.size(48.dp), border = null) { Icon(painterResource(icon), says, Modifier.size(24.dp), Look.Node) }

private val MINUTES = listOf(1L, 3, 5, 10, 15, 20, 30, 45, 60)
