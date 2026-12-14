"""Settings: the light, calibration, diagnostics and the app."""

from __future__ import annotations

from PySide6.QtCore import QRectF, Qt, QUrl
from PySide6.QtGui import QColor, QDesktopServices, QPainter, QPixmap
from PySide6.QtWidgets import (
    QComboBox,
    QDialog,
    QFileDialog,
    QGridLayout,
    QHBoxLayout,
    QLabel,
    QLineEdit,
    QMessageBox,
    QStackedWidget,
    QVBoxLayout,
    QWidget,
)

from screensync.gui import glyphs, style
from screensync.gui.controller import MODE_LABELS, AppController
from screensync.gui.controls import IconButton, Segments, Surface, TrackSlider, button, caption, label, qcolor
from screensync.gui.views.common import Field, View, grid, times
from screensync.light_profiles import LightProfile

PROFILE_FILTER = "TuyaSync light (*.tuyasync-profile.json);;JSON (*.json);;All files (*)"
KEYS_GUIDE_URL = "https://github.com/jasonacox/tinytuya#setup-wizard---getting-local-keys"


def open_keys_guide() -> None:
    QDesktopServices.openUrl(QUrl(KEYS_GUIDE_URL))


class Dot(QWidget):
    def __init__(self, size: int = 10):
        super().__init__()
        self.setFixedSize(size, size)
        self.colour = QColor(style.TEXT_3)

    def set_colour(self, colour: str | QColor) -> None:
        self.colour = QColor(colour)
        self.update()

    def paintEvent(self, _event) -> None:  # noqa: N802
        p = QPainter(self)
        p.setRenderHint(QPainter.RenderHint.Antialiasing)
        p.setPen(Qt.PenStyle.NoPen)
        p.setBrush(self.colour)
        p.drawEllipse(QRectF(self.rect()))


class MiniBatten(QWidget):
    def __init__(self, lit: bool = True):
        super().__init__()
        self.setFixedSize(46, 46)
        self.lit = lit

    def paintEvent(self, _event) -> None:  # noqa: N802
        p = QPainter(self)
        p.setRenderHint(QPainter.RenderHint.Antialiasing)
        p.setPen(Qt.PenStyle.NoPen)
        p.setBrush(QColor(style.RAISED))
        p.drawRoundedRect(QRectF(self.rect()), 12, 12)
        p.setBrush(QColor(style.ON if self.lit else style.TEXT_3))
        p.drawRoundedRect(QRectF(9, 20, 28, 6), 3, 3)


# ------------------------------------------------------------------ dialogs


class AddLightDialog(QDialog):
    def __init__(self, save, parent=None):
        super().__init__(parent)
        self.setWindowTitle("Add a light")
        self.setModal(True)
        self.setMinimumWidth(440)
        self._save = save
        layout = QVBoxLayout(self)
        layout.setContentsMargins(24, 24, 24, 20)
        layout.setSpacing(14)
        layout.addWidget(label("Add a light", "title"))
        self.name = QLineEdit("Desk batten")
        self.device_id = QLineEdit()
        self.device_id.setPlaceholderText("bf1234…")
        self.local_key = QLineEdit()
        self.local_key.setEchoMode(QLineEdit.EchoMode.Password)
        self.local_key.setPlaceholderText("16 characters")
        reveal = self.local_key.addAction(glyphs.icon("eye", style.TEXT_2, 16), QLineEdit.ActionPosition.TrailingPosition)
        reveal.triggered.connect(self._reveal)
        self.ip = QLineEdit()
        self.ip.setPlaceholderText("Auto")
        self.protocol = QComboBox()
        self.protocol.addItems(["3.5", "3.4", "3.3"])
        layout.addWidget(Field("Name", self.name))
        layout.addWidget(Field("Device ID", self.device_id))
        layout.addWidget(Field("Local Key", self.local_key))
        row = QHBoxLayout()
        row.setSpacing(12)
        row.addWidget(Field("Address", self.ip), 3)
        row.addWidget(Field("Protocol", self.protocol), 1)
        layout.addLayout(row)
        self.error = label("", "value")
        self.error.setStyleSheet(f"color: {style.DANGER};")
        self.error.setWordWrap(True)
        self.error.hide()
        layout.addWidget(self.error)
        actions = QHBoxLayout()
        actions.addWidget(button("Find my keys", "ghost", open_keys_guide, glyph="link"))
        actions.addStretch(1)
        actions.addWidget(button("Cancel", "ghost", self.reject))
        submit = button("Connect", "primary", self._submit)
        submit.setDefault(True)
        actions.addWidget(submit)
        layout.addLayout(actions)

    def _reveal(self) -> None:
        hidden = self.local_key.echoMode() == QLineEdit.EchoMode.Password
        self.local_key.setEchoMode(QLineEdit.EchoMode.Normal if hidden else QLineEdit.EchoMode.Password)

    def _submit(self) -> None:
        fields = {
            "name": self.name.text().strip() or "My light",
            "device_id": self.device_id.text().strip(),
            "local_key": self.local_key.text(),
            "ip_address": self.ip.text().strip(),
            "protocol": self.protocol.currentText(),
        }
        try:
            self._save(fields)
        except Exception as error:
            self.error.setText(str(error))
            self.error.show()
            return
        self.accept()


class ShareDialog(QDialog):
    """A QR code the Android app scans to add the same light."""

    def __init__(self, profile: LightProfile, parent=None):
        super().__init__(parent)
        from screensync.phone_share import qr_png_bytes, share_payload

        self.setWindowTitle("Phone")
        self.setModal(True)
        layout = QVBoxLayout(self)
        layout.setContentsMargins(28, 24, 28, 22)
        layout.setSpacing(14)
        head = QHBoxLayout()
        icon = QLabel()
        icon.setPixmap(glyphs.pixmap("phone", style.TEXT, 22))
        head.addWidget(icon)
        head.addWidget(label(profile.name, "name"))
        head.addStretch(1)
        layout.addLayout(head)
        qr = QLabel()
        pixmap = QPixmap()
        pixmap.loadFromData(qr_png_bytes(share_payload(profile), scale=7))
        qr.setPixmap(pixmap)
        qr.setAlignment(Qt.AlignmentFlag.AlignCenter)
        qr.setStyleSheet("background: white; border-radius: 16px; padding: 10px;")
        layout.addWidget(qr)
        layout.addWidget(button("Done", "primary", self.accept))


# ------------------------------------------------------------------ tabs


class LightTab(QWidget):
    def __init__(self, controller: AppController):
        super().__init__()
        self.controller = controller
        layout = QVBoxLayout(self)
        layout.setContentsMargins(0, 0, 0, 0)
        layout.setSpacing(12)
        self.list = QVBoxLayout()
        self.list.setSpacing(10)
        layout.addLayout(self.list)
        actions = QHBoxLayout()
        actions.setSpacing(8)
        actions.addWidget(button("Add light", "primary", self.add_light, glyph="plus"))
        actions.addWidget(button("Import", None, self.import_profile, glyph="import"))
        actions.addStretch(1)
        actions.addWidget(button("Find my keys", "ghost", open_keys_guide, glyph="link"))
        layout.addLayout(actions)
        layout.addStretch(1)
        self.dots: dict[str, Dot] = {}
        self.addresses: dict[str, QLabel] = {}
        controller.profilesChanged.connect(self.rebuild)
        self.rebuild()

    def rebuild(self) -> None:
        while self.list.count():
            item = self.list.takeAt(0)
            if item.widget():
                item.widget().deleteLater()
        self.dots, self.addresses = {}, {}
        for profile in self.controller.profiles():
            card = Surface(padding=14, spacing=0)
            row = QHBoxLayout()
            row.setSpacing(14)
            row.addWidget(MiniBatten())
            text = QVBoxLayout()
            text.setSpacing(2)
            name_row = QHBoxLayout()
            name_row.setSpacing(8)
            dot = Dot(8)
            name_row.addWidget(label(profile.name, "name"))
            name_row.addWidget(dot)
            name_row.addStretch(1)
            text.addLayout(name_row)
            address = label(f"{profile.ip_address or 'Auto'}  ·  {profile.device_id[:8]}…", "value")
            text.addWidget(address)
            row.addLayout(text, 1)
            for glyph, tip, action in (
                ("phone", "Add to phone", lambda _c=False, p=profile: ShareDialog(p, self.window()).exec()),
                ("export", "Export", lambda _c=False, p=profile: self.export_profile(p)),
                ("trash", "Remove", lambda _c=False, p=profile: self.remove_profile(p)),
            ):
                b = IconButton(glyph, 36, tip)
                b.clicked.connect(action)
                row.addWidget(b)
            card.add(row)
            self.list.addWidget(card)
            self.dots[profile.device_id] = dot
            self.addresses[profile.device_id] = address

    def refresh(self, info: dict) -> None:
        for device_id, dot in self.dots.items():
            if info.get("device_id") == device_id:
                dot.set_colour(style.OK if info.get("connected") else style.DANGER)

    def add_light(self) -> None:
        def save(fields):
            profile = self.controller.add_profile(**fields)
            self.controller.notice.emit(f"{profile.name} added", "success")

        AddLightDialog(save, self.window()).exec()

    def import_profile(self) -> None:
        source, _ = QFileDialog.getOpenFileName(self.window(), "Import light", "", PROFILE_FILTER)
        if not source:
            return
        try:
            profile = self.controller.import_profile(source)
        except Exception as error:
            QMessageBox.warning(self.window(), "Import", str(error))
            return
        self.controller.notice.emit(f"{profile.name} added", "success")

    def export_profile(self, profile: LightProfile) -> None:
        destination, _ = QFileDialog.getSaveFileName(self.window(), "Export light", f"{profile.name}.tuyasync-profile.json", PROFILE_FILTER)
        if not destination:
            return
        try:
            self.controller.export_profile(profile, destination)
        except Exception as error:
            QMessageBox.warning(self.window(), "Export", str(error))
            return
        self.controller.notice.emit("Exported. The file holds the Local Key: keep it private.", "success")

    def remove_profile(self, profile: LightProfile) -> None:
        if QMessageBox.question(self.window(), "Remove", f"Remove {profile.name} and its Local Key from this computer?") != QMessageBox.StandardButton.Yes:
            return
        try:
            self.controller.remove_profile(profile)
        except Exception as error:
            QMessageBox.warning(self.window(), "Remove", str(error))


class CalibrationTab(QWidget):
    def __init__(self, controller: AppController):
        super().__init__()
        self.controller = controller
        layout = QVBoxLayout(self)
        layout.setContentsMargins(0, 0, 0, 0)
        layout.setSpacing(12)
        self.sliders: dict[str, TrackSlider] = {}
        panel = Surface(padding=22, spacing=16)
        fields = []
        for key, title, tint in (("red_gain", "Red", (255, 69, 58)), ("green_gain", "Green", (48, 209, 88)), ("blue_gain", "Blue", (10, 132, 255))):
            slider = TrackSlider(0.5, 1.5, getattr(controller.screen, key), 0.01, fmt=times, tint=tint, height=40, name=title)
            slider.committed.connect(lambda v, k=key: controller.update_screen(**{k: v}))
            self.sliders[key] = slider
            fields.append(Field(title, slider))
        panel.add(grid(fields, columns=1))
        saturation = TrackSlider(0.5, 1.5, controller.screen.output_saturation, 0.01, fmt=times, height=40, name="Saturation",
                                 gradient=lambda t: tuple(int(150 + (c - 150) * t) for c in (255, 60, 170)))
        saturation.committed.connect(lambda v: controller.update_screen(output_saturation=v))
        gamma = TrackSlider(0.5, 1.8, controller.screen.output_gamma, 0.01, fmt=lambda v: f"{v:.2f}", height=40, name="Gamma",
                            gradient=lambda t: (int(40 + 215 * (1 - t) ** 0.7),) * 3)
        gamma.committed.connect(lambda v: controller.update_screen(output_gamma=v))
        self.sliders["output_saturation"] = saturation
        self.sliders["output_gamma"] = gamma
        panel.add(grid([Field("Saturation", saturation), Field("Gamma", gamma)]))
        layout.addWidget(panel)
        layout.addStretch(1)
        controller.screenSettingsChanged.connect(self.sync)

    def sync(self) -> None:
        for key, slider in self.sliders.items():
            slider.setValue(getattr(self.controller.screen, key))


class Readout(QWidget):
    """Label / value pairs in two columns."""

    def __init__(self, rows):
        super().__init__()
        layout = QGridLayout(self)
        layout.setContentsMargins(0, 0, 0, 0)
        layout.setHorizontalSpacing(24)
        layout.setVerticalSpacing(10)
        self.values: dict[str, QLabel] = {}
        half = (len(rows) + 1) // 2
        for i, (key, title) in enumerate(rows):
            column = 0 if i < half else 2
            row = i if i < half else i - half
            layout.addWidget(label(title, "value"), row, column)
            value = label("—", "mono")
            value.setTextInteractionFlags(Qt.TextInteractionFlag.TextSelectableByMouse)
            layout.addWidget(value, row, column + 1)
            self.values[key] = value
        layout.setColumnStretch(1, 1)
        layout.setColumnStretch(3, 1)

    def set(self, key: str, text: str) -> None:
        if self.values[key].text() != text:
            self.values[key].setText(text)


class PipelineSwatch(QWidget):
    def __init__(self, title: str):
        super().__init__()
        self.setFixedSize(110, 72)
        self.title = title
        self.rgb = (0, 0, 0)

    def set_rgb(self, rgb) -> None:
        self.rgb = tuple(int(v) for v in rgb[:3])
        self.update()

    def paintEvent(self, _event) -> None:  # noqa: N802
        p = QPainter(self)
        p.setRenderHint(QPainter.RenderHint.Antialiasing)
        p.setPen(Qt.PenStyle.NoPen)
        p.setBrush(qcolor(self.rgb))
        p.drawRoundedRect(QRectF(0, 0, self.width(), 44), 10, 10)
        p.setPen(QColor(style.TEXT_2))
        font = p.font()
        font.setPixelSize(11)
        p.setFont(font)
        p.drawText(QRectF(0, 50, self.width(), 18), Qt.AlignmentFlag.AlignCenter, self.title)


class DiagnosticsTab(QWidget):
    ROWS = (
        ("connection", "Connection"), ("device", "Address"), ("retry", "Reconnects"), ("last_error", "Last error"),
        ("mode", "Mode"), ("monitor", "Display"), ("transport", "Output"), ("capture_fps", "Capture"),
        ("processing_fps", "Processing"), ("lighting_hz", "Sent"), ("latency", "Latency"), ("skips", "Skips"),
        ("failures", "Failures"), ("region", "Region"),
    )

    def __init__(self, controller: AppController):
        super().__init__()
        self.controller = controller
        layout = QVBoxLayout(self)
        layout.setContentsMargins(0, 0, 0, 0)
        layout.setSpacing(12)
        pipe = Surface(padding=18, spacing=0)
        row = QHBoxLayout()
        row.setSpacing(12)
        self.swatches = {key: PipelineSwatch(title) for key, title in (("raw_rgb", "Screen"), ("smoothed_rgb", "Smoothed"), ("final_rgb", "Light"))}
        for swatch in self.swatches.values():
            row.addWidget(swatch)
        row.addStretch(1)
        pipe.add(row)
        layout.addWidget(pipe)
        panel = Surface(padding=20, spacing=0)
        self.readout = Readout(self.ROWS)
        panel.add(self.readout)
        layout.addWidget(panel)
        layout.addStretch(1)

    def refresh(self, snapshot: dict, info: dict) -> None:
        for key, swatch in self.swatches.items():
            swatch.set_rgb(snapshot.get(key, (0, 0, 0)) or (0, 0, 0))
        r = self.readout
        r.set("connection", "Connected" if info.get("connected") else str(info.get("message") or info.get("state", "—")))
        r.set("device", f"{info.get('ip', '—')}  ·  v{info.get('protocol', '—')}")
        r.set("retry", f"{info.get('reconnect_count', 0)}  ·  {info.get('failure_count', 0)} failed")
        r.set("last_error", str(info.get("last_error") or "—")[:60])
        r.set("mode", MODE_LABELS.get(self.controller.active_mode, "—"))
        r.set("monitor", self.controller.monitor_label())
        r.set("transport", self.controller.screen.output_transport)
        r.set("capture_fps", f"{snapshot.get('capture_fps', 0):.1f} fps")
        r.set("processing_fps", f"{snapshot.get('processing_fps', 0):.1f} fps")
        r.set("lighting_hz", f"{snapshot.get('lighting_hz', 0):.1f} / {self.controller.screen.update_rate:.0f} Hz")
        r.set("latency", f"{snapshot.get('average_latency_ms', 0):.0f} ms  ·  p95 {snapshot.get('p95_latency_ms', 0):.0f}")
        r.set("skips", f"{snapshot.get('deadband_skips', 0)} deadband  ·  {snapshot.get('rate_limit_skips', 0)} rate")
        r.set("failures", f"{snapshot.get('processing_failures', 0)} processing  ·  {snapshot.get('failed_commands', 0)} commands")
        region = snapshot.get("selected_region")
        r.set("region", "×".join(str(v) for v in region[2:]) if isinstance(region, (list, tuple)) and len(region) == 4 else "—")


class AppTab(QWidget):
    def __init__(self, controller: AppController, quit_app):
        super().__init__()
        layout = QVBoxLayout(self)
        layout.setContentsMargins(0, 0, 0, 0)
        layout.setSpacing(12)
        panel = Surface(padding=20, spacing=12)
        path = controller.settings_path
        panel.add(caption("Data"))
        row = QHBoxLayout()
        row.addWidget(label(str(path.parent) if path else "—", "mono"), 1)
        if path:
            row.addWidget(button("Open", None, lambda: QDesktopServices.openUrl(QUrl.fromLocalFile(str(path.parent))), glyph="folder"))
        panel.add(row)
        layout.addWidget(panel)
        actions = QHBoxLayout()
        actions.addStretch(1)
        actions.addWidget(button("Quit TuyaSync", "danger", quit_app, glyph="quit"))
        layout.addLayout(actions)
        layout.addStretch(1)


class SettingsView(View):
    TABS = (("light", "Light"), ("calibration", "Calibrate"), ("diagnostics", "Diagnostics"), ("app", "App"))

    def __init__(self, controller: AppController, quit_app, on_back):
        super().__init__()
        self.controller = controller
        head = QHBoxLayout()
        head.setSpacing(14)
        back = IconButton("back", 36, "Back")
        back.clicked.connect(on_back)
        head.addWidget(back)
        head.addWidget(label("Settings", "title"))
        head.addStretch(1)
        self.tabs = Segments(self.TABS, "light")
        self.tabs.setFixedWidth(420)
        head.addWidget(self.tabs)
        self.add(head)
        self.stack = QStackedWidget()
        self.light = LightTab(controller)
        self.calibration = CalibrationTab(controller)
        self.diagnostics = DiagnosticsTab(controller)
        self.app = AppTab(controller, quit_app)
        self.pages = {"light": self.light, "calibration": self.calibration, "diagnostics": self.diagnostics, "app": self.app}
        for page in self.pages.values():
            self.stack.addWidget(page)
        self.add(self.stack)
        self.finish()
        self.tabs.changed.connect(self.show_tab)

    def show_tab(self, key: str) -> None:
        self.tabs.select(key)
        self.stack.setCurrentWidget(self.pages.get(key, self.light))

    def refresh(self, snapshot: dict, info: dict) -> None:
        self.light.refresh(info)
        if self.stack.currentWidget() is self.diagnostics and self.isVisible():
            self.diagnostics.refresh(snapshot, info)


class WelcomeView(View):
    """No light yet: two ways in."""

    def __init__(self, controller: AppController, add_light, import_profile):
        super().__init__()
        self.content.addStretch(1)
        title = label("Add your light", "title")
        title.setAlignment(Qt.AlignmentFlag.AlignCenter)
        self.add(title)
        row = QHBoxLayout()
        row.setSpacing(14)
        row.addStretch(1)
        for glyph, text, action in (("import", "Import profile", import_profile), ("edit", "Enter keys", add_light)):
            tile = BigChoice(glyph, text)
            tile.clicked.connect(action)
            row.addWidget(tile)
        row.addStretch(1)
        self.add(row)
        link = button("Find my keys", "ghost", open_keys_guide, glyph="link")
        foot = QHBoxLayout()
        foot.addStretch(1)
        foot.addWidget(link)
        foot.addStretch(1)
        self.add(foot)
        self.content.addStretch(2)


class BigChoice(QWidget):
    from PySide6.QtCore import Signal as _Signal

    clicked = _Signal()

    def __init__(self, glyph: str, text: str):
        super().__init__()
        self.glyph, self.text = glyph, text
        self.setFixedSize(200, 150)
        self.setCursor(Qt.CursorShape.PointingHandCursor)
        self._hover = False

    def enterEvent(self, _e) -> None:  # noqa: N802
        self._hover = True
        self.update()

    def leaveEvent(self, _e) -> None:  # noqa: N802
        self._hover = False
        self.update()

    def mousePressEvent(self, event) -> None:  # noqa: N802
        if event.button() == Qt.MouseButton.LeftButton:
            self.clicked.emit()

    def paintEvent(self, _event) -> None:  # noqa: N802
        p = QPainter(self)
        p.setRenderHint(QPainter.RenderHint.Antialiasing)
        r = QRectF(self.rect()).adjusted(1, 1, -1, -1)
        p.setPen(QColor(255, 255, 255, 14))
        p.setBrush(QColor(style.HOVER if self._hover else style.SURFACE))
        p.drawRoundedRect(r, 18, 18)
        s = 34
        glyphs.paint(p, self.glyph, QRectF(r.center().x() - s / 2, r.top() + 38, s, s), QColor(style.TEXT))
        p.setPen(QColor(style.TEXT))
        font = p.font()
        font.setPixelSize(14)
        font.setWeight(font.Weight.DemiBold)
        p.setFont(font)
        p.drawText(QRectF(r.left(), r.top() + 90, r.width(), 24), Qt.AlignmentFlag.AlignCenter, self.text)
