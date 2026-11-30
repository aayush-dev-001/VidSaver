"""VidSaver desktop UI (PySide6). Runs downloads one at a time from a queue in a worker thread."""
from __future__ import annotations

import sys
import urllib.request
from pathlib import Path

from PySide6.QtCore import QObject, QRunnable, QSettings, Qt, QThread, QThreadPool, QUrl, Signal, Slot
from PySide6.QtGui import QDesktopServices, QFont, QGuiApplication, QIcon, QPixmap
from PySide6.QtWidgets import (QApplication, QCheckBox, QComboBox, QFileDialog, QFrame, QHBoxLayout, QLabel, QLineEdit,
                               QListWidget, QListWidgetItem, QMainWindow, QMessageBox, QProgressBar, QPushButton,
                               QSizePolicy, QVBoxLayout, QWidget)

from . import engine as E

ACCENT = "#7c4dff"
STYLE = f"""
QWidget {{ font-size: 13px; }}
QMainWindow, #root {{ background: #16131f; color: #ece9f6; }}
QLabel {{ color: #ece9f6; }}
QLabel#muted {{ color: #9a93b3; }}
QLabel#title {{ font-size: 15px; font-weight: 600; }}
QLabel#h1 {{ font-size: 24px; font-weight: 700; }}
QLineEdit, QComboBox {{ background: #221d31; color: #fff; border: 1px solid #3a3352; border-radius: 8px; padding: 8px 10px; }}
QLineEdit:focus, QComboBox:focus {{ border-color: {ACCENT}; }}
QComboBox QAbstractItemView {{ background: #221d31; color: #fff; selection-background-color: {ACCENT}; }}
QPushButton {{ background: #2b2540; color: #fff; border: 1px solid #3a3352; border-radius: 8px; padding: 8px 14px; }}
QPushButton:hover {{ background: #352d50; }}
QPushButton:disabled {{ color: #776f91; }}
QPushButton#primary {{ background: {ACCENT}; border: none; font-weight: 600; padding: 10px 22px; }}
QPushButton#primary:hover {{ background: #8d63ff; }}
QPushButton#link {{ background: transparent; border: none; color: #b9a4ff; padding: 2px 4px; }}
QCheckBox {{ color: #ece9f6; spacing: 6px; }}
#card {{ background: #1e1a2b; border: 1px solid #2f2944; border-radius: 12px; }}
QListWidget {{ background: transparent; border: none; }}
QListWidget::item {{ border: none; }}
QProgressBar {{ background: #2b2540; border: none; border-radius: 5px; height: 10px; text-align: center; color: transparent; }}
QProgressBar::chunk {{ background: {ACCENT}; border-radius: 5px; }}
"""


def fmt_dur(s):
    if not s:
        return ""
    s = int(s); h, m = divmod(s, 3600); m, s = divmod(m, 60)
    return f"{h}:{m:02d}:{s:02d}" if h else f"{m}:{s:02d}"


def fmt_speed(b):
    if not b:
        return ""
    for unit in ("B/s", "KB/s", "MB/s", "GB/s"):
        if b < 1024:
            return f"{b:.0f} {unit}" if unit == "B/s" else f"{b:.1f} {unit}"
        b /= 1024
    return ""


# ---------------------------------------------------------------- background helpers
class ProbeTask(QRunnable):
    class Sig(QObject):
        done = Signal(dict)
        failed = Signal(str)

    def __init__(self, url, playlist):
        super().__init__(); self.url, self.playlist = url, playlist; self.sig = self.Sig()

    def run(self):
        try:
            info = E.probe(self.url, self.playlist)
            if info.get("thumbnail"):
                try:
                    req = urllib.request.Request(info["thumbnail"], headers={"User-Agent": "Mozilla/5.0"})
                    with urllib.request.urlopen(req, timeout=15) as r:
                        info["thumb_bytes"] = r.read()
                except Exception:
                    pass
            self.sig.done.emit(info)
        except Exception as e:  # noqa: BLE001
            self.sig.failed.emit(str(e).replace("ERROR: ", ""))


class UpdateTask(QRunnable):
    class Sig(QObject):
        done = Signal(bool, str)
        failed = Signal(str)

    def __init__(self):
        super().__init__(); self.sig = self.Sig()

    def run(self):
        try:
            changed, ver = E.update_engine(); self.sig.done.emit(changed, ver)
        except Exception as e:  # noqa: BLE001
            self.sig.failed.emit(str(e))


class Worker(QObject):
    progress = Signal(int, dict)
    finished = Signal(int, int, str)      # job id, return code, error text

    def __init__(self):
        super().__init__(); self.cancel_ids: set[int] = set()

    @Slot(int, object)
    def run(self, jid, job: E.JobOptions):
        last_err = []

        class Log:
            def debug(self, m): pass
            def info(self, m): pass
            def warning(self, m): pass
            def error(self, m): last_err.append(str(m).replace("ERROR: ", ""))
        try:
            rc = E.download(job, on_progress=lambda p: self.progress.emit(jid, p),
                            should_cancel=lambda: jid in self.cancel_ids, log=Log())
            self.finished.emit(jid, rc or 0, last_err[-1] if (rc and last_err) else "")
        except E.Cancelled:
            self.finished.emit(jid, -1, "Cancelled")
        except Exception as e:  # noqa: BLE001
            msg = last_err[-1] if last_err else str(e)
            self.finished.emit(jid, -1 if "Cancelled" in msg else 1, msg.replace("ERROR: ", ""))


# ---------------------------------------------------------------- queue row
class JobRow(QFrame):
    cancel = Signal(int)

    def __init__(self, jid, title, subtitle):
        super().__init__(); self.setObjectName("card"); self.jid = jid
        lay = QVBoxLayout(self); lay.setContentsMargins(12, 10, 12, 10); lay.setSpacing(6)
        top = QHBoxLayout()
        self.title = QLabel(title); self.title.setObjectName("title"); self.title.setWordWrap(True)
        self.btn = QPushButton("Cancel"); self.btn.setObjectName("link"); self.btn.clicked.connect(lambda: self.cancel.emit(self.jid))
        top.addWidget(self.title, 1); top.addWidget(self.btn)
        self.bar = QProgressBar(); self.bar.setRange(0, 1000); self.bar.setFixedHeight(10)
        self.status = QLabel(subtitle); self.status.setObjectName("muted")
        lay.addLayout(top); lay.addWidget(self.bar); lay.addWidget(self.status)
        self.folder = None

    def set_done(self, ok, text, folder=None):
        self.bar.setValue(1000 if ok else self.bar.value())
        self.status.setText(text); self.folder = folder
        self.btn.setText("Show in folder" if ok and folder else "")
        self.btn.setVisible(bool(ok and folder))
        if ok and folder:
            self.btn.clicked.disconnect()
            self.btn.clicked.connect(lambda: QDesktopServices.openUrl(QUrl.fromLocalFile(folder)))


# ---------------------------------------------------------------- main window
class Main(QMainWindow):
    start_job = Signal(int, object)

    def __init__(self):
        super().__init__()
        self.setWindowTitle("VidSaver"); self.resize(820, 680); self.setMinimumSize(700, 560)
        self.settings = QSettings("VidSaver", "VidSaver")
        self.pool = QThreadPool.globalInstance()
        self.queue: list[tuple[int, E.JobOptions]] = []; self.rows: dict[int, JobRow] = {}; self.busy = False; self.next_id = 1
        self.thread = QThread(); self.worker = Worker(); self.worker.moveToThread(self.thread)
        self.start_job.connect(self.worker.run); self.worker.progress.connect(self.on_progress); self.worker.finished.connect(self.on_finished)
        self.thread.start()

        root = QWidget(objectName="root"); self.setCentralWidget(root)
        v = QVBoxLayout(root); v.setContentsMargins(20, 18, 20, 14); v.setSpacing(12)

        head = QLabel("VidSaver"); head.setObjectName("h1")
        sub = QLabel("Paste a video or playlist link, pick a format, download."); sub.setObjectName("muted")
        v.addWidget(head); v.addWidget(sub)

        row = QHBoxLayout()
        self.url = QLineEdit(placeholderText="https://www.youtube.com/watch?v=…"); self.url.returnPressed.connect(self.check)
        paste = QPushButton("Paste"); paste.clicked.connect(lambda: (self.url.setText(QGuiApplication.clipboard().text().strip()), self.check()))
        self.check_btn = QPushButton("Check"); self.check_btn.clicked.connect(self.check)
        row.addWidget(self.url, 1); row.addWidget(paste); row.addWidget(self.check_btn); v.addLayout(row)

        card = QFrame(objectName="card"); c = QHBoxLayout(card); c.setContentsMargins(12, 12, 12, 12); c.setSpacing(14)
        self.thumb = QLabel(); self.thumb.setFixedSize(176, 99); self.thumb.setStyleSheet("background:#2b2540;border-radius:8px")
        self.thumb.setAlignment(Qt.AlignCenter)
        info = QVBoxLayout(); self.info_title = QLabel("No link checked yet"); self.info_title.setObjectName("title"); self.info_title.setWordWrap(True)
        self.info_meta = QLabel(""); self.info_meta.setObjectName("muted")
        info.addWidget(self.info_title); info.addWidget(self.info_meta); info.addStretch(1)
        c.addWidget(self.thumb); c.addLayout(info, 1); v.addWidget(card)

        opts = QHBoxLayout()
        self.quality = QComboBox(); self.quality.addItems(list(E.QUALITIES))
        self.quality.setCurrentText(self.settings.value("quality", "Best (MP4)"))
        self.cb_playlist = QCheckBox("Whole playlist"); self.cb_subs = QCheckBox("Subtitles (EN/HI)"); self.cb_thumb = QCheckBox("Save thumbnail")
        for cb, key in ((self.cb_playlist, "playlist"), (self.cb_subs, "subs"), (self.cb_thumb, "thumb")):
            cb.setChecked(self.settings.value(key, "false") == "true")
        self.cb_playlist.toggled.connect(lambda _: self.url.text().strip() and self.check())
        opts.addWidget(QLabel("Format")); opts.addWidget(self.quality); opts.addSpacing(10)
        opts.addWidget(self.cb_playlist); opts.addWidget(self.cb_subs); opts.addWidget(self.cb_thumb); opts.addStretch(1)
        v.addLayout(opts)

        frow = QHBoxLayout()
        self.folder = self.settings.value("folder", str(Path.home() / "Downloads" / "VidSaver"))
        self.folder_lbl = QLabel(); self.folder_lbl.setObjectName("muted"); self._show_folder()
        change = QPushButton("Change folder"); change.clicked.connect(self.pick_folder)
        self.dl = QPushButton("Download", objectName="primary"); self.dl.clicked.connect(self.enqueue)
        frow.addWidget(QLabel("Save to")); frow.addWidget(self.folder_lbl, 1); frow.addWidget(change); frow.addWidget(self.dl)
        v.addLayout(frow)

        qh = QLabel("Downloads"); qh.setObjectName("title"); v.addWidget(qh)
        self.list = QListWidget(); self.list.setSpacing(4); self.list.setSizePolicy(QSizePolicy.Expanding, QSizePolicy.Expanding)
        v.addWidget(self.list, 1)

        foot = QHBoxLayout()
        self.ver = QLabel(f"Engine yt-dlp {E.engine_version()}"); self.ver.setObjectName("muted")
        self.upd = QPushButton("Update engine", objectName="link"); self.upd.clicked.connect(self.update_engine)
        note = QLabel("Download only videos you own or have permission to save."); note.setObjectName("muted")
        foot.addWidget(self.ver); foot.addWidget(self.upd); foot.addStretch(1); foot.addWidget(note)
        v.addLayout(foot)
        self.info = None
        self.setStyleSheet(STYLE)

    # ---------------------------------------------------------- actions
    def _show_folder(self):
        self.folder_lbl.setText(self.folder); self.folder_lbl.setToolTip(self.folder)

    def pick_folder(self):
        d = QFileDialog.getExistingDirectory(self, "Choose download folder", self.folder)
        if d:
            self.folder = d; self.settings.setValue("folder", d); self._show_folder()

    def check(self):
        url = self.url.text().strip()
        if not url:
            return
        self.check_btn.setEnabled(False); self.info_title.setText("Checking link…"); self.info_meta.setText(""); self.thumb.clear()
        t = ProbeTask(url, self.cb_playlist.isChecked())
        t.sig.done.connect(self.on_probe); t.sig.failed.connect(self.on_probe_fail); self.pool.start(t)

    def on_probe(self, info):
        self.check_btn.setEnabled(True); self.info = info
        self.info_title.setText(info["title"])
        meta = [info.get("uploader") or ""]
        if info.get("is_playlist"):
            meta.append(f"Playlist · {info['count']} videos")
        elif info.get("duration"):
            meta.append(fmt_dur(info["duration"]))
        self.info_meta.setText("   ·   ".join(m for m in meta if m))
        if info.get("thumb_bytes"):
            pm = QPixmap(); pm.loadFromData(info["thumb_bytes"])
            if not pm.isNull():
                self.thumb.setPixmap(pm.scaled(self.thumb.size(), Qt.KeepAspectRatioByExpanding, Qt.SmoothTransformation))

    def on_probe_fail(self, msg):
        self.check_btn.setEnabled(True); self.info = None
        self.info_title.setText("Could not read this link"); self.info_meta.setText(msg[:200])

    def enqueue(self):
        url = self.url.text().strip()
        if not url:
            QMessageBox.information(self, "VidSaver", "Paste a link first."); return
        Path(self.folder).mkdir(parents=True, exist_ok=True)
        for key, cb in (("playlist", self.cb_playlist), ("subs", self.cb_subs), ("thumb", self.cb_thumb)):
            self.settings.setValue(key, "true" if cb.isChecked() else "false")
        self.settings.setValue("quality", self.quality.currentText())
        job = E.JobOptions(url=url, folder=self.folder, quality=self.quality.currentText(), playlist=self.cb_playlist.isChecked(),
                           subtitles=self.cb_subs.isChecked(), thumbnail=self.cb_thumb.isChecked())
        jid = self.next_id; self.next_id += 1
        title = (self.info or {}).get("title") if self.info else None
        row = JobRow(jid, title or url, f"Waiting · {job.quality}"); row.cancel.connect(self.cancel)
        it = QListWidgetItem(); it.setSizeHint(row.sizeHint()); self.list.insertItem(0, it); self.list.setItemWidget(it, row)
        self.rows[jid] = row; self.queue.append((jid, job)); self.pump()

    def pump(self):
        if self.busy or not self.queue:
            return
        jid, job = self.queue.pop(0); self.busy = True; self.current = (jid, job)
        self.rows[jid].status.setText("Starting…"); self.start_job.emit(jid, job)

    def cancel(self, jid):
        if any(j == jid for j, _ in self.queue):
            self.queue = [(j, o) for j, o in self.queue if j != jid]; self.rows[jid].set_done(False, "Cancelled")
        else:
            self.worker.cancel_ids.add(jid); self.rows[jid].status.setText("Cancelling…")

    def on_progress(self, jid, p):
        row = self.rows.get(jid)
        if not row:
            return
        if p.get("title") and row.title.text().startswith("http"):
            row.title.setText(p["title"])
        prefix = f"{p['index']}/{p['count']} · " if (p.get("count") or 1) > 1 else ""
        if p["status"] == "downloading":
            if p.get("percent") is not None:
                row.bar.setValue(int(p["percent"] * 10))
            eta = f" · {fmt_dur(p['eta'])} left" if p.get("eta") else ""
            pct = f"{p['percent']:.0f}%" if p.get("percent") is not None else "…"
            row.status.setText(f"{prefix}Downloading {pct} · {fmt_speed(p.get('speed'))}{eta}")
        elif p["status"] == "finished":
            row.status.setText(f"{prefix}Processing (merging / converting)…")

    def on_finished(self, jid, rc, err):
        row = self.rows.get(jid); _, job = self.current; self.busy = False
        if row:
            if rc == 0:
                row.set_done(True, f"Done ✓ · {job.quality}", job.folder)
            elif rc == -1:
                row.set_done(False, "Cancelled")
            else:
                row.set_done(False, "Failed: " + (err or "unknown error")[:180])
        self.pump()

    def update_engine(self):
        self.upd.setEnabled(False); self.upd.setText("Checking…")
        t = UpdateTask(); t.sig.done.connect(self.on_updated); t.sig.failed.connect(self.on_update_fail); self.pool.start(t)

    def on_updated(self, changed, ver):
        self.upd.setEnabled(True); self.upd.setText("Update engine")
        if changed:
            QMessageBox.information(self, "VidSaver", f"Engine updated to yt-dlp {ver}.\nRestart VidSaver to use it.")
        else:
            QMessageBox.information(self, "VidSaver", f"Engine is already the newest version ({ver}).")

    def on_update_fail(self, msg):
        self.upd.setEnabled(True); self.upd.setText("Update engine")
        QMessageBox.warning(self, "VidSaver", "Could not update the engine:\n" + msg[:300])

    def closeEvent(self, e):
        if self.busy:
            if QMessageBox.question(self, "VidSaver", "A download is running. Quit anyway?") != QMessageBox.Yes:
                e.ignore(); return
            self.worker.cancel_ids.add(self.current[0])
        self.thread.quit(); self.thread.wait(3000); e.accept()


def main():
    app = QApplication(sys.argv)
    app.setApplicationName("VidSaver"); app.setOrganizationName("VidSaver")
    icon = Path(getattr(sys, "_MEIPASS", Path(__file__).resolve().parent.parent)) / "assets" / "icon.png"
    if icon.exists():
        app.setWindowIcon(QIcon(str(icon)))
    w = Main(); w.show()
    sys.exit(app.exec())
