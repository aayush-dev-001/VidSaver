package app.vidsaver

import android.app.Application
import kotlin.concurrent.thread

class VidSaverApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        // first launch unpacks Python + yt-dlp + ffmpeg (a few seconds); keep it off the main thread
        thread(name = "engine-init") { Engine.init(this) }
    }
}
