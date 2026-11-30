"""VidSaver desktop shell: a native window (pywebview: WebView2 on Windows, WebKit on macOS) showing the HTML UI in
vidsaver/web, plus the Python API the UI calls (window.pywebview.api.*). Downloads run on a small thread pool and
push progress to the page with evaluate_js."""
from __future__ import annotations

import json
import os
import subprocess
import sys
import threading
import time
import uuid
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

import webview

from . import engine as E

WEB = Path(getattr(sys, "_MEIPASS", Path(__file__).resolve().parent.parent)) / "vidsaver" / "web"
if not WEB.exists():                                   # running from source
    WEB = Path(__file__).resolve().parent / "web"

SETTINGS_FILE = E.data_dir() / "settings.json"
HISTORY_FILE = E.data_dir() / "history.json"
DEFAULTS = {
    "folder": str(Path.home() / "Downloads" / "VidSaver"),
    "theme": "system",            # system | dark | light
    "quality": "1080",
    "audio_kbps": 192,
    "subtitles": False,
    "sub_langs": ["en", "hi"],
    "thumbnail": False,
    "concurrent": 2,
    "watch_clipboard": True,
}


def _load(path: Path, default):
    try:
        return json.loads(path.read_text("utf-8"))
    except Exception:
        return default


def _save(path: Path, data) -> None:
    tmp = path.with_suffix(".tmp")
    tmp.write_text(json.dumps(data, ensure_ascii=False, indent=1), "utf-8")
    tmp.replace(path)


class Api:
    def __init__(self):
        self.window: webview.Window | None = None
        self.settings = {**DEFAULTS, **_load(SETTINGS_FILE, {})}
        self.history: list[dict] = _load(HISTORY_FILE, [])
        self.jobs: dict[str, dict] = {}
        self.cancel: set[str] = set()
        self.lock = threading.Lock()
        self.pool = ThreadPoolExecutor(max_workers=3)
        self.sema = threading.BoundedSemaphore(3)
        self._slots = int(self.settings.get("concurrent", 2))
        self._running = 0
        self._last_push: dict[str, float] = {}

    # ---------------------------------------------------------- push to UI
    def _emit(self, kind: str, payload: dict) -> None:
        if self.window:
            try:
                self.window.evaluate_js(f"window.VS && VS.onEvent({json.dumps(kind)}, {json.dumps(payload, default=str)})")
            except Exception:
                pass

    # ---------------------------------------------------------- app info / settings
    def boot(self) -> dict:
        return {"settings": self.settings, "history": self.history[:200], "engine": E.engine_version(),
                "platform": sys.platform, "tools": {"ffmpeg": bool(E.ffmpeg_path()), "deno": bool(E.deno_path())}}

    def set_settings(self, patch: dict) -> dict:
        self.settings.update({k: v for k, v in patch.items() if k in DEFAULTS})
        self._slots = max(1, min(3, int(self.settings.get("concurrent", 2))))
        _save(SETTINGS_FILE, self.settings)
        return self.settings

    def pick_folder(self) -> str | None:
        r = self.window.create_file_dialog(webview.FileDialog.FOLDER, directory=self.settings["folder"])
        if r:
            self.set_settings({"folder": r[0] if isinstance(r, (list, tuple)) else r})
            return self.settings["folder"]
        return None

    def clipboard(self) -> str:
        try:
            if sys.platform == "darwin":
                return subprocess.run(["pbpaste"], capture_output=True, text=True, timeout=3).stdout.strip()
            if sys.platform == "win32":
                return _win_clipboard()
        except Exception:
            pass
        return ""

    # ---------------------------------------------------------- analyze
    def analyze(self, url: str, playlist: bool = False) -> dict:
        try:
            return {"ok": True, "info": E.probe(url.strip(), bool(playlist))}
        except Exception as e:  # noqa: BLE001
            return {"ok": False, "error": _clean(str(e))}

    # ---------------------------------------------------------- downloads
    def start(self, req: dict) -> str:
        jid = uuid.uuid4().hex[:10]
        s = self.settings
        job = E.JobOptions(url=req["url"], folder=req.get("folder") or s["folder"], quality=req.get("quality") or s["quality"],
                           playlist=bool(req.get("playlist")), items=req.get("items"), subtitles=bool(req.get("subtitles")),
                           sub_langs=req.get("sub_langs") or s["sub_langs"], thumbnail=bool(req.get("save_thumb")),
                           audio_kbps=int(req.get("audio_kbps") or s["audio_kbps"]))
        Path(job.folder).mkdir(parents=True, exist_ok=True)
        meta = {"id": jid, "url": job.url, "title": req.get("title") or job.url, "thumb_url": req.get("thumb_url"),
                "quality": job.quality, "audio_kbps": job.audio_kbps, "folder": job.folder, "files": [],
                "status": "queued", "created": time.time(), "count": req.get("count") or 1}
        with self.lock:
            self.jobs[jid] = meta
        self._emit("job", meta)
        self.pool.submit(self._run, jid, job)
        return jid

    def cancel_job(self, jid: str) -> None:
        self.cancel.add(jid)

    def _wait_slot(self, jid: str) -> bool:
        while True:
            if jid in self.cancel:
                return False
            with self.lock:
                if self._running < self._slots:
                    self._running += 1
                    return True
            time.sleep(0.25)

    def _run(self, jid: str, job: E.JobOptions) -> None:
        meta = self.jobs[jid]
        if not self._wait_slot(jid):
            meta["status"] = "cancelled"; self._emit("job", meta); self._finish(meta); return
        errors: list[str] = []

        class Log:
            def debug(self, m): pass
            def info(self, m): pass
            def warning(self, m): pass
            def error(self, m): errors.append(_clean(str(m)))

        def prog(p):
            now = time.time()
            if p["status"] == "downloading" and now - self._last_push.get(jid, 0) < 0.2:
                return
            self._last_push[jid] = now
            if p.get("title") and meta["title"].startswith("http"):
                meta["title"] = p["title"]
            if p.get("thumbnail") and not meta.get("thumb_url"):
                meta["thumb_url"] = p["thumbnail"]
            self._emit("progress", {"id": jid, **p, "title": meta["title"]})

        def got_file(fp):
            meta["files"].append(fp)

        meta["status"] = "running"; self._emit("job", meta)
        try:
            rc = E.download(job, prog, lambda: jid in self.cancel, Log(), got_file)
            if jid in self.cancel:
                meta["status"] = "cancelled"
            elif rc and not meta["files"]:
                meta["status"], meta["error"] = "failed", (errors[-1] if errors else "Download failed")
            else:
                meta["status"] = "done"
                if rc:
                    meta["warning"] = errors[-1] if errors else "Some items failed"
        except E.Cancelled:
            meta["status"] = "cancelled"
        except Exception as e:  # noqa: BLE001
            meta["status"], meta["error"] = "failed", (errors[-1] if errors else _clean(str(e)))
        finally:
            with self.lock:
                self._running -= 1
        meta["size"] = sum(os.path.getsize(f) for f in meta["files"] if os.path.exists(f))
        meta["finished"] = time.time()
        self._emit("job", meta)
        self._finish(meta)

    def _finish(self, meta: dict) -> None:
        if meta["status"] in ("done", "failed"):
            self.history.insert(0, {k: meta.get(k) for k in ("id", "url", "title", "thumb_url", "quality", "audio_kbps",
                                                                 "folder", "files", "status", "error", "size", "finished", "count")})
            self.history = self.history[:300]
            _save(HISTORY_FILE, self.history)

    def clear_history(self) -> None:
        self.history = []; _save(HISTORY_FILE, self.history)

    # ---------------------------------------------------------- files
    def open_path(self, path: str) -> None:
        if not path or not os.path.exists(path):
            return
        if sys.platform == "darwin":
            subprocess.Popen(["open", path])
        elif sys.platform == "win32":
            os.startfile(path)  # type: ignore[attr-defined]
        else:
            subprocess.Popen(["xdg-open", path])

    def reveal(self, path: str) -> None:
        if not path:
            return
        if not os.path.exists(path):
            path = os.path.dirname(path)
        if sys.platform == "darwin":
            subprocess.Popen(["open", "-R", path] if os.path.isfile(path) else ["open", path])
        elif sys.platform == "win32":
            subprocess.Popen(["explorer", "/select,", path] if os.path.isfile(path) else ["explorer", path])
        else:
            subprocess.Popen(["xdg-open", os.path.dirname(path) if os.path.isfile(path) else path])

    def open_licenses(self) -> None:
        base = Path(getattr(sys, "_MEIPASS", Path(__file__).resolve().parent.parent))
        d = base / "licenses"
        self.reveal(str(d if d.exists() else Path(__file__).resolve().parent.parent / "licenses"))

    # ---------------------------------------------------------- engine
    def update_engine(self) -> dict:
        try:
            changed, ver = E.update_engine()
            return {"ok": True, "changed": changed, "version": ver}
        except Exception as e:  # noqa: BLE001
            return {"ok": False, "error": _clean(str(e))}


def _clean(msg: str) -> str:
    msg = msg.replace("ERROR: ", "").replace("[youtube] ", "")
    return msg.strip()[:300]


def _win_clipboard() -> str:
    import ctypes
    from ctypes import wintypes
    CF_UNICODETEXT = 13
    u32, k32 = ctypes.windll.user32, ctypes.windll.kernel32
    u32.GetClipboardData.restype = wintypes.HANDLE
    k32.GlobalLock.restype = ctypes.c_void_p
    k32.GlobalLock.argtypes = [wintypes.HGLOBAL]
    if not u32.OpenClipboard(None):
        return ""
    try:
        h = u32.GetClipboardData(CF_UNICODETEXT)
        if not h:
            return ""
        p = k32.GlobalLock(h)
        try:
            return ctypes.wstring_at(p).strip()
        finally:
            k32.GlobalUnlock(h)
    finally:
        u32.CloseClipboard()


def _uitest(win, api, url: str, out: str) -> None:
    """End-to-end check of the real UI inside the packaged app: analyze -> sizes -> download 360p -> library."""
    log = {}
    def js(code):
        return win.evaluate_js(code)
    try:
        for _ in range(60):
            time.sleep(0.5)
            if js("!!document.querySelector('#engineInfo') && document.querySelector('#engineInfo').textContent.length > 0"):
                break
        log["engine"] = js("document.querySelector('#engineInfo').textContent")
        js(f"document.querySelector('#url').value = {json.dumps(url)}; document.querySelector('#analyzeBtn').click();")
        for _ in range(120):
            time.sleep(0.5)
            if js("!!document.querySelector('.meta h2') || !!document.querySelector('.err')"):
                break
        log["title"] = js("(document.querySelector('.meta h2')||document.querySelector('.err')).innerText")
        log["tiles"] = js("[...document.querySelectorAll('.tile')].map(t => t.innerText.replace(/\\s+/g,' ')).join(' | ')")
        js("document.querySelector('.tile[data-q=\"360\"]').click(); document.querySelector('#dlBtn').click();")
        for _ in range(600):
            time.sleep(0.5)
            if js("!!document.querySelector('.job.done') || !!document.querySelector('.job.failed')"):
                break
        log["job"] = js("document.querySelector('.job') ? document.querySelector('.job').className + ' :: ' + document.querySelector('.job .line').innerText : 'none'")
        js("document.querySelector('.nav[data-view=\"library\"]').click();")
        time.sleep(1)
        log["library_rows"] = js("document.querySelectorAll('#lib .job').length")
        log["files"] = [j.get("files") for j in api.jobs.values()]
    except Exception as e:  # noqa: BLE001
        log["error"] = repr(e)
    Path(out).write_text(json.dumps(log, indent=1, default=str), "utf-8")
    win.destroy()


def main(debug: bool = False) -> None:
    api = Api()
    test = os.environ.get("VIDSAVER_UITEST")          # "URL|OUTFILE": hidden window, scripted run, then quit
    win = webview.create_window("VidSaver", url=str(WEB / "index.html"), js_api=api, width=1180, height=800,
                                min_size=(940, 640), background_color="#0c0b0a", text_select=False, hidden=bool(test))
    api.window = win
    if test:
        url, out = test.split("|", 1)
        webview.start(_uitest, (win, api, url, out), private_mode=False)
    else:
        webview.start(debug=debug, private_mode=False)
