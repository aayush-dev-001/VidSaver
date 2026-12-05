# VidSaver

App for Windows, macOS and Android to save online videos as MP4 or MP3, built on [yt-dlp](https://github.com/yt-dlp/yt-dlp).

> Download only videos you own, Creative Commons videos, or videos you have permission to save.
> Respect the website's terms and creators' copyright. DRM-protected content is not supported.

## Features
- Cinema-style interface (HTML/CSS in a native window: WebView2 on Windows, WebKit on macOS) with dark and light themes
- Paste, ⌘/Ctrl+V anywhere, clipboard suggestion, or drag a link onto the window
- Real file size shown for every quality before you download
- Pick exactly which videos of a playlist you want
- Library of finished downloads (open file / show in folder / retry), 1–3 downloads at once
- Quality: 4K / 1440p (VP9/AV1) and 1080p / 720p / 480p / 360p (H.264 + AAC, plays everywhere) as MP4, or MP3 at 128 / 192 / 320 kbps
- Whole playlists (saved into a folder named after the playlist)
- Subtitles (English / Hindi, SRT) — best effort, a missing language never fails the download
- Thumbnail (JPG)
- Download queue with progress, speed, ETA, cancel; remembers folder and options
- Windows needs the Microsoft Edge WebView2 Runtime (built into Windows 11 and updated Windows 10); the installer checks for it
- **Update engine** button: fetches the newest yt-dlp (+ yt-dlp-ejs) from PyPI, used after restart
- Everything bundled: ffmpeg, Deno (JavaScript runtime yt-dlp needs for YouTube), no extra installs

## Android
Download from the [Android release](https://github.com/aayush-dev-001/VidSaver/releases/tag/android-v1.0.0):
`VidSaver-1.0.0-android-arm64.apk` for almost every phone from the last ~8 years, `…-arm32-old-phones.apk` for older ones.

- Install: open the APK on the phone, allow **Install unknown apps** for your browser / file manager when asked.
  Play Protect may warn because the app is not from the Play Store: tap **More details → Install anyway**.
- Share a link from YouTube, Instagram or the browser → **VidSaver**, or paste it in the app.
- Videos go to `Movies/VidSaver`, MP3 to `Music/VidSaver`, subtitles and thumbnails to `Download/VidSaver`,
  so they show up in Gallery / Photos and music players. Android 10 or newer.
- Same features as desktop: quality picker with real sizes, MP3 128–320 kbps, playlists (pick the videos),
  subtitles, thumbnails, 1–3 downloads at once in the background, library, light/dark theme.
- The engine (yt-dlp via [youtubedl-android](https://github.com/JunkFood02/youtubedl-android)) updates itself;
  Settings → **Update engine** forces it.
- License: the Android source is MIT, the APK as a whole is GPL-3.0 because of youtubedl-android
  (`android/LICENSE.md`, `THIRD_PARTY_NOTICES.md`).

Build it: `cd android && ./gradlew assembleRelease` (JDK 17+, Android SDK 36). Output: one APK per CPU type in
`android/app/build/outputs/apk/release/`. Release signing reads `VIDSAVER_KEYSTORE`, `VIDSAVER_KEYSTORE_PASSWORD`
and `VIDSAVER_KEY_ALIAS` from `~/.gradle/gradle.properties` or the environment; without them the build falls back
to the debug key.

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

Push a tag like `v1.0.0` to publish both to a GitHub Release. Changes only under `android/` don't trigger it.

## First launch (unsigned app)
VidSaver is not signed with a paid Apple Developer ID / Windows code-signing certificate yet, so the OS warns once.

**macOS** — "Apple could not verify "VidSaver" is free of malware…":
1. Click **Done** (not Move to Trash).
2. Open **System Settings → Privacy & Security**, scroll down to *"VidSaver was blocked…"* and click **Open Anyway**, then confirm.
3. Or in Terminal: `xattr -dr com.apple.quarantine /Applications/VidSaver.app`

(On current macOS the old right-click → Open shortcut no longer bypasses this.)

**Windows** — SmartScreen "Windows protected your PC": click **More info → Run anyway**.
