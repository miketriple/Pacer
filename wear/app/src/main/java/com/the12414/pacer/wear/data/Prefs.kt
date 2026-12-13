package com.the12414.pacer.wear.data

import android.content.Context
import com.the12414.pacer.wear.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class Settings(
    val apiUrl: String = "",
    val apiKey: String = "",
    val watchSpeaker: Boolean = true,
    val keepScreenOn: Boolean = false,
    val speechRate: Float = 1.1f,
)

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("pacer", Context.MODE_PRIVATE)

    init {
        // A server/key baked in via pacer.properties wins whenever it changes, even if
        // something (or nothing) was typed on the watch before — so editing the file and
        // re-running from Android Studio is all it takes.
        adoptBuildDefault("apiUrl", BuildConfig.DEFAULT_API_URL)
        adoptBuildDefault("apiKey", BuildConfig.DEFAULT_API_KEY)
    }

    private fun adoptBuildDefault(key: String, value: String) {
        if (value.isBlank()) return
        val seenKey = "build_$key"
        if (sp.getString(seenKey, null) == value) return
        sp.edit().putString(key, value).putString(seenKey, value).apply()
    }

    private val _settings = MutableStateFlow(read())
    val settings: StateFlow<Settings> = _settings.asStateFlow()

    private fun read() = Settings(
        apiUrl = sp.getString("apiUrl", null)?.takeIf { it.isNotBlank() } ?: BuildConfig.DEFAULT_API_URL,
        apiKey = sp.getString("apiKey", null)?.takeIf { it.isNotBlank() } ?: BuildConfig.DEFAULT_API_KEY,
        watchSpeaker = sp.getBoolean("watchSpeaker", true),
        keepScreenOn = sp.getBoolean("keepScreenOn", false),
        speechRate = sp.getFloat("speechRate", 1.1f),
    )

    fun update(block: (Settings) -> Settings) {
        val n = block(_settings.value)
        sp.edit()
            .putString("apiUrl", n.apiUrl.trim())
            .putString("apiKey", n.apiKey.trim())
            .putBoolean("watchSpeaker", n.watchSpeaker)
            .putBoolean("keepScreenOn", n.keepScreenOn)
            .putFloat("speechRate", n.speechRate)
            .apply()
        _settings.value = n
    }
}
