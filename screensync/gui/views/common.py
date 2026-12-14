"""Shared layout for the mode views."""

from __future__ import annotations

from PySide6.QtCore import Qt
from PySide6.QtWidgets import QGridLayout, QHBoxLayout, QScrollArea, QVBoxLayout, QWidget

from screensync.gui.controls import PlayButton, Swatch, TrackSlider, caption, label


def pct(value: float) -> str:
    return f"{value:.0f}%"


def seconds(value: float) -> str:
    return f"{value:.2f} s"


def times(value: float) -> str:
    return f"{value:.2f}×"


class View(QScrollArea):
    """A scrolling column of content with comfortable margins."""

    def __init__(self):
        super().__init__()
        self.setWidgetResizable(True)
        self.setHorizontalScrollBarPolicy(Qt.ScrollBarPolicy.ScrollBarAlwaysOff)
        inner = QWidget()
        inner.setObjectName("ViewBody")
        self.content = QVBoxLayout(inner)
        self.content.setContentsMargins(28, 20, 28, 28)
        self.content.setSpacing(16)
        self.setWidget(inner)

    def add(self, item) -> None:
        if isinstance(item, (QHBoxLayout, QVBoxLayout, QGridLayout)):
            self.content.addLayout(item)
        else:
            self.content.addWidget(item)

    def finish(self) -> None:
        self.content.addStretch(1)

    def on_mode(self, mode: str) -> None:
        pass

    def refresh(self, snapshot: dict, info: dict) -> None:
        pass


class ModeHeader(QWidget):
    """Start/stop, the mode's name, and one line of live status."""

    def __init__(self, controller, mode: str, title: str):
        super().__init__()
        self.controller = controller
        self.mode = mode
        layout = QHBoxLayout(self)
        layout.setContentsMargins(0, 0, 0, 0)
        layout.setSpacing(16)
        self.play = PlayButton(52)
        self.play.setToolTip(f"Start {title}")
        self.play.clicked.connect(self._toggle)
        layout.addWidget(self.play)
        text = QVBoxLayout()
        text.setSpacing(2)
        self.title = label(title, "title")
        self.status = label("", "value")
        text.addStretch(1)
        text.addWidget(self.title)
        text.addWidget(self.status)
        text.addStretch(1)
        layout.addLayout(text, 1)
        self.side = QHBoxLayout()
        self.side.setSpacing(10)
        layout.addLayout(self.side)
        self._title = title
        self.save = None
        if mode in ("screen", "music", "album_art"):
            self.save = Swatch((0, 0, 0), size=44, kind="save")
            self.save.clicked.connect(controller.save_current_colour)
            layout.addWidget(self.save)
        self.set_running(controller.active_mode == mode)

    def _toggle(self) -> None:
        self.controller.toggle_mode(self.mode)
        self.set_running(self.controller.active_mode == self.mode)

    def set_running(self, running: bool) -> None:
        self.play.setChecked(running)
        self.play.setToolTip(f"Stop {self._title}" if running else f"Start {self._title}")
        self.play.setAccessibleName(self.play.toolTip())

    def refresh_save(self) -> None:
        if self.save is None:
            return
        live = self.controller.active_mode == self.mode and self.controller.can_save_current_colour()
        self.save.setVisible(live)
        if live:
            self.save.set_rgb(self.controller.current_light_colour())

    def set_status(self, text: str) -> None:
        self.refresh_save()
        if self.status.text() != text:
            self.status.setText(text)


class Field(QWidget):
    """A small caption over a control. No sentences."""

    def __init__(self, title: str, control: QWidget):
        super().__init__()
        layout = QVBoxLayout(self)
        layout.setContentsMargins(0, 0, 0, 0)
        layout.setSpacing(8)
        layout.addWidget(caption(title))
        layout.addWidget(control)
        self.control = control


def grid(fields, columns: int = 2) -> QWidget:
    widget = QWidget()
    layout = QGridLayout(widget)
    layout.setContentsMargins(0, 0, 0, 0)
    layout.setHorizontalSpacing(20)
    layout.setVerticalSpacing(16)
    for i, field in enumerate(fields):
        layout.addWidget(field, i // columns, i % columns)
    for c in range(columns):
        layout.setColumnStretch(c, 1)
    return widget


def slider_field(title: str, minimum, maximum, value, step, fmt, on_commit, glyph=None, gradient=None) -> Field:
    slider = TrackSlider(minimum, maximum, value, step, glyph=glyph, fmt=fmt, gradient=gradient, height=34, name=title)
    slider.committed.connect(on_commit)
    return Field(title, slider)


