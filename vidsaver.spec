# PyInstaller spec for VidSaver (macOS .app and Windows folder build). Run: pyinstaller vidsaver.spec
import os, shutil, sys
from PyInstaller.utils.hooks import collect_all, collect_data_files

import deno, imageio_ffmpeg

IS_WIN, IS_MAC = sys.platform == "win32", sys.platform == "darwin"
EXT = ".exe" if IS_WIN else ""

# bundled tools land in <app>/tools/ with plain names (engine._bundled looks there)
os.makedirs("build/tools", exist_ok=True)
shutil.copy2(imageio_ffmpeg.get_ffmpeg_exe(), f"build/tools/ffmpeg{EXT}")
shutil.copy2(deno.find_deno_bin(), f"build/tools/deno{EXT}")
if not IS_WIN:
    for t in ("ffmpeg", "deno"):
        os.chmod(f"build/tools/{t}", 0o755)

datas = [("assets/icon.png", "assets")] + collect_data_files("yt_dlp_ejs")
binaries = [(f"build/tools/ffmpeg{EXT}", "tools"), (f"build/tools/deno{EXT}", "tools")]
hidden = []
for pkg in ("curl_cffi",):
    d, b, h = collect_all(pkg); datas += d; binaries += b; hidden += h

a = Analysis(["main.py"], pathex=["."], binaries=binaries, datas=datas, hiddenimports=hidden,
             excludes=["tkinter", "PySide6.QtWebEngineCore", "PySide6.QtWebEngineWidgets", "PySide6.Qt3DCore",
                       "PySide6.QtQuick", "PySide6.QtQml", "PySide6.QtMultimedia", "PySide6.QtPdf"],
             noarchive=False)
pyz = PYZ(a.pure)
exe = EXE(pyz, a.scripts, [], exclude_binaries=True, name="VidSaver", console=False,
          icon="assets/icon.ico" if IS_WIN else "assets/icon.icns", upx=False)
coll = COLLECT(exe, a.binaries, a.datas, name="VidSaver", upx=False)
if IS_MAC:
    app = BUNDLE(coll, name="VidSaver.app", icon="assets/icon.icns", bundle_identifier="app.vidsaver.desktop",
                 info_plist={"CFBundleShortVersionString": "1.0.0", "CFBundleVersion": "1",
                             "NSHighResolutionCapable": True, "LSMinimumSystemVersion": "12.0"})
