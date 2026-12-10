"""Colour: set the light by hand."""

from __future__ import annotations

from PySide6.QtWidgets import QHBoxLayout, QVBoxLayout, QWidget

from screensync.gui.controller import AppController
from screensync.gui.controls import ColourWheel, Surface, Swatch, TrackSlider, caption, kelvin_rgb
from screensync.gui.views.common import View, pct

PRESETS = (
    (255, 59, 48),
    (255, 149, 0),
    (255, 214, 10),
    (52, 199, 89),
    (0, 199, 190),
    (10, 132, 255),
    (94, 92, 230),
    (191, 90, 242),
    (255, 55, 95),
)


def temperature_text(value: float) -> str:
    kelvin = 2700 + (6500 - 2700) * value / 1000
    return f"{round(kelvin / 100) * 100:.0f} K"


class SwatchRow(QWidget):
    def __init__(self):
        super().__init__()
        self.layout_ = QHBoxLayout(self)
        self.layout_.setContentsMargins(0, 0, 0, 0)
        self.layout_.setSpacing(6)

    def clear(self) -> None:
        while self.layout_.count():
            item = self.layout_.takeAt(0)
            if item.widget():
                item.widget().deleteLater()

    def add(self, widget) -> None:
        self.layout_.addWidget(widget)

    def finish(self) -> None:
        self.layout_.addStretch(1)


class ColourView(View):
    def __init__(self, controller: AppController):
        super().__init__()
        self.controller = controller

        panel = Surface(padding=24, spacing=0)
        row = QHBoxLayout()
        row.setSpacing(32)
        self.wheel = ColourWheel(232)
        self.wheel.picked.connect(lambda rgb: controller.set_manual_colour(rgb))
        row.addWidget(self.wheel)

        side = QVBoxLayout()
        side.setSpacing(14)
        self.brightness = TrackSlider(1, 100, controller.manual_brightness, 1, glyph="sun", fmt=pct, height=44, name="Brightness")
        self.brightness.committed.connect(controller.set_manual_brightness)
        self.temperature = TrackSlider(0, 1000, controller.manual_temperature, 10, glyph="thermo", fmt=temperature_text, gradient=lambda t: kelvin_rgb(t), height=44, name="White temperature")
        self.temperature.committed.connect(lambda v: controller.set_manual_white(temperature=v))
        side.addWidget(self.brightness)
        side.addWidget(self.temperature)
        side.addSpacing(6)

        self.presets = SwatchRow()
        self.white = Swatch(kind="white", size=36)
        self.white.clicked.connect(lambda: controller.set_manual_white())
        self.presets.add(self.white)
        self.preset_swatches = []
        for rgb in PRESETS:
            swatch = Swatch(rgb, size=36)
            swatch.clicked.connect(lambda _c=False, c=rgb: controller.set_manual_colour(c))
            self.presets.add(swatch)
            self.preset_swatches.append(swatch)
        self.presets.finish()
        side.addWidget(self.presets)
        side.addSpacing(4)
        side.addWidget(caption("Saved"))
        self.saved = SwatchRow()
        side.addWidget(self.saved)
        side.addStretch(1)
        row.addLayout(side, 1)
        panel.add(row)
        self.add(panel)
        self.finish()

        controller.savedColoursChanged.connect(self.rebuild_saved)
        self.rebuild_saved()
        self.sync()

    def rebuild_saved(self) -> None:
        self.saved.clear()
        self.saved_swatches = []
        for rgb in self.controller.saved_colours:
            swatch = Swatch(rgb, size=36, removable=True)
            swatch.clicked.connect(lambda _c=False, c=rgb: self.controller.set_manual_colour(c))
            swatch.removeRequested.connect(self.controller.remove_saved_colour)
            self.saved.add(swatch)
            self.saved_swatches.append(swatch)
        add = Swatch(kind="add", size=36)
        add.clicked.connect(self.save_current)
        self.saved.add(add)
        self.saved.finish()
        self.sync()

    def save_current(self) -> None:
        if self.controller.can_save_current_colour():
            self.controller.save_current_colour()
        elif self.controller.active_mode == "off" and self.controller.manual_kind == "colour":
            self.controller.save_colour(self.controller.manual_rgb)
        else:
            self.controller.save_current_colour()

    def sync(self) -> None:
        c = self.controller
        colour_mode = c.manual_kind == "colour"
        self.wheel.set_rgb(c.manual_rgb if colour_mode else (255, 255, 255))
        self.brightness.setValue(c.manual_brightness)
        self.brightness.set_tint(c.manual_rgb if colour_mode else kelvin_rgb(c.manual_temperature / 1000))
        self.temperature.setValue(c.manual_temperature)
        self.white.set_selected(not colour_mode)
        rgb = tuple(c.manual_rgb)
        for swatch in self.preset_swatches + getattr(self, "saved_swatches", []):
            swatch.set_selected(colour_mode and swatch.rgb == rgb)

    def refresh(self, snapshot: dict, info: dict) -> None:
        pass


