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
QUALITIES = {
    "Best (MP4)": None,
    "1080p (MP4)": 1080,
    "720p (MP4)": 720,
    "480p (MP4)": 480,
    "Audio only (MP3)": "mp3",
}


@dataclass
class JobOptions:
    url: str
    folder: str
    quality: str = "Best (MP4)"
    playlist: bool = False
    subtitles: bool = False
    sub_langs: list[str] = field(default_factory=lambda: ["en", "hi"])
    thumbnail: bool = False


class Cancelled(Exception):
    pass


def build_ydl_opts(job: JobOptions, progress_hook=None, log=None) -> dict:
    q = QUALITIES.get(job.quality)
    tmpl = "%(playlist_index&{} - |)s%(title).150B [%(id)s].%(ext)s"
    if job.playlist:
        tmpl = "%(playlist_title|Playlist).80B/" + tmpl
    opts: dict = {
        "outtmpl": {"default": str(Path(job.folder) / tmpl)},
        "noplaylist": not job.playlist,
        "ignoreerrors": "only_download" if job.playlist else False,
        "windowsfilenames": True,
        "continuedl": True,
        "retries": 5,
        "fragment_retries": 5,
        "concurrent_fragment_downloads": 4,
        "quiet": True,
        "no_warnings": False,
        "noprogress": True,
        "postprocessors": [],
    }
    ff = ffmpeg_path()
    if ff:
        opts["ffmpeg_location"] = ff
    dn = deno_path()
    if dn:
        opts["js_runtimes"] = {"deno": {"path": dn}}
    if q == "mp3":
        opts["format"] = "bestaudio/best"
        opts["postprocessors"].append({"key": "FFmpegExtractAudio", "preferredcodec": "mp3", "preferredquality": "192"})
    else:
        h = f"[height<={q}]" if q else ""
        # H.264 + AAC first so the MP4 plays everywhere (Windows Media Player, QuickTime, phones); fall back to any codec
        opts["format"] = (f"bv*{h}[vcodec^=avc1]+ba[ext=m4a]/bv*{h}[ext=mp4]+ba[ext=m4a]/"
                          f"bv*{h}+ba/b{h}/b")
        opts["merge_output_format"] = "mp4"
    if job.thumbnail:
        opts.update(writethumbnail=True)
        opts["postprocessors"].append({"key": "FFmpegThumbnailsConvertor", "format": "jpg", "when": "before_dl"})
    if progress_hook:
        opts["progress_hooks"] = [progress_hook]
    if log:
        opts["logger"] = log
    return opts


def probe(url: str, playlist: bool) -> dict:
    """Title / thumbnail / duration / entry count without downloading."""
    opts = {"quiet": True, "skip_download": True, "noplaylist": not playlist, "extract_flat": "in_playlist"}
    if ffmpeg_path():
        opts["ffmpeg_location"] = ffmpeg_path()
    dn = deno_path()
    if dn:
        opts["js_runtimes"] = {"deno": {"path": dn}}
    with yt_dlp.YoutubeDL(opts) as ydl:
        info = ydl.extract_info(url, download=False)
    entries = info.get("entries")
    return {
        "title": info.get("title") or url,
        "uploader": info.get("uploader") or info.get("channel") or "",
        "duration": info.get("duration"),
        "thumbnail": info.get("thumbnail") or (info.get("thumbnails") or [{}])[-1].get("url"),
        "count": len(list(entries)) if entries is not None else 1,
        "is_playlist": entries is not None,
    }


def download(job: JobOptions, on_progress=None, should_cancel=None, log=None) -> int:
    """Runs the job. on_progress(dict) gets: status, filename, percent, speed, eta, index, count. Returns error code."""
    def hook(d):
        if should_cancel and should_cancel():
            raise Cancelled()
        if not on_progress:
            return
        total = d.get("total_bytes") or d.get("total_bytes_estimate") or 0
        done = d.get("downloaded_bytes") or 0
        info = d.get("info_dict") or {}
        on_progress({
            "status": d.get("status"),
            "filename": Path(d.get("filename") or "").name,
            "title": info.get("title", ""),
            "percent": (done / total * 100) if total else None,
            "speed": d.get("speed"),
            "eta": d.get("eta"),
            "index": info.get("playlist_index") or 1,
            "count": info.get("n_entries") or 1,
        })
    opts = build_ydl_opts(job, hook, log)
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
