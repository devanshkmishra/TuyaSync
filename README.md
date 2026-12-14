# TuyaSync

TuyaSync is a standalone desktop controller for a Wipro Next Smart Wi‑Fi 20W
CCT+RGB LED Batten (DS22000). It reads your display, system audio, or local
Spotify desktop metadata and drives the light over the local network.

The app is intentionally local. After a light profile has been created,
TuyaSync talks directly to the light with TinyTuya; it does not use Tuya cloud
control, OAuth, or a paid service at runtime.

## Download and install

Download the latest release for your computer from the
[Releases](../../releases) page.

- macOS: download `TuyaSync-macOS.zip`, unzip it, and open `TuyaSync.app`.
- Windows: download `TuyaSync-windows.zip`, unzip it, and run `TuyaSync.exe`.

The release bundles the Python runtime and application dependencies. Python does
not need to be installed on the target computer.

The first launch may ask for normal platform permissions:

- macOS: allow screen recording and audio capture when requested. If macOS
  shows a security warning for the downloaded app, use Finder → Open once.
- Windows: allow TuyaSync through Windows Firewall so it can discover and reach
  the light on the local network.

## First run

TuyaSync starts on the Colour tile with no automatic mode running. Without a
light it shows two choices: **Import profile** or **Enter keys**.

For a new physical light, pair it in Smart Life or Tuya Smart first, then use
TinyTuya's one-time setup wizard to obtain that light's Device ID and Local Key.
The official instructions are in the
[TinyTuya setup guide](https://github.com/jasonacox/tinytuya#setup-wizard---getting-local-keys).
TuyaSync itself does not need your Tuya account after those two light-specific
values are available.

The LAN address is optional. Leaving it blank lets TuyaSync rediscover the
light when the router assigns it a different address.

## Moving a light to another computer

The profile belongs to the physical light, not to the computer. In **Settings →
Light**, choose **Export**, copy the visible `.tuyasync-profile.json` file to
the other computer, then choose **Import** there. This avoids repeating the
Tuya developer-console setup for the same light.

The profile is deliberately plain JSON and contains the Local Key. It is easy
to inspect and move, but anyone who obtains it should be treated as able to
control that light on its local network. Keep it private and never commit it.
The file does not make the light controllable from anywhere on the internet;
the computer still needs local-network reachability, such as the same LAN or a
private VPN.

## Controlling the light from an Android phone

The [Android app](android/README.md) replaces Smart Life for this light over the
home Wi-Fi. In **Settings → Light**, tap the phone icon on the light and scan the QR code
with the app (or run `python -m screensync.phone_share` to print the code in a
terminal). The QR code contains the Local Key, so close it once scanned.

## Features

- **Colour** — colour wheel, brightness and white-temperature tracks, presets,
  and saved colours (right-click one to remove it).
- **Screen** — ambient colour from the selected display, with four styles
  (shown as previews), three response curves, black-bar and subtitle handling,
  and every fine-tuning control behind **Fine-tune**.
- **Music** — local system-audio analysis with palette mapping and adaptive
  normalisation.
- **Album Art** — reads local Spotify desktop metadata and artwork; it does not
  sign in to Spotify's Web API.
- **Scenes** — one click plays a scene on the light itself; right-click to edit,
  duplicate or delete, and **New** to build one.
- **Save the live colour** — while Screen, Music or Album Art runs, the colour
  dot next to the mode's name saves what the light is showing.
- **Exclusive mode ownership** — only one mode drives the light at a time. The
  running mode's tile glows in the light's colour; browsing a mode never starts it.
- **Resilient LAN control** — persistent TinyTuya connection, serialised
  latest-value-wins output, reconnect/backoff, and automatic IP rediscovery.
- **Menu bar / system tray** — a white icon; switch modes, save the colour and
  power the light while the window is closed.
- **Dark everywhere** — one dark design on macOS and Windows, whatever the
  system appearance. Every change applies live and is saved automatically.

### Desktop

![Colour](docs/screenshots/colour.png)
![Screen](docs/screenshots/screen.png)
![Music](docs/screenshots/music.png)
![Album Art](docs/screenshots/album-art.png)
![Scenes](docs/screenshots/scenes.png)
![Settings](docs/screenshots/settings-light.png)

### Android

<p>
<img src="docs/screenshots/android-white.png" width="24%">
<img src="docs/screenshots/android-colour.png" width="24%">
<img src="docs/screenshots/android-scenes.png" width="24%">
<img src="docs/screenshots/android-music.png" width="24%">
<img src="docs/screenshots/android-screen.png" width="24%">
<img src="docs/screenshots/android-album.png" width="24%">
<img src="docs/screenshots/android-scene-maker.png" width="24%">
</p>

`python tools/ui_preview.py docs/screenshots` renders the desktop screens with a
fake light; `cd android && ./gradlew -p preview run --args=../docs/screenshots`
renders the Android ones on the desktop JVM.

## Build from source

The physically tested development environment is Apple Silicon macOS. Windows
packaging is performed by the repository's GitHub Actions workflow, and Windows
system-audio capture has been confirmed on a physical Windows machine.

```text
python -m venv .venv
.venv/bin/python -m pip install -r requirements.txt
.venv/bin/python -m screensync.ui
```

Build a standalone application on the matching operating system:

```text
python -m pip install -r requirements.txt pyinstaller
python -m PyInstaller --clean --noconfirm screensync.spec
```

The output is `dist/TuyaSync.app` on macOS or `dist/TuyaSync.exe` on Windows.
A macOS build cannot be used as a Windows build.

## Development checks

```text
PYTHONPATH=. python -m unittest \
  screensync.tests.test_gui \
  screensync.tests.test_tuya_resilience \
  screensync.tests.test_light_profiles \
  screensync.tests.test_scenes \
  screensync.tests.test_album_art \
  screensync.tests.test_music \
  screensync.tests.test_light_service \
  screensync.tests.test_mode_manager \
  screensync.tests.test_ambient \
  screensync.tests.test_perceptual
python -m compileall -q screensync
```

## Project scope

TuyaSync is intentionally limited to the Wipro DS22000 local-LAN workflow.
Legacy MQTT, MagicHome, Zigbee, cloud-control, and unrelated experiment code
are not part of this repository.
