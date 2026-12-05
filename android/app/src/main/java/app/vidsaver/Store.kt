package app.vidsaver

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Settings (SharedPreferences) + download history (JSON file in app storage). */
object Store {
    private lateinit var prefs: SharedPreferences
    private lateinit var histFile: File
    val settings = MutableStateFlow(Settings())
    val history = MutableStateFlow<List<Job>>(emptyList())

    fun init(ctx: Context) {
        prefs = ctx.getSharedPreferences("vidsaver", Context.MODE_PRIVATE)
        histFile = File(ctx.filesDir, "history.json")
        settings.value = Settings(
            quality = prefs.getString("quality", "1080")!!,
            audioKbps = prefs.getInt("audioKbps", 192),
            concurrent = prefs.getInt("concurrent", 2),
            theme = prefs.getString("theme", "system")!!,
            subtitles = prefs.getBoolean("subtitles", false),
            subLangs = prefs.getString("subLangs", "en,hi")!!.split(",").filter { it.isNotBlank() },
            saveThumb = prefs.getBoolean("saveThumb", false),
        )
        history.value = runCatching { readHistory() }.getOrDefault(emptyList())
    }

    fun update(f: (Settings) -> Settings) {
        val s = f(settings.value)
        settings.value = s
        prefs.edit().putString("quality", s.quality).putInt("audioKbps", s.audioKbps).putInt("concurrent", s.concurrent)
            .putString("theme", s.theme).putBoolean("subtitles", s.subtitles).putString("subLangs", s.subLangs.joinToString(","))
            .putBoolean("saveThumb", s.saveThumb).apply()
    }

    @Synchronized
    fun addHistory(j: Job) {
        history.value = (listOf(j) + history.value.filter { it.id != j.id }).take(300)
        writeHistory()
    }

    fun clearHistory() { history.value = emptyList(); writeHistory() }

    // ------------------------------------------------------------------ json
    private fun writeHistory() {
        val arr = JSONArray()
        history.value.forEach { j ->
            arr.put(JSONObject().apply {
                put("id", j.id); put("status", j.status.name); put("size", j.size); put("error", j.error ?: "")
                put("created", j.created); put("finished", j.finished ?: 0L)
                put("req", JSONObject().apply {
                    put("url", j.req.url); put("title", j.req.title); put("thumb", j.req.thumb ?: ""); put("quality", j.req.quality)
                    put("audioKbps", j.req.audioKbps); put("playlist", j.req.playlist); put("count", j.req.count)
                })
                put("files", JSONArray().apply { j.files.forEach { f -> put(JSONObject().put("name", f.name).put("uri", f.uri).put("mime", f.mime)) } })
            })
        }
        val tmp = File(histFile.path + ".tmp"); tmp.writeText(arr.toString()); tmp.renameTo(histFile)
    }

    private fun readHistory(): List<Job> {
        if (!histFile.exists()) return emptyList()
        val arr = JSONArray(histFile.readText())
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i); val r = o.getJSONObject("req")
            val files = o.optJSONArray("files") ?: JSONArray()
            Job(
                id = o.getString("id"),
                req = JobRequest(r.getString("url"), r.getString("title"), r.optString("thumb").ifBlank { null }, r.getString("quality"),
                    r.optInt("audioKbps", 192), r.optBoolean("playlist"), count = r.optInt("count", 1)),
                status = JobStatus.valueOf(o.getString("status")), size = o.optLong("size"),
                error = o.optString("error").ifBlank { null }, created = o.optLong("created"),
                finished = o.optLong("finished").takeIf { it > 0 },
                files = (0 until files.length()).map { k -> files.getJSONObject(k).let { SavedFile(it.getString("name"), it.getString("uri"), it.getString("mime")) } },
            )
        }
    }
}
