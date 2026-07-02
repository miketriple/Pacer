package com.the12414.pacer;

import android.content.Intent;
import android.os.Build;

import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

/**
 * Capacitor bridge for PacerTimerService.
 * Exposed to JavaScript as window.Capacitor.Plugins.PacerTimer.
 *
 * Methods:
 *   start({ cues: [{delayMs, text}], paceName })  — start service with cue schedule
 *   stop()                                         — cancel all pending cues and stop service
 *
 * Events:
 *   "speech" { state: "start"|"end", text?, isCountdown? } — real utterance
 *   progress from the service's UtteranceProgressListener, so the WebView can
 *   swell the run-view rings for exactly as long as a cue is audible.
 */
@CapacitorPlugin(name = "PacerTimer")
public class PacerTimerPlugin extends Plugin {

    /** The live plugin instance, so the service (a separate component with no
     *  reference to the Capacitor bridge) can push events to the WebView.
     *  Set on load; the WebView owns at most one instance at a time. */
    private static volatile PacerTimerPlugin instance;

    @Override
    public void load() {
        instance = this;
    }

    /**
     * Forward a real utterance-progress event to JavaScript. Called by
     * PacerTimerService on its main-looper handler. Safe no-op when the
     * WebView/plugin isn't alive (e.g. cue fired while the app process was
     * rebirthed by an alarm with no UI) — the audio still plays; only the
     * visual swell has nothing to attach to.
     */
    public static void emitSpeech(boolean started, String text, boolean isCountdown) {
        PacerTimerPlugin p = instance;
        if (p == null) return;
        JSObject data = new JSObject();
        data.put("state", started ? "start" : "end");
        if (started) {
            data.put("text", text != null ? text : "");
            data.put("isCountdown", isCountdown);
        }
        p.notifyListeners("speech", data);
    }

    @PluginMethod
    public void start(PluginCall call) {
        JSArray cues = call.getArray("cues");
        if (cues == null) {
            call.reject("Missing cues array");
            return;
        }
        String paceName = call.getString("paceName", "Pacer");

        Intent intent = new Intent(getContext(), PacerTimerService.class);
        intent.setAction(PacerTimerService.ACTION_START);
        intent.putExtra(PacerTimerService.EXTRA_CUES, cues.toString());
        intent.putExtra(PacerTimerService.EXTRA_PACE_NAME, paceName);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getContext().startForegroundService(intent);
        } else {
            getContext().startService(intent);
        }

        call.resolve();
    }

    @PluginMethod
    public void stop(PluginCall call) {
        Intent intent = new Intent(getContext(), PacerTimerService.class);
        intent.setAction(PacerTimerService.ACTION_STOP);
        getContext().startService(intent);
        call.resolve();
    }
}
