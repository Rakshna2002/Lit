"""Lit: a dedicated home for AuraSync's original Line renderer."""
import os
import sys
import threading
import time
from pathlib import Path

from PyQt5.QtCore import Qt, QTimer, QRectF
from PyQt5.QtGui import QColor, QPainter, QPixmap, QIcon
from PyQt5.QtWidgets import (QApplication, QWidget, QLabel, QPushButton, QVBoxLayout,
    QHBoxLayout, QGridLayout, QScrollArea, QFrame, QSlider, QComboBox, QCheckBox,
    QColorDialog, QMessageBox, QSystemTrayIcon, QMenu, QStyle)

from audio import AudioCapture, Analyser
from dynamics import SongDynamics
from line import LineMotion, draw_line
from line_stage import LineStageWindow
from media import MediaWorker
from playback import PlaybackClock
from settings import load, save


class EdgeWindow(QWidget):
    def __init__(self, app, screen):
        super().__init__(None)
        self.app = app
        self.kind = 'edge'
        self.line_motion = LineMotion()
        self.line_color_live = None
        self.last_frame = time.monotonic()
        self.setWindowFlags(Qt.FramelessWindowHint | Qt.Tool | Qt.WindowStaysOnTopHint |
                            Qt.WindowDoesNotAcceptFocus | Qt.WindowTransparentForInput)
        self.setAttribute(Qt.WA_TranslucentBackground)
        self.setAttribute(Qt.WA_ShowWithoutActivating)
        self.setAttribute(Qt.WA_TransparentForMouseEvents)
        self.setGeometry(screen.availableGeometry())

    def showEvent(self, event):
        super().showEvent(event)
        # Preserve the native click-through behavior of the original overlay.
        import ctypes
        user32 = ctypes.windll.user32
        hwnd = int(self.winId())
        style = user32.GetWindowLongW(hwnd, -20)
        user32.SetWindowLongW(hwnd, -20, style | 0x20 | 0x08000000)

    def paintEvent(self, event):
        s = self.app.settings
        rms, bands, beat = self.app.analyser.motion()
        if not s['line_audio_reactivity']:
            rms = beat = 0
        else:
            scale = s['line_audio_sensitivity'] / 100
            rms *= scale
            beat = min(1, beat * scale)
        now = time.monotonic()
        dt = min(.08, now - self.last_frame)
        self.last_frame = now
        playing = (self.app.media_state['playing'] if self.app.media_state['title'] else rms > .003)
        dynamics = self.app.dynamics
        energy = min(1, rms * 10) if s['line_audio_reactivity'] else 0
        build = dynamics.build if s['line_audio_reactivity'] else 0
        impact = max(dynamics.impact, dynamics.drop * .8) if s['line_audio_reactivity'] else 0
        phase, pulse, split = self.line_motion.advance(dt, beat, energy, build, impact,
                                                       playing, s['line_speed'])
        target = QColor(self.app.media_state.get('line_color') or s['line_color']) if s['line_color_mode'] == 'Auto' else QColor(s['line_color'])
        if self.line_color_live is None:
            self.line_color_live = QColor(target)
        old = self.line_color_live
        self.line_color_live = QColor(round(old.red() * .9 + target.red() * .1),
                                      round(old.green() * .9 + target.green() * .1),
                                      round(old.blue() * .9 + target.blue() * .1))
        painter = QPainter(self)
        painter.setRenderHint(QPainter.Antialiasing)
        draw_line(painter, self.width(), self.height(), phase, s, self.line_color_live,
                  pulse, energy, build, split, self.line_motion.length)
        painter.end()


def label(text, name=None):
    widget = QLabel(text)
    if name:
        widget.setObjectName(name)
    return widget


class Main(QWidget):
    def __init__(self):
        super().__init__()
        self.settings = load()
        self.analyser = Analyser()
        self.capture = AudioCapture(self.analyser.ingest)
        self.dynamics = SongDynamics()
        self.playback = PlaybackClock()
        self.media_state = {'title': '', 'artist': '', 'album': '', 'playing': False,
                            'position': None, 'duration': None, 'palette': None,
                            'artwork': None, 'line_color': None}
        self.artwork_pixmap = QPixmap()
        self.line_stage_active = False
        self.line_stage = None
        self.stage_was_visible = False
        self.stopping = False
        self.run_loop_started = False
        self.exit_watchdog = None
        self.controls = {}
        self.overlays = []
        self.setWindowTitle('Lit')
        self.setWindowIcon(QIcon(str(Path(__file__).resolve().parent / 'assets' / 'Lit.ico')))
        self.resize(1010, 690)
        self.setMinimumSize(800, 570)
        self.setObjectName('root')
        self.setStyleSheet('''
            QWidget#root { background:#0b0d13; color:#edf2f6; font:14px 'Segoe UI'; }
            QLabel { color:#edf2f6; background:transparent; }
            QLabel#muted { color:#909aa9; }
            QLabel#eyebrow { color:#75d5cc; font-size:11px; font-weight:700; letter-spacing:2px; }
            QLabel#heading { font-size:32px; font-weight:700; }
            QLabel#track { font-size:19px; font-weight:650; }
            QFrame#card { background:#151a23; border:1px solid #283140; border-radius:18px; }
            QFrame#stageCard { background:#1b202b; border:1px solid #354151; border-radius:15px; }
            QPushButton { background:#242d3a; color:#f4f7f9; border:1px solid #3a4858;
                          border-radius:11px; padding:11px 15px; font-weight:600; }
            QPushButton:hover { background:#303b4b; border-color:#7bd8cf; }
            QPushButton#primary { background:#83e1d6; color:#0b2224; border:0; }
            QPushButton#primary:hover { background:#b1f0e8; }
            QPushButton#danger { background:transparent; color:#b8c3cc; border-color:#3a4654; }
            QComboBox { background:#242d3a; color:#f4f7f9; border:1px solid #3a4858;
                        border-radius:9px; padding:8px 12px; min-width:140px; }
            QComboBox QAbstractItemView { background:#242d3a; color:white; selection-background-color:#406c71; }
            QCheckBox { color:#d9e3e8; spacing:10px; }
            QSlider::groove:horizontal { background:#364351; height:5px; border-radius:2px; }
            QSlider::sub-page:horizontal { background:#83e1d6; border-radius:2px; }
            QSlider::handle:horizontal { background:#d8fbf5; width:16px; margin:-6px 0; border-radius:8px; }
            QScrollArea { border:0; background:transparent; }
        ''')
        self.build_ui()
        self.rebuild_overlays()
        self.capture.start()
        self.media = MediaWorker()
        self.media.changed.connect(self.media_changed)
        self.media.start()
        self.timer = QTimer(self)
        self.timer.timeout.connect(self.tick)
        self.timer.start(33)
        QApplication.instance().screenAdded.connect(lambda _: self.rebuild_overlays())
        QApplication.instance().screenRemoved.connect(lambda _: self.rebuild_overlays())
        self.setup_tray()

    def build_ui(self):
        root = QVBoxLayout(self)
        root.setContentsMargins(30, 26, 30, 22)
        root.setSpacing(22)
        header = QHBoxLayout()
        branding = QVBoxLayout()
        branding.setSpacing(3)
        branding.addWidget(label('LIT  /  MUSIC MADE VISIBLE', 'eyebrow'))
        branding.addWidget(label('A line that lives with your music.', 'heading'))
        branding.addWidget(label('Shape the edge. Step into the artwork.', 'muted'))
        header.addLayout(branding, 1)
        self.state_label = label('Listening for audio', 'muted')
        header.addWidget(self.state_label, 0, Qt.AlignTop)
        root.addLayout(header)

        content = QHBoxLayout()
        content.setSpacing(20)
        left = QVBoxLayout()
        left.setSpacing(15)
        now = self.card()
        now_layout = QHBoxLayout(now)
        now_layout.setContentsMargins(20, 18, 20, 18)
        self.cover = QLabel()
        self.cover.setFixedSize(105, 105)
        self.cover.setAlignment(Qt.AlignCenter)
        self.cover.setStyleSheet('background:#26313c;border-radius:12px;color:#8ba6a9;font-size:28px')
        self.cover.setText('♪')
        now_layout.addWidget(self.cover)
        info = QVBoxLayout()
        info.addWidget(label('NOW PLAYING', 'eyebrow'))
        self.track_label = label('Waiting for a song', 'track')
        self.artist_label = label('Play music in any Windows app', 'muted')
        self.track_label.setWordWrap(True)
        info.addWidget(self.track_label)
        info.addWidget(self.artist_label)
        info.addStretch()
        now_layout.addLayout(info, 1)
        left.addWidget(now)

        modes = self.card()
        mode_layout = QVBoxLayout(modes)
        mode_layout.setContentsMargins(20, 18, 20, 20)
        mode_layout.setSpacing(12)
        mode_layout.addWidget(label('CHOOSE YOUR VIEW', 'eyebrow'))
        mode_layout.addWidget(label('The same liquid Line in three spaces.', 'muted'))
        self.desktop_button = QPushButton()
        self.desktop_button.setObjectName('primary')
        self.desktop_button.clicked.connect(self.toggle_desktop)
        mode_layout.addWidget(self.desktop_button)
        self.update_desktop_button()
        stage_row = QHBoxLayout()
        for title, description, mode in (
            ('Black Stage', 'A quiet black canvas', 'Black'),
            ('Colour Stage', 'A world drawn from the cover', 'Colour')):
            card = QFrame()
            card.setObjectName('stageCard')
            layout = QVBoxLayout(card)
            layout.setContentsMargins(16, 14, 16, 14)
            layout.addWidget(label(title, 'track'))
            layout.addWidget(label(description, 'muted'))
            button = QPushButton('Enter ' + title + '  ↗')
            button.clicked.connect(lambda checked=False, m=mode: self.enter_line_stage(m))
            layout.addWidget(button)
            stage_row.addWidget(card)
        mode_layout.addLayout(stage_row)
        mode_layout.addWidget(label('Fullscreen opens after confirmation. Esc or Ctrl returns here.', 'muted'))
        left.addWidget(modes)
        left.addStretch()
        content.addLayout(left, 3)

        settings_card = self.card()
        settings_layout = QVBoxLayout(settings_card)
        settings_layout.setContentsMargins(20, 18, 20, 18)
        settings_layout.setSpacing(15)
        settings_layout.addWidget(label('MAKE IT YOURS', 'eyebrow'))
        settings_layout.addWidget(label('Line settings', 'track'))
        settings_layout.addWidget(label('These settings shape all three views.', 'muted'))
        self.add_choice(settings_layout, 'Colour', 'line_color_mode', ['Auto', 'Custom'])
        colour_button = QPushButton('Choose custom colour')
        colour_button.clicked.connect(self.pick_line_color)
        settings_layout.addWidget(colour_button)
        self.add_choice(settings_layout, 'Direction', 'line_direction', ['Clockwise', 'Counterclockwise'])
        for title, key, low, high in (
            ('Reach', 'line_span', 5, 45), ('Thickness', 'line_thickness', 2, 12),
            ('Glow', 'line_glow', 5, 65), ('Speed', 'line_speed', 20, 200),
            ('Intensity', 'line_intensity', 5, 100),
            ('Audio sensitivity', 'line_audio_sensitivity', 0, 200)):
            self.add_slider(settings_layout, title, key, low, high)
        self.audio_check = QCheckBox('React to music')
        self.audio_check.setChecked(self.settings['line_audio_reactivity'])
        self.audio_check.toggled.connect(lambda value: self.change('line_audio_reactivity', value))
        settings_layout.addWidget(self.audio_check)
        settings_layout.addStretch()
        scroll = QScrollArea()
        scroll.setWidgetResizable(True)
        scroll.setMinimumWidth(315)
        scroll.setMaximumWidth(355)
        scroll.setWidget(settings_card)
        content.addWidget(scroll)
        root.addLayout(content, 1)
        footer = QHBoxLayout()
        footer.addWidget(label('Windows audio  ·  Album colour when available  ·  All displays', 'muted'))
        footer.addStretch()
        exit_button = QPushButton('Exit Lit')
        exit_button.setObjectName('danger')
        exit_button.clicked.connect(self.quit_app)
        footer.addWidget(exit_button)
        root.addLayout(footer)

    def card(self):
        card = QFrame()
        card.setObjectName('card')
        return card

    def add_choice(self, layout, title, key, values):
        row = QHBoxLayout()
        row.addWidget(label(title))
        row.addStretch()
        box = QComboBox()
        box.addItems(values)
        box.setCurrentText(self.settings[key])
        box.currentTextChanged.connect(lambda value, k=key: self.change(k, value))
        row.addWidget(box)
        layout.addLayout(row)
        self.controls[key] = box

    def add_slider(self, layout, title, key, low, high):
        row = QVBoxLayout()
        head = QHBoxLayout()
        head.addWidget(label(title))
        value = label(str(self.settings[key]), 'muted')
        head.addStretch()
        head.addWidget(value)
        row.addLayout(head)
        slider = QSlider(Qt.Horizontal)
        slider.setRange(low, high)
        slider.setValue(int(self.settings[key]))
        slider.valueChanged.connect(lambda number, k=key, v=value: (v.setText(str(number)), self.change(k, number)))
        row.addWidget(slider)
        layout.addLayout(row)

    def change(self, key, value):
        self.settings[key] = value
        if key == 'edge_mode':
            self.settings['line_enabled'] = value == 'Line'
            self.update_visibility()
            self.update_desktop_button()
        save(self.settings)

    def toggle_desktop(self):
        self.change('edge_mode', 'Off' if self.settings['edge_mode'] == 'Line' else 'Line')

    def update_desktop_button(self):
        active = self.settings['edge_mode'] == 'Line'
        self.desktop_button.setText('Desktop Line is on  ·  Turn off' if active else 'Turn on Desktop Line  ↗')

    def pick_line_color(self):
        colour = QColorDialog.getColor(QColor(self.settings['line_color']), self)
        if colour.isValid():
            self.change('line_color', colour.name())
            self.change('line_color_mode', 'Custom')
            box = self.controls['line_color_mode']
            box.setCurrentText('Custom')

    def rebuild_overlays(self):
        for overlay in self.overlays:
            overlay.hide()
            overlay.deleteLater()
        self.overlays = [EdgeWindow(self, screen) for screen in QApplication.screens()]
        self.update_visibility()

    def update_visibility(self):
        for overlay in self.overlays:
            if self.settings['edge_mode'] == 'Line' and not self.line_stage_active and not self.stopping:
                overlay.show()
            else:
                overlay.hide()

    def enter_line_stage(self, mode):
        if self.line_stage_active or self.stopping:
            return
        answer = QMessageBox.question(self, 'Enter ' + mode + ' Stage',
            f'Enter the fullscreen {mode.lower()} Line stage? Press Esc or Ctrl to return.',
            QMessageBox.Yes | QMessageBox.Cancel, QMessageBox.Cancel)
        if answer != QMessageBox.Yes:
            return
        self.stage_was_visible = self.isVisible()
        self.line_stage_active = True
        self.update_visibility()
        self.hide()
        self.line_stage = LineStageWindow(self, mode)
        self.line_stage.showFullScreen()
        self.line_stage.setFocus()

    def exit_line_stage(self):
        if not self.line_stage_active:
            return
        self.line_stage_active = False
        if self.line_stage:
            self.line_stage.hide()
            self.line_stage.deleteLater()
            self.line_stage = None
        self.update_visibility()
        if self.stage_was_visible:
            self.showNormal()

    def position_ms(self):
        if self.media_state['title'] and self.media_state['position'] is not None:
            return self.playback.position(time.monotonic())
        return 0

    def media_changed(self, state):
        if self.stopping:
            return
        track_key = (state['title'] + '\x00' + state['artist']).casefold() if state['title'] else None
        event = self.playback.update(track_key, state.get('position'), state['playing'],
                                     time.monotonic(), state.get('duration'))
        if event == 'track_changed':
            self.dynamics.reset()
        self.media_state = state
        self.track_label.setText(state['title'] or 'Waiting for a song')
        self.artist_label.setText(state['artist'] or 'Play music in any Windows app')
        artwork = state.get('artwork')
        if artwork:
            pixmap = QPixmap()
            pixmap.loadFromData(artwork)
            if not pixmap.isNull():
                self.artwork_pixmap = pixmap
                self.cover.setPixmap(pixmap.scaled(105, 105, Qt.KeepAspectRatioByExpanding, Qt.SmoothTransformation))
        else:
            self.artwork_pixmap = QPixmap()
            self.cover.setPixmap(QPixmap())
            self.cover.setText('♪')

    def tick(self):
        if self.stopping:
            return
        features = self.analyser.features()
        rms = features['rms']
        playing = self.media_state['playing'] if self.media_state['title'] else rms > .003
        self.dynamics.update(time.monotonic(), rms, features['bands'], playing, features['beat'])
        if self.capture.error:
            message = 'Audio unavailable'
        elif self.media_state['title'] and playing:
            message = '●  Playing now'
        elif rms > .003:
            message = '●  Audio active'
        else:
            message = '○  Waiting for audio'
        self.state_label.setText(message)
        for overlay in self.overlays:
            if overlay.isVisible():
                overlay.update()
        if self.line_stage_active and self.line_stage:
            self.line_stage.update()

    def setup_tray(self):
        self.tray = QSystemTrayIcon(self.windowIcon(), self)
        menu = QMenu()
        menu.addAction('Open Lit', self.showNormal)
        menu.addAction('Hide window', self.hide)
        menu.addAction('Toggle Desktop Line', self.toggle_desktop)
        menu.addSeparator()
        menu.addAction('Exit Lit', self.quit_app)
        self.tray.setContextMenu(menu)
        self.tray.activated.connect(lambda reason: self.showNormal() if reason == QSystemTrayIcon.Trigger else None)
        self.tray.show()

    def quit_app(self):
        if self.stopping:
            return
        self.stopping = True
        if self.run_loop_started:
            self.exit_watchdog = threading.Timer(6, lambda: os._exit(0))
            self.exit_watchdog.daemon = True
            self.exit_watchdog.start()
        try:
            self.timer.stop()
            if self.line_stage:
                self.line_stage_active = False
                self.line_stage.hide()
                self.line_stage.deleteLater()
                self.line_stage = None
            for overlay in self.overlays:
                overlay.hide()
                overlay.close()
                overlay.deleteLater()
            self.overlays.clear()
            self.hide()
            self.tray.hide()
            self.capture.stop()
            self.media.stop()
        finally:
            QApplication.instance().quit()

    def closeEvent(self, event):
        self.quit_app()
        event.accept()


if __name__ == '__main__':
    import ctypes
    kernel = ctypes.windll.kernel32
    kernel.CreateMutexW.argtypes = [ctypes.c_void_p, ctypes.c_int, ctypes.c_wchar_p]
    kernel.CreateMutexW.restype = ctypes.c_void_p
    instance_mutex = kernel.CreateMutexW(None, False, 'Local\\Lit.Main')
    already_running = kernel.GetLastError() == 183
    app = QApplication(sys.argv)
    if already_running:
        QMessageBox.information(None, 'Lit is open', 'Lit is already running. Open it from the taskbar or tray.')
        sys.exit(0)
    app.setQuitOnLastWindowClosed(False)
    window = Main()
    window.show()
    window.run_loop_started = True
    sys.exit(app.exec_())
