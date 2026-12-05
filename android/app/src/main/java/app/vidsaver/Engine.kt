package app.vidsaver

import android.content.Context
import android.util.Log
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import kotlin.concurrent.thread

/**
 * yt-dlp on Android via youtubedl-android (Python 3.12 + QuickJS + ffmpeg bundled).
 * Same rules as the desktop engine: ≤1080p prefers H.264+AAC (plays everywhere), above that the highest
 * resolution (VP9/AV1), always muxed to MP4; MP3 via ffmpeg; subtitles in a separate best-effort pass.
 */
object Engine {
    private const val TAG = "VidSaver"
    enum class State { Preparing, Ready, Failed }

    val state = MutableStateFlow(State.Preparing)
    var initError: String? = null
        private set
    val version = MutableStateFlow("")

    /** Shown under the URL box while the engine is busy (first unpack, self-update). */
    val note = MutableStateFlow<String?>("Setting up the download engine. First launch only, takes a few seconds.")

    /**
     * Unpacks Python + yt-dlp + ffmpeg, then keeps yt-dlp fresh: YouTube breaks old versions within weeks
     * (the copy bundled in the library gets HTTP 403). Older than [STALE_DAYS] → update before anything runs;
     * otherwise check quietly once a day.
     */
    fun init(ctx: Context) {
        try {
            YoutubeDL.getInstance().init(ctx)
            FFmpeg.getInstance().init(ctx)
            version.value = readVersion(ctx)
            val prefs = ctx.getSharedPreferences("engine", Context.MODE_PRIVATE)
            val now = System.currentTimeMillis()
            if ((ageDays(version.value) ?: Long.MAX_VALUE) > STALE_DAYS) {
                note.value = "Updating the download engine so YouTube keeps working…"
                runCatching { update(ctx) }.onFailure { Log.w(TAG, "engine update failed", it) }
                prefs.edit().putLong("lastCheck", now).apply()
            } else if (now - prefs.getLong("lastCheck", 0) > DAY_MS) {
                thread(name = "engine-update") {
                    runCatching { update(ctx) }.onFailure { Log.w(TAG, "engine update failed", it) }
                    prefs.edit().putLong("lastCheck", System.currentTimeMillis()).apply()
                }
            }
            note.value = null
            state.value = State.Ready
        } catch (e: Throwable) {
            initError = e.message
            note.value = null
            state.value = State.Failed
        }
    }

    /** Blocks until the engine is usable (used by the download service, which can start before the UI). */
    fun awaitReady(ctx: Context) {
        while (state.value == State.Preparing) Thread.sleep(200)
        if (state.value == State.Failed) init(ctx)
        if (state.value != State.Ready) throw IllegalStateException("Engine failed to start: $initError")
    }

    @Synchronized
    fun update(ctx: Context): String {
        val st = YoutubeDL.getInstance().updateYoutubeDL(ctx, YoutubeDL.UpdateChannel.STABLE)
        version.value = readVersion(ctx).ifBlank { version.value }
        return if (st == YoutubeDL.UpdateStatus.DONE) "updated" else "latest"
    }

    suspend fun updateAsync(ctx: Context): String = withContext(Dispatchers.IO) { update(ctx) }

    private fun readVersion(ctx: Context) = (YoutubeDL.getInstance().versionName(ctx) ?: "").removePrefix("yt-dlp").trim()

    /** yt-dlp versions are dates: 2026.11.23 → days since then. */
    private fun ageDays(v: String): Long? = Regex("""(\d{4})\.(\d{1,2})\.(\d{1,2})""").find(v)?.destructured?.let { (y, m, d) ->
        runCatching { java.time.temporal.ChronoUnit.DAYS.between(java.time.LocalDate.of(y.toInt(), m.toInt(), d.toInt()), java.time.LocalDate.now()) }.getOrNull()
    }

    private const val STALE_DAYS = 30L
    private const val DAY_MS = 24 * 3600 * 1000L

    /**
     * Quality is chosen with yt-dlp's format sort, not a height filter: `res` is the *smaller* side, so a
     * 1920x818 film or a 1080x1920 Short still counts as 1080p. Up to 1080p H.264 wins (plays everywhere).
     */
    const val FORMAT = "bv*+ba[ext=m4a]/bv*+ba/b"
    fun formatSort(h: Int?): String? = when {
        h == null -> null
        h <= 1080 -> "vcodec:h264,res:$h"
        else -> "res:$h"
    }

    /** YouTube-style label for a frame size: the long side scaled to 16:9, snapped to the nearest tier. */
    fun tier(w: Int, h: Int): Int? {
        if (h <= 0) return null
        val short = if (w > 0) minOf(w, h) else h
        val long = if (w > 0) maxOf(w, h) else h
        val c = maxOf(short, long * 9 / 16)
        val tiers = QUALITIES.map { it.first.toInt() }.sorted()
        return tiers.firstOrNull { c <= it * 1.12 } ?: tiers.last()
    }

    // ------------------------------------------------------------------ analyze
    suspend fun probe(url: String, playlist: Boolean): Info = withContext(Dispatchers.IO) {
        val req = YoutubeDLRequest(url).apply {
            addOption("-J")
            addOption("--no-warnings")
            if (playlist) { addOption("--yes-playlist"); addOption("--flat-playlist") } else addOption("--no-playlist")
        }
        val resp = YoutubeDL.getInstance().execute(req, "probe-" + UUID.randomUUID(), null)
        parseInfo(url, JSONObject(resp.out))
    }

    private fun JSONObject.str(k: String): String? = if (has(k) && !isNull(k)) optString(k).takeIf { it.isNotBlank() } else null
    private fun JSONObject.num(k: String): Double? = if (has(k) && !isNull(k)) optDouble(k).takeIf { !it.isNaN() } else null

    private fun bestThumb(o: JSONObject): String? {
        o.str("thumbnail")?.let { return it }
        val arr = o.optJSONArray("thumbnails") ?: return null
        return (arr.length() - 1 downTo 0).firstNotNullOfOrNull { arr.optJSONObject(it)?.str("url") }
    }

    private fun parseInfo(url: String, o: JSONObject): Info {
        val entries = o.optJSONArray("entries")
        if (entries != null && o.optString("_type") == "playlist") {
            val list = (0 until entries.length()).mapNotNull { i ->
                val e = entries.optJSONObject(i) ?: return@mapNotNull null
                Entry(i + 1, e.str("id"), e.str("title") ?: "Video ${i + 1}", e.num("duration"), bestThumb(e))
            }
            return Info(url, o.str("title") ?: url, o.str("uploader") ?: o.str("channel") ?: "", null, o.num("view_count")?.toLong(),
                null, bestThumb(o) ?: list.firstOrNull()?.thumbnail, true, null, list.size, entries = list)
        }
        val formats = o.optJSONArray("formats") ?: JSONArray()
        val maxH = (0 until formats.length()).mapNotNull { formats.optJSONObject(it) }
            .filter { it.optString("vcodec", "none") != "none" }
            .mapNotNull { tier(it.optInt("width", 0), it.optInt("height", 0)) }.maxOrNull()
        return Info(url, o.str("title") ?: url, o.str("uploader") ?: o.str("channel") ?: "", o.num("duration"),
            o.num("view_count")?.toLong(), o.str("upload_date"), bestThumb(o), false, maxH, 1,
            sizes = estimate(formats, o.num("duration") ?: 0.0))
    }

    /** Approximate output size per quality using the same preferences as FORMAT + formatSort(). */
    private fun estimate(formats: JSONArray, dur: Double): Map<String, Long> {
        data class F(val res: Int, val vcodec: String, val acodec: String, val ext: String, val size: Double?, val tbr: Double, val abr: Double)
        val fs = (0 until formats.length()).mapNotNull { i ->
            val f = formats.optJSONObject(i) ?: return@mapNotNull null
            val tbr = f.num("tbr") ?: 0.0
            val size = f.num("filesize") ?: f.num("filesize_approx") ?: if (tbr > 0 && dur > 0) tbr * 1000 / 8 * dur else null
            val w = f.optInt("width", 0); val h = f.optInt("height", 0)
            F(if (w > 0 && h > 0) minOf(w, h) else h, f.optString("vcodec", "none"), f.optString("acodec", "none"), f.optString("ext", ""), size, tbr, f.num("abr") ?: 0.0)
        }
        val audio = fs.filter { it.vcodec == "none" && it.acodec != "none" }
        val bestM4a = audio.filter { it.ext == "m4a" }.maxByOrNull { it.abr } ?: audio.maxByOrNull { it.abr }
        val videos = fs.filter { it.vcodec != "none" && it.acodec == "none" && it.res > 0 }
        val out = mutableMapOf<String, Long>()
        for ((k, _, _) in QUALITIES) {
            val h = k.toInt()
            val cand = videos.filter { it.res <= h }.ifEmpty { listOfNotNull(videos.minByOrNull { it.res }) }   // same as -S res:h
            val pick = (if (h <= 1080) cand.filter { it.vcodec.startsWith("avc1") }.ifEmpty { cand } else cand)
                .maxWithOrNull(compareBy<F>({ it.res }, { it.tbr })) ?: continue
            val total = (pick.size ?: 0.0) + (bestM4a?.size ?: 0.0)
            if (total > 0) out[k] = total.toLong()
        }
        if (dur > 0) out["mp3"] = (dur * 192_000 / 8).toLong()
        return out
    }

    // ------------------------------------------------------------------ download
    data class Progress(val percent: Float?, val downloaded: Long?, val total: Long?, val speed: Double?, val eta: Long?,
                        val index: Int?, val count: Int?, val finished: Boolean)

    /** Runs one job into [work]; returns the final file paths. Throws on failure. */
    fun download(req: JobRequest, work: File, processId: String, onProgress: (Progress) -> Unit, onFile: (String) -> Unit) {
        val tmpl = (if (req.playlist) "%(playlist_title|Playlist).80B/%(playlist_index&{} - |)s" else "") + "%(title).120B [%(id)s].%(ext)s"
        val r = YoutubeDLRequest(req.url).apply {
            addOption("-o", File(work, tmpl).path)
            if (req.playlist) {
                addOption("--yes-playlist"); addOption("--ignore-errors")
                req.items?.let { addOption("--playlist-items", it) }
            } else addOption("--no-playlist")
            if (req.quality == "mp3") {
                addOption("-f", "bestaudio/best"); addOption("-x")
                addOption("--audio-format", "mp3"); addOption("--audio-quality", "${req.audioKbps}K")
            } else {
                addOption("-f", FORMAT)
                formatSort(req.quality.toIntOrNull())?.let { addOption("-S", it) }
                addOption("--merge-output-format", "mp4")
            }
            if (req.saveThumb) { addOption("--write-thumbnail"); addOption("--convert-thumbnails", "jpg") }
            addOption("--retries", 5); addOption("--fragment-retries", 5); addOption("--concurrent-fragments", 4)
            addOption("--newline"); addOption("--progress"); addOption("--no-simulate")
            addOption("--progress-template",
                "download:VSP|%(progress.status)s|%(progress.downloaded_bytes)s|%(progress.total_bytes)s|" +
                    "%(progress.total_bytes_estimate)s|%(progress.speed)s|%(progress.eta)s|%(info.playlist_index)s|%(info.n_entries)s")
            addOption("--print", "after_move:VSF|%(filepath)s")
        }
        // stderr is merged into stdout (redirectErrorStream), so the exception text is often empty:
        // keep the tail of the log ourselves and surface yt-dlp's own ERROR line.
        val tail = ArrayDeque<String>()
        val resp = try {
            YoutubeDL.getInstance().execute(r, processId, true) { _, _, line ->
                when {
                    line.startsWith("VSP|") -> parseProgress(line)?.let(onProgress)
                    line.startsWith("VSF|") -> onFile(line.removePrefix("VSF|").trim())
                    else -> synchronized(tail) {
                        if (line.contains("ERROR") || line.contains("WARNING")) Log.w(TAG, line)
                        tail.addLast(line); if (tail.size > 60) tail.removeFirst()
                    }
                }
            }
        } catch (e: YoutubeDL.CanceledException) {
            throw e
        } catch (e: Throwable) {
            Log.w(TAG, "yt-dlp failed", e)
            throw IllegalStateException(cleanError(synchronized(tail) { tail.joinToString("\n") } + "\n" + (e.message ?: "")))
        }
        if (resp.exitCode != 0 && !req.playlist) throw IllegalStateException(cleanError(synchronized(tail) { tail.joinToString("\n") } + "\n" + resp.err))
    }

    /** Separate best-effort subtitle pass: a missing / rate-limited language never fails the video. */
    fun subtitles(req: JobRequest, work: File, processId: String, onFile: (String) -> Unit) {
        val tmpl = (if (req.playlist) "%(playlist_title|Playlist).80B/%(playlist_index&{} - |)s" else "") + "%(title).120B [%(id)s].%(ext)s"
        val r = YoutubeDLRequest(req.url).apply {
            addOption("-o", File(work, tmpl).path)
            addOption("--skip-download"); addOption("--write-subs"); addOption("--write-auto-subs")
            addOption("--sub-langs", req.subLangs.joinToString(","))
            addOption("--convert-subs", "srt"); addOption("--ignore-errors")
            if (req.playlist) { addOption("--yes-playlist"); req.items?.let { addOption("--playlist-items", it) } } else addOption("--no-playlist")
        }
        try {
            YoutubeDL.getInstance().execute(r, processId, true, null)
        } catch (_: Throwable) { /* best effort */ }
        work.walkTopDown().filter { it.isFile && it.extension == "srt" }.forEach { onFile(it.path) }
    }

    private fun parseProgress(line: String): Progress? {
        val p = line.split("|")
        if (p.size < 9) return null
        fun l(s: String) = s.toDoubleOrNull()?.toLong()
        val done = l(p[2]); val total = l(p[3]) ?: l(p[4])
        val pct = if (done != null && total != null && total > 0) (done * 100f / total) else null
        return Progress(pct, done, total, p[5].toDoubleOrNull(), l(p[6]), p[7].toIntOrNull(), p[8].toIntOrNull(), p[1] == "finished")
    }

    fun cancel(processId: String) = YoutubeDL.getInstance().destroyProcessById(processId)

    fun cleanError(msg: String): String = msg.lines().lastOrNull { it.contains("ERROR") }?.substringAfter("ERROR:")?.trim()
        ?.replace("[youtube] ", "")?.take(240) ?: msg.trim().lines().filter { it.isNotBlank() }.takeLast(3).joinToString("\n").takeLast(240).ifBlank { "Download failed" }
}
