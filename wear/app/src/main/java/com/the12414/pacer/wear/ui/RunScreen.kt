package com.the12414.pacer.wear.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.IconButton
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.the12414.pacer.wear.model.StepColors
import com.the12414.pacer.wear.run.Phase
import com.the12414.pacer.wear.run.RunState
import com.the12414.pacer.wear.run.Workout

@Composable
fun RunScreen(ambient: Boolean, ambientTick: Int, onDone: () -> Unit) {
    val s by Workout.state.collectAsState()

    // One clock for everything: elapsedRealtime, the same timebase the cues use.
    var now by remember { mutableLongStateOf(Workout.now()) }
    LaunchedEffect(ambient, s.paused, s.phase, ambientTick) {
        now = Workout.now()
        if (!ambient && !s.paused && s.phase == Phase.RUNNING) {
            while (true) withFrameMillis { now = Workout.now() }
        }
    }

    when (s.phase) {
        Phase.IDLE -> LaunchedEffect(Unit) { onDone() }
        Phase.FINISHED -> FinishedView(s, onDone)
        Phase.RUNNING -> if (ambient) AmbientRun(s, now) else ActiveRun(s, now)
    }
}

@Composable
private fun ActiveRun(s: RunState, now: Long) {
    val live = Workout.live(s, now)
    val seg = live.segment ?: return
    val color = Color(StepColors.argb(seg.color))

    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(3.dp)) {
            val stroke = 7.dp.toPx()
            val inset = stroke / 2
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(color.copy(alpha = 0.22f), 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
            if (!seg.isManual) {
                drawArc(color, -90f, 360f * live.fraction, false, Offset(inset, inset), arcSize,
                    style = Stroke(stroke, cap = StrokeCap.Round))
            }
        }

        Column(
            Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 20.dp)
                .clickable(remember { MutableInteractionSource() }, null) { Workout.togglePause() },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            val round = if (seg.groupName != null && seg.totalRepeats > 1) "${seg.groupName} ${seg.repeat}/${seg.totalRepeats}" else " "
            Text(round, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            Text(
                seg.name, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = color,
                maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
            )
            if (seg.isManual) {
                Spacer(Modifier.height(4.dp))
                Button(onClick = { Workout.next() }, label = { Text("Done") })
            } else {
                // ceil(): the digit turns to "3" exactly when the "3" cue fires.
                val secs = (live.remainingMs + 999) / 1000
                Text(
                    formatClock(secs),
                    fontSize = 46.sp, fontWeight = FontWeight.Medium,
                    color = if (s.paused) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
            }
            if (s.paused) {
                FilledTonalButton(
                    onClick = { Workout.end() },
                    colors = ButtonDefaults.filledTonalButtonColors(contentColor = Forest.danger),
                    modifier = Modifier.height(32.dp),
                    label = { Text("End", fontSize = 13.sp) },
                )
            } else {
                val next = live.next
                Text(
                    if (next != null) "Next · ${next.name}" + (if (next.isManual) "" else " ${formatClock(next.duration.toLong())}") else "Last step",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                ControlButton(Glyph.BACK) { Workout.back() }
                ControlButton(if (s.paused) Glyph.PLAY else Glyph.PAUSE, primary = true) { Workout.togglePause() }
                ControlButton(Glyph.SKIP) { Workout.next() }
            }
        }
    }
}

@Composable
private fun AmbientRun(s: RunState, now: Long) {
    // Low-power: outline only, updated about once a minute and on every step change.
    val live = Workout.live(s, now)
    val seg = live.segment ?: return
    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(3.dp)) {
            val stroke = 2.dp.toPx()
            drawArc(Color.Gray, 0f, 360f, false, Offset(stroke / 2, stroke / 2),
                Size(size.width - stroke, size.height - stroke), style = Stroke(stroke))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(seg.name, fontSize = 20.sp, color = Color.White, maxLines = 1)
            val label = when {
                s.paused -> "Paused"
                seg.isManual -> "Tap to continue"
                else -> {
                    val min = (live.remainingMs + 59_999) / 60_000
                    if (min <= 1) "under a minute" else "about $min min left"
                }
            }
            Text(label, fontSize = 14.sp, color = Color.LightGray)
        }
    }
}

@Composable
private fun FinishedView(s: RunState, onDone: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Color.Black).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text("Pace complete", fontSize = 18.sp, color = Forest.accent, fontWeight = FontWeight.SemiBold)
        Text(s.pace?.name ?: "", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(formatClock(s.finishedSeconds), fontSize = 36.sp)
        Spacer(Modifier.height(6.dp))
        Button(onClick = onDone, label = { Text("Done") })
    }
}

private enum class Glyph { BACK, PLAY, PAUSE, SKIP }

@Composable
private fun ControlButton(glyph: Glyph, primary: Boolean = false, onClick: () -> Unit) {
    val colors = if (primary) IconButtonDefaults.filledIconButtonColors() else IconButtonDefaults.filledTonalIconButtonColors()
    val tint = if (primary) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    IconButton(onClick = onClick, colors = colors, modifier = Modifier.size(if (primary) 44.dp else 38.dp)) {
        Canvas(Modifier.size(16.dp)) { drawGlyph(glyph, tint) }
    }
}

private fun DrawScope.drawGlyph(g: Glyph, c: Color) {
    val w = size.width
    val h = size.height
    fun tri(x0: Float, x1: Float, pointRight: Boolean) {
        val p = Path()
        if (pointRight) { p.moveTo(x0, 0f); p.lineTo(x1, h / 2); p.lineTo(x0, h) }
        else { p.moveTo(x1, 0f); p.lineTo(x0, h / 2); p.lineTo(x1, h) }
        p.close(); drawPath(p, c)
    }
    when (g) {
        Glyph.PLAY -> tri(w * 0.15f, w * 0.95f, true)
        Glyph.PAUSE -> {
            drawRect(c, Offset(w * 0.15f, 0f), Size(w * 0.25f, h))
            drawRect(c, Offset(w * 0.60f, 0f), Size(w * 0.25f, h))
        }
        Glyph.SKIP -> { tri(0f, w * 0.75f, true); drawRect(c, Offset(w * 0.78f, 0f), Size(w * 0.18f, h)) }
        Glyph.BACK -> { drawRect(c, Offset(w * 0.04f, 0f), Size(w * 0.18f, h)); tri(w * 0.25f, w, false) }
    }
}
