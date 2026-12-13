package com.the12414.pacer.wear.run

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.the12414.pacer.wear.model.Pace
import com.the12414.pacer.wear.model.Segment
import com.the12414.pacer.wear.model.flatten
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class Phase { IDLE, RUNNING, FINISHED }

/**
 * Committed run state. The live position between commits is derived from the
 * same anchor with [Workout.live], so the screen and the voice share one clock
 * (SystemClock.elapsedRealtime) and can't drift.
 */
data class RunState(
    val phase: Phase = Phase.IDLE,
    val pace: Pace? = null,
    val segments: List<Segment> = emptyList(),
    val index: Int = 0,
    val segStart: Long = 0L,       // elapsedRealtime at which segments[index] started
    val paused: Boolean = false,
    val pausedAt: Long = 0L,
    val totalStart: Long = 0L,
    val totalPausedMs: Long = 0L,
    val finishedSeconds: Long = 0L,
)

data class Live(
    val index: Int,
    val segment: Segment?,
    val elapsedMs: Long,
    val remainingMs: Long,         // 0 for manual steps
    val fraction: Float,           // 0..1 progress through the segment (0 for manual)
    val next: Segment?,
    val totalElapsedMs: Long,
)

/** Process-wide workout engine. All calls on the main thread. */
object Workout {

    private val handler = Handler(Looper.getMainLooper())
    private val token = Any()
    private const val WARMUP_GAP_MS = 20_000L
    private const val WARMUP_LEAD_MS = 1_500L
    private const val LATE_CUE_TOLERANCE_MS = 300L

    private val _state = MutableStateFlow(RunState())
    val state: StateFlow<RunState> = _state.asStateFlow()

    lateinit var speaker: Speaker

    fun now(): Long = SystemClock.elapsedRealtime()

    fun live(s: RunState, now: Long = now()): Live {
        val ref = if (s.paused) s.pausedAt else now
        val pos = Timeline.resolve(s.index, s.segStart, s.segments, ref)
        val seg = s.segments.getOrNull(pos.index)
        val elapsed = (ref - pos.startTime).coerceAtLeast(0)
        val dur = seg?.durationMs ?: 0L
        val pausedNow = if (s.paused) now - s.pausedAt else 0L
        return Live(
            index = pos.index,
            segment = seg,
            elapsedMs = elapsed,
            remainingMs = if (dur > 0) (dur - elapsed).coerceAtLeast(0) else 0,
            fraction = if (dur > 0) (elapsed.toFloat() / dur).coerceIn(0f, 1f) else 0f,
            next = s.segments.getOrNull(pos.index + 1),
            totalElapsedMs = (now - s.totalStart - s.totalPausedMs - pausedNow).coerceAtLeast(0),
        )
    }

    // ── Controls ─────────────────────────────────────────────

    fun start(context: Context, pace: Pace) {
        val segs = pace.flatten()
        if (segs.isEmpty()) return
        val t = now()
        _state.value = RunState(Phase.RUNNING, pace, segs, 0, t, totalStart = t)
        context.startForegroundService(Intent(context, WorkoutService::class.java))
        scheduleFrom(0, t)
    }

    fun togglePause() { if (_state.value.paused) resume() else pause() }

    fun pause() {
        val s = _state.value
        if (s.phase != Phase.RUNNING || s.paused) return
        commit()
        handler.removeCallbacksAndMessages(token)
        speaker.stop()
        _state.update { it.copy(paused = true, pausedAt = now()) }
    }

    fun resume() {
        val s = _state.value
        if (!s.paused) return
        val shift = now() - s.pausedAt
        _state.update { it.copy(paused = false, totalPausedMs = it.totalPausedMs + shift) }
        scheduleFrom(s.index, s.segStart + shift)
    }

    /** Done on an "on tap" step, or skip forward. */
    fun next() {
        if (_state.value.phase != Phase.RUNNING) return
        commit()
        unpauseForJump()
        speaker.stop()
        scheduleFrom(_state.value.index + 1, now())
    }

    /** Restart the current step, or go to the previous one if it just started. */
    fun back() {
        if (_state.value.phase != Phase.RUNNING) return
        commit()
        val l = live(_state.value)
        unpauseForJump()
        speaker.stop()
        val target = if (l.elapsedMs < 3_000 && l.index > 0) l.index - 1 else l.index
        scheduleFrom(target, now())
    }

    fun end() {
        handler.removeCallbacksAndMessages(token)
        speaker.stop()
        _state.value = RunState()
    }

    /** Clear a finished workout's summary. */
    fun dismiss() { if (_state.value.phase == Phase.FINISHED) _state.value = RunState() }

    // ── Scheduling ───────────────────────────────────────────

    private fun unpauseForJump() {
        val s = _state.value
        if (s.paused) _state.update { it.copy(paused = false, totalPausedMs = it.totalPausedMs + (now() - s.pausedAt)) }
    }

    /** Fold any boundaries already passed into the committed state. */
    private fun commit() {
        val s = _state.value
        if (s.phase != Phase.RUNNING || s.paused) return
        val pos = Timeline.resolve(s.index, s.segStart, s.segments, now())
        if (pos.index >= s.segments.size) finish(pos.startTime)
        else _state.update { it.copy(index = pos.index, segStart = pos.startTime) }
    }

    private fun scheduleFrom(index: Int, startAt: Long) {
        handler.removeCallbacksAndMessages(token)
        val s = _state.value
        if (index >= s.segments.size) { finish(now()); return }
        _state.update { it.copy(index = index, segStart = startAt) }

        val t = now()
        var prevAt = speaker.lastSpokeAt
        for (cue in Timeline.cuesFrom(index, s.segments, s.pace?.transitionCountdown ?: "5")) {
            val at = startAt + cue.delayMs
            if (at < t - LATE_CUE_TOLERANCE_MS) continue
            if (at - prevAt > WARMUP_GAP_MS && at - WARMUP_LEAD_MS > t) postAt(at - WARMUP_LEAD_MS) { speaker.warmUp() }
            val isCountdown = cue.skipIfBusy
            postAt(at) { speaker.speak(cue.text, isCountdown, cue.skipIfBusy) }
            prevAt = at
        }
        for ((nextIndex, rel) in Timeline.boundariesFrom(index, s.segments)) {
            val at = startAt + rel
            postAt(at) {
                if (nextIndex >= _state.value.segments.size) finish(at)
                else _state.update { it.copy(index = nextIndex, segStart = at) }
            }
        }
    }

    private fun finish(at: Long) {
        // Leave pending callbacks alone: the completion cue fires 500 ms after the end.
        _state.update {
            it.copy(
                phase = Phase.FINISHED, index = it.segments.size, segStart = at, paused = false,
                finishedSeconds = ((at - it.totalStart - it.totalPausedMs) / 1000).coerceAtLeast(0),
            )
        }
    }

    private fun postAt(elapsedAt: Long, block: () -> Unit) {
        // Handler runs on uptime; the service's wake lock keeps uptime and elapsedRealtime in step.
        val delay = (elapsedAt - now()).coerceAtLeast(0)
        handler.postAtTime(block, token, SystemClock.uptimeMillis() + delay)
    }
}
