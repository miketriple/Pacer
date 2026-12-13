package com.the12414.pacer.wear

import android.app.Application
import com.the12414.pacer.wear.data.Prefs
import com.the12414.pacer.wear.data.Repo
import com.the12414.pacer.wear.run.Speaker
import com.the12414.pacer.wear.run.Workout

class PacerApp : Application() {
    lateinit var prefs: Prefs; private set
    lateinit var repo: Repo; private set

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        repo = Repo(this, prefs)
        // Warm the TTS engine at launch so the first cue isn't late.
        Workout.speaker = Speaker(this).apply {
            allowWatchSpeaker = prefs.settings.value.watchSpeaker
            speechRate = prefs.settings.value.speechRate
        }
    }
}
