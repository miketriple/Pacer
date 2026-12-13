# Pacer for Wear OS

A standalone watch version of Pacer: pick a pace on the watch and run it with
no phone. Voice cues play through Bluetooth earbuds/speakers, or the watch
speaker as a fallback (Settings → Watch speaker).

This folder is its own Android Studio project. It doesn't touch the web app or
the phone `android/` project.

## What's in v1
- Built-in templates (same `templates.json` as the phone, incl. all C25K weeks).
- Your own paces, pulled read-only from the sync server (`GET {apiUrl}/workouts`
  with `X-API-Key`) and cached on the watch for offline runs.
- Run screen: step name, big countdown, progress ring in the step color,
  next step, round counter; pause / back / skip; Done for "on tap" steps.
- Runs in a foreground service shown as an Ongoing Activity, so cues keep
  firing with the screen off. Screen and voice use one clock.

## Build & install
1. Optional: copy `pacer.properties.example` to `pacer.properties` and fill in
   your server URL and API key, so you don't have to type them on the watch.
2. Open this `wear/` folder in Android Studio (File → Open).
3. On the watch: Settings → System → About → tap Build number 7× to enable
   Developer options; then Developer options → ADB debugging + Wireless
   debugging → Pair new device.
4. In Android Studio: Device Manager → Pair devices using Wi-Fi, then Run.

Command line: `gradlew.bat :app:assembleDebug` then
`adb install -r app\build\outputs\apk\debug\app-debug.apk`.

## Code map
- `run/Timeline.kt` – pure timeline + cue math (ported from timer.js / native.js), unit-tested.
- `run/Workout.kt` – the engine: schedules cues and step changes from one anchor.
- `run/Speaker.kt` – shared TTS engine, audio ducking, Bluetooth/speaker routing.
- `run/WorkoutService.kt` – foreground service, wake lock, Ongoing Activity.
- `data/` – settings, templates, server sync.
- `ui/` – Compose for Wear OS screens (Forest theme).
