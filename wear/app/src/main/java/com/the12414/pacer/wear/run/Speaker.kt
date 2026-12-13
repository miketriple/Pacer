package com.the12414.pacer.wear.run

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.util.Locale

/** Where voice cues will be heard right now. */
enum class AudioRoute { BLUETOOTH, WATCH_SPEAKER, NONE }

fun currentAudioRoute(context: Context): AudioRoute {
    val am = context.getSystemService(AudioManager::class.java)
    val outs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
    val bt = setOf(
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        26, // TYPE_BLE_HEADSET (API 31)
        27, // TYPE_BLE_SPEAKER (API 31)
    )
    return when {
        outs.any { it.type in bt } -> AudioRoute.BLUETOOTH
        outs.any { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER } -> AudioRoute.WATCH_SPEAKER
        else -> AudioRoute.NONE
    }
}

/**
 * One app-lifetime TTS engine (same lesson as the phone's TtsHolder: creating one
 * per workout costs ~1 s before the first cue). Ducks other audio per cue and
 * releases focus shortly after speech ends; back-to-back cues hold focus.
 */
class Speaker(private val context: Context) {

    private val tag = "PacerSpeaker"
    private val handler = Handler(Looper.getMainLooper())
    private val am = context.getSystemService(AudioManager::class.java)
    private val attrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(attrs)
        .build()
    private var hasFocus = false
    private val releaseFocus = Runnable { if (hasFocus) { am.abandonAudioFocusRequest(focusRequest); hasFocus = false } }

    @Volatile var ready = false; private set
    @Volatile var failed = false; private set
    /** When false and no Bluetooth audio is connected, cues are skipped instead of using the watch speaker. */
    @Volatile var allowWatchSpeaker = true
    @Volatile var speechRate = 1.1f
    /** elapsedRealtime of the last utterance, for the warm-up heuristic. */
    @Volatile var lastSpokeAt = 0L; private set

    private var currentIsCountdown = false

    private lateinit var tts: TextToSpeech

    private fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts.language = Locale.US
            tts.setSpeechRate(speechRate)
            tts.setAudioAttributes(attrs)
            tts.setOnUtteranceProgressListener(listener)
            tts.playSilentUtterance(1, TextToSpeech.QUEUE_FLUSH, "warm-init")
            ready = true
            Log.d(tag, "TTS ready")
        } else {
            failed = true
            Log.w(tag, "TTS init failed: $status")
        }
    }

    private val listener = object : UtteranceProgressListener() {
        override fun onStart(id: String?) {}
        override fun onDone(id: String?) { if (id?.startsWith("cue-") == true) scheduleRelease() }
        @Deprecated("Deprecated in Java")
        override fun onError(id: String?) { if (id?.startsWith("cue-") == true) scheduleRelease() }
    }

    private fun scheduleRelease() {
        handler.post {
            if (tts.isSpeaking) return@post
            handler.removeCallbacks(releaseFocus)
            handler.postDelayed(releaseFocus, 600)
        }
    }

    fun speak(text: String, isCountdown: Boolean, skipIfBusy: Boolean) {
        if (!ready || text.isBlank()) return
        if (skipIfBusy && tts.isSpeaking) return
        if (!allowWatchSpeaker && currentAudioRoute(context) != AudioRoute.BLUETOOTH) return
        handler.removeCallbacks(releaseFocus)
        if (!hasFocus) hasFocus = am.requestAudioFocus(focusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        tts.setSpeechRate(speechRate)
        // A new non-countdown cue interrupts a countdown number; otherwise queue behind.
        val mode = if (!isCountdown && currentIsCountdown && tts.isSpeaking) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
        currentIsCountdown = isCountdown
        lastSpokeAt = SystemClock.elapsedRealtime()
        tts.speak(text, mode, null, "cue-" + System.nanoTime())
    }

    /** Silent pulse so an idle engine has re-loaded before the next real cue. */
    fun warmUp() {
        if (!ready || tts.isSpeaking) return
        lastSpokeAt = SystemClock.elapsedRealtime()
        tts.playSilentUtterance(50, TextToSpeech.QUEUE_ADD, "warm-" + System.nanoTime())
    }

    fun stop() {
        if (ready) tts.stop()
        currentIsCountdown = false
        handler.removeCallbacks(releaseFocus)
        releaseFocus.run()
    }

    init {
        tts = TextToSpeech(context.applicationContext) { status -> handler.post { onInit(status) } }
    }
}
