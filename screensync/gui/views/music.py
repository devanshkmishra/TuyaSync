"""Music: the light moves with the computer's audio."""

from __future__ import annotations

from PySide6.QtCore import QRectF, Qt
from PySide6.QtGui import QPainter
from PySide6.QtWidgets import QHBoxLayout

from screensync.gui.controller import COLOUR_RESPONSES, AppController
from screensync.gui.controls import Meters, RangeSlider, Surface, Tile, TileGroup, paint_palette
from screensync.gui.views.common import Field, ModeHeader, View, grid, pct, slider_field
from screensync.modes.music import PALETTES

RESPONSE_NAMES = {"Immediate flash": "Flash", "Smooth blend": "Blend"}


def response_preview(kind: str, colours=((255, 35, 165), (38, 215, 255), (255, 170, 35))):
    """Flash: hard steps between colours. Blend: a soft ramp."""

    def paint(p: QPainter, r: QRectF, on: bool) -> None:
        r = r.adjusted(4, 6, -4, -6)
        p.setOpacity(1.0 if on else 0.6)
        paint_palette(p, r, colours, radius=6, blend=kind != "Immediate flash")
        p.setOpacity(1.0)

    return paint


def palette_preview(colours):
    def paint(p: QPainter, r: QRectF, on: bool) -> None:
        p.setOpacity(1.0 if on else 0.75)
        paint_palette(p, r.adjusted(2, 4, -2, -4), colours, radius=8, blend=True)
        p.setOpacity(1.0)

    return paint


class MusicView(View):
    def __init__(self, controller: AppController):
        super().__init__()
        self.controller = controller
        m = controller.music
        self.header = ModeHeader(controller, "music", "Music")
        self.add(self.header)
        if controller.music_mode is None:
            self.header.play.setEnabled(False)

        live = Surface(padding=22, spacing=0)
        self.meters = Meters(36)
        self.meters.setFixedHeight(84)
        live.add(self.meters)
        self.add(live)

        main = Surface(padding=22, spacing=18)
        tiles = [Tile(name, name, palette_preview(colours), height=82) for name, colours in PALETTES.items()]
        self.palette = TileGroup(tiles, m.palette)
        self.palette.changed.connect(lambda name: controller.update_music(palette=name))
        main.add(Field("Palette", self.palette))

        row = QHBoxLayout()
        row.setSpacing(20)
        responses = [Tile(key, RESPONSE_NAMES[key], response_preview(key), height=82) for key in COLOUR_RESPONSES]
        self.response = TileGroup(responses, m.colour_response)
        self.response.changed.connect(lambda key: controller.update_music(colour_response=key))
        row.addWidget(Field("On the beat", self.response), 2, Qt.AlignmentFlag.AlignTop)
        self.range = RangeSlider(1, 100, m.minimum_brightness * 100, m.maximum_brightness * 100, name="Brightness range")
        self.range.committed.connect(lambda lo, hi: controller.update_music(minimum_brightness=lo / 100, maximum_brightness=hi / 100))
        row.addWidget(Field("Brightness", self.range), 3, Qt.AlignmentFlag.AlignTop)
        main.add(row)

        main.add(grid([
            self._slider("intensity", "Intensity", 10, 100),
            self._slider("reactivity", "Reactivity", 10, 100),
            self._slider("bass_impact", "Beat", 0, 100),
        ], columns=3))
        self.add(main)
        self.finish()

    def _slider(self, key, title, minimum, maximum) -> Field:
        return slider_field(title, minimum, maximum, getattr(self.controller.music, key) * 100, 1, pct, lambda v, k=key: self.controller.update_music(**{k: v / 100}))

    def on_mode(self, mode: str) -> None:
        self.header.set_running(mode == "music")

    def refresh(self, snapshot: dict, info: dict) -> None:
        if self.controller.music_mode is None:
            self.header.set_status("No system audio on this computer")
            return
        running = self.controller.active_mode == "music"
        status = self.controller.music_status() if running else {}
        palette = PALETTES.get(self.controller.music.palette, next(iter(PALETTES.values())))
        self.meters.push(
            float(status.get("normalized_energy", 0.0)),
            float(status.get("beat_strength", 0.0)),
            float(status.get("pulse", 0.0)),
            palette,
            running,
        )
        error = str(status.get("error") or status.get("last_error") or "")
        if error:
            self.header.set_status(error)
        elif running:
            self.header.set_status(f"{self.controller.music.palette}  ·  {int(status.get('beat_count', 0))} beats")
        else:
            self.header.set_status(self.controller.music.palette)


