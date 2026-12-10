"""Render every TuyaSync desktop screen with a fake light, for screenshots and design review.

    QT_QPA_PLATFORM=offscreen python tools/ui_preview.py docs/screenshots
"""

from __future__ import annotations

import io
import os
import sys
import tempfile
from dataclasses import dataclass
from pathlib import Path

os.environ.setdefault("QT_QPA_PLATFORM", "offscreen")
sys.path.insert(0, str(Path(__file__).resolve().parent.parent))

from PIL import Image, ImageDraw, ImageFilter  # noqa: E402
from PySide6.QtWidgets import QApplication  # noqa: E402

from screensync.gui.app import apply_theme  # noqa: E402
from screensync.gui.controller import AppController  # noqa: E402
from screensync.light_profiles import LightProfileStore  # noqa: E402
from screensync.modes.album_art import AlbumArtSettings  # noqa: E402
from screensync.modes.manager import ModeManager  # noqa: E402
from screensync.modes.music import MusicSettings  # noqa: E402
from screensync.modes.scenes import ScenesMode  # noqa: E402
from screensync.scenes import BUILTIN_SCENES  # noqa: E402
from screensync.screen_sync.ambient import SyncSettings  # noqa: E402


class FakeService:
    def execute(self, *_a):
        return ["sent"]

    def clear(self):
        pass

    def stop(self):
        pass

    def apply_scene(self, *_a, **_k):
        return ["sent"]

    def __getattr__(self, _name):
        return lambda *a, **k: ["sent"]


class Mode:
    def __init__(self, name):
        self.name = name
        self.running = False

    def start(self):
        self.running = True

    def stop(self):
        self.running = False

    def is_running(self):
        return self.running

    def reset_mode_state(self):
        pass


class FakeCoordinator(Mode):
    def __init__(self):
        super().__init__("screen")
        self.bulbs = ["bulb"]
        self.light_service = FakeService()
        self.settings = SyncSettings()
        self.rgb = (88, 64, 236)

    def get_settings(self):
        return self.settings

    def set_settings(self, s):
        self.settings = s

    def metrics_snapshot(self):
        return {"final_rgb": self.rgb, "raw_rgb": (70, 60, 200), "smoothed_rgb": (80, 62, 220), "final_brightness": 0.92,
                "capture_fps": 30.0, "processing_fps": 29.6, "lighting_hz": 6.4, "average_latency_ms": 18.0, "p95_latency_ms": 31.0,
                "selected_region": (0, 0, 2940, 1912)}

    def device_info(self):
        return {"connected": True, "ip": "192.168.1.3", "protocol": "3.5", "device_id": "bf0123456789abcdef", "state": "connected", "message": "Connected"}

    def update_bulbs(self, bulbs):
        self.bulbs = list(bulbs)


class FakeMusic(Mode):
    def __init__(self):
        super().__init__("music")
        self.settings = MusicSettings(palette="Vaporwave")
        self._beat_flash = 0.6
        self._last_colour = (255, 35, 165)

    def update_settings(self, s):
        self.settings = s

    def diagnostics(self):
        return {"normalized_energy": 0.7, "beat_strength": 0.5, "beat_count": 412, "backend": "System audio"}


@dataclass
class Track:
    title: str = "Neon Tides"
    artist: str = "Lumen Coast"
    album: str = "Night Swim"
    is_playing: bool = True

    @property
    def has_track(self):
        return True


def cover() -> bytes:
    image = Image.new("RGB", (400, 400), (20, 10, 40))
    d = ImageDraw.Draw(image)
    for y in range(400):
        t = y / 400
        d.line([(0, y), (400, y)], fill=(int(30 + 200 * t), int(20 + 40 * t), int(110 - 30 * t)))
    d.ellipse((120, 70, 300, 250), fill=(255, 150, 60))
    for i in range(7):
        d.rectangle((0, 260 + i * 20, 400, 268 + i * 20), fill=(20, 10, 40))
    image = image.filter(ImageFilter.GaussianBlur(1.2))
    out = io.BytesIO()
    image.save(out, "PNG")
    return out.getvalue()


class FakeAlbum(Mode):
    def __init__(self):
        super().__init__("album_art")
        self.settings = AlbumArtSettings(palette_mode="Three colors", music_reactive=True)
        self._cover = cover()

    def update_settings(self, s):
        self.settings = s

    def current(self):
        return Track()

    def artwork(self):
        return self._cover

    def diagnostics(self):
        return {"current_rgb": (238, 110, 70), "extracted_palette": ((238, 110, 70), (160, 40, 110), (60, 30, 120))}


def build(tmp: Path):
    coordinator = FakeCoordinator()
    scenes_mode = ScenesMode(coordinator.light_service, BUILTIN_SCENES[0])
    music, album = FakeMusic(), FakeAlbum()
    manager = ModeManager([coordinator, scenes_mode, music, album])
    store = LightProfileStore(tmp)
    store.save_profile(name="Desk batten", device_id="bf0123456789abcdef", local_key="0123456789abcdef", ip_address="192.168.1.3", protocol="3.5")
    controller = AppController(
        coordinator, manager, music, album, scenes_mode, list(BUILTIN_SCENES), profile_store=store,
        settings_path=tmp / "ambient-settings.json", preferences_path=tmp / "ui.json", scenes_path=tmp / "scenes.json",
        monitor_options=[(1, "Display 1 — 2940×1912"), (2, "Display 2 — 2560×1440")],
    )
    controller.saved_colours = [(64, 255, 230), (255, 168, 64), (255, 96, 170)]
    return controller, coordinator


def main(out: str) -> None:
    from screensync.gui.window import MainWindow

    out_dir = Path(out)
    out_dir.mkdir(parents=True, exist_ok=True)
    app = QApplication.instance() or QApplication(sys.argv)
    apply_theme(app)
    tmp = Path(tempfile.mkdtemp())
    controller, coordinator = build(tmp)
    window = MainWindow(controller)
    window.resize(1040, 860)
    window.show()

    def settle(n=40):
        import time
        for _ in range(n):
            controller.poll()
            app.processEvents()
            time.sleep(0.03)

    def shot(name):
        settle()
        window.grab().save(str(out_dir / f"{name}.png"))
        print("wrote", name)

    controller.manual_rgb = (255, 96, 170)
    window.show_mode("off")
    window.views["off"].rebuild_saved()
    shot("colour")
    controller.switch_mode("screen")
    window.show_mode("screen")
    shot("screen")
    from screensync.gui.controls import Disclosure
    window.views["screen"].findChild(Disclosure).set_expanded(True)
    settle(5)
    window.views["screen"].verticalScrollBar().setValue(10000)
    shot("screen-fine-tune")
    controller.switch_mode("music")
    coordinator.rgb = (255, 35, 165)
    window.show_mode("music")
    shot("music")
    controller.switch_mode("album_art")
    coordinator.rgb = (238, 110, 70)
    window.show_mode("album_art")
    shot("album-art")
    controller.select_scene("Aurora")
    controller.switch_mode("scenes")
    window.show_mode("scenes")
    shot("scenes")
    controller.switch_mode("off")
    window.open_settings("light")
    shot("settings-light")
    window.settings.show_tab("calibration")
    shot("settings-calibrate")
    window.settings.show_tab("diagnostics")
    shot("settings-diagnostics")
    window.show_mode("off")
    controller.power(False)
    shot("light-off")
    coordinator.bulbs = []
    window.update_light_state()
    shot("welcome")


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "/tmp/tuyasync-shots")
