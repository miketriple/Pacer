package com.the12414.pacer.wear

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import androidx.wear.ambient.AmbientLifecycleObserver
import com.the12414.pacer.wear.run.Phase
import com.the12414.pacer.wear.run.Workout
import com.the12414.pacer.wear.ui.PacerNav
import com.the12414.pacer.wear.ui.PacerTheme
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private var ambient by mutableStateOf(false)
    private var ambientTick by mutableIntStateOf(0)

    private val ambientObserver = AmbientLifecycleObserver(
        this,
        object : AmbientLifecycleObserver.AmbientLifecycleCallback {
            override fun onEnterAmbient(ambientDetails: AmbientLifecycleObserver.AmbientDetails) {
                ambient = true
                // Only a running workout stays on screen when the watch dims.
                if (Workout.state.value.phase != Phase.RUNNING) moveTaskToBack(true)
            }
            override fun onExitAmbient() { ambient = false }
            override fun onUpdateAmbient() { ambientTick++ }
        },
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycle.addObserver(ambientObserver)
        val app = application as PacerApp

        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }

        // Optional: keep the screen on while a workout runs.
        lifecycleScope.launch {
            Workout.state.combine(app.prefs.settings) { s, set -> s.phase == Phase.RUNNING && set.keepScreenOn }
                .collect { on ->
                    if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
        }

        setContent {
            PacerTheme {
                PacerNav(app = app, ambient = ambient, ambientTick = ambientTick)
            }
        }
    }
}
