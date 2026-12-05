package app.vidsaver

import android.Manifest
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.vidsaver.ui.VidSaverRoot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

val URL_RE = Regex("""https?://\S+""")

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()
    private val notifPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handle(intent)
        setContent {
            VidSaverRoot(vm, onPaste = ::pasteFromClipboard, onOpen = ::openUri, onShare = ::shareUri,
                onBeforeDownload = ::askNotifications, onOpenUrl = { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it))) })
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    /** YouTube / browser → Share → VidSaver: take the first link from the shared text and analyze it. */
    private fun handle(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
        URL_RE.find(text)?.value?.let { vm.setUrl(it); vm.tab.value = 0; vm.analyze() }
    }

    private fun pasteFromClipboard(): String? {
        val cm = getSystemService(ClipboardManager::class.java)
        val t = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString() ?: return null
        return URL_RE.find(t)?.value
    }

    /** Library entries can outlive their files (deleted in Gallery); say so instead of failing silently. */
    private fun exists(f: SavedFile) = runCatching { contentResolver.openFileDescriptor(Uri.parse(f.uri), "r")?.close() }.isSuccess

    private fun openUri(f: SavedFile) {
        if (!exists(f)) { vm.toast.value = "That file was moved or deleted"; return }
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(f.uri), f.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        }.onFailure { vm.toast.value = "No app on this phone can open ${f.name.substringAfterLast('.').uppercase()} files" }
    }

    private fun shareUri(f: SavedFile) {
        if (!exists(f)) { vm.toast.value = "That file was moved or deleted"; return }
        runCatching {
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(f.mime)
                .putExtra(Intent.EXTRA_STREAM, Uri.parse(f.uri)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share"))
        }
    }

    private fun askNotifications() {
        if (Build.VERSION.SDK_INT >= 33) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}

class MainViewModel : ViewModel() {
    val tab = MutableStateFlow(0)                       // 0 Grab, 1 Library, 2 Settings
    val url = MutableStateFlow("")
    val playlist = MutableStateFlow(false)
    val analyzing = MutableStateFlow(false)
    val info = MutableStateFlow<Info?>(null)
    val error = MutableStateFlow<String?>(null)
    val audio = MutableStateFlow(false)
    val quality = MutableStateFlow(Store.settings.value.quality)
    val kbps = MutableStateFlow(Store.settings.value.audioKbps)
    val subs = MutableStateFlow(Store.settings.value.subtitles)
    val thumb = MutableStateFlow(Store.settings.value.saveThumb)
    val langs = MutableStateFlow(Store.settings.value.subLangs)
    val selected = MutableStateFlow<Set<Int>>(emptySet())
    val toast = MutableStateFlow<String?>(null)

    fun setUrl(u: String) { url.value = u.trim() }

    fun analyze() {
        val u = url.value.trim()
        if (!URL_RE.matches(u)) { error.value = "That doesn't look like a link. Paste a full https:// address."; info.value = null; return }
        // a pure playlist link (no single video in it) is always a playlist; flat listing keeps it fast
        val hasList = Regex("""[?&]list=""").containsMatchIn(u)
        if (hasList && !Regex("""[?&]v=|youtu\.be/|/shorts/""").containsMatchIn(u)) playlist.value = true
        else if (!hasList && !Regex("""/(playlist|channel|c|user)/|/@[^/]+/?(videos|shorts|streams)?$""").containsMatchIn(u)) playlist.value = false
        analyzing.value = true; error.value = null; info.value = null
        viewModelScope.launch {
            try {
                while (Engine.state.value == Engine.State.Preparing) kotlinx.coroutines.delay(200)
                if (Engine.state.value == Engine.State.Failed) throw IllegalStateException("Engine failed to start: ${Engine.initError}")
                val i = Engine.probe(u, playlist.value)
                info.value = i
                selected.value = i.entries.map { it.index }.toSet()
                // start from the user's default every time; only step down when this video doesn't go that high
                val maxH = i.maxHeight ?: 9999
                val want = Store.settings.value.quality
                quality.value = if (i.isPlaylist || want.toInt() <= maxH) want
                    else QUALITIES.map { it.first }.firstOrNull { it.toInt() <= maxH } ?: "360"
            } catch (e: Throwable) {
                error.value = Engine.cleanError(e.message ?: "Could not read this link")
            } finally {
                analyzing.value = false
            }
        }
    }

    fun toggleEntry(i: Int) = selected.update { if (i in it) it - i else it + i }
    fun selectAll(all: Boolean) { selected.value = if (all) info.value?.entries?.map { it.index }?.toSet() ?: emptySet() else emptySet() }

    fun download(ctx: android.content.Context) {
        val i = info.value ?: return
        val sel = selected.value
        val count = if (i.isPlaylist) sel.size else 1
        if (count == 0) return
        val items = if (i.isPlaylist && sel.size < i.count) compact(sel) else null
        Downloads.enqueue(ctx, JobRequest(i.url, i.title, i.thumbnail, if (audio.value) "mp3" else quality.value, kbps.value,
            i.isPlaylist, items, count, subs.value, langs.value, thumb.value))
        toast.value = if (i.isPlaylist) "Queued $count video${if (count == 1) "" else "s"}" else "Download started"
    }

    private fun compact(set: Set<Int>): String {
        val a = set.sorted(); val out = mutableListOf<String>(); var s = -1; var p = -1
        for (n in a) { if (s < 0) { s = n; p = n } else if (n == p + 1) p = n else { out += if (s == p) "$s" else "$s-$p"; s = n; p = n } }
        if (s >= 0) out += if (s == p) "$s" else "$s-$p"
        return out.joinToString(",")
    }
}
