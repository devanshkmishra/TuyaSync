"""Album Art: the light takes its colours from the Spotify cover."""

from __future__ import annotations

from PySide6.QtCore import QPointF, QRectF, Qt
from PySide6.QtGui import QColor, QImage, QPainter, QPainterPath, QPixmap
from PySide6.QtWidgets import QHBoxLayout, QVBoxLayout, QWidget

from screensync.gui import glyphs, style
from screensync.gui.controller import ALBUM_PALETTES, COLOUR_RESPONSES, AppController
from screensync.gui.controls import Chip, RangeSlider, Surface, Tile, TileGroup, label, qcolor
from screensync.gui.views.common import Field, ModeHeader, View, grid, pct, slider_field
from screensync.gui.views.music import RESPONSE_NAMES, response_preview


class Artwork(QWidget):
    """The cover, glowing in the colour the light is showing."""

    def __init__(self, size: int = 168):
        super().__init__()
        self._size = size
        self.setFixedSize(size + 48, size + 48)
        self._pixmap: QPixmap | None = None
        self._glow = QColor(0, 0, 0, 0)
        self._key = None

    def set_artwork(self, data: bytes | None) -> None:
        key = hash(data) if data else None
        if key == self._key:
            return
        self._key = key
        self._pixmap = None
        if data:
            image = QImage.fromData(data)
            if not image.isNull():
                self._pixmap = QPixmap.fromImage(image)
        self.update()

    def set_glow(self, rgb, active: bool) -> None:
        self._glow = qcolor(rgb, 150 if active else 0)
        self.update()

    def paintEvent(self, _event) -> None:  # noqa: N802
        p = QPainter(self)
        p.setRenderHint(QPainter.RenderHint.Antialiasing)
        p.setRenderHint(QPainter.RenderHint.SmoothPixmapTransform)
        rect = QRectF(24, 24, self._size, self._size)
        if self._glow.alpha():
            p.setPen(Qt.PenStyle.NoPen)
            for spread in range(22, 0, -2):
                c = QColor(self._glow)
                c.setAlpha(int(self._glow.alpha() * 0.08 * (1 - spread / 24)))
                p.setBrush(c)
                p.drawRoundedRect(rect.adjusted(-spread, -spread, spread, spread), 16 + spread, 16 + spread)
        path = QPainterPath()
        path.addRoundedRect(rect, 14, 14)
        p.setClipPath(path)
        if self._pixmap is None:
            p.fillRect(rect, QColor(style.SURFACE_2))
            s = 44
            glyphs.paint(p, "disc", QRectF(rect.center().x() - s / 2, rect.center().y() - s / 2, s, s), QColor(style.TEXT_3))
        else:
            ratio = self.devicePixelRatioF()
            scaled = self._pixmap.scaled(int(rect.width() * ratio), int(rect.height() * ratio), Qt.AspectRatioMode.KeepAspectRatioByExpanding, Qt.TransformationMode.SmoothTransformation)
            scaled.setDevicePixelRatio(ratio)
            p.drawPixmap(rect.topLeft(), scaled)


class PaletteStrip(QWidget):
    def __init__(self):
        super().__init__()
        self.setFixedHeight(14)
        self.colours = []

    def set_colours(self, colours) -> None:
        self.colours = list(colours)
        self.update()

    def paintEvent(self, _event) -> None:  # noqa: N802
        if not self.colours:
            return
        p = QPainter(self)
        p.setRenderHint(QPainter.RenderHint.Antialiasing)
        n = len(self.colours)
        gap = 6
        w = (min(self.width(), 260) - gap * (n - 1)) / n
        for i, c in enumerate(self.colours):
            p.setPen(Qt.PenStyle.NoPen)
            p.setBrush(qcolor(c))
            p.drawRoundedRect(QRectF(i * (w + gap), 0, w, 14), 7, 7)


def dots(count: int):
    def paint(p: QPainter, r: QRectF, on: bool) -> None:
        colours = [(255, 80, 120), (90, 140, 255), (255, 190, 60)][:count]
        radius = min(r.height() / 2 - 2, 11)
        total = count * radius * 2 + (count - 1) * 6
        x = r.center().x() - total / 2 + radius
        p.setPen(Qt.PenStyle.NoPen)
        for c in colours:
            p.setBrush(qcolor(c, 255 if on else 150))
            p.drawEllipse(QPointF(x, r.center().y()), radius, radius)
            x += radius * 2 + 6

    return paint


class AlbumView(View):
    def __init__(self, controller: AppController):
        super().__init__()
        self.controller = controller
        a = controller.album
        self.header = ModeHeader(controller, "album_art", "Album Art")
        self.add(self.header)
        if controller.album_art_mode is None:
            self.header.play.setEnabled(False)

        now = Surface(padding=18, spacing=0)
        row = QHBoxLayout()
        row.setSpacing(18)
        self.artwork = Artwork()
        row.addWidget(self.artwork)
        text = QVBoxLayout()
        text.setSpacing(6)
        text.addStretch(1)
        self.track = label("", "track")
        self.track.setWordWrap(True)
        self.meta = label("", "muted")
        self.meta.setWordWrap(True)
        self.palette_strip = PaletteStrip()
        text.addWidget(self.track)
        text.addWidget(self.meta)
        text.addSpacing(10)
        text.addWidget(self.palette_strip)
        text.addStretch(1)
        row.addLayout(text, 1)
        now.add(row)
        self.add(now)

        main = Surface(padding=22, spacing=18)
        top = QHBoxLayout()
        top.setSpacing(20)
        names = {"Single color": 1, "Two colors": 2, "Three colors": 3}
        self.palette = TileGroup([Tile(key, str(names[key]), dots(names[key]), height=72, tooltip=key) for key in ALBUM_PALETTES], a.palette_mode)
        self.palette.changed.connect(lambda key: controller.update_album(palette_mode=key))
        top.addWidget(Field("Colours", self.palette), 3, Qt.AlignmentFlag.AlignTop)
        self.range = RangeSlider(0, 100, a.minimum_brightness * 100, a.maximum_brightness * 100, name="Brightness range")
        self.range.committed.connect(lambda lo, hi: controller.update_album(minimum_brightness=lo / 100, maximum_brightness=hi / 100))
        top.addWidget(Field("Brightness", self.range), 4, Qt.AlignmentFlag.AlignTop)
        main.add(top)
        main.add(grid([
            self._slider("intensity", "Intensity", 10, 100),
            self._slider("paused_intensity", "Paused", 0, 100),
        ]))

        self.reactive = Chip("wave", "React to beats", a.music_reactive)
        self.reactive.toggled.connect(self._reactive)
        main.add(self.reactive)
        beat = QWidget()
        beat_layout = QHBoxLayout(beat)
        beat_layout.setContentsMargins(0, 0, 0, 0)
        beat_layout.setSpacing(20)
        self.response = TileGroup([Tile(key, RESPONSE_NAMES[key], response_preview(key), height=72) for key in COLOUR_RESPONSES], a.colour_response)
        self.response.changed.connect(lambda key: controller.update_album(colour_response=key))
        beat_layout.addWidget(Field("On the beat", self.response), 2)
        beat_layout.addWidget(grid([self._slider("reactivity", "Reactivity", 10, 100), self._slider("beat_impact", "Beat", 0, 100)]), 3)
        self.beat = beat
        main.add(beat)
        self.add(main)
        self.finish()
        self.beat.setVisible(a.music_reactive)

    def _slider(self, key, title, minimum, maximum) -> Field:
        return slider_field(title, minimum, maximum, getattr(self.controller.album, key) * 100, 1, pct, lambda v, k=key: self.controller.update_album(**{k: v / 100}))

    def _reactive(self, checked: bool) -> None:
        self.controller.update_album(music_reactive=checked)
        self.beat.setVisible(checked)

    def on_mode(self, mode: str) -> None:
        self.header.set_running(mode == "album_art")

    def refresh(self, snapshot: dict, info: dict) -> None:
        mode = self.controller.album_art_mode
        if mode is None:
            self.header.set_status("Spotify isn't readable on this computer")
            self.track.setText("—")
            self.meta.setText("")
            return
        if not self.isVisible():
            return
        running = self.controller.active_mode == "album_art"
        current = mode.current()
        diagnostics = mode.diagnostics()
        rgb = tuple(int(v) for v in diagnostics.get("current_rgb", diagnostics.get("extracted_rgb", (128, 128, 128))))
        palette = [tuple(int(c) for c in colour) for colour in diagnostics.get("extracted_palette", (rgb,))]
        self.palette_strip.set_colours(palette if current.has_track else [])
        self.artwork.set_glow(rgb, running and current.has_track)
        try:
            self.artwork.set_artwork(mode.artwork() if current.has_track else None)
        except Exception:
            self.artwork.set_artwork(None)
        if current.has_track:
            self.track.setText(current.title or "Untitled")
            self.meta.setText(" · ".join(part for part in (current.artist, current.album) if part))
            self.header.set_status("Spotify  ·  playing" if current.is_playing else "Spotify  ·  paused")
        else:
            self.track.setText("Nothing playing")
            self.meta.setText("Spotify")
            self.header.set_status("Spotify")
