# TuyaSync for Android

Controls the Wipro DS22000 batten (and other Tuya Wi-Fi lights) directly over the home Wi-Fi with the Tuya local
protocol, so the Smart Life app is not needed. No cloud account, no Bluetooth.

## Install

Every push builds an APK in GitHub Actions: open the latest **Android app** run, download the `TuyaSync-android`
artifact, unzip it and install `app-debug.apk` on the phone (allow installs from your browser or file manager when
asked). Builds share one signing key, so a newer APK installs over the old one.

## Set up the light

The app needs the light's Local Key once:

1. **Scan code:** in TuyaSync on your computer, open **Settings → Light**, tap the phone icon, and scan the QR code.
   Or run `python -m screensync.phone_share` to print the code in a terminal.
2. **Open file:** an exported `.tuyasync-profile.json`.
3. **Enter keys:** tap **Find on Wi-Fi** to fill in the Device ID and address, then type the Local Key.

The key is stored encrypted with Android Keystore. Uninstalling Smart Life is safe, but don't remove the light from
the Smart Life account: that gives it a new Local Key.

## Using it

One screen, built for one thumb:

- **The batten** at the top shows what the light is doing. Tap it to switch the light on or off.
- **White, Colour, Scenes, Screen, Music, Album**: big tabs, the same modes as the desktop app. The one driving the
  light is lit in the light's colour.
- **Power and brightness** stay at the bottom on every tab. Brightness follows the mode: white level, colour
  level, the scene's ceiling, or the ceiling for Screen, Music and Album.
- **Saved colours**: tap the dashed **+** to save the current colour; long-press a saved colour to remove it.
- **Scenes**: the built-in scenes, plus your own. Tap **+** to make one (up to six colours and a speed); the
  pencil edits or deletes it.
- **Screen** mirrors the phone's screen into a tiny 96 px image and turns it into one colour with the desktop's
  maths (Rich, Edges, Dominant, Average; Fast, Balanced, Smooth; black bars skipped). Android asks for
  screen-capture consent each time it starts. Protected video (Netflix and similar) captures as black.
- **Music** listens through the microphone or, on Android 10+, to the phone's own audio (some apps opt out of
  capture). It steps through a palette on each beat. Nothing is recorded.
- **Album** reads what any app is playing and lights the batten in the artwork's 1 to 3 colours, dimmed while
  paused; **Pulse** adds the beat from the microphone. It needs notification access (**Allow access**). On
  Android 13+ a sideloaded APK may first need *App info → ⋮ → Allow restricted settings*.
- Screen, Music and Album keep running with the app closed or the phone locked, with a **Stop** notification.
- **Timer** (top right): turn the light off in 15 minutes to 8 hours.
- **Quick Settings tile**: add **TuyaSync** to the notification shade (or tap **Quick tile** in Settings on
  Android 13+) to toggle the light without opening the app.
- **Shortcuts**: long-press the app icon for Light off, Warm white, Night light and Last scene.

## Layout

- `tuya-core/`: plain Kotlin library with the protocol (3.3, 3.4 and 3.5 framing, session handshake, LAN
  discovery), the DS22000 data points and the scene encoder. Tests check it byte-for-byte against TinyTuya
  (`tools/make_vectors.py` regenerates `vectors.json`) and run a fake 3.5 light over loopback.
- `app/`: the Jetpack Compose app. Screens in `ui/` take plain state and callbacks, with no Android imports.
- `preview/`: renders those screens on the desktop JVM (Compose Multiplatform) for screenshots and quick checks,
  without the Android SDK: `./gradlew -p preview run --args=out-dir`.

```sh
./gradlew :tuya-core:test              # protocol tests, no Android SDK needed: add -PcoreOnly
./gradlew :app:assembleDebug           # APK in app/build/outputs/apk/debug/
```
