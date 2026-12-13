package com.the12414.pacer.wear.ui

import android.app.Activity
import android.content.Intent
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import android.app.RemoteInput
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.Text
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import androidx.wear.input.RemoteInputIntentHelper
import com.the12414.pacer.wear.PacerApp
import com.the12414.pacer.wear.data.SyncStatus
import com.the12414.pacer.wear.model.Pace
import com.the12414.pacer.wear.model.flatten
import com.the12414.pacer.wear.model.totalSeconds
import com.the12414.pacer.wear.run.AudioRoute
import com.the12414.pacer.wear.run.Phase
import com.the12414.pacer.wear.run.Workout
import com.the12414.pacer.wear.run.currentAudioRoute
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

@Composable
fun PacerNav(app: PacerApp, ambient: Boolean, ambientTick: Int) {
    val nav = rememberSwipeDismissableNavController()
    val run by Workout.state.collectAsState()

    AppScaffold {
        SwipeDismissableNavHost(navController = nav, startDestination = "home") {
            composable("home") {
                HomeScreen(
                    app = app,
                    activeName = run.pace?.name?.takeIf { run.phase != Phase.IDLE },
                    onResume = { nav.navigate("run") },
                    onPace = { nav.navigate("pace/${it.id}") },
                    onGroup = { nav.navigate("group/$it") },
                    onSettings = { nav.navigate("settings") },
                )
            }
            composable("group/{i}") { entry ->
                val i = entry.arguments?.getString("i")?.toIntOrNull() ?: 0
                val group = app.repo.templateGroups.getOrNull(i)
                PaceListScreen(
                    title = group?.name ?: "Templates",
                    paces = group?.templates ?: emptyList(),
                    onPace = { nav.navigate("pace/${it.id}") },
                )
            }
            composable("pace/{id}") { entry ->
                val pace = entry.arguments?.getString("id")?.let { app.repo.find(it) }
                if (pace != null) PaceDetailScreen(app, pace, onStart = { nav.navigate("run") })
            }
            composable("run") {
                RunScreen(
                    ambient = ambient,
                    ambientTick = ambientTick,
                    onDone = {
                        Workout.dismiss()
                        nav.popBackStack()
                    },
                )
            }
            composable("settings") { SettingsScreen(app) }
        }
    }
}

@Composable
private fun HomeScreen(
    app: PacerApp,
    activeName: String?,
    onResume: () -> Unit,
    onPace: (Pace) -> Unit,
    onGroup: (Int) -> Unit,
    onSettings: () -> Unit,
) {
    val paces by app.repo.paces.collectAsState()
    val sync by app.repo.sync.collectAsState()
    val scope = rememberCoroutineScope()
    val listState = rememberScalingLazyListState()

    LaunchedEffect(Unit) {
        val s = app.prefs.settings.value
        if (sync == SyncStatus.Idle && s.apiUrl.isNotBlank() && s.apiKey.isNotBlank()) app.repo.syncNow()
    }

    ScreenScaffold(scrollState = listState) { padding ->
        ScalingLazyColumn(state = listState, contentPadding = padding, modifier = Modifier.fillMaxWidth()) {
            item { ListHeader { Text("Pacer") } }
            if (activeName != null) item {
                Button(
                    onClick = onResume,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Back to workout") },
                    secondaryLabel = { Text(activeName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
            item { ListHeader { Text("My paces") } }
            if (paces.isEmpty()) item {
                Text(
                    "No synced paces yet",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            paces.forEach { p -> item { PaceButton(p) { onPace(p) } } }
            item {
                FilledTonalButton(
                    onClick = { scope.launch { app.repo.syncNow() } },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Sync") },
                    secondaryLabel = { Text(syncLabel(sync), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
            item { ListHeader { Text("Templates") } }
            app.repo.templateGroups.forEachIndexed { i, g ->
                item {
                    FilledTonalButton(
                        onClick = { onGroup(i) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(g.name, maxLines = 2) },
                        secondaryLabel = { Text("${g.templates.size}") },
                    )
                }
            }
            item {
                FilledTonalButton(
                    onClick = onSettings,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Settings") },
                )
            }
        }
    }
}

private fun syncLabel(s: SyncStatus): String = when (s) {
    SyncStatus.Idle -> "Pull paces from server"
    SyncStatus.Syncing -> "Syncing…"
    is SyncStatus.Ok -> "${s.count} paces · " + DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(s.at))
    is SyncStatus.Error -> s.message
}

@Composable
private fun PaceButton(p: Pace, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = ButtonDefaults.filledTonalButtonColors(),
        label = { Text(p.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        secondaryLabel = { Text(formatClock(p.totalSeconds().toLong())) },
    )
}

@Composable
private fun PaceListScreen(title: String, paces: List<Pace>, onPace: (Pace) -> Unit) {
    val listState = rememberScalingLazyListState()
    ScreenScaffold(scrollState = listState) { padding ->
        ScalingLazyColumn(state = listState, contentPadding = padding, modifier = Modifier.fillMaxWidth()) {
            item { ListHeader { Text(title) } }
            paces.forEach { p -> item { PaceButton(p) { onPace(p) } } }
        }
    }
}

@Composable
private fun PaceDetailScreen(app: PacerApp, pace: Pace, onStart: () -> Unit) {
    val context = LocalContext.current
    val listState = rememberScalingLazyListState()
    val settings by app.prefs.settings.collectAsState()
    val route = remember { currentAudioRoute(context) }
    val segs = remember(pace) { pace.flatten() }
    val audioNote = when {
        route == AudioRoute.BLUETOOTH -> "Cues on Bluetooth audio"
        route == AudioRoute.WATCH_SPEAKER && settings.watchSpeaker -> "Cues on watch speaker"
        else -> "No audio: connect earbuds"
    }

    ScreenScaffold(
        scrollState = listState,
        edgeButton = {
            EdgeButton(onClick = {
                Workout.start(context, pace)
                onStart()
            }) { Text("Start") }
        },
    ) { padding ->
        ScalingLazyColumn(state = listState, contentPadding = padding, modifier = Modifier.fillMaxWidth()) {
            item {
                Text(
                    pace.name,
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                Text(
                    "${segs.size} steps · ${formatClock(pace.totalSeconds().toLong())}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (pace.description.isNotBlank()) item {
                Text(
                    pace.description,
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                FilledTonalButton(
                    onClick = {
                        context.startActivity(
                            Intent(AndroidSettings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(audioNote, maxLines = 2) },
                    secondaryLabel = { Text("Bluetooth settings") },
                )
            }
        }
    }
}

@Composable
private fun SettingsScreen(app: PacerApp) {
    val settings by app.prefs.settings.collectAsState()
    val sync by app.repo.sync.collectAsState()
    val listState = rememberScalingLazyListState()
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<String?>(null) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val key = editing ?: return@rememberLauncherForActivityResult
        editing = null
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        val text = result.data?.let { RemoteInput.getResultsFromIntent(it) }?.getCharSequence(key)?.toString()
            ?: return@rememberLauncherForActivityResult
        app.prefs.update { if (key == "apiUrl") it.copy(apiUrl = text) else it.copy(apiKey = text) }
    }

    fun edit(key: String, label: String) {
        editing = key
        val intent = RemoteInputIntentHelper.createActionRemoteInputIntent()
        RemoteInputIntentHelper.putRemoteInputsExtra(intent, listOf(RemoteInput.Builder(key).setLabel(label).build()))
        launcher.launch(intent)
    }

    ScreenScaffold(scrollState = listState) { padding ->
        ScalingLazyColumn(state = listState, contentPadding = padding, modifier = Modifier.fillMaxWidth()) {
            item { ListHeader { Text("Settings") } }
            item {
                SwitchButton(
                    checked = settings.watchSpeaker,
                    onCheckedChange = { on ->
                        app.prefs.update { it.copy(watchSpeaker = on) }
                        Workout.speaker.allowWatchSpeaker = on
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Watch speaker") },
                    secondaryLabel = { Text("When no earbuds") },
                )
            }
            item {
                SwitchButton(
                    checked = settings.keepScreenOn,
                    onCheckedChange = { on -> app.prefs.update { it.copy(keepScreenOn = on) } },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Screen on") },
                    secondaryLabel = { Text("During workouts") },
                )
            }
            item { ListHeader { Text("Sync server") } }
            item {
                FilledTonalButton(
                    onClick = { edit("apiUrl", "Server URL") },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Server URL") },
                    secondaryLabel = {
                        Text(settings.apiUrl.ifBlank { "Not set" }, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    },
                )
            }
            item {
                FilledTonalButton(
                    onClick = { edit("apiKey", "API key") },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("API key") },
                    secondaryLabel = { Text(if (settings.apiKey.isBlank()) "Not set" else "••••" + settings.apiKey.takeLast(4)) },
                )
            }
            item {
                Button(
                    onClick = { scope.launch { app.repo.syncNow() } },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Sync now") },
                    secondaryLabel = { Text(syncLabel(sync), maxLines = 2, overflow = TextOverflow.Ellipsis) },
                )
            }
        }
    }
}
