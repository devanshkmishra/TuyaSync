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
- **White, Colour, Scenes, Music**: big tabs. The one driving the light is lit in the light's colour.
- **Power and brightness** stay at the bottom on every tab. Brightness follows the mode: white level, colour
  level, or the scene's ceiling.
- **Saved colours**: tap the dashed **+** to save the current colour; long-press a saved colour to remove it.
- **Music** listens through the phone's microphone (nothing is recorded) and steps through a palette on each beat.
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
