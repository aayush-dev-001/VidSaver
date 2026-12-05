package app.vidsaver

/** What the Grab screen shows after "Analyze". */
data class Entry(val index: Int, val id: String?, val title: String, val duration: Double?, val thumbnail: String?)

data class Info(
    val url: String,
    val title: String,
    val uploader: String,
    val duration: Double?,
    val views: Long?,
    val uploadDate: String?,
    val thumbnail: String?,
    val isPlaylist: Boolean,
    val maxHeight: Int?,
    val count: Int,
    val sizes: Map<String, Long> = emptyMap(),        // quality key -> bytes
    val entries: List<Entry> = emptyList(),
)

data class JobRequest(
    val url: String,
    val title: String,
    val thumb: String?,
    val quality: String,          // "2160" … "360" or "mp3"
    val audioKbps: Int = 192,
    val playlist: Boolean = false,
    val items: String? = null,    // yt-dlp --playlist-items
    val count: Int = 1,
    val subtitles: Boolean = false,
    val subLangs: List<String> = listOf("en", "hi"),
    val saveThumb: Boolean = false,
)

enum class JobStatus { Queued, Running, Processing, Done, Failed, Cancelled }

data class Job(
    val id: String,
    val req: JobRequest,
    val status: JobStatus = JobStatus.Queued,
    val percent: Float? = null,
    val speed: Double? = null,        // bytes/s
    val eta: Long? = null,
    val index: Int = 1,
    val count: Int = req.count,
    val files: List<SavedFile> = emptyList(),
    val size: Long = 0,
    val error: String? = null,
    val created: Long = System.currentTimeMillis(),
    val finished: Long? = null,
)

/** A file published to the shared storage (MediaStore). */
data class SavedFile(val name: String, val uri: String, val mime: String)

data class Settings(
    val quality: String = "1080",
    val audioKbps: Int = 192,
    val concurrent: Int = 2,
    val theme: String = "system",     // system | dark | light
    val subtitles: Boolean = false,
    val subLangs: List<String> = listOf("en", "hi"),
    val saveThumb: Boolean = false,
)

val QUALITIES = listOf(
    Triple("2160", "4K", "VP9/AV1"), Triple("1440", "1440p", "VP9/AV1"), Triple("1080", "1080p", "H.264"),
    Triple("720", "720p", "H.264"), Triple("480", "480p", "H.264"), Triple("360", "360p", "H.264"),
)
