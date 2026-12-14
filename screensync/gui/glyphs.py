"""Line icons drawn with QPainter on a 24-unit grid, so they stay crisp and take any colour."""

from __future__ import annotations

import math

from PySide6.QtCore import QPointF, QRectF, Qt
from PySide6.QtGui import QColor, QIcon, QPainter, QPainterPath, QPen, QPixmap


def pen(colour: QColor, width: float = 1.8) -> QPen:
    return QPen(colour, width, Qt.PenStyle.SolidLine, Qt.PenCapStyle.RoundCap, Qt.PenJoinStyle.RoundJoin)


def _power(p, c):
    p.setPen(pen(c, 2.0))
    p.drawArc(QRectF(5, 5.5, 14, 14), 125 * 16, 290 * 16)
    p.drawLine(QPointF(12, 3.5), QPointF(12, 11))


def _sun(p, c):
    p.setPen(pen(c))
    p.drawEllipse(QPointF(12, 12), 3.6, 3.6)
    for i in range(8):
        a = i * math.pi / 4
        p.drawLine(QPointF(12 + 6.4 * math.cos(a), 12 + 6.4 * math.sin(a)), QPointF(12 + 8.4 * math.cos(a), 12 + 8.4 * math.sin(a)))


def _dim(p, c):
    p.setPen(pen(c))
    p.drawEllipse(QPointF(12, 12), 3.2, 3.2)
    for i in range(8):
        a = i * math.pi / 4
        p.drawPoint(QPointF(12 + 6.6 * math.cos(a), 12 + 6.6 * math.sin(a)))


def _thermo(p, c):
    p.setPen(pen(c))
    path = QPainterPath()
    path.moveTo(10, 14)
    path.lineTo(10, 5.5)
    path.arcTo(QRectF(10, 3.5, 4, 4), 180, -180)
    path.lineTo(14, 14)
    path.arcTo(QRectF(8, 12.5, 8, 8), 60, -300)
    p.drawPath(path)
    p.setBrush(c)
    p.drawEllipse(QPointF(12, 16.5), 1.6, 1.6)


def _colour(p, c):
    p.setPen(pen(c))
    path = QPainterPath()
    path.moveTo(12, 3.5)
    path.cubicTo(12, 3.5, 5.5, 10.5, 5.5, 14.5)
    path.cubicTo(5.5, 18.2, 8.4, 20.5, 12, 20.5)
    path.cubicTo(15.6, 20.5, 18.5, 18.2, 18.5, 14.5)
    path.cubicTo(18.5, 10.5, 12, 3.5, 12, 3.5)
    p.drawPath(path)


def _display(p, c):
    p.setPen(pen(c))
    p.drawRoundedRect(QRectF(3, 4.5, 18, 12), 2.2, 2.2)
    p.drawLine(QPointF(9, 20), QPointF(15, 20))
    p.drawLine(QPointF(12, 16.5), QPointF(12, 20))


def _wave(p, c):
    p.setPen(pen(c, 2.0))
    for x, h in ((4.5, 4), (8.25, 10), (12, 15), (15.75, 8), (19.5, 5)):
        p.drawLine(QPointF(x, 12 - h / 2), QPointF(x, 12 + h / 2))


def _disc(p, c):
    p.setPen(pen(c))
    p.drawRoundedRect(QRectF(3.5, 3.5, 17, 17), 3.5, 3.5)
    p.drawEllipse(QPointF(12, 12), 4.8, 4.8)
    p.setBrush(c)
    p.drawEllipse(QPointF(12, 12), 1.1, 1.1)


def _sparkle(p, c):
    p.setPen(pen(c))
    path = QPainterPath()
    path.moveTo(11, 3.5)
    path.cubicTo(11.6, 8.6, 13.2, 10.4, 18.5, 11)
    path.cubicTo(13.2, 11.6, 11.6, 13.4, 11, 18.5)
    path.cubicTo(10.4, 13.4, 8.8, 11.6, 3.5, 11)
    path.cubicTo(8.8, 10.4, 10.4, 8.6, 11, 3.5)
    p.drawPath(path)
    p.drawLine(QPointF(18.5, 16.5), QPointF(18.5, 21))
    p.drawLine(QPointF(16.25, 18.75), QPointF(20.75, 18.75))


def _gear(p, c):
    p.setPen(pen(c))
    p.drawEllipse(QPointF(12, 12), 3, 3)
    path = QPainterPath()
    teeth = 8
    for i in range(teeth * 2 + 1):
        a = i * math.pi / teeth - math.pi / 2
        r = 8.6 if i % 2 == 0 else 6.6
        pt = QPointF(12 + r * math.cos(a), 12 + r * math.sin(a))
        path.moveTo(pt) if i == 0 else path.lineTo(pt)
    p.drawPath(path)


def _plus(p, c):
    p.setPen(pen(c, 2.0))
    p.drawLine(QPointF(12, 5.5), QPointF(12, 18.5))
    p.drawLine(QPointF(5.5, 12), QPointF(18.5, 12))


def _close(p, c):
    p.setPen(pen(c, 2.0))
    p.drawLine(QPointF(6.5, 6.5), QPointF(17.5, 17.5))
    p.drawLine(QPointF(17.5, 6.5), QPointF(6.5, 17.5))


def _check(p, c):
    p.setPen(pen(c, 2.2))
    p.drawPolyline([QPointF(5.5, 12.5), QPointF(10, 17), QPointF(18.5, 7.5)])


def _play(p, c):
    p.setPen(Qt.PenStyle.NoPen)
    p.setBrush(c)
    path = QPainterPath()
    path.moveTo(8.5, 5.5)
    path.lineTo(18.5, 12)
    path.lineTo(8.5, 18.5)
    path.closeSubpath()
    p.drawPath(path)


def _stop(p, c):
    p.setPen(Qt.PenStyle.NoPen)
    p.setBrush(c)
    p.drawRoundedRect(QRectF(6.5, 6.5, 11, 11), 2.2, 2.2)


def _chevron_down(p, c):
    p.setPen(pen(c, 2.0))
    p.drawPolyline([QPointF(7, 10), QPointF(12, 15), QPointF(17, 10)])


def _chevron_left(p, c):
    p.setPen(pen(c, 2.0))
    p.drawPolyline([QPointF(14.5, 6.5), QPointF(9, 12), QPointF(14.5, 17.5)])


def _import(p, c):
    p.setPen(pen(c))
    p.drawLine(QPointF(12, 3.5), QPointF(12, 14))
    p.drawPolyline([QPointF(8, 10), QPointF(12, 14), QPointF(16, 10)])
    p.drawPolyline([QPointF(4.5, 15), QPointF(4.5, 19.5), QPointF(19.5, 19.5), QPointF(19.5, 15)])


def _export(p, c):
    p.setPen(pen(c))
    p.drawLine(QPointF(12, 14), QPointF(12, 3.5))
    p.drawPolyline([QPointF(8, 7.5), QPointF(12, 3.5), QPointF(16, 7.5)])
    p.drawPolyline([QPointF(4.5, 15), QPointF(4.5, 19.5), QPointF(19.5, 19.5), QPointF(19.5, 15)])


def _phone(p, c):
    p.setPen(pen(c))
    p.drawRoundedRect(QRectF(7, 3, 10, 18), 2.4, 2.4)
    p.drawLine(QPointF(10.5, 18), QPointF(13.5, 18))


def _trash(p, c):
    p.setPen(pen(c))
    p.drawLine(QPointF(4.5, 6.5), QPointF(19.5, 6.5))
    p.drawPolyline([QPointF(9.5, 6.5), QPointF(9.5, 4), QPointF(14.5, 4), QPointF(14.5, 6.5)])
    p.drawPolyline([QPointF(6.5, 6.5), QPointF(7.5, 20), QPointF(16.5, 20), QPointF(17.5, 6.5)])


def _edit(p, c):
    p.setPen(pen(c))
    path = QPainterPath()
    path.moveTo(15.5, 4.5)
    path.lineTo(19.5, 8.5)
    path.lineTo(9, 19)
    path.lineTo(4.5, 19.5)
    path.lineTo(5, 15)
    path.closeSubpath()
    p.drawPath(path)


def _bars(p, c):
    """Letterbox bars: ignore black bars."""
    p.setPen(pen(c))
    p.drawRoundedRect(QRectF(3, 4.5, 18, 15), 2.2, 2.2)
    p.setBrush(c)
    p.drawRect(QRectF(3.5, 5, 17, 3))
    p.drawRect(QRectF(3.5, 16, 17, 3))


def _moon(p, c):
    p.setPen(pen(c))
    path = QPainterPath()
    path.moveTo(15.5, 4)
    path.arcTo(QRectF(4, 4, 16, 16), 70, 260)
    path.cubicTo(QPointF(13, 20), QPointF(19, 17), QPointF(20, 14))
    path.cubicTo(QPointF(13, 16), QPointF(10, 9), QPointF(15.5, 4))
    p.drawPath(path)


def _bulb(p, c):
    p.setPen(pen(c))
    p.drawEllipse(QPointF(12, 10), 5.4, 5.4)
    p.drawLine(QPointF(9.5, 18), QPointF(14.5, 18))
    p.drawLine(QPointF(10.5, 20.5), QPointF(13.5, 20.5))
    p.drawLine(QPointF(10, 15.2), QPointF(10, 18))
    p.drawLine(QPointF(14, 15.2), QPointF(14, 18))


def _layers(p, c):
    """Static UI: stacked windows."""
    p.setPen(pen(c))
    p.drawRoundedRect(QRectF(3.5, 7.5, 13, 10), 2, 2)
    p.drawPolyline([QPointF(7.5, 7.5), QPointF(7.5, 4.5), QPointF(20.5, 4.5), QPointF(20.5, 14.5), QPointF(16.5, 14.5)])


def _timer(p, c):
    p.setPen(pen(c))
    p.drawEllipse(QPointF(12, 13), 7.5, 7.5)
    p.drawLine(QPointF(12, 13), QPointF(12, 9))
    p.drawLine(QPointF(10, 3.5), QPointF(14, 3.5))


def _reset(p, c):
    p.setPen(pen(c))
    p.drawArc(QRectF(5, 5, 14, 14), 100 * 16, 290 * 16)
    p.drawPolyline([QPointF(5, 4.5), QPointF(5.4, 9), QPointF(9.8, 8.4)])


def _folder(p, c):
    p.setPen(pen(c))
    path = QPainterPath()
    path.moveTo(3.5, 18.5)
    path.lineTo(3.5, 6)
    path.lineTo(9.5, 6)
    path.lineTo(11.5, 8)
    path.lineTo(20.5, 8)
    path.lineTo(20.5, 18.5)
    path.closeSubpath()
    p.drawPath(path)


def _link(p, c):
    p.setPen(pen(c))
    p.drawPolyline([QPointF(13.5, 4.5), QPointF(19.5, 4.5), QPointF(19.5, 10.5)])
    p.drawLine(QPointF(19.5, 4.5), QPointF(11, 13))
    p.drawPolyline([QPointF(16.5, 14), QPointF(16.5, 19.5), QPointF(4.5, 19.5), QPointF(4.5, 7.5), QPointF(10, 7.5)])


def _eye(p, c):
    p.setPen(pen(c))
    path = QPainterPath()
    path.moveTo(2.5, 12)
    path.cubicTo(6, 5.5, 18, 5.5, 21.5, 12)
    path.cubicTo(18, 18.5, 6, 18.5, 2.5, 12)
    p.drawPath(path)
    p.drawEllipse(QPointF(12, 12), 3, 3)


def _quit(p, c):
    p.setPen(pen(c))
    p.drawPolyline([QPointF(10, 4.5), QPointF(4.5, 4.5), QPointF(4.5, 19.5), QPointF(10, 19.5)])
    p.drawLine(QPointF(9.5, 12), QPointF(20, 12))
    p.drawPolyline([QPointF(16, 8), QPointF(20, 12), QPointF(16, 16)])


def _loop(p, c):
    p.setPen(pen(c))
    p.drawArc(QRectF(4, 6, 16, 12), 30 * 16, 300 * 16)
    p.drawPolyline([QPointF(17, 4.5), QPointF(18.9, 8.2), QPointF(15, 9.3)])


DRAW = {
    "power": _power, "sun": _sun, "dim": _dim, "thermo": _thermo, "colour": _colour, "off": _colour,
    "display": _display, "screen": _display, "wave": _wave, "music": _wave, "disc": _disc, "album_art": _disc,
    "sparkle": _sparkle, "scenes": _sparkle, "gear": _gear, "plus": _plus, "close": _close, "check": _check,
    "play": _play, "stop": _stop, "chevron_down": _chevron_down, "back": _chevron_left, "import": _import,
    "export": _export, "phone": _phone, "trash": _trash, "edit": _edit, "bars": _bars, "moon": _moon,
    "bulb": _bulb, "layers": _layers, "timer": _timer, "reset": _reset, "folder": _folder, "link": _link,
    "eye": _eye, "quit": _quit, "loop": _loop,
}


def paint(painter: QPainter, name: str, rect: QRectF, colour: QColor | str) -> None:
    painter.save()
    painter.setRenderHint(QPainter.RenderHint.Antialiasing)
    painter.translate(rect.topLeft())
    painter.scale(rect.width() / 24, rect.height() / 24)
    painter.setBrush(Qt.BrushStyle.NoBrush)
    DRAW[name](painter, QColor(colour))
    painter.restore()


def pixmap(name: str, colour: QColor | str, size: int = 18, ratio: float = 2.0) -> QPixmap:
    image = QPixmap(round(size * ratio), round(size * ratio))
    image.fill(Qt.GlobalColor.transparent)
    image.setDevicePixelRatio(ratio)
    painter = QPainter(image)
    paint(painter, name, QRectF(0, 0, size, size), colour)
    painter.end()
    return image


def icon(name: str, colour: QColor | str, size: int = 18) -> QIcon:
    return QIcon(pixmap(name, colour, size))
