package com.the12414.pacer.wear.run

import com.the12414.pacer.wear.model.Segment

/**
 * Pure timeline math, ported from the phone app (timer.js resolveActiveSegment,
 * native.js buildCueSchedule / buildNativeChunk). No clocks, no Android.
 *
 * Every visual and every cue is derived from ONE anchor: the absolute start time
 * of a segment. The screen and the voice therefore can't drift apart.
 */
object Timeline {

    data class Cue(val delayMs: Long, val text: String, val skipIfBusy: Boolean = false)

    /** Where [now] falls, walking forward from segment [fromIndex] that started at [fromStart]. */
    data class Position(val index: Int, val startTime: Long)

    const val COMPLETION_TEXT = "Pace complete. Well done!"
    const val COMPLETION_DELAY_MS = 500L

    fun resolve(fromIndex: Int, fromStart: Long, segments: List<Segment>, now: Long): Position {
        var index = fromIndex
        var start = fromStart
        while (index < segments.size) {
            val dur = segments[index].durationMs
            if (dur == 0L) break                 // manual step: never auto-advances
            if (now < start + dur) break
            start += dur
            index++
        }
        return Position(index, start)
    }

    /**
     * Cue plan for the run of segments starting at [fromIndex] (delays relative to that
     * segment's start). Stops after the first manual step it meets (its opening and extra
     * cues are included); the completion cue is added only if no manual step remains.
     */
    fun cuesFrom(fromIndex: Int, segments: List<Segment>, transitionCountdown: String): List<Cue> {
        val cues = mutableListOf<Cue>()
        val thresh = if (transitionCountdown == "silent") 0 else (transitionCountdown.toIntOrNull() ?: 5)
        var offset = 0L
        var reachedEnd = true
        for (i in fromIndex until segments.size) {
            val seg = segments[i]
            val opening = seg.voiceCues.firstOrNull()?.text?.takeIf { it.isNotBlank() } ?: seg.name
            if (opening.isNotBlank()) cues += Cue(offset, opening)
            for (c in seg.voiceCues.drop(1)) {
                if (c.text.isBlank()) continue
                val at = c.offsetSeconds * 1000L
                if (seg.isManual || at < seg.durationMs) cues += Cue(offset + at, c.text)
            }
            if (seg.isManual) { reachedEnd = false; break }
            if (thresh > 0) {
                val maxN = minOf(thresh, seg.duration)
                for (n in maxN downTo 1) {
                    cues += Cue(offset + (seg.duration - n) * 1000L, n.toString(), skipIfBusy = true)
                }
            }
            offset += seg.durationMs
        }
        if (reachedEnd && fromIndex < segments.size) cues += Cue(offset + COMPLETION_DELAY_MS, COMPLETION_TEXT)
        return cues.sortedBy { it.delayMs }
    }

    /** Ends of timed segments from [fromIndex] (relative ms), up to but excluding a manual step. */
    fun boundariesFrom(fromIndex: Int, segments: List<Segment>): List<Pair<Int, Long>> {
        val out = mutableListOf<Pair<Int, Long>>()
        var t = 0L
        for (i in fromIndex until segments.size) {
            val seg = segments[i]
            if (seg.isManual) break
            t += seg.durationMs
            out += (i + 1) to t           // at time t, segment i+1 begins (== size means done)
        }
        return out
    }
}
