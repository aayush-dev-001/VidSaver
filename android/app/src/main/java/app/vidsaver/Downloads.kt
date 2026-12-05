package app.vidsaver

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

/** Queue + live state of downloads; the work itself runs inside [DownloadService]. */
object Downloads {
    val jobs = MutableStateFlow<List<Job>>(emptyList())

    fun enqueue(ctx: Context, req: JobRequest): String {
        val id = UUID.randomUUID().toString().take(10)
        jobs.update { listOf(Job(id, req)) + it }
        ContextCompat.startForegroundService(ctx, Intent(ctx, DownloadService::class.java))
        return id
    }

    fun cancel(id: String) {
        val j = jobs.value.firstOrNull { it.id == id } ?: return
        if (j.status == JobStatus.Queued) set(id) { it.copy(status = JobStatus.Cancelled) }
        else Engine.cancel(id)
    }

    fun dismiss(id: String) = jobs.update { l -> l.filterNot { it.id == id } }

    internal fun set(id: String, f: (Job) -> Job) = jobs.update { l -> l.map { if (it.id == id) f(it) else it } }
}

class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val running = mutableSetOf<String>()
    private var lastNotify = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_PROGRESS, "Downloads in progress", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(CH_DONE, "Finished downloads", NotificationManager.IMPORTANCE_DEFAULT))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val n = progressNotification()
        if (Build.VERSION.SDK_INT >= 34) startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else startForeground(NOTIF_ID, n)
        pump()
        return START_NOT_STICKY
    }

    @Synchronized
    private fun pump() {
        val slots = Store.settings.value.concurrent.coerceIn(1, 3)
        Downloads.jobs.value.filter { it.status == JobStatus.Queued }.reversed().forEach { j ->
            if (running.size >= slots || j.id in running) return@forEach
            running += j.id
            Downloads.set(j.id) { it.copy(status = JobStatus.Running) }
            scope.launch { run(j) }
        }
        if (running.isEmpty() && Downloads.jobs.value.none { it.status == JobStatus.Queued }) {
            stopForeground(STOP_FOREGROUND_REMOVE); stopSelf()
        }
    }

    private fun run(job: Job) {
        val work = File(cacheDir, "dl/${job.id}").apply { deleteRecursively(); mkdirs() }
        val paths = mutableListOf<String>()
        val seen = mutableListOf<Int>()     // playlist_index values in arrival order → "3 of 5", not "12 of 5"
        try {
            Engine.awaitReady(applicationContext)
            Engine.download(job.req, work, job.id, onProgress = { p ->
                val pos = p.index?.let { i -> if (i !in seen) seen += i; seen.indexOf(i) + 1 }
                Downloads.set(job.id) {
                    it.copy(status = if (p.finished) JobStatus.Processing else JobStatus.Running, percent = p.percent ?: it.percent,
                        speed = p.speed, eta = p.eta, index = pos ?: it.index, count = maxOf(it.count, p.count ?: 1))
                }
                notifyProgress()
            }, onFile = { paths += it })
            if (job.req.subtitles) Engine.subtitles(job.req, work, job.id + "-subs") { paths += it }
            Downloads.set(job.id) { it.copy(status = JobStatus.Processing) }
            val extras = if (job.req.saveThumb) work.walkTopDown().filter { it.isFile && it.extension == "jpg" }.map { it.path }.toList() else emptyList()
            val saved = (paths + extras).distinct().map(::File).filter { it.exists() }.map { f ->
                val sub = f.parentFile?.takeIf { it != work }?.name
                saveToMediaStore(f, sub)
            }
            if (saved.isEmpty()) throw IllegalStateException("Nothing was downloaded")
            val size = (paths + extras).distinct().sumOf { File(it).length() }
            finish(job.id) { it.copy(status = JobStatus.Done, files = saved, size = size, percent = 100f, finished = System.currentTimeMillis()) }
        } catch (e: YoutubeDL.CanceledException) {
            finish(job.id) { it.copy(status = JobStatus.Cancelled) }
        } catch (e: Throwable) {
            val cancelled = Downloads.jobs.value.firstOrNull { it.id == job.id }?.status == JobStatus.Cancelled
            finish(job.id) { if (cancelled) it else it.copy(status = JobStatus.Failed, error = Engine.cleanError(e.message ?: "Download failed"), finished = System.currentTimeMillis()) }
        } finally {
            work.deleteRecursively()
        }
    }

    private fun finish(id: String, f: (Job) -> Job) {
        Downloads.set(id, f)
        val j = Downloads.jobs.value.first { it.id == id }
        if (j.status == JobStatus.Done || j.status == JobStatus.Failed) Store.addHistory(j)
        notifyDone(j)
        synchronized(this) { running -= id }
        pump(); notifyProgress(force = true)
    }

    // ------------------------------------------------------------------ MediaStore
    private fun saveToMediaStore(f: File, sub: String?): SavedFile {
        val ext = f.extension.lowercase()
        val mime = when (ext) {
            "mp4" -> "video/mp4"; "webm" -> "video/webm"; "mkv" -> "video/x-matroska"
            "mp3" -> "audio/mpeg"; "m4a" -> "audio/mp4"; "opus" -> "audio/ogg"
            "jpg", "jpeg" -> "image/jpeg"; "srt" -> "application/x-subrip"; else -> "application/octet-stream"
        }
        val (collection, base) = when {
            mime.startsWith("video") -> MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to "Movies/VidSaver"
            mime.startsWith("audio") -> MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to "Music/VidSaver"
            else -> MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to "Download/VidSaver"
        }
        val rel = if (sub != null) "$base/${sub.replace("/", "_")}" else base
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, f.name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, rel)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = contentResolver.insert(collection, values) ?: throw IllegalStateException("Could not save ${f.name}")
        contentResolver.openOutputStream(uri)!!.use { out -> f.inputStream().use { it.copyTo(out, 1 shl 16) } }
        values.clear(); values.put(MediaStore.MediaColumns.IS_PENDING, 0)
        contentResolver.update(uri, values, null, null)
        return SavedFile(f.name, uri.toString(), mime)
    }

    // ------------------------------------------------------------------ notifications
    private fun openApp(): PendingIntent = PendingIntent.getActivity(this, 0,
        Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)

    private fun progressNotification(): Notification {
        val active = Downloads.jobs.value.filter { it.status in listOf(JobStatus.Running, JobStatus.Processing) }
        val first = active.firstOrNull()
        val pct = first?.percent?.toInt()
        val text = when {
            first == null -> "Preparing…"
            first.status == JobStatus.Processing -> "Processing…"
            else -> listOfNotNull(pct?.let { "$it%" }, first.speed?.let { fmtBytes(it.toLong()) + "/s" }, first.eta?.let { fmtDur(it.toDouble()) + " left" }).joinToString(" · ")
        }
        return NotificationCompat.Builder(this, CH_PROGRESS)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle(if (active.size > 1) "Downloading ${active.size} videos" else first?.req?.title ?: "VidSaver")
            .setContentText(text)
            .setProgress(100, pct ?: 0, first == null || pct == null || first.status == JobStatus.Processing)
            .setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
            .setContentIntent(openApp())
            .build()
    }

    private fun notifyProgress(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastNotify < 700) return
        lastNotify = now
        if (canNotify()) NotificationManagerCompat.from(this).notify(NOTIF_ID, progressNotification())
    }

    private fun notifyDone(j: Job) {
        if (!canNotify() || j.status == JobStatus.Cancelled) return
        val ok = j.status == JobStatus.Done
        val n = NotificationCompat.Builder(this, CH_DONE)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle(if (ok) "Saved" else "Download failed")
            .setContentText(if (ok) j.req.title else (j.error ?: j.req.title))
            .setAutoCancel(true).setContentIntent(openApp()).build()
        NotificationManagerCompat.from(this).notify(j.id.hashCode(), n)
    }

    private fun canNotify() = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    override fun onDestroy() { scope.cancel(); super.onDestroy() }

    companion object {
        const val CH_PROGRESS = "progress"
        const val CH_DONE = "done"
        const val NOTIF_ID = 42
    }
}

fun fmtBytes(b: Long?): String {
    if (b == null || b <= 0) return "—"
    var v = b.toDouble(); val u = listOf("B", "KB", "MB", "GB"); var i = 0
    while (v >= 1024 && i < 3) { v /= 1024; i++ }
    return if (v >= 100 || i < 2) "${v.toInt()} ${u[i]}" else String.format("%.1f %s", v, u[i])
}

fun fmtDur(s: Double?): String {
    if (s == null) return ""
    val t = s.toLong(); val h = t / 3600; val m = (t % 3600) / 60; val x = t % 60
    return if (h > 0) String.format("%d:%02d:%02d", h, m, x) else String.format("%d:%02d", m, x)
}
