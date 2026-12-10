"""Scenes: colour sequences the light plays by itself."""

from __future__ import annotations

import math

from PySide6.QtCore import QRectF, Qt, QTimer, Signal
from PySide6.QtGui import QColor, QCursor, QLinearGradient, QPainter, QPainterPath, QPen
from PySide6.QtWidgets import (
    QAbstractButton,
    QDialog,
    QGridLayout,
    QHBoxLayout,
    QLineEdit,
    QMenu,
    QVBoxLayout,
    QWidget,
)

from screensync.gui import glyphs, style
from screensync.gui.controller import AppController
from screensync.gui.controls import Chip, ColourWheel, IconButton, Surface, TrackSlider, button, qcolor
from screensync.gui.views.common import ModeHeader, View, pct
from screensync.scenes import ScenePreset, SceneStop


def scene_colours(scene: ScenePreset) -> list[tuple[int, int, int]]:
    return [tuple(stop.color) for stop in scene.stops] or [(0, 0, 0)]


class SceneCard(QAbstractButton):
    """A scene, shown as its colours flowing. Click to play."""

    editRequested = Signal(str)
    duplicateRequested = Signal(str)
    deleteRequested = Signal(str)

    def __init__(self, scene: ScenePreset | None):
        super().__init__()
        self.scene = scene
        self.setFixedHeight(118)
        self.setMinimumWidth(150)
        self.setCursor(Qt.CursorShape.PointingHandCursor)
        self.setCheckable(True)
        self.playing = False
        self._hover = False
        self._phase = 0.0
        self.setAccessibleName(scene.name if scene else "New scene")
        if scene is not None:
            self.setContextMenuPolicy(Qt.ContextMenuPolicy.CustomContextMenu)
            self.customContextMenuRequested.connect(self._menu)

    def _menu(self, _pos) -> None:
        menu = QMenu(self)
        name = self.scene.name
        if not self.scene.builtin:
            menu.addAction(glyphs.icon("edit", style.TEXT, 16), "Edit", lambda: self.editRequested.emit(name))
        menu.addAction(glyphs.icon("plus", style.TEXT, 16), "Duplicate", lambda: self.duplicateRequested.emit(name))
        if not self.scene.builtin:
            menu.addSeparator()
            menu.addAction(glyphs.icon("trash", style.DANGER, 16), "Delete", lambda: self.deleteRequested.emit(name))
        menu.exec(QCursor.pos())

    def advance(self, step: float) -> None:
        self._phase = (self._phase + step) % 1.0
        self.update()

    def enterEvent(self, _e) -> None:  # noqa: N802
        self._hover = True
        self.update()

    def leaveEvent(self, _e) -> None:  # noqa: N802
        self._hover = False
        self.update()

    def paintEvent(self, _event) -> None:  # noqa: N802
        p = QPainter(self)
        p.setRenderHint(QPainter.RenderHint.Antialiasing)
        r = QRectF(self.rect()).adjusted(1, 1, -1, -1)
        selected = self.isChecked()
        p.setPen(QPen(QColor(style.ON) if selected else QColor(255, 255, 255, 10), 2 if selected else 1))
        p.setBrush(QColor(style.HOVER if self._hover else style.SURFACE))
        p.drawRoundedRect(r, 16, 16)
        if self.scene is None:
            s = 28
            glyphs.paint(p, "plus", QRectF(r.center().x() - s / 2, r.center().y() - s / 2 - 8, s, s), QColor(style.TEXT_2))
            p.setPen(QColor(style.TEXT_2))
            font = p.font()
            font.setPixelSize(12)
            font.setWeight(font.Weight.DemiBold)
            p.setFont(font)
            p.drawText(QRectF(r.left(), r.center().y() + 14, r.width(), 20), Qt.AlignmentFlag.AlignCenter, "New")
            return
        strip = QRectF(r.left() + 12, r.top() + 12, r.width() - 24, r.height() - 52)
        colours = scene_colours(self.scene)
        g = QLinearGradient(strip.left(), 0, strip.right(), 0)
        n = len(colours)
        phase = self._phase if self.playing else 0.0
        for s in range(13):
            t = s / 12
            pos = (t + phase) % 1.0 * n
            i, j = int(pos) % n, (int(pos) + 1) % n
            f = pos - int(pos)
            f = f * f * (3 - 2 * f)
            a, b = colours[i], colours[j] if n > 1 else colours[i]
            g.setColorAt(t, qcolor([a[k] + (b[k] - a[k]) * f for k in range(3)]))
        path = QPainterPath()
        path.addRoundedRect(strip, 10, 10)
        p.setPen(Qt.PenStyle.NoPen)
        p.setBrush(g)
        p.drawPath(path)
        p.setPen(QColor(style.TEXT if selected else style.TEXT_2))
        font = p.font()
        font.setPixelSize(13)
        font.setWeight(font.Weight.DemiBold)
        p.setFont(font)
        name_rect = QRectF(r.left() + 14, r.bottom() - 34, r.width() - 50, 24)
        p.drawText(name_rect, Qt.AlignmentFlag.AlignVCenter | Qt.AlignmentFlag.AlignLeft, self.scene.name)
        if self.playing:
            for k in range(3):
                h = 4 + 8 * abs(math.sin((self._phase * 6 + k * 0.33) * math.pi))
                p.setPen(Qt.PenStyle.NoPen)
                p.setBrush(QColor(style.ON))
                p.drawRoundedRect(QRectF(r.right() - 34 + k * 6, r.bottom() - 22 - h / 2, 3.5, h), 1.5, 1.5)
        elif not self.scene.builtin:
            glyphs.paint(p, "edit", QRectF(r.right() - 32, r.bottom() - 31, 16, 16), QColor(style.TEXT_3))


class ScenesView(View):
    def __init__(self, controller: AppController):
        super().__init__()
        self.controller = controller
        self.header = ModeHeader(controller, "scenes", "Scenes")
        self.add(self.header)
        if controller.scenes_mode is None:
            self.header.play.setEnabled(False)

        self.brightness = TrackSlider(10, 100, controller.scene_brightness, 5, glyph="sun", fmt=pct, height=44, name="Scene brightness")
        self.brightness.committed.connect(controller.set_scene_brightness)
        self.brightness.setFixedWidth(260)
        self.header.side.addWidget(self.brightness)

        self.grid_host = QWidget()
        self.grid = QGridLayout(self.grid_host)
        self.grid.setContentsMargins(0, 0, 0, 0)
        self.grid.setSpacing(12)
        self.add(self.grid_host)
        self.finish()
        self.cards: dict[str, SceneCard] = {}
        self.rebuild()

        self._timer = QTimer(self)
        self._timer.setInterval(50)
        self._timer.timeout.connect(self._animate)
        self._timer.start()
        controller.scenesChanged.connect(self.rebuild)
        controller.sceneSelected.connect(lambda _n: self._mark())

    def rebuild(self) -> None:
        while self.grid.count():
            item = self.grid.takeAt(0)
            if item.widget():
                item.widget().deleteLater()
        self.cards = {}
        items = list(self.controller.scenes) + [None]
        columns = 4
        for i, scene in enumerate(items):
            card = SceneCard(scene)
            if scene is None:
                card.setCheckable(False)
                card.clicked.connect(self.new_scene)
            else:
                card.clicked.connect(lambda _c=False, n=scene.name: self.play(n))
                card.editRequested.connect(self.edit_scene)
                card.duplicateRequested.connect(self.duplicate_scene)
                card.deleteRequested.connect(self.delete_scene)
                self.cards[scene.name] = card
            self.grid.addWidget(card, i // columns, i % columns)
        for c in range(columns):
            self.grid.setColumnStretch(c, 1)
        self._mark()

    def _mark(self) -> None:
        running = self.controller.active_mode == "scenes"
        for name, card in self.cards.items():
            card.setChecked(name == self.controller.scene_name)
            card.playing = running and name == self.controller.scene_name
            card.update()

    def _animate(self) -> None:
        if not self.isVisible():
            return
        for card in self.cards.values():
            if card.playing:
                card.advance(0.004)

    def play(self, name: str) -> None:
        self.controller.select_scene(name)
        if self.controller.active_mode != "scenes":
            self.controller.switch_mode("scenes")
        self._mark()

    def _scene(self, name: str) -> ScenePreset | None:
        return next((s for s in self.controller.scenes if s.name == name), None)

    def new_scene(self) -> None:
        stops = [SceneStop((255, 60, 160), 700, 5), SceneStop((60, 120, 255), 700, 5), SceneStop((40, 220, 200), 700, 5)]
        self._open(ScenePreset(self.controller.unique_scene_name("My scene"), stops, True, builtin=False), None)

    def edit_scene(self, name: str) -> None:
        scene = self._scene(name)
        if scene:
            self._open(scene, name)

    def duplicate_scene(self, name: str) -> None:
        scene = self._scene(name)
        if scene:
            copy = ScenePreset(self.controller.unique_scene_name(scene.name), [SceneStop(tuple(s.color), s.brightness, s.transition_duration, s.hold_duration) for s in scene.stops], scene.loop, builtin=False)
            self._open(copy, None)

    def delete_scene(self, name: str) -> None:
        self.controller.delete_scene(name)

    def _open(self, scene: ScenePreset, previous: str | None) -> None:
        editor = SceneEditor(scene, self.controller.preview_scene, self.window())
        if editor.exec() == QDialog.DialogCode.Accepted:
            self.controller.save_scene(editor.result_scene(), previous)

    def on_mode(self, mode: str) -> None:
        self.header.set_running(mode == "scenes")
        self._mark()

    def refresh(self, snapshot: dict, info: dict) -> None:
        self.header.set_status(self.controller.scene_name or "")


class StopStrip(QWidget):
    """The scene's stops as a row of colours; click one to edit it."""

    picked = Signal(int)

    def __init__(self):
        super().__init__()
        self.setFixedHeight(56)
        self.stops: list[SceneStop] = []
        self.selected = 0
        self.setCursor(Qt.CursorShape.PointingHandCursor)

    def set_stops(self, stops, selected: int) -> None:
        self.stops, self.selected = stops, selected
        self.update()

    def _rects(self):
        n = max(1, len(self.stops))
        gap = 8
        w = (self.width() - gap * (n - 1)) / n
        return [QRectF(i * (w + gap), 4, w, self.height() - 8) for i in range(len(self.stops))]

    def mousePressEvent(self, event) -> None:  # noqa: N802
        for i, rect in enumerate(self._rects()):
            if rect.contains(event.position()):
                self.picked.emit(i)

    def paintEvent(self, _event) -> None:  # noqa: N802
        p = QPainter(self)
        p.setRenderHint(QPainter.RenderHint.Antialiasing)
        for i, (rect, stop) in enumerate(zip(self._rects(), self.stops)):
            colour = qcolor(stop.color)
            p.setPen(QPen(QColor(style.ON), 2.5) if i == self.selected else Qt.PenStyle.NoPen)
            p.setBrush(colour)
            p.drawRoundedRect(rect.adjusted(1, 1, -1, -1), 12, 12)


class SceneEditor(QDialog):
    def __init__(self, scene: ScenePreset, preview, parent=None):
        super().__init__(parent)
        self.setWindowTitle(scene.name)
        self.setModal(True)
        self.setMinimumWidth(620)
        self.stops = [SceneStop(tuple(s.color), s.brightness, s.transition_duration, s.hold_duration) for s in scene.stops] or [SceneStop((255, 255, 255))]
        self.index = 0
        self._preview = preview
        layout = QVBoxLayout(self)
        layout.setContentsMargins(24, 24, 24, 20)
        layout.setSpacing(16)

        top = QHBoxLayout()
        self.name = QLineEdit(scene.name)
        self.name.setPlaceholderText("Name")
        self.name.setStyleSheet("font-size: 18px; font-weight: 650; padding: 10px 12px;")
        top.addWidget(self.name, 1)
        self.loop = Chip("loop", "Loop", scene.loop)
        top.addWidget(self.loop)
        layout.addLayout(top)

        strip_row = QHBoxLayout()
        strip_row.setSpacing(10)
        self.strip = StopStrip()
        self.strip.picked.connect(self._select)
        strip_row.addWidget(self.strip, 1)
        self.add_button = IconButton("plus", 40, "Add a colour")
        self.add_button.clicked.connect(self._add)
        strip_row.addWidget(self.add_button)
        layout.addLayout(strip_row)

        stop = Surface(padding=18, spacing=0, fill=style.SURFACE_2)
        row = QHBoxLayout()
        row.setSpacing(24)
        self.wheel = ColourWheel(176)
        self.wheel.picked.connect(lambda rgb: self._update(color=tuple(rgb)))
        row.addWidget(self.wheel)
        side = QVBoxLayout()
        side.setSpacing(12)
        self.brightness = TrackSlider(1, 100, 70, 1, glyph="sun", fmt=pct, height=40, name="Brightness")
        self.brightness.committed.connect(lambda v: self._update(brightness=int(round(v * 10))))
        self.fade = TrackSlider(0, 30, 4, 0.5, glyph="wave", fmt=lambda v: f"{v:.1f} s fade", height=40, name="Fade")
        self.fade.committed.connect(lambda v: self._update(transition_duration=v))
        self.hold = TrackSlider(0, 30, 0, 0.5, glyph="timer", fmt=lambda v: f"{v:.1f} s hold", height=40, name="Hold")
        self.hold.committed.connect(lambda v: self._update(hold_duration=v))
        for widget in (self.brightness, self.fade, self.hold):
            side.addWidget(widget)
        moves = QHBoxLayout()
        moves.setSpacing(8)
        self.left = IconButton("back", 34, "Move left")
        self.left.clicked.connect(lambda: self._move(-1))
        self.remove = IconButton("trash", 34, "Remove colour")
        self.remove.clicked.connect(self._remove)
        moves.addWidget(self.left)
        moves.addWidget(self.remove)
        moves.addStretch(1)
        side.addLayout(moves)
        side.addStretch(1)
        row.addLayout(side, 1)
        stop.add(row)
        layout.addWidget(stop)

        actions = QHBoxLayout()
        actions.addWidget(button("Preview", None, lambda: self._preview(self.result_scene()), glyph="play"))
        actions.addStretch(1)
        actions.addWidget(button("Cancel", "ghost", self.reject))
        save = button("Save", "primary", self.accept)
        save.setDefault(True)
        actions.addWidget(save)
        layout.addLayout(actions)
        self._select(0)

    def result_scene(self) -> ScenePreset:
        return ScenePreset(self.name.text().strip() or "My scene", list(self.stops), self.loop.isChecked(), builtin=False)

    def _select(self, index: int) -> None:
        self.index = max(0, min(index, len(self.stops) - 1))
        s = self.stops[self.index]
        self.wheel.set_rgb(s.color)
        self.brightness.setValue(s.brightness / 10)
        self.fade.setValue(s.transition_duration)
        self.hold.setValue(s.hold_duration)
        self.left.setEnabled(self.index > 0)
        self.remove.setEnabled(len(self.stops) > 1)
        self.add_button.setEnabled(len(self.stops) < 16)
        self.strip.set_stops(self.stops, self.index)

    def _update(self, **changes) -> None:
        s = self.stops[self.index]
        self.stops[self.index] = SceneStop(
            tuple(changes.get("color", s.color)),
            int(changes.get("brightness", s.brightness)),
            float(changes.get("transition_duration", s.transition_duration)),
            float(changes.get("hold_duration", s.hold_duration)),
        )
        self.strip.set_stops(self.stops, self.index)

    def _add(self) -> None:
        s = self.stops[self.index]
        self.stops.insert(self.index + 1, SceneStop(tuple(s.color), s.brightness, s.transition_duration, s.hold_duration))
        self._select(self.index + 1)

    def _remove(self) -> None:
        if len(self.stops) > 1:
            del self.stops[self.index]
            self._select(min(self.index, len(self.stops) - 1))

    def _move(self, direction: int) -> None:
        j = self.index + direction
        if 0 <= j < len(self.stops):
            self.stops[self.index], self.stops[j] = self.stops[j], self.stops[self.index]
            self._select(j)


