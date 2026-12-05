package app.vidsaver.ui

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.vidsaver.Downloads
import app.vidsaver.Job
import app.vidsaver.JobStatus
import app.vidsaver.MainViewModel
import app.vidsaver.SavedFile
import app.vidsaver.Store
import app.vidsaver.fmtBytes
import coil3.compose.AsyncImage

@Composable
fun LibraryScreen(vm: MainViewModel, onOpen: (SavedFile) -> Unit, onShare: (SavedFile) -> Unit) {
    val p = LocalPal.current
    val history by Store.history.collectAsState()
    var q by rememberSaveable { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    val shown = remember(history, q) {
        val s = q.trim().lowercase()
        if (s.isEmpty()) history else history.filter { s in it.req.title.lowercase() || s in it.req.url.lowercase() }
    }
    val total = remember(history) { history.filter { it.status == JobStatus.Done }.sumOf { it.size } }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding().imePadding(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item("head") {
            Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Eyebrow("Archive")
                    Spacer(Modifier.height(6.dp))
                    Text("Library", style = T.page, color = p.text)
                }
                if (history.isNotEmpty()) GhostButton("Clear", icon = Ico.trash) { confirm = true }
            }
        }
        if (history.isNotEmpty()) {
            item("search") {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.panel)
                        .border(1.dp, p.line, RoundedCornerShape(12.dp)).heightIn(min = 46.dp).padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Ico.search, null, Modifier.size(18.dp), tint = p.muted)
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.weight(1f)) {
                        if (q.isEmpty()) Text("Search your downloads", style = T.body, color = p.faint)
                        BasicTextField(q, { q = it }, Modifier.fillMaxWidth(), textStyle = T.body.copy(color = p.text),
                            singleLine = true, cursorBrush = SolidColor(p.amber))
                    }
                    if (q.isNotEmpty()) IconBtn(Ico.close, "Clear search") { q = "" }
                }
            }
            item("stats") {
                Text(
                    "${history.count { it.status == JobStatus.Done }} saved · ${fmtBytes(total)} · videos in Movies/VidSaver, MP3 in Music/VidSaver",
                    style = T.mono, color = p.faint, modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
        if (history.isEmpty()) item("empty") {
            Panel(Modifier.padding(top = 24.dp), pad = 24.dp) {
                Icon(Ico.film, null, Modifier.size(34.dp), tint = p.amber)
                Spacer(Modifier.height(12.dp))
                Text("The reel cabinet is empty", style = T.h2, color = p.text)
                Spacer(Modifier.height(6.dp))
                Text("Everything you download shows up here. Files are saved to your phone's gallery and music apps too.",
                    style = T.body, color = p.muted)
                Spacer(Modifier.height(16.dp))
                CtaButton("Grab a video", icon = Ico.arrow) { vm.tab.value = 0 }
            }
        } else if (shown.isEmpty()) item("nores") {
            Text("Nothing matches \"$q\".", style = T.body, color = p.muted, modifier = Modifier.padding(8.dp))
        }
        items(shown, key = { it.id }) { j -> LibCard(j, onOpen, onShare) }
    }

    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        containerColor = p.panel, titleContentColor = p.text, textContentColor = p.muted,
        title = { Text("Clear the library?", style = T.h2) },
        text = { Text("This only clears the list. Your saved videos and music stay on the phone.", style = T.body) },
        confirmButton = { TextButton({ Store.clearHistory(); confirm = false }) { Text("Clear", color = p.bad, style = T.button) } },
        dismissButton = { TextButton({ confirm = false }) { Text("Keep", color = p.text, style = T.button) } },
    )
}

@Composable
private fun LibCard(j: Job, onOpen: (SavedFile) -> Unit, onShare: (SavedFile) -> Unit) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val main = primaryFile(j.files)
    val ok = j.status == JobStatus.Done && main != null
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(p.panel)
            .border(1.dp, p.line, RoundedCornerShape(16.dp))
            .clickable(enabled = ok, role = Role.Button) { main?.let(onOpen) }
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(104.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)).background(p.panel2)) {
            if (j.req.thumb != null) AsyncImage(j.req.thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Icon(if (j.req.quality == "mp3") Ico.music else Ico.play, null,
                Modifier.align(Alignment.Center).size(28.dp).clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.45f)).padding(6.dp),
                tint = Color.White)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(j.req.title, style = T.bodyStrong.copy(fontSize = 14.sp, lineHeight = 18.sp), color = p.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Pill(qualityLabel(j.req.quality, j.req.audioKbps), p.muted)
                if (j.status == JobStatus.Failed) Pill("Failed", p.bad)
                Text(listOfNotNull(if (ok) fmtBytes(j.size) else null, ago(j.finished ?: j.created)).joinToString(" · "),
                    style = T.mono, color = p.faint, maxLines = 1)
            }
        }
        if (ok) IconBtn(Ico.share, "Share") { onShare(main!!) }
        else if (j.status == JobStatus.Failed) IconBtn(Ico.retry, "Try again", tint = p.amber) { Downloads.enqueue(ctx, j.req) }
    }
}

private fun ago(t: Long): String =
    DateUtils.getRelativeTimeSpanString(t, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString()
