"""The main window: the light on top, five ways to drive it, and the controls for the chosen one."""

from __future__ import annotations

import sys

from PySide6.QtCore import Qt
from PySide6.QtGui import QKeySequence, QShortcut
from PySide6.QtWidgets import QApplication, QHBoxLayout, QMainWindow, QStackedWidget, QVBoxLayout, QWidget

from screensync.gui import style
from screensync.gui.controller import LIVE_COLOUR_MODES, AppController
from screensync.gui.controls import Batten, IconButton, ModeTile, PowerButton, Toast, kelvin_rgb, label
from screensync.gui.views.album import AlbumView
from screensync.gui.views.colour import ColourView
from screensync.gui.views.music import MusicView
from screensync.gui.views.scenes import ScenesView, scene_colours
from screensync.gui.views.screen import ScreenView
from screensync.gui.views.settings import Dot, SettingsView, WelcomeView

MODES = (("off", "Colour"), ("screen", "Screen"), ("music", "Music"), ("album_art", "Album"), ("scenes", "Scenes"))


def dark_title_bar(window: QWidget) -> None:
    """Ask Windows for a dark caption bar (macOS follows the app's dark colour scheme)."""
    if sys.platform != "win32":
        return
    try:
        import ctypes

        value = ctypes.c_int(1)
        for attribute in (20, 19):  # DWMWA_USE_IMMERSIVE_DARK_MODE (new, old builds)
            if ctypes.windll.dwmapi.DwmSetWindowAttribute(int(window.winId()), attribute, ctypes.byref(value), ctypes.sizeof(value)) == 0:
                break
    except Exception:
        pass


class MainWindow(QMainWindow):
    def __init__(self, controller: AppController):
        super().__init__()
        self.controller = controller
        self.tray = None
        self._quitting = False
        self.setWindowTitle("TuyaSync")
        self.resize(1040, 820)
        self.setMinimumSize(860, 640)

        root = QWidget()
        root.setObjectName("Root")
        self.setCentralWidget(root)
        outer = QVBoxLayout(root)
        outer.setContentsMargins(0, 0, 0, 0)
        outer.setSpacing(0)

        top = QWidget()
        top_layout = QVBoxLayout(top)
        top_layout.setContentsMargins(28, 18, 28, 4)
        top_layout.setSpacing(6)

        header = QHBoxLayout()
        header.setSpacing(10)
        self.light_name = label("", "name")
        self.status_dot = Dot(8)
        self.address = label("", "value")
        header.addWidget(self.light_name)
        header.addWidget(self.status_dot)
        header.addWidget(self.address)
        header.addStretch(1)
        self.power = PowerButton()
        self.power.setChecked(controller.light_on)
        self.power.clicked.connect(lambda checked: controller.power(checked))
        header.addWidget(self.power)
        self.gear = IconButton("gear", 36, "Settings", checkable=True)
        self.gear.clicked.connect(lambda: self.open_settings() if self.gear.isChecked() else self.close_settings())
        header.addWidget(self.gear)
        top_layout.addLayout(header)

        self.batten = Batten(150)
        self.batten.clicked.connect(lambda: self.power.click())
        top_layout.addWidget(self.batten)

        dock = QHBoxLayout()
        dock.setContentsMargins(0, 0, 0, 0)
        dock.setSpacing(10)
        self.tiles: dict[str, ModeTile] = {}
        for key, text in MODES:
            tile = ModeTile(key, text)
            tile.clicked.connect(lambda _c=False, k=key: self.show_mode(k))
            dock.addWidget(tile)
            self.tiles[key] = tile
        self.dock = QWidget()
        self.dock.setLayout(dock)
        top_layout.addWidget(self.dock)
        outer.addWidget(top)

        self.stack = QStackedWidget()
        self.views = {
            "off": ColourView(controller),
            "screen": ScreenView(controller),
            "music": MusicView(controller),
            "album_art": AlbumView(controller),
            "scenes": ScenesView(controller),
        }
        for view in self.views.values():
            self.stack.addWidget(view)
        self.settings = SettingsView(controller, self.quit_app, self.close_settings)
        self.stack.addWidget(self.settings)
        self.welcome = WelcomeView(controller, self.add_light, self.settings.light.import_profile)
        self.stack.addWidget(self.welcome)
        outer.addWidget(self.stack, 1)

        self.toast = Toast(root)
        self.current = "off"

        controller.notice.connect(self.toast.show_message)
        controller.modeChanged.connect(self.on_mode)
        controller.tick.connect(self.on_tick)
        controller.profilesChanged.connect(self.update_light_state)
        controller.powerChanged.connect(self._sync_power)
        controller.manualResult.connect(self._manual_result)

        QShortcut(QKeySequence("Ctrl+,"), self, activated=self.open_settings)
        for i, (key, _text) in enumerate(MODES, start=1):
            QShortcut(QKeySequence(f"Ctrl+{i}"), self, activated=lambda k=key: self.show_mode(k))

        self.update_light_state()
        self.on_mode(controller.active_mode)
        self.show_mode(controller.active_mode if controller.has_light() else "off")
        if controller.startup_error:
            self.toast.show_message(controller.startup_error, "error")

    # ---------------------------------------------------------------- navigation

    def show_mode(self, key: str) -> None:
        if not self.controller.has_light():
            self.stack.setCurrentWidget(self.welcome)
            return
        self.current = key
        self.gear.setChecked(False)
        for k, tile in self.tiles.items():
            tile.setChecked(k == key)
        self.stack.setCurrentWidget(self.views[key])
        self.views[key].refresh(self.controller.coordinator.metrics_snapshot(), self.controller.device_info())

    def open_settings(self, tab: str | None = None) -> None:
        self.gear.setChecked(True)
        for tile in self.tiles.values():
            tile.setChecked(False)
        if tab:
            self.settings.show_tab("light" if tab == "light" else tab)
        self.stack.setCurrentWidget(self.settings)

    def close_settings(self) -> None:
        self.gear.setChecked(False)
        self.show_mode(self.current)

    def add_light(self) -> None:
        self.settings.light.add_light()

    # ---------------------------------------------------------------- state

    def update_light_state(self) -> None:
        has_light = self.controller.has_light()
        profiles = self.controller.profiles()
        self.light_name.setText(profiles[0].name if profiles else "TuyaSync")
        for tile in self.tiles.values():
            tile.setEnabled(has_light and self.controller.mode_available(tile.key))
        self.power.setVisible(has_light)
        self.dock.setVisible(has_light)
        if not has_light:
            self.stack.setCurrentWidget(self.welcome)
            self.status_dot.hide()
            self.address.setText("")
        else:
            self.status_dot.show()
            if self.stack.currentWidget() is self.welcome:
                self.show_mode(self.current)

    def on_mode(self, mode: str) -> None:
        for view in self.views.values():
            view.on_mode(mode)
        if self.tray:
            self.tray.refresh()

    def _sync_power(self, on: bool) -> None:
        self.power.blockSignals(True)
        self.power.setChecked(on)
        self.power.blockSignals(False)

    def _manual_result(self, ok: bool, detail: str) -> None:
        if not ok:
            self.toast.show_message(f"The light didn't respond: {detail}", "error")

    def light_picture(self, snapshot: dict) -> tuple[list, float, bool, bool]:
        c = self.controller
        mode = c.active_mode
        if not c.has_light():
            return [(0, 0, 0)], 0.0, False, False
        if mode == "off":
            if c.manual_kind == "white":
                colours = [kelvin_rgb(c.manual_temperature / 1000)]
            else:
                colours = [c.manual_rgb]
            return colours, c.manual_brightness / 100, c.light_on, False
        if mode == "scenes":
            scene = c.selected_scene()
            return (scene_colours(scene) if scene else [(255, 255, 255)]), c.scene_brightness / 100, True, True
        if mode in LIVE_COLOUR_MODES:
            rgb = snapshot.get("final_rgb") or (0, 0, 0)
            peak = max(rgb) if max(rgb) > 0 else 0
            full = tuple(int(v * 255 / peak) for v in rgb) if peak else (0, 0, 0)
            return [full], peak / 255, True, False
        return [(255, 255, 255)], 1.0, True, False

    def on_tick(self, snapshot: dict, info: dict) -> None:
        colours, level, on, moving = self.light_picture(snapshot)
        self.batten.set_state(colours, level, on, moving)
        live = max(colours, key=lambda c: max(c) + 0.3 * (max(c) - min(c))) if colours else (255, 255, 255)
        for key, tile in self.tiles.items():
            tile.set_running(key == self.controller.active_mode and key != "off", live)
        if self.controller.has_light():
            connected = bool(info.get("connected"))
            self.status_dot.set_colour(style.OK if connected else style.DANGER)
            self.status_dot.setToolTip(str(info.get("message", "")))
            self.address.setText(str(info.get("ip", "")) if connected else str(info.get("message") or "Offline"))
        current = self.stack.currentWidget()
        if current in self.views.values() or current is self.settings:
            current.refresh(snapshot, info)
        if current is self.views["off"]:
            self.views["off"].sync()

    # ---------------------------------------------------------------- window

    def showEvent(self, event) -> None:  # noqa: N802
        super().showEvent(event)
        dark_title_bar(self)

    def bring_to_front(self) -> None:
        self.show()
        self.setWindowState((self.windowState() & ~Qt.WindowState.WindowMinimized) | Qt.WindowState.WindowActive)
        self.raise_()
        self.activateWindow()

    def closeEvent(self, event) -> None:  # noqa: N802
        if self._quitting or self.tray is None:
            self.controller.shutdown()
            event.accept()
            QApplication.instance().quit()
            return
        event.ignore()
        self.hide()
        self.tray.notify_hidden()

    def quit_app(self) -> None:
        self._quitting = True
        self.controller.shutdown()
        if self.tray:
            self.tray.hide()
        QApplication.instance().quit()

    def resizeEvent(self, event) -> None:  # noqa: N802
        super().resizeEvent(event)
        if self.toast.isVisible():
            self.toast.move((self.centralWidget().width() - self.toast.width()) // 2, self.centralWidget().height() - self.toast.height() - 24)


