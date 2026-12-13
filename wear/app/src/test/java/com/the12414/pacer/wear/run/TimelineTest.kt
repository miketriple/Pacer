package com.the12414.pacer.wear.run

import com.the12414.pacer.wear.model.Segment
import com.the12414.pacer.wear.model.VoiceCue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TimelineTest {
    private fun seg(name: String, d: Int, vararg cues: Pair<Int, String>) =
        Segment(name, d, "blue", cues.map { VoiceCue(it.first, it.second) })

    private val walkJog = listOf(
        seg("Warm", 10, 0 to "Warm up"),
        seg("Jog", 4, 0 to "Jog"),
        seg("Walk", 6, 0 to "Walk", 2 to "Halfway"),
    )

    @Test fun resolveWalksForwardThroughPassedSegments() {
        assertEquals(Timeline.Position(0, 1000), Timeline.resolve(0, 1000, walkJog, 1000))
        assertEquals(Timeline.Position(1, 11_000), Timeline.resolve(0, 1000, walkJog, 11_000))
        assertEquals(Timeline.Position(2, 15_000), Timeline.resolve(0, 1000, walkJog, 20_999))
        assertEquals(3, Timeline.resolve(0, 1000, walkJog, 21_000).index)
    }

    @Test fun resolveStopsAtManualStep() {
        val segs = listOf(seg("A", 5), seg("Tap", 0), seg("B", 5))
        assertEquals(Timeline.Position(1, 5000), Timeline.resolve(0, 0, segs, 999_999))
    }

    @Test fun cuesMatchPhoneSchedule() {
        val cues = Timeline.cuesFrom(0, walkJog, "3")
        val texts = cues.map { it.delayMs to it.text }
        assertTrue(0L to "Warm up" in texts)
        assertTrue(7_000L to "3" in texts)
        assertTrue(9_000L to "1" in texts)
        assertTrue(10_000L to "Jog" in texts)
        // A 4 s step only fits a 3-2-1 countdown at threshold 3.
        assertTrue(11_000L to "3" in texts)
        assertTrue(16_000L to "Halfway" in texts)
        assertEquals(20_500L to Timeline.COMPLETION_TEXT, texts.last())
        assertTrue(cues.filter { it.text.all(Char::isDigit) }.all { it.skipIfBusy })
    }

    @Test fun silentCountdownHasNoNumbers() {
        assertTrue(Timeline.cuesFrom(0, walkJog, "silent").none { it.text.all(Char::isDigit) })
    }

    @Test fun manualStepEndsChunkWithoutCompletion() {
        val segs = listOf(seg("A", 5, 0 to "Go"), seg("Tap", 0, 0 to "Tap when ready", 10 to "Still there?"), seg("B", 5))
        val cues = Timeline.cuesFrom(0, segs, "silent")
        assertEquals(listOf(0L to "Go", 5_000L to "Tap when ready", 15_000L to "Still there?"), cues.map { it.delayMs to it.text })
        assertEquals(listOf(1 to 5_000L), Timeline.boundariesFrom(0, segs))
        // After tapping Done, the next chunk includes the completion cue.
        assertEquals(Timeline.COMPLETION_TEXT, Timeline.cuesFrom(2, segs, "silent").last().text)
    }

    @Test fun boundariesEndWithDone() {
        assertEquals(listOf(1 to 10_000L, 2 to 14_000L, 3 to 20_000L), Timeline.boundariesFrom(0, walkJog))
    }
}
