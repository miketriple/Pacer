package com.the12414.pacer.wear.data

import android.content.Context
import com.the12414.pacer.wear.model.Pace
import com.the12414.pacer.wear.model.PaceJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class TemplateGroup(val name: String, val templates: List<Pace>)

sealed interface SyncStatus {
    data object Idle : SyncStatus
    data object Syncing : SyncStatus
    data class Ok(val at: Long, val count: Int) : SyncStatus
    data class Error(val message: String) : SyncStatus
}

/**
 * Workouts on the watch: built-in templates (bundled templates.json, same file as
 * the phone) plus your own paces pulled read-only from the sync server
 * (GET {apiUrl}/workouts with X-API-Key), cached on the watch for offline runs.
 */
class Repo(private val context: Context, private val prefs: Prefs) {

    private val cacheFile = File(context.filesDir, "paces.json")

    val templateGroups: List<TemplateGroup> = loadTemplates()

    private val _paces = MutableStateFlow(loadCache())
    val paces: StateFlow<List<Pace>> = _paces.asStateFlow()

    private val _sync = MutableStateFlow<SyncStatus>(SyncStatus.Idle)
    val sync: StateFlow<SyncStatus> = _sync.asStateFlow()

    fun find(id: String): Pace? =
        _paces.value.firstOrNull { it.id == id }
            ?: templateGroups.asSequence().flatMap { it.templates }.firstOrNull { it.id == id }

    private fun loadTemplates(): List<TemplateGroup> = try {
        val text = context.assets.open("templates.json").bufferedReader().use { it.readText() }
        val cats = JSONArray(text)
        val out = mutableListOf<TemplateGroup>()
        for (i in 0 until cats.length()) {
            val subs = cats.getJSONObject(i).optJSONArray("subcategories") ?: continue
            for (j in 0 until subs.length()) {
                val sub = subs.getJSONObject(j)
                val t = PaceJson.parsePaces(sub.optJSONArray("templates") ?: JSONArray())
                if (t.isNotEmpty()) out += TemplateGroup(sub.optString("name"), t)
            }
        }
        out
    } catch (e: Exception) { emptyList() }

    private fun loadCache(): List<Pace> = try {
        if (cacheFile.exists()) PaceJson.parsePaces(JSONArray(cacheFile.readText())) else emptyList()
    } catch (e: Exception) { emptyList() }

    suspend fun syncNow() {
        val s = prefs.settings.value
        if (s.apiUrl.isBlank() || s.apiKey.isBlank()) {
            _sync.value = SyncStatus.Error("Set server in Settings")
            return
        }
        _sync.value = SyncStatus.Syncing
        _sync.value = withContext(Dispatchers.IO) {
            try {
                val url = URL(s.apiUrl.trimEnd('/') + "/workouts")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15_000
                    readTimeout = 20_000
                    setRequestProperty("X-API-Key", s.apiKey)
                    setRequestProperty("Accept", "application/json")
                }
                try {
                    val code = conn.responseCode
                    if (code !in 200..299) {
                        // Include the server's reason (e.g. {"error":"..."}) to make failures diagnosable.
                        val reason = runCatching { conn.errorStream?.bufferedReader()?.use { it.readText() } }.getOrNull()
                            ?.replace(Regex("\\s+"), " ")?.trim()?.take(60).orEmpty()
                        return@withContext SyncStatus.Error(if (reason.isEmpty()) "Server said $code" else "$code: $reason")
                    }
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val arr = when (val v = JSONTokener(body).nextValue()) {
                        is JSONArray -> v
                        is JSONObject -> v.optJSONArray("workouts") ?: JSONArray()
                        else -> JSONArray()
                    }
                    val paces = PaceJson.parsePaces(arr)
                    cacheFile.writeText(arr.toString())
                    _paces.value = paces
                    SyncStatus.Ok(System.currentTimeMillis(), paces.size)
                } finally { conn.disconnect() }
            } catch (e: Exception) {
                SyncStatus.Error(e.javaClass.simpleName.removeSuffix("Exception").ifBlank { "Network error" })
            }
        }
    }
}
