"""Screen: the light follows the display."""

from __future__ import annotations

from PySide6.QtCore import QPointF, QRectF, Qt
from PySide6.QtGui import QColor, QPainter, QPainterPath, QPen
from PySide6.QtWidgets import QHBoxLayout, QWidget

from screensync.gui import style
from screensync.gui.controller import ALGORITHM_GUIDE, PRIMARY_ALGORITHMS, RESPONSE_GUIDE, AppController
from screensync.gui.controls import Chip, Disclosure, Segments, Surface, Tile, TileGroup, TrackSlider, button, caption
from screensync.gui.views.common import Field, ModeHeader, View, grid, pct, seconds, slider_field, times

SKY, SUN, HILL = QColor(40, 90, 220), QColor(255, 150, 40), QColor(30, 170, 120)


def _scene(p: QPainter, r: QRectF, focus: str, on: bool) -> None:
    """A tiny screen frame: sky, sun, hill, and a grey subtitle line."""
    path = QPainterPath()
    path.addRoundedRect(r, 6, 6)
    p.save()
    p.setClipPath(path)
    p.fillRect(r, SKY.darker(115))
    p.setPen(Qt.PenStyle.NoPen)
    p.setBrush(HILL)
    p.drawEllipse(QRectF(r.left() - r.width() * 0.2, r.bottom() - r.height() * 0.35, r.width() * 0.9, r.height() * 0.7))
    p.setBrush(SUN)
    p.drawEllipse(QPointF(r.left() + r.width() * 0.7, r.top() + r.height() * 0.38), r.height() * 0.2, r.height() * 0.2)
    p.setBrush(QColor(200, 200, 200))
    p.drawRoundedRect(QRectF(r.center().x() - r.width() * 0.22, r.bottom() - r.height() * 0.2, r.width() * 0.44, r.height() * 0.08), 2, 2)
    shade = QColor(9, 9, 11, 185)
    if focus == "edge":
        inner = r.adjusted(r.width() * 0.2, r.height() * 0.22, -r.width() * 0.2, -r.height() * 0.22)
        p.setBrush(shade)
        p.drawRoundedRect(inner, 4, 4)
    elif focus == "dominant":
        hole = QPainterPath()
        hole.addRect(r)
        sun = QPainterPath()
        sun.addEllipse(QPointF(r.left() + r.width() * 0.7, r.top() + r.height() * 0.38), r.height() * 0.24, r.height() * 0.24)
        p.setBrush(shade)
        p.drawPath(hole.subtracted(sun))
    elif focus == "average":
        p.fillRect(r, QColor(70, 110, 160, 225))
    elif focus == "rich":
        p.setBrush(shade)
        p.drawRoundedRect(QRectF(r.center().x() - r.width() * 0.24, r.bottom() - r.height() * 0.24, r.width() * 0.48, r.height() * 0.16), 2, 2)
    p.restore()
    p.setPen(QPen(QColor(255, 255, 255, 60 if on else 25), 1))
    p.setBrush(Qt.BrushStyle.NoBrush)
    p.drawRoundedRect(r, 6, 6)


def _curve(kind: str):
    def paint(p: QPainter, r: QRectF, on: bool) -> None:
        r = r.adjusted(6, 4, -6, -4)
        path = QPainterPath(QPointF(r.left(), r.bottom()))
        if kind == "Responsive":
            path.cubicTo(QPointF(r.left() + r.width() * 0.12, r.top()), QPointF(r.left() + r.width() * 0.18, r.top()), QPointF(r.right(), r.top()))
        elif kind == "Balanced":
            path.cubicTo(QPointF(r.left() + r.width() * 0.35, r.bottom()), QPointF(r.left() + r.width() * 0.35, r.top()), QPointF(r.right(), r.top()))
        else:
            path.cubicTo(QPointF(r.left() + r.width() * 0.6, r.bottom()), QPointF(r.left() + r.width() * 0.5, r.top()), QPointF(r.right(), r.top()))
        p.setPen(QPen(QColor(style.LINE_STRONG), 1, Qt.PenStyle.DashLine))
        p.drawLine(QPointF(r.left(), r.top()), QPointF(r.right(), r.top()))
        p.setPen(QPen(QColor(style.ON if on else style.TEXT_2), 2.4, Qt.PenStyle.SolidLine, Qt.PenCapStyle.RoundCap))
        p.setBrush(Qt.BrushStyle.NoBrush)
        p.drawPath(path)

    return paint


FOCUS = {"Saturated": "rich", "Edge": "edge", "Vibrant": "dominant", "Legacy": "average"}


class DisplayPicker(QWidget):
    """One small monitor per display; the chosen one is lit."""

    def __init__(self, options, selected: int, on_pick):
        super().__init__()
        layout = QHBoxLayout(self)
        layout.setContentsMargins(0, 0, 0, 0)
        layout.setSpacing(8)
        self.tiles = {}
        for index, text in options:
            number = str(index)
            resolution = text.split("—")[-1].strip() if "—" in text else ""

            def paint(p: QPainter, r: QRectF, on: bool, n=number) -> None:
                screen = QRectF(r.center().x() - 22, r.top() + 2, 44, 28)
                p.setPen(QPen(QColor(style.ON if on else style.TEXT_3), 1.6))
                p.setBrush(QColor(style.ON if on else style.SURFACE_2))
                p.drawRoundedRect(screen, 4, 4)
                p.drawLine(QPointF(screen.center().x(), screen.bottom()), QPointF(screen.center().x(), screen.bottom() + 5))
                p.setPen(QColor(style.ON_TEXT if on else style.TEXT_2))
                font = p.font()
                font.setPixelSize(13)
                font.setWeight(font.Weight.Bold)
                p.setFont(font)
                p.drawText(screen, Qt.AlignmentFlag.AlignCenter, n)

            tile = Tile(str(index), resolution or text, paint, height=86, tooltip=text)
            tile.setFixedWidth(108)
            tile.clicked.connect(lambda _c=False, i=index: on_pick(i))
            layout.addWidget(tile)
            self.tiles[index] = tile
        layout.addStretch(1)
        self.select(selected)

    def select(self, index: int) -> None:
        for i, tile in self.tiles.items():
            tile.setChecked(i == index)


class ScreenView(View):
    def __init__(self, controller: AppController):
        super().__init__()
        self.controller = controller
        s = controller.screen
        self.sliders: dict[str, TrackSlider] = {}
        self.chips: dict[str, Chip] = {}

        self.header = ModeHeader(controller, "screen", "Screen")
        self.add(self.header)

        main = Surface(padding=22, spacing=18)
        self.displays = DisplayPicker(controller.monitor_options, s.monitor_index, lambda i: controller.update_screen(monitor_index=i))
        main.add(Field("Display", self.displays))

        tiles = [
            Tile(key, ALGORITHM_GUIDE[key][0], lambda p, r, on, f=FOCUS[key]: _scene(p, r, f, on), height=104, tooltip=ALGORITHM_GUIDE[key][1])
            for key in PRIMARY_ALGORITHMS
        ]
        self.algorithm = TileGroup(tiles, s.algorithm)
        self.algorithm.changed.connect(lambda key: controller.update_screen(algorithm=key))
        main.add(Field("Style", self.algorithm))

        curves = [Tile(key, RESPONSE_GUIDE[key][0], _curve(key), height=84, tooltip=RESPONSE_GUIDE[key][1]) for key in RESPONSE_GUIDE]
        self.response = TileGroup(curves, s.response_profile)
        self.response.changed.connect(lambda key: controller.update_screen(response_profile=key))

        self.max_brightness = TrackSlider(10, 100, s.maximum_brightness, 1, glyph="sun", fmt=pct, height=44, name="Maximum brightness")
        self.max_brightness.committed.connect(lambda v: controller.update_screen(maximum_brightness=v))
        self.sliders["maximum_brightness"] = self.max_brightness

        row = QHBoxLayout()
        row.setSpacing(20)
        row.addWidget(Field("Response", self.response), 3, Qt.AlignmentFlag.AlignTop)
        row.addWidget(Field("Brightness", self.max_brightness), 2, Qt.AlignmentFlag.AlignTop)
        main.add(row)

        chips = QHBoxLayout()
        chips.setSpacing(8)
        for key, glyph, text, tip in (
            ("ignore_black_bars", "bars", "Black bars", "Ignore letterbox bars"),
            ("reduce_static_ui", "layers", "Subtitles & UI", "Down-weight subtitles and static windows"),
            ("turn_off_on_black", "moon", "Off on black", "Turn off during long black scenes"),
            ("use_dedicated_white", "bulb", "White LEDs", "Use the white LEDs for neutral scenes"),
        ):
            chip = Chip(glyph, text, bool(getattr(s, key)), tip)
            chip.toggled.connect(lambda checked, k=key: controller.update_screen(**{k: checked}))
            chips.addWidget(chip)
            self.chips[key] = chip
        chips.addStretch(1)
        main.add(chips)
        self.add(main)

        self.add(Disclosure("Fine-tune", self._fine_tune()))
        self.finish()
        controller.screenSettingsChanged.connect(self.sync)

    def _slider(self, key, title, minimum, maximum, step, fmt) -> Field:
        field = slider_field(title, minimum, maximum, getattr(self.controller.screen, key), step, fmt, lambda v, k=key: self.controller.update_screen(**{k: v}))
        self.sliders[key] = field.control
        return field

    def _fine_tune(self) -> QWidget:
        c = self.controller
        s = c.screen
        body = Surface(padding=22, spacing=18, fill=style.SURFACE)
        n = lambda v: f"{v:.0f}"  # noqa: E731
        body.add(caption("Motion"))
        body.add(grid([
            self._slider("minimum_brightness", "Floor", 0, 50, 1, pct),
            self._slider("brightness_gamma", "Curve", 0.4, 2.5, 0.05, lambda v: f"{v:.2f}"),
            self._slider("brightness_attack", "Brighten", 0.01, 1.0, 0.01, seconds),
            self._slider("brightness_release", "Dim", 0.05, 2.0, 0.05, seconds),
            self._slider("color_smoothing", "Colour settle", 0.01, 1.2, 0.01, seconds),
            self._slider("color_deadband", "Deadband", 0, 30, 1, n),
            self._slider("update_rate", "Max rate", 1, 15, 1, lambda v: f"{v:.0f} Hz"),
        ]))
        body.add(caption("Dark scenes"))
        body.add(grid([
            self._slider("black_scene_threshold", "Black level", 0, 60, 1, n),
            self._slider("black_bar_threshold", "Bar level", 0, 60, 1, n),
            self._slider("black_off_delay", "Off after", 1, 20, 0.5, lambda v: f"{v:.1f} s"),
        ]))
        body.add(caption("Overlays & white"))
        body.add(grid([
            self._slider("static_ui_weight", "Static content", 0.05, 1.0, 0.05, times),
            self._slider("white_background_weight", "White pages", 0.02, 1.0, 0.02, times),
            self._slider("white_enter_delay", "White after", 0.2, 2.0, 0.1, lambda v: f"{v:.1f} s"),
            self._slider("white_exit_delay", "Colour after", 0.1, 1.5, 0.1, lambda v: f"{v:.1f} s"),
        ]))
        self.analysis = Segments([("64", "64 px"), ("96", "96 px")], str(s.analysis_width))
        self.analysis.changed.connect(lambda v: c.update_screen(analysis_width=int(v)))
        self.transport = Segments([("DP28", "Gradient"), ("DP24", "Direct")], s.output_transport)
        self.transport.changed.connect(lambda v: c.update_screen(output_transport=v))
        self.analysis.setToolTip("Analysis resolution")
        self.transport.setToolTip("How colour is sent to the light")
        row = QHBoxLayout()
        row.setSpacing(20)
        row.addWidget(Field("Detail", self.analysis), 1)
        row.addWidget(Field("Output", self.transport), 1)
        body.add(row)
        reset = button("Defaults", "ghost", self._reset, glyph="reset")
        body.add(reset)
        return body

    def _reset(self) -> None:
        from PySide6.QtWidgets import QMessageBox

        if QMessageBox.question(self.window(), "Reset Screen", "Put every Screen setting back to its default?") == QMessageBox.StandardButton.Yes:
            self.controller.reset_screen_defaults()

    def sync(self) -> None:
        s = self.controller.screen
        for key, slider in self.sliders.items():
            slider.setValue(getattr(s, key))
        for key, chip in self.chips.items():
            chip.blockSignals(True)
            chip.setChecked(bool(getattr(s, key)))
            chip.blockSignals(False)
        self.displays.select(s.monitor_index)
        self.algorithm.select(s.algorithm)
        self.response.select(s.response_profile)
        self.analysis.select(str(s.analysis_width))
        self.transport.select(s.output_transport)

    def on_mode(self, mode: str) -> None:
        self.header.set_running(mode == "screen")

    def refresh(self, snapshot: dict, info: dict) -> None:
        running = self.controller.active_mode == "screen"
        display = self.controller.monitor_label()
        if running and snapshot.get("is_black"):
            self.header.set_status(f"{display}  ·  black scene")
        elif running:
            self.header.set_status(f"{display}  ·  {float(snapshot.get('lighting_hz', 0.0)):.1f} Hz")
        else:
            self.header.set_status(display)


