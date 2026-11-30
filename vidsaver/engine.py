"""VidSaver download engine: a thin, testable layer over yt-dlp.

- bundled tools: ffmpeg (imageio-ffmpeg) and the Deno JS runtime (PyPI `deno`) that YouTube extraction needs
- options for: video quality (best / 1080 / 720 / 480, MP4), audio only (MP3), playlists, subtitles (SRT), thumbnail
- engine update: downloads the newest yt-dlp wheel from PyPI into the user data folder and loads it first
"""
from __future__ import annotations

import io
import json
import os
import sys
import zipfile
import urllib.request
from dataclasses import dataclass, field
from pathlib import Path

APP_NAME = "VidSaver"


# ---------------------------------------------------------------- paths / bundled tools
def data_dir() -> Path:
    if sys.platform == "win32":
        base = Path(os.environ.get("APPDATA", Path.home() / "AppData" / "Roaming"))
    elif sys.platform == "darwin":
        base = Path.home() / "Library" / "Application Support"
    else:
        base = Path(os.environ.get("XDG_DATA_HOME", Path.home() / ".local" / "share"))
    d = base / APP_NAME
    d.mkdir(parents=True, exist_ok=True)
    return d


ENGINE_DIR = data_dir() / "engine"          # updated yt-dlp / yt-dlp-ejs live here (take priority over the bundled ones)
UPDATED_PKGS = ("yt_dlp", "yt_dlp_ejs")


class _EngineFinder:
    """Load updated packages from ENGINE_DIR before the copies frozen into the app (PyInstaller's importer
    sits in front of sys.path, so a plain sys.path insert would be ignored)."""
    @classmethod
    def find_spec(cls, name, path=None, target=None):
        import importlib.machinery
        top = name.split(".")[0]
        if top in UPDATED_PKGS and (ENGINE_DIR / top).is_dir():
            return importlib.machinery.PathFinder.find_spec(name, [str(ENGINE_DIR)] if "." not in name else path)
        return None


if (ENGINE_DIR / "yt_dlp").is_dir():
    sys.meta_path.insert(0, _EngineFinder)

import yt_dlp  # noqa: E402  (after the path tweak on purpose)


def _bundled(name: str) -> str | None:
    """Tools shipped inside the packaged app (PyInstaller puts them under sys._MEIPASS/tools)."""
    base = getattr(sys, "_MEIPASS", None)
    if base:
        p = Path(base) / "tools" / (name + (".exe" if sys.platform == "win32" else ""))
        if p.exists():
            return str(p)
    return None


def ffmpeg_path() -> str | None:
    if _bundled("ffmpeg"):
        return _bundled("ffmpeg")
    try:
        import imageio_ffmpeg
        return imageio_ffmpeg.get_ffmpeg_exe()
    except Exception:
        return None


def deno_path() -> str | None:
    if _bundled("deno"):
        return _bundled("deno")
    try:
        import deno
        p = deno.find_deno_bin()
        return str(p) if p and Path(p).exists() else None
    except Exception:
        return None


def engine_version() -> str:
    return yt_dlp.version.__version__


# ---------------------------------------------------------------- job options
# quality keys used by the UI; legacy labels kept for the --selftest and older settings
QUALITY_KEYS = ["best", "2160", "1440", "1080", "720", "480", "360", "mp3"]
LEGACY = {"Best (MP4)": "best", "1080p (MP4)": "1080", "720p (MP4)": "720", "480p (MP4)": "480", "Audio only (MP3)": "mp3"}
QUALITIES = dict(LEGACY)            # kept for older callers


@dataclass
class JobOptions:
    url: str
    folder: str
    quality: str = "best"
    playlist: bool = False
    items: str | None = None           # yt-dlp playlist_items, e.g. "1,3,5-7"
    subtitles: bool = False
    sub_langs: list[str] = field(default_factory=lambda: ["en", "hi"])
    thumbnail: bool = False
    audio_kbps: int = 192


class Cancelled(Exception):
    pass


def _qkey(q: str) -> str:
    return LEGACY.get(q, q)


def video_selector(h: int | None) -> str:
    f = f"[height<={h}]" if h else ""
    if h is None or h > 1080:
        # Best / 1440p / 4K: highest resolution first (YouTube serves >1080p only as VP9/AV1), still muxed to MP4
        return f"bv*{f}+ba[ext=m4a]/bv*{f}+ba/b{f}/b"
    # up to 1080p: H.264 + AAC first so the MP4 plays everywhere; fall back to any codec
    return f"bv*{f}[vcodec^=avc1]+ba[ext=m4a]/bv*{f}[ext=mp4]+ba[ext=m4a]/bv*{f}+ba/b{f}/b"


def _base_opts() -> dict:
    o: dict = {"quiet": True, "no_warnings": True}
    if ffmpeg_path():
        o["ffmpeg_location"] = ffmpeg_path()
    if deno_path():
        o["js_runtimes"] = {"deno": {"path": deno_path()}}
    return o


def build_ydl_opts(job: JobOptions, progress_hook=None, log=None, post_hook=None) -> dict:
    q = _qkey(job.quality)
    tmpl = "%(playlist_index&{} - |)s%(title).150B [%(id)s].%(ext)s"
    if job.playlist:
        tmpl = "%(playlist_title|Playlist).80B/" + tmpl
    opts = _base_opts()
    opts.update({
        "outtmpl": {"default": str(Path(job.folder) / tmpl)},
        "noplaylist": not job.playlist,
        "ignoreerrors": "only_download" if job.playlist else False,
        "windowsfilenames": True, "continuedl": True, "retries": 5, "fragment_retries": 5,
        "concurrent_fragment_downloads": 4, "no_warnings": False, "noprogress": True, "postprocessors": [],
    })
    if job.playlist and job.items:
        opts["playlist_items"] = job.items
    if q == "mp3":
        opts["format"] = "bestaudio/best"
        opts["postprocessors"].append({"key": "FFmpegExtractAudio", "preferredcodec": "mp3",
                                       "preferredquality": str(job.audio_kbps)})
    else:
        opts["format"] = video_selector(None if q == "best" else int(q))
        opts["merge_output_format"] = "mp4"
    if job.thumbnail:
        opts["writethumbnail"] = True
        opts["postprocessors"].append({"key": "FFmpegThumbnailsConvertor", "format": "jpg", "when": "before_dl"})
    if progress_hook:
        opts["progress_hooks"] = [progress_hook]
    if post_hook:
        opts["post_hooks"] = [post_hook]
    if log:
        opts["logger"] = log
    return opts


def _estimate(info: dict) -> dict:
    """Approximate output size per quality key, using the same selector the download uses."""
    sizes: dict[str, int | None] = {}
    fmts = info.get("formats") or []
    if not fmts:
        return sizes
    dur = info.get("duration") or 0

    def fsize(f):
        s = f.get("filesize") or f.get("filesize_approx")
        if not s and f.get("tbr") and dur:
            s = f["tbr"] * 1000 / 8 * dur
        return int(s) if s else None
    with yt_dlp.YoutubeDL(_base_opts()) as ydl:
        for key in QUALITY_KEYS:
            try:
                sel = "bestaudio/best" if key == "mp3" else video_selector(None if key == "best" else int(key))
                picked = list(ydl.build_format_selector(sel)({"formats": fmts, "has_merged_format": False}))
                if not picked:
                    continue
                p = picked[0]
                parts = p.get("requested_formats") or [p]
                if key == "mp3":
                    sizes[key] = int(dur * 192000 / 8) if dur else fsize(parts[0])
                else:
                    tot = [fsize(x) for x in parts]
                    sizes[key] = sum(t for t in tot if t) or None
                    sizes[key + "_h"] = max((x.get("height") or 0) for x in parts) or None
            except Exception:
                continue
    return sizes


def probe(url: str, playlist: bool) -> dict:
    """Everything the UI shows before downloading: title, channel, thumbnail, duration, views, sizes per quality,
    and for playlists the list of entries."""
    opts = _base_opts()
    opts.update(skip_download=True, noplaylist=not playlist, extract_flat="in_playlist")
    with yt_dlp.YoutubeDL(opts) as ydl:
        info = ydl.extract_info(url, download=False)
    entries = info.get("entries")
    out = {
        "title": info.get("title") or url,
        "uploader": info.get("uploader") or info.get("channel") or "",
        "duration": info.get("duration"),
        "views": info.get("view_count"),
        "upload_date": info.get("upload_date"),
        "thumbnail": info.get("thumbnail") or ((info.get("thumbnails") or [{}])[-1].get("url")),
        "is_playlist": entries is not None,
        "webpage_url": info.get("webpage_url") or url,
        "max_height": max((f.get("height") or 0 for f in info.get("formats") or []), default=0) or None,
    }
    if entries is not None:
        items = []
        for i, e in enumerate(entries, 1):
            if not e:
                continue
            th = e.get("thumbnails") or []
            items.append({"index": i, "id": e.get("id"), "title": e.get("title") or f"Video {i}",
                          "duration": e.get("duration"), "thumbnail": (th[-1]["url"] if th else None)})
        out["entries"] = items
        out["count"] = len(items)
        if not out["thumbnail"] and items:
            out["thumbnail"] = items[0]["thumbnail"]
    else:
        out["count"] = 1
        out["sizes"] = _estimate(info)
    return out


def download(job: JobOptions, on_progress=None, should_cancel=None, log=None, on_file=None) -> int:
    """Runs the job. on_progress(dict): status, filename, title, percent, speed, eta, downloaded, total, index, count.
    on_file(path) is called with every final file. Returns yt-dlp's error code."""
    def hook(d):
        if should_cancel and should_cancel():
            raise Cancelled()
        if not on_progress:
            return
        total = d.get("total_bytes") or d.get("total_bytes_estimate") or 0
        done = d.get("downloaded_bytes") or 0
        info = d.get("info_dict") or {}
        on_progress({
            "status": d.get("status"), "filename": Path(d.get("filename") or "").name,
            "title": info.get("title", ""), "thumbnail": info.get("thumbnail"),
            "percent": (done / total * 100) if total else None, "speed": d.get("speed"), "eta": d.get("eta"),
            "downloaded": done, "total": total or None,
            "index": info.get("playlist_index") or 1, "count": info.get("n_entries") or 1,
        })
    opts = build_ydl_opts(job, hook, log, post_hook=(lambda fp: on_file(fp)) if on_file else None)
    with yt_dlp.YoutubeDL(opts) as ydl:
        rc = ydl.download([job.url])
    if job.subtitles and not (should_cancel and should_cancel()):
        # separate, best-effort pass: a missing / rate-limited subtitle language must never fail the video itself
        sopts = build_ydl_opts(job, None, None)
        sopts.update(skip_download=True, writesubtitles=True, writeautomaticsub=True, subtitleslangs=job.sub_langs,
                     subtitlesformat="srt/vtt/best", ignoreerrors=True, writethumbnail=False,
                     postprocessors=[{"key": "FFmpegSubtitlesConvertor", "format": "srt"}])
        if log:
            sopts["logger"] = _WarnOnly(log)
        try:
            with yt_dlp.YoutubeDL(sopts) as ydl:
                ydl.download([job.url])
        except Exception as e:  # noqa: BLE001
            if log:
                log.warning(f"Subtitles skipped: {e}")
    return rc


class _WarnOnly:
    """Turns subtitle-pass errors into warnings so the job still counts as done."""
    def __init__(self, log): self.log = log
    def debug(self, m): pass
    def info(self, m): pass
    def warning(self, m): self.log.warning(m)
    def error(self, m): self.log.warning(m)


# ---------------------------------------------------------------- engine update
def _latest_wheel(pkg: str) -> tuple[str, str]:
    with urllib.request.urlopen(f"https://pypi.org/pypi/{pkg}/json", timeout=20) as r:
        meta = json.load(r)
    ver = meta["info"]["version"]
    wheel = next(f["url"] for f in meta["urls"] if f["filename"].endswith("-none-any.whl"))
    return ver, wheel


def update_engine() -> tuple[bool, str]:
    """Install the newest yt-dlp (+ yt-dlp-ejs) from PyPI into ENGINE_DIR. Takes effect after an app restart."""
    import shutil
    ver, url = _latest_wheel("yt-dlp")
    if ver == engine_version():
        return False, ver
    tmp = ENGINE_DIR.with_name("engine.new")
    if tmp.exists():
        shutil.rmtree(tmp)
    for pkg, top in (("yt-dlp", "yt_dlp/"), ("yt-dlp-ejs", "yt_dlp_ejs/")):
        _, wurl = (ver, url) if pkg == "yt-dlp" else _latest_wheel(pkg)
        with urllib.request.urlopen(wurl, timeout=120) as r:
            blob = r.read()
        with zipfile.ZipFile(io.BytesIO(blob)) as z:
            for n in z.namelist():
                if n.startswith(top):
                    z.extract(n, tmp)
    if not (tmp / "yt_dlp" / "__init__.py").exists():
        raise RuntimeError("update package looks incomplete")
    if ENGINE_DIR.exists():
        shutil.rmtree(ENGINE_DIR)
    tmp.rename(ENGINE_DIR)
    return True, ver
