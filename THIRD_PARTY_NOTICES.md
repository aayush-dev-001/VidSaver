# Third-party software in VidSaver

VidSaver's own source code is MIT-licensed (see `LICENSE`). The installers bundle the programs and libraries below,
each under its own license. Full license texts ship in the `licenses/` folder inside the app
(Settings → Open-source licenses) and in this repository.

## FFmpeg (separate program, GPL)
- What: the `ffmpeg` executable used to merge video/audio and convert to MP3 / SRT / JPG. VidSaver runs it as a
  separate process; it is not linked into VidSaver.
- Version: FFmpeg 9.0, build from the imageio-ffmpeg project, configured with `--enable-gpl` (libx264, libx265, …).
- License: **GNU General Public License v3** (`licenses/GPL-3.0.txt`).
- Corresponding source: FFmpeg 9.0 — https://ffmpeg.org/releases/ffmpeg-9.0.tar.xz ;
  build scripts and the library sources it uses — https://github.com/imageio/imageio-binaries and
  https://github.com/imageio/imageio-ffmpeg . On request we will also provide the exact source used for any
  VidSaver release: open an issue in this repository.

## Deno (separate program, MIT)
- The JavaScript runtime yt-dlp needs for YouTube. Copyright the Deno authors. `licenses/Deno-MIT.txt`.
  Source: https://github.com/denoland/deno

## Fonts (SIL Open Font License 1.1)
- Bricolage Grotesque — Copyright 2022 The Bricolage Grotesque Project Authors (`licenses/OFL-BricolageGrotesque.txt`)
- Instrument Sans — Copyright 2022 The Instrument Sans Project Authors (`licenses/OFL-InstrumentSans.txt`)
- IBM Plex Mono — Copyright © 2017 IBM Corp., Reserved Font Name "Plex" (`licenses/OFL-IBMPlexMono.txt`)

## Python and Python packages
- Python (PSF License) — https://docs.python.org/3/license.html
- PyInstaller bootloader (GPL-2.0 with a special exception that allows distributing the resulting app under any
  license) — https://github.com/pyinstaller/pyinstaller
- yt-dlp (Unlicense), yt-dlp-ejs (Unlicense AND MIT AND ISC), pywebview (BSD-3-Clause), curl_cffi (MIT),
  certifi (MPL-2.0), requests (Apache-2.0), urllib3 (MIT), websockets (BSD-3-Clause), pycryptodomex (BSD / Public
  Domain), brotli (MIT), idna (BSD-3-Clause), charset-normalizer (MIT), cffi (MIT-0), pycparser (BSD-3-Clause),
  bottle (MIT), proxy_tools (MIT), typing_extensions (PSF-2.0), imageio-ffmpeg (BSD-2-Clause), deno (MIT);
  on macOS PyObjC (MIT), on Windows pythonnet / clr_loader (MIT).
- The exact list with versions and license files is generated at build time: `licenses/python/INDEX.md` in the app.
