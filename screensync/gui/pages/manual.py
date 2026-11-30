"""Manual control: the light does exactly what you pick."""

from __future__ import annotations

from PySide6.QtCore import QPoint, Qt
from PySide6.QtGui import QColor
from PySide6.QtWidgets import QColorDialog, QHBoxLayout, QMenu

from screensync.gui.controller import MODE_LABELS, AppController
from screensync.gui.icons import icon
from screensync.gui.pages.common import ModeHero, pct
from screensync.gui.widgets import Card, Page, PaletteStrip, SliderRow, Swatch, button, hbox, label

PRESETS = (
    (255, 55, 55),
    (255, 120, 30),
    (255, 190, 40),
    (40, 215, 110),
    (30, 210, 220),
    (35, 120, 255),
    (130, 70, 255),
    (255, 70, 190),
    (255, 255, 255),
)


def _kelvin_preview(value: float) -> tuple[int, int, int]:
    """Approximate the white LEDs' tone for the preview (0 = warm, 1000 = cool)."""
    warm, cool = (255, 176, 92), (205, 225, 255)
    mix = max(0.0, min(1.0, value / 1000))
    return tuple(round(a + (b - a) * mix) for a, b in zip(warm, cool))


class ManualPage(Page):
    def __init__(self, controller: AppController):
        super().__init__("Manual", "No automatic mode is running. Set the light yourself, or start a mode from the sidebar.")
        self.controller = controller
        self._kind = "colour"

        self.hero = ModeHero(controller, "off")
        self.hero.action.hide()
        self.hero.badge.hide()
        on = button("  Turn on", "primary", lambda: controller.power(True))
        on.setIcon(icon("power", "#FFFFFF", 16))
        off = button("Turn off", None, lambda: controller.power(False))
        self.hero.secondary_actions.insertWidget(1, on)
        self.hero.secondary_actions.insertWidget(2, off)
        self.add(self.hero)

        colour = Card("Colour", "Picking a colour stops any running mode.")
        swatches = QHBoxLayout()
        swatches.setSpacing(8)
        self.swatches: list[Swatch] = []
        for rgb in PRESETS:
            swatch = Swatch(rgb, 36)
            swatch.clicked.connect(lambda _checked=False, value=rgb: self._pick(value))
            self.swatches.append(swatch)
            swatches.addWidget(swatch)
        swatches.addSpacing(6)
        swatches.addWidget(button("Custom…", None, self._custom))
        swatches.addStretch(1)
        colour.body.addLayout(swatches)

        colour.add(label("Saved colours", "hint"))
        self.saved_row = QHBoxLayout()
        self.saved_row.setSpacing(8)
        colour.body.addLayout(self.saved_row)
        self.saved_swatches: list[Swatch] = []
        self.saved_empty = label(
            "Nothing saved yet. While Screen, Music, Album Art or a scene is running, "
            "press Save colour to keep the colour you like here. Right-click a saved colour to remove it.",
            "hint",
            wrap=True,
        )
        colour.add(self.saved_empty)
        self._build_saved()
        controller.savedColoursChanged.connect(self._build_saved)

        self.brightness = SliderRow("Brightness", None, 1, 100, controller.manual_brightness, 1, pct)
        self.brightness.valueChanged.connect(self._preview)
        self.brightness.committed.connect(self._brightness)
        colour.add(self.brightness)
        self.add(colour)

        white = Card("White light", "Uses the dedicated white LEDs instead of mixing RGB.")
        self.temperature = SliderRow("Colour temperature", None, 0, 1000, controller.manual_temperature, 10, self._temperature_text)
        self.temperature.valueChanged.connect(lambda _value: self._preview())
        self.temperature.committed.connect(lambda value: self._white(temperature=value))
        white.add(self.temperature)
        white.add(PaletteStrip((_kelvin_preview(0), _kelvin_preview(500), _kelvin_preview(1000)), height=8))
        white.add(hbox(button("Use white light", None, lambda: self._white()), None))
        self.add(white)
        self.finish()

        controller.manualResult.connect(self._result)
        self._select_swatch(controller.manual_rgb)
        self._preview()

    @staticmethod
    def _temperature_text(value: float) -> str:
        if value < 250:
            tone = "Warm"
        elif value > 750:
            tone = "Cool"
        else:
            tone = "Neutral"
        return f"{tone} · {value:.0f}"

    def _build_saved(self) -> None:
        while self.saved_row.count():
            item = self.saved_row.takeAt(0)
            widget = item.widget()
            if widget is not None:
                widget.hide()
                widget.setParent(None)
                widget.deleteLater()
        self.saved_swatches = []
        for rgb in self.controller.saved_colours:
            swatch = Swatch(rgb, 36)
            swatch.setToolTip(f"#{rgb[0]:02X}{rgb[1]:02X}{rgb[2]:02X} · right-click to remove")
            swatch.clicked.connect(lambda _checked=False, value=rgb: self._pick(value))
            swatch.setContextMenuPolicy(Qt.ContextMenuPolicy.CustomContextMenu)
            swatch.customContextMenuRequested.connect(lambda pos, value=rgb, widget=swatch: self._saved_menu(value, widget, pos))
            self.saved_swatches.append(swatch)
            self.saved_row.addWidget(swatch)
        if self.controller.saved_colours:
            self.saved_row.addSpacing(6)
        self.saved_row.addWidget(button("Save this colour", None, self._save_manual))
        self.saved_row.addStretch(1)
        self.saved_empty.setVisible(not self.controller.saved_colours)
        self._select_swatch(self.controller.manual_rgb if self._kind == "colour" else (-1, -1, -1))

    def _saved_menu(self, rgb, widget, pos: QPoint) -> None:
        menu = QMenu(self)
        menu.addAction("Use this colour", lambda: self._pick(rgb))
        menu.addAction("Remove from saved colours", lambda: self.controller.remove_saved_colour(rgb))
        menu.exec(widget.mapToGlobal(pos))

    def _save_manual(self) -> None:
        self.controller.save_colour(self.controller.manual_rgb)

    def _select_swatch(self, rgb) -> None:
        for swatch in self.swatches + self.saved_swatches:
            swatch.setChecked(tuple(swatch.rgb) == tuple(rgb))

    def _preview(self, *_args) -> None:
        rgb = self.controller.manual_rgb if self._kind == "colour" else _kelvin_preview(self.temperature.value())
        level = self.brightness.value() / 100
        self.hero.orb.set_state(rgb, 0.25 + 0.75 * level, True)
        if self._kind == "colour":
            text = "Colour · #%02X%02X%02X" % tuple(self.controller.manual_rgb)
        else:
            text = f"White light · {self._temperature_text(self.temperature.value())}"
        self.hero.set_text("Manual control", f"{text} · {level * 100:.0f}% brightness")

    def _pick(self, rgb) -> None:
        self._kind = "colour"
        self._select_swatch(rgb)
        self.controller.set_manual_colour(rgb, self.brightness.value())
        self._preview()

    def _custom(self) -> None:
        colour = QColorDialog.getColor(QColor(*self.controller.manual_rgb), self, "Choose a colour")
        if colour.isValid():
            self._pick((colour.red(), colour.green(), colour.blue()))

    def _brightness(self, value: float) -> None:
        if self._kind == "colour":
            self.controller.set_manual_colour(brightness=value)
        else:
            self.controller.set_manual_white(brightness=value)

    def _white(self, temperature: float | None = None) -> None:
        self._kind = "white"
        self._select_swatch((-1, -1, -1))
        self.controller.set_manual_white(self.brightness.value(), temperature if temperature is not None else self.temperature.value())
        self._preview()

    def _result(self, ok: bool, detail: str) -> None:
        if not ok:
            self.controller.notice.emit(f"The light didn't respond ({detail}).", "error")

    def refresh(self, _snapshot: dict, _info: dict) -> None:
        pass

    def on_mode(self, mode: str) -> None:
        if mode == "off":
            self.subtitle_label.setText("No automatic mode is running. Set the light yourself, or start a mode from the sidebar.")
        else:
            self.subtitle_label.setText(f"{MODE_LABELS[mode]} is running. Choosing a colour or white light here will stop it.")
