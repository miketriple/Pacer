package com.the12414.pacer.wear.model

import org.json.JSONArray
import org.json.JSONObject

/** Mirrors the phone app's pace model (pace.js). Durations are in seconds; 0 means "on tap". */
data class VoiceCue(val offsetSeconds: Int, val text: String)

sealed interface PaceItem
data class Step(
    val name: String,
    val duration: Int,
    val color: String,
    val voiceCues: List<VoiceCue>,
) : PaceItem
data class Group(val name: String, val repeats: Int, val steps: List<Step>) : PaceItem

data class Pace(
    val id: String,
    val name: String,
    val description: String,
    val items: List<PaceItem>,
    /** "3", "5" or "silent", as in the phone app. Defaults to "5". */
    val transitionCountdown: String,
)

/** One step on the flattened timeline (groups expanded × repeats). */
data class Segment(
    val name: String,
    val duration: Int,
    val color: String,
    val voiceCues: List<VoiceCue>,
    val groupName: String? = null,
    val repeat: Int = 0,
    val totalRepeats: Int = 0,
) {
    val durationMs: Long get() = duration * 1000L
    val isManual: Boolean get() = duration <= 0
}

object StepColors {
    private val map = mapOf(
        "red" to 0xFFFF4444, "orange" to 0xFFFF8C00, "yellow" to 0xFFFFD700,
        "green" to 0xFF39C759, "teal" to 0xFF00C9A7, "blue" to 0xFF4488FF,
        "purple" to 0xFFA044FF, "pink" to 0xFFFF44AA, "white" to 0xFFE8E8E8,
        "grey" to 0xFF888888,
    )
    fun argb(key: String?): Long = map[key] ?: map.getValue("blue")
}

fun Pace.flatten(): List<Segment> {
    val out = mutableListOf<Segment>()
    for (item in items) when (item) {
        is Step -> out += item.toSegment()
        is Group -> for (r in 1..item.repeats.coerceAtLeast(1)) {
            for (s in item.steps) out += s.toSegment(item.name, r, item.repeats)
        }
    }
    return out
}

fun Pace.totalSeconds(): Int = flatten().sumOf { it.duration }

private fun Step.toSegment(group: String? = null, repeat: Int = 0, total: Int = 0) =
    Segment(name, duration, color, voiceCues, group, repeat, total)

// ── JSON parsing (server /workouts payload and templates.json) ──────────

object PaceJson {
    fun parsePace(o: JSONObject): Pace? {
        val items = o.optJSONArray("items") ?: return null   // legacy formats are migrated by the phone
        return Pace(
            id = o.optString("id"),
            name = o.optString("name", "Pace").ifBlank { "Pace" },
            description = o.optString("description", ""),
            items = parseItems(items),
            transitionCountdown = o.opt("transitionCountdown")?.toString() ?: "5",
        )
    }

    fun parsePaces(arr: JSONArray): List<Pace> =
        (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let(::parsePace) }

    private fun parseItems(arr: JSONArray): List<PaceItem> =
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            when (o.optString("type")) {
                "group" -> Group(
                    name = o.optString("name", "Group"),
                    repeats = o.optInt("repeats", 1).coerceAtLeast(1),
                    steps = parseItems(o.optJSONArray("steps") ?: JSONArray()).filterIsInstance<Step>(),
                )
                else -> parseStep(o)
            }
        }

    private fun parseStep(o: JSONObject): Step {
        val cuesArr = o.optJSONArray("voiceCues") ?: JSONArray()
        val cues = (0 until cuesArr.length()).mapNotNull { i ->
            val c = cuesArr.optJSONObject(i) ?: return@mapNotNull null
            VoiceCue(c.optInt("offsetSeconds", 0), c.optString("text", ""))
        }
        return Step(
            name = o.optString("name", "Step"),
            duration = o.optInt("duration", 0).coerceAtLeast(0),
            color = o.optString("color", "blue"),
            voiceCues = cues,
        )
    }
}
