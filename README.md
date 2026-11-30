# VidSaver

Desktop app (Windows + macOS) to save online videos as MP4 or MP3, built on [yt-dlp](https://github.com/yt-dlp/yt-dlp).

> Download only videos you own, Creative Commons videos, or videos you have permission to save.
> Respect the website's terms and creators' copyright. DRM-protected content is not supported.

## Features
- Quality: Best / 1080p / 720p / 480p as MP4 (H.264 + AAC first, so it plays everywhere), or audio-only MP3 (192 kbps)
- Whole playlists (saved into a folder named after the playlist)
- Subtitles (English / Hindi, SRT) — best effort, a missing language never fails the download
- Thumbnail (JPG)
- Download queue with progress, speed, ETA, cancel; remembers folder and options
- **Update engine** button: fetches the newest yt-dlp (+ yt-dlp-ejs) from PyPI, used after restart
- Everything bundled: ffmpeg, Deno (JavaScript runtime yt-dlp needs for YouTube), no extra installs

## Build locally
```bash
python3 -m venv .venv && .venv/bin/pip install -r requirements.txt
.venv/bin/python main.py                                   # run from source
.venv/bin/pyinstaller --noconfirm vidsaver.spec            # -> dist/VidSaver.app (mac) or dist/VidSaver/ (win)
dist/VidSaver.app/Contents/MacOS/VidSaver --selftest URL OUTDIR   # headless check of the packaged app
```
Windows installer: run `iscc installer.iss` after the PyInstaller build (Inno Setup 6).

## Installers via GitHub Actions
`.github/workflows/build.yml` builds on every push to `main`:
- `VidSaver-Setup-<ver>.exe` (Windows x64, Inno Setup)
- `VidSaver-<ver>-mac-arm64.dmg` (Apple Silicon)

Push a tag like `v1.0.0` to publish both to a GitHub Release.

## First launch on another Mac
The app is not notarised (needs a paid Apple Developer ID), so macOS will warn the first time:
right-click VidSaver.app → **Open** → **Open**, or run `xattr -dr com.apple.quarantine /Applications/VidSaver.app`.
Windows SmartScreen may show "Windows protected your PC" → **More info** → **Run anyway** (unsigned installer).
