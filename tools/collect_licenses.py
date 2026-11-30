"""Collect the license files of every bundled Python distribution into build/licenses/python/ (run at build time
on each OS, so Windows-only packages such as pythonnet are included there)."""
import importlib.metadata as md
import shutil
from pathlib import Path

OUT = Path("build/licenses/python")
BUNDLED = ["yt-dlp", "yt-dlp-ejs", "pywebview", "proxy_tools", "bottle", "curl_cffi", "cffi", "pycparser", "certifi",
           "brotli", "pycryptodomex", "websockets", "requests", "urllib3", "idna", "charset-normalizer",
           "deno", "imageio-ffmpeg", "typing_extensions", "pythonnet", "clr_loader", "pyobjc-core",
           "pyobjc-framework-Cocoa", "pyobjc-framework-WebKit", "pyobjc-framework-Quartz", "pyobjc-framework-Security",
           "pyobjc-framework-UniformTypeIdentifiers"]


def main():
    shutil.rmtree(OUT, ignore_errors=True)
    OUT.mkdir(parents=True)
    rows = []
    for name in BUNDLED:
        try:
            dist = md.distribution(name)
        except md.PackageNotFoundError:
            continue
        meta = dist.metadata
        lic = meta.get("License-Expression") or meta.get("License") or ""
        if not lic or len(lic) > 80:
            lic = next((c.split("::")[-1].strip() for c in meta.get_all("Classifier") or [] if c.startswith("License ::")), lic[:80])
        copied = []
        for f in dist.files or []:
            n = f.name.upper()
            if any(k in n for k in ("LICENSE", "LICENCE", "COPYING", "NOTICE", "AUTHORS")) and not n.endswith((".PY", ".PYC")):
                src = Path(dist.locate_file(f))
                if src.is_file():
                    dst = OUT / f"{meta['Name']}-{f.name}"
                    shutil.copy2(src, dst)
                    copied.append(dst.name)
        rows.append(f"| {meta['Name']} | {meta['Version']} | {lic or 'see files'} | {', '.join(copied) or '-'} |")
    (OUT / "INDEX.md").write_text("| Package | Version | License | Files |\n|---|---|---|---|\n" + "\n".join(rows) + "\n")
    print(f"collected licenses for {len(rows)} packages")


if __name__ == "__main__":
    main()
