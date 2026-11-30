import sys


def selftest(url: str, folder: str) -> int:
    """Headless check of the packaged app: tools found + one real download (used locally and in CI)."""
    from vidsaver import engine as E
    print("yt_dlp from", E.yt_dlp.__file__, flush=True)
    print("engine", E.engine_version(), "| ffmpeg", E.ffmpeg_path(), "| deno", E.deno_path(), flush=True)
    info = E.probe(url, False)
    print("probe ok:", info["title"], flush=True)
    rc = E.download(E.JobOptions(url=url, folder=folder, quality="480p (MP4)"))
    print("download rc", rc, flush=True)
    return int(bool(rc)) or (0 if E.ffmpeg_path() and E.deno_path() else 2)


if __name__ == "__main__":
    if len(sys.argv) >= 4 and sys.argv[1] == "--selftest":
        sys.exit(selftest(sys.argv[2], sys.argv[3]))
    from vidsaver.webapp import main
    main(debug="--debug" in sys.argv)
