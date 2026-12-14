"""TuyaSync's components. Every control is painted by hand so it reads at a glance:
tracks show what they change, the selected thing is white, and the light's own
colour is the only colour in the interface."""

from __future__ import annotations

import colorsys
import math
import time
from collections.abc import Callable, Sequence

from PySide6.QtCore import QEasingCurve, QPointF, QPropertyAnimation, QRectF, QSize, Qt, QTimer, Property, Signal
from PySide6.QtGui import (
    QColor,
    QConicalGradient,
    QCursor,
    QLinearGradient,
    QPainter,
    QPainterPath,
    QPen,
    QRadialGradient,
)
from PySide6.QtWidgets import (
    QAbstractButton,
    QGraphicsOpacityEffect,
    QHBoxLayout,
    QLabel,
    QMenu,
    QPushButton,
    QSizePolicy,
    QVBoxLayout,
    QWidget,
)

from screensync.gui import glyphs, style

Rgb = tuple[int, int, int]


# ----------------------------------------------------------------- helpers


def clamp(value: float, low: float, high: float) -> float:
    return max(low, min(high, value))


def qcolor(rgb: Sequence[float], alpha: int = 255) -> QColor:
    colour = QColor(*[int(clamp(v, 0, 255)) for v in rgb[:3]])
    colour.setAlpha(alpha)
    return colour


def hex_text(rgb: Sequence[float]) -> str:
    return "#%02X%02X%02X" % tuple(int(clamp(v, 0, 255)) for v in rgb[:3])


def kelvin_rgb(position: float) -> Rgb:
    """Warm (0) to cool (1) white, for drawing temperature tracks."""
    warm, cool = (255, 167, 87), (206, 226, 255)
    mid = (255, 241, 224)
    if position < 0.5:
        t = position / 0.5
        a, b = warm, mid
    else:
        t = (position - 0.5) / 0.5
        a, b = mid, cool
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3))  # type: ignore[return-value]


def label(text: str = "", role: str | None = None) -> QLabel:
    widget = QLabel(text)
    if role:
        widget.setProperty("role", role)
    return widget


def caption(text: str) -> QLabel:
    return label(text.upper(), "caption")


def button(text: str, kind: str | None = None, on_click: Callable | None = None, glyph: str | None = None) -> QPushButton:
    widget = QPushButton(text)
    if kind:
        widget.setProperty("kind", kind)
    if glyph:
        colour = style.ON_TEXT if kind == "primary" else style.DANGER if kind == "danger" else style.TEXT
        widget.setIcon(glyphs.icon(glyph, colour, 16))
        widget.setIconSize(QSize(16, 16))
    widget.setCursor(Qt.CursorShape.PointingHandCursor)
    if on_click:
        widget.clicked.connect(on_click)
    return widget


def hbox(*widgets, spacing: int = 10, margins=(0, 0, 0, 0)) -> QHBoxLayout:
    layout = QHBoxLayout()
    layout.setSpacing(spacing)
    layout.setContentsMargins(*margins)
    for widget in widgets:
        if widget is None:
            layout.addStretch(1)
        elif isinstance(widget, int):
            layout.addSpacing(widget)
        else:
            layout.addWidget(widget)
    return layout


def vbox(*widgets, spacing: int = 10, margins=(0, 0, 0, 0)) -> QVBoxLayout:
    layout = QVBoxLayout()
    layout.setSpacing(spacing)
    layout.setContentsMargins(*margins)
    for widget in widgets:
        if widget is None:
            layout.addStretch(1)
        elif isinstance(widget, int):
            layout.addSpacing(widget)
        elif isinstance(widget, (QHBoxLayout, QVBoxLayout)):
            layout.addLayout(widget)
        else:
            layout.addWidget(widget)
    return layout


class Throttle:
    """Coalesces rapid calls: the first runs at once, later ones at most every `interval` ms."""

    def __init__(self, interval: int, target: Callable):
        self.target = target
        self.pending = None
        self.last = 0.0
        self.interval = interval
        self.timer = QTimer()
        self.timer.setSingleShot(True)
        self.timer.timeout.connect(self._fire)

    def __call__(self, *args) -> None:
        self.pending = args
        elapsed = (time.monotonic() - self.last) * 1000
        if elapsed >= self.interval and not self.timer.isActive():
            self._fire()
        elif not self.timer.isActive():
            self.timer.start(int(max(10, self.interval - elapsed)))

    def flush(self) -> None:
        if self.pending is not None:
            self.timer.stop()
            self._fire()

    def _fire(self) -> None:
        if self.pending is None:
            return
        args, self.pending = self.pending, None
        self.last = time.monotonic()
        self.target(*args)


# ----------------------------------------------------------------- surfaces


class Surface(QWidget):
    """A rounded panel."""

    def __init__(self, padding: int = 20, spacing: int = 14, radius: int = style.RADIUS, fill: str = style.SURFACE):
        super().__init__()
        self.radius = radius
        self.fill = fill
        self.body = QVBoxLayout(self)
        self.body.setContentsMargins(padding, padding, padding, padding)
        self.body.setSpacing(spacing)

    def add(self, item) -> None:
        if isinstance(item, (QHBoxLayout, QVBoxLayout)):
            self.body.addLayout(item)
        else:
            self.body.addWidget(item)

    def paintEvent(self, _event) -> None:  # noqa: N802
        p = QPainter(self)
        p.setRenderHint(QPainter.RenderHint.Antialiasing)
        p.setPen(QPen(QColor(255, 255, 255, 10), 1))
        p.setBrush(QColor(self.fill))
        p.drawRoundedRect(QRectF(self.rect()).adjusted(0.5, 0.5, -0.5, -0.5), self.radius, self.radius)


class Divider(QWidget):
    def __init__(self):
        super().__init__()
        self.setFixedHeight(1)

    def paintEvent(self, _event) -> None:  # noqa: N802
        QPainter(self).fillRect(self.rect(), QColor(style.LINE))


# ----------------------------------------------------------------- the light


class Batten(QWidget):
    """The light itself: a glowing bar that shows exactly what the batten is doing.

    Colours spread along the bar (one colour, a palette, or a scene), brightness
    drives the glow, and a click toggles the light.
    """

    clicked = Signal()

    def __init__(self, height: int = 170):
        super().__init__()
        self.setMinimumHeight(height)
        self.setSizePolicy(QSizePolicy.Policy.Expanding, QSizePolicy.Policy.Fixed)
        self.setCursor(Qt.CursorShape.PointingHandCursor)
        self._colours: list[Rgb] = [(255, 255, 255)]
        self._level = 1.0
        self._on = True
        self._moving = False
        self._phase = 0.0
        self._shown_level = 1.0
        self._timer = QTimer(self)
        self._timer.setInterval(33)
        self._timer.timeout.connect(self._step)
        self._timer.start()

    def set_state(self, colours: Sequence[Sequence[float]], level: float, on: bool = True, moving: bool = False) -> None:
        colours = [tuple(int(clamp(v, 0, 255)) for v in c[:3]) for c in colours] or [(0, 0, 0)]
        self._colours = colours  # type: ignore[assignment]
        self._level = clamp(level, 0.0, 1.0)
        self._on = on
        self._moving = moving and len(colours) > 1

    def _step(self) -> None:
        target = self._level if self._on else 0.0
        self._shown_level += (target - self._shown_level) * 0.18
        if self._moving:
            self._phase = (self._phase + 0.0035) % 1.0
        if self.isVisible():
            self.update()

    def mousePressEvent(self, event) -> None:  # noqa: N802
        if event.button() == Qt.MouseButton.LeftButton:
            self.clicked.emit()

    def _colour_at(self, position: float) -> QColor:
        colours = self._colours
        if len(colours) == 1:
            return qcolor(colours[0])
        position = (position + self._phase) % 1.0
        scaled = position * len(colours)
        i = int(scaled) % len(colours)
        j = (i + 1) % len(colours)
        t = scaled - int(scaled)
        t = t * t * (3 - 2 * t)
        a, b = colours[i], colours[j]
        return qcolor([a[k] + (b[k] - a[k]) * t for k in range(3)])

    def paintEvent(self, _event) -> None:  # noqa: N802
        p = QPainter(self)
        p.setRenderHint(QPainter.RenderHint.Antialiasing)
        w, h = self.width(), self.height()
        bar_w = min(w * 0.78, 760)
        bar_h = 26.0
        bar = QRectF((w - bar_w) / 2, h / 2 - bar_h / 2 - 6, bar_w, bar_h)
        level = self._shown_level
        gradient = QLinearGradient(bar.left(), 0, bar.right(), 0)
        steps = 24 if len(self._colours) > 1 else 1
        for s in range(steps + 1):
            gradient.setColorAt(s / max(1, steps), self._colour_at(s / max(1, steps)))

        # Light spilling onto the wall behind the batten: soft, fully faded inside the widget.
        if level > 0.01:
            p.setPen(Qt.PenStyle.NoPen)
            radius = h / 2 - 2
            samples = 1 if len(self._colours) == 1 else 12
            for s in range(samples):
                t = 0.5 if samples == 1 else (s + 0.5) / samples
                colour = self._colour_at(t)
                centre = QPointF(bar.left() + bar.width() * t, h / 2)
                glow = QRadialGradient(centre, radius)
                strength = (64 if samples == 1 else 30) * level
                for stop, k in ((0.0, 1.0), (0.35, 0.55), (0.7, 0.16), (1.0, 0.0)):
                    c = QColor(colour)
                    c.setAlpha(int(strength * k))
                    glow.setColorAt(stop, c)
                p.save()
                p.translate(centre)
                stretch = (bar.width() / 2 + radius * 0.6) / radius if samples == 1 else 1.6
                p.scale(stretch, 1.0)
                p.translate(-centre)
                p.setBrush(glow)
                p.drawEllipse(centre, radius, radius)
                p.restore()

        # Housing.
        housing = bar.adjusted(-5, -5, 5, 5)
        p.setPen(QPen(QColor(255, 255, 255, 16), 1))
        p.setBrush(QColor("#151519"))
        p.drawRoundedRect(housing, housing.height() / 2, housing.height() / 2)

        # Diffuser.
        p.setPen(Qt.PenStyle.NoPen)
        if level > 0.01:
            p.setOpacity(0.18 + 0.82 * level)
            p.setBrush(gradient)
            p.drawRoundedRect(bar, bar_h / 2, bar_h / 2)
            hot = QLinearGradient(0, bar.top(), 0, bar.bottom())
            hot.setColorAt(0, QColor(255, 255, 255, int(120 * level)))
            hot.setColorAt(0.45, QColor(255, 255, 255, int(30 * level)))
            hot.setColorAt(1, QColor(255, 255, 255, 0))
            p.setBrush(hot)
            p.drawRoundedRect(bar.adjusted(3, 2, -3, -bar_h / 2), bar_h / 4, bar_h / 4)
            p.setOpacity(1)
        else:
            p.setBrush(QColor("#1E1E24"))
            p.drawRoundedRect(bar, bar_h / 2, bar_h / 2)

        # Reflection on the desk.
        if level > 0.01:
            reflection = QRectF(bar.left() + 20, bar.bottom() + 22, bar.width() - 40, 3)
            p.setOpacity(0.35 * level)
            p.setBrush(gradient)
            p.drawRoundedRect(reflection, 1.5, 1.5)
            p.setOpacity(1)


# ----------------------------------------------------------------- buttons


class IconButton(QAbstractButton):
    """A round glyph button. `on` buttons are white with a dark glyph."""

    def __init__(self, glyph: str, size: int = 36, tooltip: str = "", checkable: bool = False):
        super().__init__()
        self.glyph = glyph
        self.setFixedSize(size, size)
        self.setCheckable(checkable)
        self.setToolTip(tooltip)
        self.setAccessibleName(tooltip or glyph)
        self.setCursor(Qt.CursorShape.PointingHandCursor)
        self._hover = False
        self.fill = style.RAISED

    def enterEvent(self, _e) -> None:  # noqa: N802
        self._hover = True
        self.update()

    def leaveEvent(self, _e) -> None:  # noqa: N802
        self._hover = False
        self.update()

    def paintEvent(self, _event) -> None:  # noqa: N802
        p = QPainter(self)
        p.setRenderHint(QPainter.RenderHint.Antialiasing)
        on = self.isChecked()
        if not self.isEnabled():
            fill, ink = QColor(style.SURFACE_2), QColor(style.TEXT_3)
        elif on:
            fill, ink = QColor(style.ON), QColor(style.ON_TEXT)
        else:
            fill = QColor(style.HOVER if self._hover else self.fill)
            ink = QColor(style.TEXT)
        p.setPen(Qt.PenStyle.NoPen)
        p.setBrush(fill)
        p.drawEllipse(QRectF(self.rect()))
        s = self.width() * 0.5
        glyphs.paint(p, self.glyph, QRectF((self.width() - s) / 2, (self.height() - s) / 2, s, s), ink)


class PowerButton(QAbstractButton):
    """The light's power: a pill that is white when the light is on."""

    def __init__(self):
        super().__init__()
        self.setCheckable(True)
        self.setFixedSize(64, 36)
        self.setCursor(Qt.CursorShape.PointingHandCursor)
        self.setToolTip("Power")
        self.setAccessibleName("Power")
        self._pos = 0.0
        self._anim = QPropertyAnimation(self, b"knob", self)
        self._anim.setDuration(180)
        self._anim.setEasingCurve(QEasingCurve.Type.OutCubic)
        self.toggled.connect(self._animate)

    def _animate(self, checked: bool) -> None:
        self._anim.stop()
        self._anim.setEndValue(1.0 if checked else 0.0)
        self._anim.start()

    def get_knob(self) -> float:
        return self._pos

    def set_knob(self, value: float) -> None:
        self._pos = value
        self.update()

    knob = Property(float, get_knob, set_knob)

    def setChecked(self, checked: bool) -> None:  # noqa: N802
        super().setChecked(checked)
        if self._anim.state() != QPropertyAnimation.State.Running:
            self._pos = 1.0 if checked else 0.0
            self.update()

    def paintEvent(self, _event) -> None:  # noqa: N802
        p = QPainter(self)
        p.setRenderHint(QPainter.RenderHint.Antialiasing)
        r = QRectF(self.rect())
        off, on = QColor(style.RAISED), QColor(style.ON)
        t = self._pos
        fill = QColor(
            int(off.red() + (on.red() - off.red()) * t),
            int(off.green() + (on.green() - off.green()) * t),
            int(off.blue() + (on.blue() - off.blue()) * t),
        )
        p.setPen(Qt.PenStyle.NoPen)
        p.setBrush(fill)
        p.drawRoundedRect(r, r.height() / 2, r.height() / 2)
        knob = r.height() - 8
        x = 4 + (r.width() - knob - 8) * t
        p.setBrush(QColor(style.ON_TEXT) if t > 0.5 else QColor(style.TEXT_3))
        p.drawEllipse(QRectF(x, 4, knob, knob))
        glyphs.paint(p, "power", QRectF(x + 6, 10, knob - 12, knob - 12), QColor(style.ON) if t > 0.5 else QColor(style.RAISED))


class Toggle(QAbstractButton):
    """A small switch for on/off options."""

    def __init__(self, checked: bool = False):
        super().__init__()
        self.setCheckable(True)
        self.setChecked(checked)
        self.setFixedSize(40, 24)
        self.setCursor(Qt.CursorShape.PointingHandCursor)

    def paintEvent(self, _event) -> None:  # noqa: N802
        p = QPainter(self)
        p.setRenderHint(QPainter.RenderHint.Antialiasing)
        on = self.isChecked()
        p.setPen(Qt.PenStyle.NoPen)
        p.setBrush(QColor(style.ON if on else style.LINE_STRONG))
        p.drawRoundedRect(QRectF(self.rect()), 12, 12)
        p.setBrush(QColor(style.ON_TEXT if on else style.TEXT_2))
        p.drawEllipse(QRectF(19 if on else 3, 3, 18, 18))


class Chip(QAbstractButton):
    """An on/off option with a glyph and a word or two. On = white."""

    def __init__(self, glyph: str, text: str, checked: bool = False, tooltip: str = ""):
        super().__init__()
        self.glyph = glyph
        self.setText(text)
        self.setCheckable(True)
        self.setChecked(checked)
        self.setToolTip(tooltip)
        self.setCursor(Qt.CursorShape.PointingHandCursor)
        self.setFixedHeight(36)
        self._hover = False

    def sizeHint(self) -> QSize:  # noqa: N802
        return QSize(self.fontMetrics().horizontalAdvance(self.text()) + 54, 36)

    def enterEvent(self, _e) -> None:  # noqa: N802
        self._hover = True
        self.update()

    def leaveEvent(self, _e) -> None:  # noqa: N802
        self._hover = False
        self.update()

    def paintEvent(self, _event) -> None:  # noqa: N802
        p = QPainter(self)
        p.setRenderHint(QPainter.RenderHint.Antialiasing)
        on = self.isChecked()
        r = QRectF(self.rect()).adjusted(0.5, 0.5, -0.5, -0.5)
        if on:
            p.setPen(Qt.PenStyle.NoPen)
            p.setBrush(QColor(style.ON))
        else:
            p.setPen(QPen(QColor(style.LINE_STRONG), 1))
            p.setBrush(QColor(style.HOVER if self._hover else style.SURFACE_2))
        p.drawRoundedRect(r, r.height() / 2, r.height() / 2)
        ink = QColor(style.ON_TEXT if on else style.TEXT_2 if self.isEnabled() else style.TEXT_3)
        glyphs.paint(p, self.glyph, QRectF(13, 9, 18, 18), ink)
        p.setPen(ink)
        font = p.font()
        font.setWeight(font.Weight.DemiBold)
        p.setFont(font)
        p.drawText(r.adjusted(38, 0, -12, 0), Qt.AlignmentFlag.AlignVCenter | Qt.AlignmentFlag.AlignLeft, self.text())


# ----------------------------------------------------------------- sliders


class TrackSlider(QWidget):
    """A thick track you drag anywhere. The fill (or gradient) is the meaning:
    a sun track is brightness, a warm-to-cool track is white temperature."""

    valueChanged = Signal(float)  # live, every move
    committed = Signal(float)  # throttled while dragging and once on release

    def __init__(
        self,
        minimum: float,
        maximum: float,
        value: float,
        step: float = 1,
        glyph: str | None = None,
        fmt: Callable[[float], str] | None = None,
        gradient: Callable[[float], Sequence[int]] | None = None,
        tint: Sequence[int] | None = None,
        height: int = 40,
        name: str = "",
    ):
        super().__init__()
        self.minimum, self.maximum, self.step = float(minimum), float(maximum), float(step)
        self._value = self._snap(value)
        self.glyph = glyph
        self.fmt = fmt or (lambda v: f"{v:.0f}")
        self.gradient = gradient
        self.tint = tint
        self.name = name
        self.setFixedHeight(height)
        self.setMinimumWidth(160)
        self.setCursor(Qt.CursorShape.PointingHandCursor)
        self.setAccessibleName(name or glyph or "slider")
        self.setFocusPolicy(Qt.FocusPolicy.StrongFocus)
        self._drag = False
        self._throttle = Throttle(90, self.committed.emit)
        if name:
            self.setToolTip(name)

    def value(self) -> float:
        return self._value

    def setValue(self, value: float) -> None:  # noqa: N802
        if self._drag:
            return
        self._value = self._snap(value)
        self.update()

    def set_tint(self, rgb: Sequence[int] | None) -> None:
        self.tint = rgb
        self.update()

    def _snap(self, value: float) -> float:
        value = clamp(float(value), self.minimum, self.maximum)
        if self.step > 0:
            value = self.minimum + round((value - self.minimum) / self.step) * self.step
        return round(clamp(value, self.minimum, self.maximum), 6)

    def _fraction(self) -> float:
        span = self.maximum - self.minimum
        return 0.0 if span <= 0 else (self._value - self.minimum) / span

    def _set_from_x(self, x: float) -> None:
        inset = self.height() / 2
        t = clamp((x - inset) / max(1, self.width() - inset * 2), 0, 1)
        value = self._snap(self.minimum + t * (self.maximum - self.minimum))
        if value != self._value:
            self._value = value
            self.update()
            self.valueChanged.emit(value)
            self._throttle(value)

    def mousePressEvent(self, event) -> None:  # noqa: N802
        if event.button() == Qt.MouseButton.LeftButton:
            self._drag = True
            self._set_from_x(event.position().x())

    def mouseMoveEvent(self, event) -> None:  # noqa: N802
        if self._drag:
            self._set_from_x(event.position().x())

    def mouseReleaseEvent(self, _event) -> None:  # noqa: N802
        if self._drag:
            self._drag = False
            self._throttle.flush()

    def wheelEvent(self, event) -> None:  # noqa: N802
        delta = event.angleDelta().y() or event.angleDelta().x()
        if delta:
            self._nudge(1 if delta > 0 else -1)

    def keyPressEvent(self, event) -> None:  # noqa: N802
        if event.key() in (Qt.Key.Key_Right, Qt.Key.Key_Up):
            self._nudge(1)
        elif event.key() in (Qt.Key.Key_Left, Qt.Key.Key_Down):
            self._nudge(-1)
        else:
            super().keyPressEvent(event)

    def _nudge(self, direction: int) -> None:
        step = self.step or (self.maximum - self.minimum) / 100
        value = self._snap(self._value + direction * step)
        if value != self._value:
            self._value = value
            self.update()
            self.valueChanged.emit(value)
            self._throttle(value)

    def paintEvent(self, _event) -> None:  # noqa: N802
        p = QPainter(self)
        p.setRenderHint(QPainter.RenderHint.Antialiasing)
        r = QRectF(self.rect())
        radius = r.height() / 2
        enabled = self.isEnabled()
        p.setPen(Qt.PenStyle.NoPen)
        t = self._fraction()
        knob_x = radius + (r.width() - radius * 2) * t
        if self.gradient is not None:
            g = QLinearGradient(r.left(), 0, r.right(), 0)
            for s in range(9):
                g.setColorAt(s / 8, qcolor(self.gradient(s / 8)))
            p.setOpacity(1.0 if enabled else 0.35)
            p.setBrush(g)
            p.drawRoundedRect(r, radius, radius)
            p.setOpacity(1.0)
            # Knob: a ring in the colour under it.
            ring = QRectF(knob_x - radius + 4, 4, r.height() - 8, r.height() - 8)
            p.setPen(QPen(QColor(255, 255, 255), 3))
            p.setBrush(qcolor(self.gradient(t)))
            p.drawEllipse(ring)
            p.setPen(QPen(QColor(0, 0, 0, 60), 1))
            p.setBrush(Qt.BrushStyle.NoBrush)
            p.drawEllipse(ring.adjusted(-2, -2, 2, 2))
            ink_left = QColor(0, 0, 0, 150)
        else:
            p.setBrush(QColor(style.RAISED))
            p.drawRoundedRect(r, radius, radius)
            fill = QRectF(r.left(), r.top(), max(r.height(), knob_x + radius), r.height())
            if self.tint is not None and enabled:
                colour = qcolor(self.tint)
                light = QColor(colour)
                light = light.lighter(115)
                g = QLinearGradient(fill.left(), 0, fill.right(), 0)
                c0 = QColor(colour)
                c0.setAlpha(110)
                g.setColorAt(0, c0)
                g.setColorAt(1, light)
                p.setBrush(g)
            else:
                p.setBrush(QColor(style.ON if enabled else style.LINE_STRONG))
            p.drawRoundedRect(fill, radius, radius)
            ink_left = QColor(style.ON_TEXT) if (self.tint is None or self._luma(self.tint) > 120) and t > 0.04 else QColor(style.TEXT)
        if self.glyph:
            s = r.height() * 0.46
            glyphs.paint(p, self.glyph, QRectF(radius - s / 2, (r.height() - s) / 2, s, s), ink_left)
        # Value, right-aligned. Where the fill passes under it, the text flips to dark.
        font = p.font()
        font.setPixelSize(12)
        font.setWeight(font.Weight.DemiBold)
        p.setFont(font)
        text_rect = r.adjusted(0, 0, -radius * 0.8, 0)
        text = self.fmt(self._value)
        align = Qt.AlignmentFlag.AlignVCenter | Qt.AlignmentFlag.AlignRight
        if self.gradient is not None:
            p.setPen(QColor(0, 0, 0, 170))
            p.drawText(text_rect, align, text)
        else:
            fill_right = max(r.height(), knob_x + radius)
            p.save()
            p.setClipRect(QRectF(fill_right, 0, r.width(), r.height()))
            p.setPen(QColor(style.TEXT_2))
            p.drawText(text_rect, align, text)
            p.restore()
            p.save()
            p.setClipRect(QRectF(0, 0, fill_right, r.height()))
            dark = self.tint is None or self._luma(self.tint) > 120
            p.setPen(QColor(style.ON_TEXT) if dark else QColor(style.TEXT))
            p.drawText(text_rect, align, text)
            p.restore()

    @staticmethod
    def _luma(rgb) -> float:
        return 0.299 * rgb[0] + 0.587 * rgb[1] + 0.114 * rgb[2]


class RangeSlider(QWidget):
    """Two handles on one track, for a low/high brightness pair."""

    committed = Signal(float, float)

    def __init__(self, minimum: float, maximum: float, low: float, high: float, fmt: Callable[[float], str] | None = None, name: str = ""):
        super().__init__()
        self.minimum, self.maximum = float(minimum), float(maximum)
        self.low, self.high = float(low), float(high)
        self.fmt = fmt or (lambda v: f"{v:.0f}%")
        self.setFixedHeight(40)
        self.setMinimumWidth(160)
        self.setCursor(Qt.CursorShape.PointingHandCursor)
        self.setAccessibleName(name)
        self.setToolTip(name)
        self._active: str | None = None
        self._throttle = Throttle(120, self.committed.emit)

    def set_values(self, low: float, high: float) -> None:
        if self._active is None:
            self.low, self.high = float(low), float(high)
            self.update()

    def _x(self, value: float) -> float:
        inset = 14
        return inset + (self.width() - inset * 2) * (value - self.minimum) / (self.maximum - self.minimum)

    def _value(self, x: float) -> float:
        inset = 14
        t = clamp((x - inset) / max(1, self.width() - inset * 2), 0, 1)
        return round(self.minimum + t * (self.maximum - self.minimum))

    def mousePressEvent(self, event) -> None:  # noqa: N802
        x = event.position().x()
        self._active = "low" if abs(x - self._x(self.low)) <= abs(x - self._x(self.high)) else "high"
        self.mouseMoveEvent(event)

    def mouseMoveEvent(self, event) -> None:  # noqa: N802
        if not self._active:
            return
        value = self._value(event.position().x())
        if self._active == "low":
            self.low = min(value, self.high - 1)
        else:
            self.high = max(value, self.low + 1)
        self.update()
        self._throttle(self.low, self.high)

    def mouseReleaseEvent(self, _event) -> None:  # noqa: N802
        self._active = None
        self._throttle.flush()

    def paintEvent(self, _event) -> None:  # noqa: N802
        p = QPainter(self)
        p.setRenderHint(QPainter.RenderHint.Antialiasing)
        cy = 14.0
        p.setPen(Qt.PenStyle.NoPen)
        p.setBrush(QColor(style.RAISED))
        p.drawRoundedRect(QRectF(6, cy - 3, self.width() - 12, 6), 3, 3)
        x1, x2 = self._x(self.low), self._x(self.high)
        g = QLinearGradient(x1, 0, x2, 0)
        g.setColorAt(0, QColor(255, 255, 255, 70))
        g.setColorAt(1, QColor(style.ON))
        p.setBrush(g)
        p.drawRoundedRect(QRectF(x1, cy - 3, x2 - x1, 6), 3, 3)
        for x in (x1, x2):
            p.setBrush(QColor(style.ON))
            p.setPen(QPen(QColor(style.BG), 3))
            p.drawEllipse(QPointF(x, cy), 9, 9)
        font = p.font()
        font.setPixelSize(11)
        font.setWeight(font.Weight.DemiBold)
        p.setFont(font)
        p.setPen(QColor(style.TEXT_2))
        for x, v in ((x1, self.low), (x2, self.high)):
            p.drawText(QRectF(x - 30, 26, 60, 14), Qt.AlignmentFlag.AlignCenter, self.fmt(v))


# ----------------------------------------------------------------- colour


class ColourWheel(QWidget):
    """Hue around the ring, saturation toward the centre. Drag to pick."""

    picked = Signal(tuple)  # throttled rgb while dragging

    def __init__(self, size: int = 220):
        super().__init__()
        self.setFixedSize(size, size)
        self.setCursor(Qt.CursorShape.CrossCursor)
        self.setAccessibleName("Colour wheel")
        self._hue = 0.0
        self._sat = 0.0
        self._drag = False
        self._throttle = Throttle(110, self.picked.emit)
        self._cache = None

    def set_rgb(self, rgb: Sequence[int]) -> None:
        if self._drag:
            return
        h, s, _v = colorsys.rgb_to_hsv(*(clamp(c, 0, 255) / 255 for c in rgb[:3]))
        self._hue, self._sat = h, s
        self.update()

    def rgb(self) -> Rgb:
        r, g, b = colorsys.hsv_to_rgb(self._hue, self._sat, 1.0)
        return (round(r * 255), round(g * 255), round(b * 255))

    def _pick(self, pos: QPointF) -> None:
        c = QPointF(self.width() / 2, self.height() / 2)
        dx, dy = pos.x() - c.x(), pos.y() - c.y()
        radius = self.width() / 2 - 4
        self._hue = (math.atan2(-dy, dx) / (2 * math.pi)) % 1.0
        self._sat = clamp(math.hypot(dx, dy) / radius, 0, 1)
        self.update()
        self._throttle(self.rgb())

    def mousePressEvent(self, event) -> None:  # noqa: N802
        if event.button() == Qt.MouseButton.LeftButton:
            self._drag = True
            self._pick(event.position())

    def mouseMoveEvent(self, event) -> None:  # noqa: N802
        if self._drag:
            self._pick(event.position())

    def mouseReleaseEvent(self, _event) -> None:  # noqa: N802
        self._drag = False
        self._throttle.flush()

    def _wheel(self):
        from PySide6.QtGui import QImage

        ratio = self.devicePixelRatioF()
        key = (self.width(), ratio)
        if self._cache and self._cache[0] == key:
            return self._cache[1]
        size = int(self.width() * ratio)
        image = QImage(size, size, QImage.Format.Format_ARGB32_Premultiplied)
        image.fill(Qt.GlobalColor.transparent)
        p = QPainter(image)
        p.setRenderHint(QPainter.RenderHint.Antialiasing)
        rect = QRectF(4 * ratio, 4 * ratio, size - 8 * ratio, size - 8 * ratio)
        conical = QConicalGradient(rect.center(), 0)
        for i in range(13):
            r, g, b = colorsys.hsv_to_rgb(i / 12, 1, 1)
            conical.setColorAt(i / 12, QColor(int(r * 255), int(g * 255), int(b * 255)))
        p.setPen(Qt.PenStyle.NoPen)
        p.setBrush(conical)
        p.drawEllipse(rect)
        radial = QRadialGradient(rect.center(), rect.width() / 2)
        radial.setColorAt(0, QColor(255, 255, 255, 255))
        radial.setColorAt(0.15, QColor(255, 255, 255, 235))
        radial.setColorAt(1, QColor(255, 255, 255, 0))
        p.setBrush(radial)
        p.drawEllipse(rect)
        p.end()
        image.setDevicePixelRatio(ratio)
        self._cache = (key, image)
        return image

    def paintEvent(self, _event) -> None:  # noqa: N802
        p = QPainter(self)
        p.setRenderHint(QPainter.RenderHint.Antialiasing)
        p.drawImage(0, 0, self._wheel())
        radius = self.width() / 2 - 4
        angle = self._hue * 2 * math.pi
        pos = QPointF(self.width() / 2 + math.cos(angle) * self._sat * radius, self.height() / 2 - math.sin(angle) * self._sat * radius)
        p.setPen(QPen(QColor(0, 0, 0, 90), 6))
        p.setBrush(Qt.BrushStyle.NoBrush)
        p.drawEllipse(pos, 11, 11)
        p.setPen(QPen(QColor(255, 255, 255), 3))
        p.setBrush(qcolor(self.rgb()))
        p.drawEllipse(pos, 11, 11)


class Swatch(QAbstractButton):
    """A colour you can tap. `kind` is colour, white (warm-white LEDs) or add."""

    removeRequested = Signal(tuple)

    def __init__(self, rgb: Sequence[int] = (255, 255, 255), size: int = 34, kind: str = "colour", removable: bool = False):
        super().__init__()
        self.rgb = tuple(int(v) for v in rgb[:3])
        self.kind = kind
        self.removable = removable
        self.selected = False
        self.setFixedSize(size, size)
        self.setCursor(Qt.CursorShape.PointingHandCursor)
        self.setToolTip({"add": "Save the colour on the light", "save": "Save this colour", "white": "White LEDs"}.get(kind, hex_text(self.rgb)))
        self.setAccessibleName(self.toolTip())
        self._hover = False
        if removable:
            self.setContextMenuPolicy(Qt.ContextMenuPolicy.CustomContextMenu)
            self.customContextMenuRequested.connect(self._menu)

    def _menu(self, _pos) -> None:
        menu = QMenu(self)
        menu.addAction(glyphs.icon("trash", style.TEXT, 16), "Remove", lambda: self.removeRequested.emit(self.rgb))
        menu.exec(QCursor.pos())

    def set_selected(self, selected: bool) -> None:
        if selected != self.selected:
            self.selected = selected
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
        r = QRectF(self.rect())
        inner = r.adjusted(4, 4, -4, -4)
        if self.kind == "add":
            p.setPen(QPen(QColor(style.TEXT_3 if not self._hover else style.TEXT_2), 1.4, Qt.PenStyle.DashLine))
            p.setBrush(Qt.BrushStyle.NoBrush)
            p.drawEllipse(inner)
            s = inner.width() * 0.5
            glyphs.paint(p, "plus", QRectF(r.center().x() - s / 2, r.center().y() - s / 2, s, s), QColor(style.TEXT_2 if not self._hover else style.TEXT))
            return
        if self.selected:
            p.setPen(QPen(QColor(style.ON), 2))
            p.setBrush(Qt.BrushStyle.NoBrush)
            p.drawEllipse(r.adjusted(1, 1, -1, -1))
        elif self._hover:
            p.setPen(QPen(QColor(style.LINE_STRONG), 2))
            p.drawEllipse(r.adjusted(1, 1, -1, -1))
        p.setPen(Qt.PenStyle.NoPen)
        if self.kind == "white":
            g = QLinearGradient(inner.topLeft(), inner.bottomRight())
            g.setColorAt(0, qcolor(kelvin_rgb(0.1)))
            g.setColorAt(1, qcolor(kelvin_rgb(0.9)))
            p.setBrush(g)
        else:
            p.setBrush(qcolor(self.rgb) if self.isEnabled() else QColor(style.RAISED))
        p.drawEllipse(inner)
        if self.kind == "save":
            badge = QRectF(r.right() - 16, r.bottom() - 16, 16, 16)
            p.setBrush(QColor(style.ON))
            p.setPen(QPen(QColor(style.BG), 2))
            p.drawEllipse(badge)
            glyphs.paint(p, "plus", badge.adjusted(2.5, 2.5, -2.5, -2.5), QColor(style.ON_TEXT))

    def set_rgb(self, rgb) -> None:
        rgb = tuple(int(v) for v in rgb[:3])
        if rgb != self.rgb:
            self.rgb = rgb
            self.update()


# ----------------------------------------------------------------- choices


class Tile(QAbstractButton):
    """A selectable tile with a painted preview above a short name."""

    def __init__(self, key: str, text: str, painter: Callable[[QPainter, QRectF, bool], None], height: int = 92, tooltip: str = ""):
        super().__init__()
        self.key = key
        self.setText(text)
        self.preview = painter
        self.setCheckable(True)
        self.setFixedHeight(height)
        self.setMinimumWidth(90)
        self.setCursor(Qt.CursorShape.PointingHandCursor)
        self.setToolTip(tooltip)
        self.setAccessibleName(text)
        self._hover = False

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
        on = self.isChecked()
        p.setPen(QPen(QColor(style.ON) if on else QColor(255, 255, 255, 12), 2 if on else 1))
        p.setBrush(QColor(style.RAISED if on else style.HOVER if self._hover else style.SURFACE_2))
        p.drawRoundedRect(r, 14, 14)
        preview = QRectF(r.left() + 12, r.top() + 12, r.width() - 24, r.height() - 44)
        self.preview(p, preview, on)
        p.setPen(QColor(style.TEXT if on else style.TEXT_2))
        font = p.font()
        font.setPixelSize(12)
        font.setWeight(font.Weight.DemiBold)
        p.setFont(font)
        p.drawText(QRectF(r.left() + 8, r.bottom() - 28, r.width() - 16, 20), Qt.AlignmentFlag.AlignCenter, self.text())


class TileGroup(QWidget):
    changed = Signal(str)

    def __init__(self, tiles: Sequence[Tile], selected: str | None = None, columns: int | None = None):
        super().__init__()
        from PySide6.QtWidgets import QGridLayout

        layout = QGridLayout(self)
        layout.setContentsMargins(0, 0, 0, 0)
        layout.setSpacing(10)
        self.tiles = {tile.key: tile for tile in tiles}
        columns = columns or len(tiles)
        for i, tile in enumerate(tiles):
            layout.addWidget(tile, i // columns, i % columns)
            tile.clicked.connect(lambda _c=False, k=tile.key: self._pick(k))
        self.select(selected)

    def _pick(self, key: str) -> None:
        self.select(key)
        self.changed.emit(key)

    def select(self, key: str | None) -> None:
        for k, tile in self.tiles.items():
            tile.setChecked(k == key)


class Segments(QWidget):
    """A compact pill switch between a few short options."""

    changed = Signal(str)

    def __init__(self, options: Sequence[tuple[str, str]], selected: str | None = None, glyph_options: bool = False):
        super().__init__()
        self.options = list(options)
        self.selected = selected or self.options[0][0]
        self.glyph_options = glyph_options
        self.setFixedHeight(36)
        self.setCursor(Qt.CursorShape.PointingHandCursor)
        self.setMinimumWidth(60 * len(self.options))

    def select(self, key: str) -> None:
        self.selected = key
        self.update()

    def mousePressEvent(self, event) -> None:  # noqa: N802
        w = self.width() / len(self.options)
        index = int(clamp(event.position().x() // w, 0, len(self.options) - 1))
        key = self.options[index][0]
        if key != self.selected:
            self.selected = key
            self.update()
            self.changed.emit(key)

    def paintEvent(self, _event) -> None:  # noqa: N802
        p = QPainter(self)
        p.setRenderHint(QPainter.RenderHint.Antialiasing)
        r = QRectF(self.rect())
        p.setPen(Qt.PenStyle.NoPen)
        p.setBrush(QColor(style.SURFACE_2))
        p.drawRoundedRect(r, r.height() / 2, r.height() / 2)
        w = r.width() / len(self.options)
        font = p.font()
        font.setPixelSize(12)
        font.setWeight(font.Weight.DemiBold)
        p.setFont(font)
        for i, (key, text) in enumerate(self.options):
            cell = QRectF(r.left() + i * w, r.top(), w, r.height())
            on = key == self.selected
            if on:
                p.setPen(Qt.PenStyle.NoPen)
                p.setBrush(QColor(style.ON))
                p.drawRoundedRect(cell.adjusted(3, 3, -3, -3), (r.height() - 6) / 2, (r.height() - 6) / 2)
            ink = QColor(style.ON_TEXT if on else style.TEXT_2)
            if self.glyph_options:
                s = 18
                glyphs.paint(p, text, QRectF(cell.center().x() - s / 2, cell.center().y() - s / 2, s, s), ink)
            else:
                p.setPen(ink)
                p.drawText(cell, Qt.AlignmentFlag.AlignCenter, text)


# ----------------------------------------------------------------- modes


class ModeTile(QAbstractButton):
    """One of the five ways to drive the light. Selected = raised; running = lit in the light's colour."""

    def __init__(self, key: str, text: str):
        super().__init__()
        self.key = key
        self.setText(text)
        self.setCheckable(True)
        self.setFixedHeight(76)
        self.setMinimumWidth(96)
        self.setCursor(Qt.CursorShape.PointingHandCursor)
        self.setAccessibleName(text)
        self.running = False
        self.live = (255, 255, 255)
        self._hover = False
        self._pulse = 0.0
        self._timer = QTimer(self)
        self._timer.setInterval(50)
        self._timer.timeout.connect(self._tick)

    def set_running(self, running: bool, rgb: Sequence[int] | None = None) -> None:
        self.running = running
        if rgb is not None:
            self.live = tuple(int(v) for v in rgb[:3])
        if running and not self._timer.isActive():
            self._timer.start()
        elif not running:
            self._timer.stop()
        self.update()

    def _tick(self) -> None:
        self._pulse = (self._pulse + 0.035) % 1.0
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
        enabled = self.isEnabled()
        live = qcolor(self.live)
        if max(self.live) < 40:
            live = QColor(style.ON)
        if self.running:
            glow = QColor(live)
            glow.setAlpha(int(40 + 25 * math.sin(self._pulse * 2 * math.pi)))
            p.setPen(Qt.PenStyle.NoPen)
            p.setBrush(glow)
            p.drawRoundedRect(r.adjusted(-1, -1, 1, 1), 18, 18)
        p.setPen(QPen(QColor(255, 255, 255, 22 if selected else 8), 1))
        p.setBrush(QColor(style.RAISED if selected else style.HOVER if self._hover and enabled else style.SURFACE))
        p.drawRoundedRect(r.adjusted(1, 1, -1, -1), 16, 16)
        ink = QColor(style.TEXT if selected else style.TEXT_2 if enabled else style.TEXT_3)
        if self.running:
            ink = QColor(live) if not selected else QColor(style.TEXT)
        s = 24
        glyphs.paint(p, self.key, QRectF(r.center().x() - s / 2, r.top() + 13, s, s), live if self.running else ink)
        p.setPen(QColor(style.TEXT if selected or self.running else style.TEXT_2 if enabled else style.TEXT_3))
        font = p.font()
        font.setPixelSize(12)
        font.setWeight(font.Weight.DemiBold)
        p.setFont(font)
        p.drawText(QRectF(r.left(), r.top() + 42, r.width(), 20), Qt.AlignmentFlag.AlignCenter, self.text())
        if self.running:
            p.setPen(Qt.PenStyle.NoPen)
            p.setBrush(live)
            p.drawEllipse(QPointF(r.right() - 14, r.top() + 14), 3.5, 3.5)


class PlayButton(QAbstractButton):
    """Start / stop a mode. A big round button; stop is shown while the mode runs."""

    def __init__(self, size: int = 56):
        super().__init__()
        self.setCheckable(True)
        self.setFixedSize(size, size)
        self.setCursor(Qt.CursorShape.PointingHandCursor)
        self._hover = False
        self.setAccessibleName("Start")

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
        running = self.isChecked()
        p.setPen(Qt.PenStyle.NoPen)
        if not self.isEnabled():
            p.setBrush(QColor(style.SURFACE_2))
        elif running:
            p.setBrush(QColor(style.HOVER if self._hover else style.RAISED))
        else:
            p.setBrush(QColor("#E4E4E7" if self._hover else style.ON))
        p.drawEllipse(r)
        s = r.width() * 0.42
        ink = QColor(style.TEXT_3) if not self.isEnabled() else QColor(style.TEXT) if running else QColor(style.ON_TEXT)
        offset = 0 if running else s * 0.07
        glyphs.paint(p, "stop" if running else "play", QRectF(r.center().x() - s / 2 + offset, r.center().y() - s / 2, s, s), ink)


# ----------------------------------------------------------------- live visuals


class Meters(QWidget):
    """Live music levels as a small equaliser in the palette's colours."""

    def __init__(self, bars: int = 28):
        super().__init__()
        self.setMinimumHeight(64)
        self.bars = bars
        self.levels = [0.0] * bars
        self.colours: list[Rgb] = [(255, 255, 255)]
        self.active = False

    def push(self, energy: float, beat: float, pulse: float, colours: Sequence[Rgb], active: bool) -> None:
        self.colours = list(colours) or [(255, 255, 255)]
        self.active = active
        now = time.monotonic()
        level = clamp(max(energy, pulse * 0.9), 0, 1) if active else 0.0
        target = []
        for i in range(self.bars):
            shape = 0.55 + 0.45 * math.sin(i * 0.7 + now * 3.1) * math.cos(i * 0.31 - now * 1.7)
            target.append(clamp(level * (0.35 + 0.65 * shape) + beat * 0.25 * (i % 3 == 0), 0, 1))
        self.levels = [a + (b - a) * 0.5 for a, b in zip(self.levels, target)]
        self.update()

    def paintEvent(self, _event) -> None:  # noqa: N802
        p = QPainter(self)
        p.setRenderHint(QPainter.RenderHint.Antialiasing)
        w, h = self.width(), self.height()
        gap = 4
        bw = (w - gap * (self.bars - 1)) / self.bars
        p.setPen(Qt.PenStyle.NoPen)
        for i, level in enumerate(self.levels):
            colour = self.colours[int(i / self.bars * len(self.colours)) % len(self.colours)]
            bh = max(4.0, level * h)
            x = i * (bw + gap)
            p.setBrush(qcolor(colour, 230) if self.active else QColor(style.RAISED))
            p.drawRoundedRect(QRectF(x, (h - bh) / 2, bw, bh), bw / 2, bw / 2)


def paint_palette(p: QPainter, rect: QRectF, colours: Sequence[Rgb], radius: float | None = None, blend: bool = True) -> None:
    radius = rect.height() / 2 if radius is None else radius
    path = QPainterPath()
    path.addRoundedRect(rect, radius, radius)
    p.save()
    p.setClipPath(path)
    p.setPen(Qt.PenStyle.NoPen)
    if blend and len(colours) > 1:
        g = QLinearGradient(rect.left(), 0, rect.right(), 0)
        for i, c in enumerate(colours):
            g.setColorAt(i / (len(colours) - 1), qcolor(c))
        p.setBrush(g)
        p.drawRect(rect)
    else:
        w = rect.width() / max(1, len(colours))
        for i, c in enumerate(colours):
            p.setBrush(qcolor(c))
            p.drawRect(QRectF(rect.left() + i * w, rect.top(), w + 1, rect.height()))
    p.restore()


# ----------------------------------------------------------------- feedback


class Toast(QLabel):
    """A short message that floats at the bottom of the window and fades."""

    def __init__(self, parent: QWidget):
        super().__init__(parent)
        self.setAlignment(Qt.AlignmentFlag.AlignCenter)
        self.setWordWrap(True)
        self.hide()
        self._effect = QGraphicsOpacityEffect(self)
        self.setGraphicsEffect(self._effect)
        self._fade = QPropertyAnimation(self._effect, b"opacity", self)
        self._fade.setDuration(220)
        self._timer = QTimer(self)
        self._timer.setSingleShot(True)
        self._timer.timeout.connect(self._hide)
        self._fade.finished.connect(lambda: self.hide() if self._effect.opacity() < 0.05 else None)

    def show_message(self, text: str, level: str = "info") -> None:
        dot = {"error": style.DANGER, "success": style.OK}.get(level, style.TEXT_2)
        self.setStyleSheet(
            f"QLabel {{ background: {style.RAISED}; color: {style.TEXT}; border: 1px solid {style.LINE_STRONG};"
            f" border-left: 3px solid {dot}; border-radius: 12px; padding: 10px 16px; font-weight: 500; }}"
        )
        self.setText(text)
        parent = self.parentWidget()
        width = min(460, parent.width() - 40)
        self.setFixedWidth(width)
        self.adjustSize()
        self.move((parent.width() - width) // 2, parent.height() - self.height() - 24)
        self.raise_()
        self.show()
        self._fade.stop()
        self._fade.setStartValue(self._effect.opacity() if self.isVisible() else 0.0)
        self._fade.setEndValue(1.0)
        self._fade.start()
        self._timer.start(3600 if level == "error" else 2400)

    def _hide(self) -> None:
        self._fade.stop()
        self._fade.setStartValue(1.0)
        self._fade.setEndValue(0.0)
        self._fade.start()


class Disclosure(QWidget):
    """A quiet "more" row that reveals extra controls."""

    def __init__(self, text: str, body: QWidget, expanded: bool = False):
        super().__init__()
        layout = QVBoxLayout(self)
        layout.setContentsMargins(0, 0, 0, 0)
        layout.setSpacing(12)
        self.header = QPushButton(text)
        self.header.setProperty("kind", "ghost")
        self.header.setCursor(Qt.CursorShape.PointingHandCursor)
        self.header.setIconSize(QSize(16, 16))
        self.header.setStyleSheet("text-align: left; padding: 6px 8px;")
        self.header.clicked.connect(self.toggle)
        layout.addWidget(self.header)
        self.body = body
        layout.addWidget(body)
        self.set_expanded(expanded)

    def toggle(self) -> None:
        self.set_expanded(not self.body.isVisible())

    def set_expanded(self, expanded: bool) -> None:
        self.body.setVisible(expanded)
        self.header.setIcon(glyphs.icon("chevron_down" if not expanded else "close", style.TEXT_2, 16))
