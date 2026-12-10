"""Design tokens and the stylesheet. TuyaSync is dark everywhere.

The interface itself is greyscale; the only saturated colour on screen is the
colour of the light. Anything that is "on" is drawn in white.
"""

from __future__ import annotations

import sys

from PySide6.QtGui import QColor, QFont, QPalette

BG = "#09090B"
SURFACE = "#121215"
SURFACE_2 = "#18181C"
RAISED = "#202026"
HOVER = "#26262D"
LINE = "#232329"
LINE_STRONG = "#33333B"
TEXT = "#F4F4F5"
TEXT_2 = "#A1A1AA"
TEXT_3 = "#62626C"
ON = "#FAFAFA"  # selected / on state fill
ON_TEXT = "#09090B"
DANGER = "#FF5D5D"
OK = "#4ADE80"

RADIUS = 16


def font_family() -> str:
    if sys.platform == "darwin":
        return ".AppleSystemUIFont"
    if sys.platform == "win32":
        return "Segoe UI Variable Text"
    return "Inter"


def app_font() -> QFont:
    font = QFont(font_family())
    font.setPointSizeF(10.5 if sys.platform == "win32" else 13 if sys.platform == "darwin" else 10)
    font.setHintingPreference(QFont.HintingPreference.PreferNoHinting)
    return font


def palette() -> QPalette:
    p = QPalette()
    roles = {
        QPalette.ColorRole.Window: BG,
        QPalette.ColorRole.WindowText: TEXT,
        QPalette.ColorRole.Base: SURFACE_2,
        QPalette.ColorRole.AlternateBase: SURFACE,
        QPalette.ColorRole.Text: TEXT,
        QPalette.ColorRole.Button: RAISED,
        QPalette.ColorRole.ButtonText: TEXT,
        QPalette.ColorRole.Highlight: ON,
        QPalette.ColorRole.HighlightedText: ON_TEXT,
        QPalette.ColorRole.ToolTipBase: RAISED,
        QPalette.ColorRole.ToolTipText: TEXT,
        QPalette.ColorRole.PlaceholderText: TEXT_3,
        QPalette.ColorRole.Mid: LINE,
        QPalette.ColorRole.Light: LINE_STRONG,
    }
    for role, value in roles.items():
        p.setColor(role, QColor(value))
    for role in (QPalette.ColorRole.Text, QPalette.ColorRole.WindowText, QPalette.ColorRole.ButtonText):
        p.setColor(QPalette.ColorGroup.Disabled, role, QColor(TEXT_3))
    return p


STYLESHEET = f"""
* {{ outline: none; }}
QWidget {{ color: {TEXT}; background: transparent; }}
QMainWindow, #Root {{ background: {BG}; }}
QToolTip {{ background: {RAISED}; color: {TEXT}; border: 1px solid {LINE_STRONG}; border-radius: 8px; padding: 5px 8px; }}

QLabel[role="title"] {{ font-size: 20px; font-weight: 650; }}
QLabel[role="name"] {{ font-size: 15px; font-weight: 600; }}
QLabel[role="value"] {{ color: {TEXT_2}; font-size: 12px; font-weight: 500; }}
QLabel[role="caption"] {{ color: {TEXT_3}; font-size: 11px; font-weight: 600; letter-spacing: 0.4px; }}
QLabel[role="muted"] {{ color: {TEXT_2}; }}
QLabel[role="mono"] {{ color: {TEXT_2}; font-family: "SF Mono", "Cascadia Mono", "JetBrains Mono", monospace; font-size: 12px; }}
QLabel[role="track"] {{ font-size: 22px; font-weight: 650; }}

QPushButton {{
    background: {RAISED}; color: {TEXT}; border: none; border-radius: 10px;
    padding: 8px 14px; font-weight: 600;
}}
QPushButton:hover {{ background: {HOVER}; }}
QPushButton:pressed {{ background: {LINE_STRONG}; }}
QPushButton:disabled {{ color: {TEXT_3}; background: {SURFACE_2}; }}
QPushButton[kind="primary"] {{ background: {ON}; color: {ON_TEXT}; }}
QPushButton[kind="primary"]:hover {{ background: #E4E4E7; }}
QPushButton[kind="danger"] {{ background: transparent; color: {DANGER}; }}
QPushButton[kind="danger"]:hover {{ background: rgba(255, 93, 93, 0.12); }}
QPushButton[kind="ghost"] {{ background: transparent; color: {TEXT_2}; }}
QPushButton[kind="ghost"]:hover {{ background: {SURFACE_2}; color: {TEXT}; }}

QLineEdit, QComboBox, QDoubleSpinBox, QSpinBox {{
    background: {SURFACE_2}; border: 1px solid {LINE}; border-radius: 10px;
    padding: 8px 10px; selection-background-color: {ON}; selection-color: {ON_TEXT};
}}
QLineEdit:focus, QDoubleSpinBox:focus {{ border-color: {TEXT_3}; }}
QComboBox::drop-down {{ border: none; width: 22px; }}
QComboBox QAbstractItemView {{ background: {RAISED}; border: 1px solid {LINE_STRONG}; selection-background-color: {HOVER}; padding: 4px; }}
QDoubleSpinBox::up-button, QDoubleSpinBox::down-button {{ width: 0; border: none; }}

QScrollArea {{ border: none; background: transparent; }}
QScrollArea > QWidget > QWidget {{ background: transparent; }}
QScrollBar:vertical {{ background: transparent; width: 10px; margin: 4px 2px; }}
QScrollBar::handle:vertical {{ background: {LINE_STRONG}; border-radius: 3px; min-height: 40px; }}
QScrollBar::handle:vertical:hover {{ background: {TEXT_3}; }}
QScrollBar::add-line, QScrollBar::sub-line, QScrollBar::add-page, QScrollBar::sub-page {{ height: 0; background: none; }}
QScrollBar:horizontal {{ height: 0; }}

QMenu {{ background: {RAISED}; border: 1px solid {LINE_STRONG}; border-radius: 10px; padding: 5px; }}
QMenu::item {{ padding: 6px 18px 6px 12px; border-radius: 6px; }}
QMenu::item:selected {{ background: {HOVER}; }}
QMenu::item:disabled {{ color: {TEXT_3}; }}
QMenu::separator {{ height: 1px; background: {LINE}; margin: 4px 6px; }}

QDialog {{ background: {SURFACE}; }}
QMessageBox {{ background: {SURFACE}; }}
"""
