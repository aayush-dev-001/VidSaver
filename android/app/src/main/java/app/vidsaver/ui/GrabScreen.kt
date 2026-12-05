@file:OptIn(ExperimentalLayoutApi::class)

package app.vidsaver.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.vidsaver.Downloads
import app.vidsaver.Engine
import app.vidsaver.Entry
import app.vidsaver.Info
import app.vidsaver.Job
import app.vidsaver.JobStatus
import app.vidsaver.MainViewModel
import app.vidsaver.QUALITIES
import app.vidsaver.SavedFile
import app.vidsaver.fmtBytes
import app.vidsaver.fmtDur
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch

@Composable
fun GrabScreen(
    vm: MainViewModel,
    onPaste: () -> String?,
    onOpen: (SavedFile) -> Unit,
    onShare: (SavedFile) -> Unit,
    onBeforeDownload: () -> Unit,
) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val info by vm.info.collectAsState()
    val error by vm.error.collectAsState()
    val analyzing by vm.analyzing.collectAsState()
    val engine by Engine.state.collectAsState()
    val engineNote by Engine.note.collectAsState()
    val jobs by Downloads.jobs.collectAsState()
    val selected by vm.selected.collectAsState()
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding().imePadding(),
        state = list,
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item("hero") { Hero(compact = info != null || jobs.isNotEmpty()) }
        item("url") { UrlCard(vm, onPaste, analyzing) }

        if (engine == Engine.State.Preparing) item("engine") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(Modifier.size(14.dp), color = p.amber, strokeWidth = 2.dp)
                Text(engineNote ?: "Starting the download engine…", style = T.small, color = p.muted)
            }
        }
        if (engine == Engine.State.Failed) item("engineErr") {
            ErrorCard("The download engine didn't start", Engine.initError ?: "Restart VidSaver and try again.")
        }

        if (info == null && error == null && !analyzing && jobs.isEmpty()) item("tip") {
            Text(
                "Tip: in YouTube, Instagram or your browser tap Share → VidSaver to drop the link straight in.",
                style = T.mono, color = p.faint, modifier = Modifier.padding(horizontal = 4.dp),
            )
        }

        if (analyzing) item("analyzing") {
            Panel {
                Text("Reading the reel…", style = T.h3, color = p.text)
                Spacer(Modifier.height(4.dp))
                Text("Fetching title, formats and sizes.", style = T.small, color = p.muted)
                Spacer(Modifier.height(14.dp))
                Bar(null)
            }
        }
        error?.let { e -> item("error") { ErrorCard("Couldn't read that link", e) } }

        info?.let { i ->
            val start: () -> Unit = {
                onBeforeDownload()
                vm.download(ctx)
                vm.info.value = null
                vm.setUrl("")
                scope.launch { list.animateScrollToItem(0) }
            }
            if (!i.isPlaylist) item("video") { VideoResult(i, vm, start) }
            else {
                item("plHead") { PlaylistHead(i, selected.size, vm) }
                items(i.entries, key = { "e" + it.index }) { e -> EntryRow(e, e.index in selected) { vm.toggleEntry(e.index) } }
                item("plOpts") { PlaylistOptions(i, vm, selected.size, start) }
            }
        }

        if (jobs.isNotEmpty()) {
            val busy = jobs.count { it.status in setOf(JobStatus.Queued, JobStatus.Running, JobStatus.Processing) }
            item("jobsHead") { SectionHead("On the projector", if (busy > 0) "$busy active" else null) }
            items(jobs, key = { "j" + it.id }) { j -> JobCard(j, onOpen, onShare) }
        }
    }
}

@Composable
private fun Hero(compact: Boolean) {
    val p = LocalPal.current
    Column(Modifier.animateContentSize().padding(top = 6.dp)) {
        Eyebrow("Now showing", rec = true)
        Spacer(Modifier.height(10.dp))
        Text(
            buildAnnotatedString {
                append("Paste a link.")
                append(if (compact) " " else "\n")
                withStyle(SpanStyle(brush = p.cta)) { append("Keep the reel.") }
            },
            style = if (compact) T.hero.copy(fontSize = 26.sp, lineHeight = 28.sp) else T.hero, color = p.text,
        )
    }
}

@Composable
private fun UrlCard(vm: MainViewModel, onPaste: () -> String?, analyzing: Boolean) {
    val p = LocalPal.current
    val url by vm.url.collectAsState()
    val playlist by vm.playlist.collectAsState()
    val kb = LocalSoftwareKeyboardController.current
    val go = { kb?.hide(); vm.analyze() }
    Panel(pad = 12.dp) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(p.bg2)
                .border(1.dp, p.line, RoundedCornerShape(12.dp))
                .heightIn(min = 52.dp)
                .padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Ico.link, null, Modifier.size(20.dp), tint = p.amber)
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f)) {
                if (url.isEmpty()) Text("https://www.youtube.com/watch?v=…", style = T.body, color = p.faint, maxLines = 1)
                BasicTextField(
                    url, vm::setUrl, Modifier.fillMaxWidth(),
                    textStyle = T.body.copy(color = p.text), singleLine = true, cursorBrush = SolidColor(p.amber),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go, autoCorrectEnabled = false),
                    keyboardActions = KeyboardActions(onGo = { go() }),
                )
            }
            if (url.isNotEmpty()) IconBtn(Ico.close, "Clear") { vm.setUrl(""); vm.info.value = null; vm.error.value = null }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GhostButton("Paste", icon = Ico.clipboard) {
                val u = onPaste()
                if (u != null) { vm.setUrl(u); go() } else vm.toast.value = "No link on the clipboard"
            }
            ToggleChip("Playlist", playlist) { vm.playlist.value = !playlist }
            Spacer(Modifier.weight(1f))
            CtaButton("Analyze", icon = Ico.arrow, loading = analyzing, enabled = url.isNotBlank()) { go() }
        }
    }
}

@Composable
private fun ErrorCard(title: String, msg: String) {
    val p = LocalPal.current
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(p.bad.copy(alpha = 0.08f))
            .border(1.dp, p.bad.copy(alpha = 0.45f), RoundedCornerShape(18.dp)).padding(16.dp),
    ) {
        Text(title, style = T.h3, color = p.bad)
        Spacer(Modifier.height(4.dp))
        Text(msg, style = T.small, color = p.text)
    }
}

@Composable
private fun Thumb(url: String?, modifier: Modifier, duration: Double? = null, radius: Int = 14) {
    val p = LocalPal.current
    Box(modifier.clip(RoundedCornerShape(radius.dp)).background(p.panel2)) {
        if (url != null) AsyncImage(url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Icon(Ico.film, null, Modifier.align(Alignment.Center).size(22.dp), tint = p.faint)
        if (duration != null && duration > 0) {
            Text(
                fmtDur(duration), style = T.mono.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium), color = Color.White,
                modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).clip(RoundedCornerShape(5.dp))
                    .background(Color.Black.copy(alpha = 0.72f)).padding(horizontal = 5.dp, vertical = 1.dp),
            )
        }
    }
}

fun qualityLabel(q: String, kbps: Int = 192) = if (q == "mp3") "MP3 · ${kbps}k" else QUALITIES.firstOrNull { it.first == q }?.second ?: "${q}p"

private fun fmtViews(v: Long?): String? = when {
    v == null -> null
    v >= 1_000_000_000 -> String.format("%.1fB views", v / 1e9)
    v >= 1_000_000 -> String.format("%.1fM views", v / 1e6)
    v >= 1_000 -> String.format("%.1fK views", v / 1e3)
    else -> "$v views"
}

private fun fmtDate(d: String?): String? =
    d?.takeIf { it.length == 8 }?.let { "${it.substring(6)} ${listOf("Jan","Feb","Mar","Apr","May","Jun","Jul","Aug","Sep","Oct","Nov","Dec").getOrNull(it.substring(4, 6).toInt() - 1)} ${it.substring(0, 4)}" }

// ------------------------------------------------------------------ single video
@Composable
private fun VideoResult(i: Info, vm: MainViewModel, onDownload: () -> Unit) {
    val p = LocalPal.current
    val audio by vm.audio.collectAsState()
    val quality by vm.quality.collectAsState()
    val kbps by vm.kbps.collectAsState()
    val avail = QUALITIES.filter { (k, _, _) -> i.maxHeight == null || k.toInt() <= i.maxHeight }.ifEmpty { QUALITIES.takeLast(1) }
    val mp3Size = i.sizes["mp3"]?.let { it * kbps / 192 }
    val size = if (audio) mp3Size else i.sizes[quality]

    Panel {
        Thumb(i.thumbnail, Modifier.fillMaxWidth().aspectRatio(16f / 9f), i.duration)
        Spacer(Modifier.height(14.dp))
        Text(i.title, style = T.h2, color = p.text, maxLines = 3, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(6.dp))
        Text(listOfNotNull(i.uploader.ifBlank { null }, fmtViews(i.views), fmtDate(i.uploadDate)).joinToString("  ·  "),
            style = T.mono, color = p.muted, maxLines = 2)
        Spacer(Modifier.height(16.dp))
        Seg(listOf(false to "Video", true to "Audio · MP3"), audio) { vm.audio.value = it }
        Spacer(Modifier.height(14.dp))

        if (!audio) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), maxItemsInEachRow = 3) {
                avail.forEach { (k, label, codec) ->
                    QualityTile(label, codec, i.sizes[k], k == quality, Modifier.weight(1f)) { vm.quality.value = k }
                }
                repeat((3 - avail.size % 3) % 3) { Spacer(Modifier.weight(1f)) }
            }
        } else {
            Seg(listOf(128 to "128 kbps", 192 to "192 kbps", 320 to "320 kbps"), kbps) { vm.kbps.value = it }
        }
        Spacer(Modifier.height(10.dp))
        Extras(vm)
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            CtaButton("Download", Modifier.weight(1f), icon = Ico.download, big = true, onClick = onDownload)
            Column(horizontalAlignment = Alignment.End) {
                Text(if (audio) "MP3" else qualityLabel(quality), style = T.monoStrong, color = p.text)
                Text(if (size != null) "≈ " + fmtBytes(size) else "size unknown", style = T.mono, color = p.muted)
            }
        }
    }
}

@Composable
private fun QualityTile(label: String, codec: String, size: Long?, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val p = LocalPal.current
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (on) p.amber.copy(alpha = 0.10f) else p.bg2)
            .border(if (on) 1.5.dp else 1.dp, if (on) p.amber else p.line, RoundedCornerShape(12.dp))
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
    ) {
        Text(label, style = T.monoStrong, color = if (on) p.amber else p.text)
        Text(codec, style = T.mono.copy(fontSize = 10.5.sp), color = p.faint)
        Spacer(Modifier.height(4.dp))
        Text(size?.let { "≈ " + fmtBytes(it) } ?: "—", style = T.mono, color = if (on) p.text else p.muted)
    }
}

@Composable
private fun Extras(vm: MainViewModel) {
    val subs by vm.subs.collectAsState()
    val thumb by vm.thumb.collectAsState()
    val langs by vm.langs.collectAsState()
    SwitchRow("Subtitles", subs, sub = if (subs) "SRT · " + langs.joinToString(", ") else null) { vm.subs.value = it }
    SwitchRow("Save thumbnail", thumb) { vm.thumb.value = it }
}

// ------------------------------------------------------------------ playlist
@Composable
private fun PlaylistHead(i: Info, sel: Int, vm: MainViewModel) {
    val p = LocalPal.current
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Thumb(i.thumbnail, Modifier.width(112.dp).aspectRatio(16f / 9f), radius = 10)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Eyebrow("Playlist")
                Text(i.title, style = T.h3, color = p.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull("${i.count} videos", i.uploader.ifBlank { null }).joinToString("  ·  "), style = T.mono, color = p.muted)
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("$sel of ${i.count} selected", style = T.mono, color = p.muted, modifier = Modifier.weight(1f))
            GhostButton("All") { vm.selectAll(true) }
            GhostButton("None") { vm.selectAll(false) }
        }
    }
}

@Composable
private fun EntryRow(e: Entry, on: Boolean, onClick: () -> Unit) {
    val p = LocalPal.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (on) p.panel else p.bg2.copy(alpha = 0.6f))
            .border(1.dp, if (on) p.line2 else p.line, RoundedCornerShape(14.dp))
            .clickable(role = Role.Checkbox, onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(22.dp).clip(RoundedCornerShape(6.dp)).background(if (on) p.amber else Color.Transparent)
                .border(1.5.dp, if (on) p.amber else p.line2, RoundedCornerShape(6.dp)),
            contentAlignment = Alignment.Center,
        ) { if (on) Icon(Ico.check, null, Modifier.size(15.dp), tint = p.amberInk) }
        Spacer(Modifier.width(10.dp))
        Text("%02d".format(e.index), style = T.mono, color = p.faint)
        Spacer(Modifier.width(10.dp))
        Thumb(e.thumbnail, Modifier.width(88.dp).aspectRatio(16f / 9f), e.duration, radius = 8)
        Spacer(Modifier.width(10.dp))
        Text(e.title, style = T.small, color = if (on) p.text else p.muted, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun PlaylistOptions(i: Info, vm: MainViewModel, sel: Int, onDownload: () -> Unit) {
    val p = LocalPal.current
    val audio by vm.audio.collectAsState()
    val quality by vm.quality.collectAsState()
    val kbps by vm.kbps.collectAsState()
    Panel {
        Seg(listOf(false to "Video", true to "Audio · MP3"), audio) { vm.audio.value = it }
        Spacer(Modifier.height(12.dp))
        if (!audio) {
            Text("Best available up to", style = T.small, color = p.muted)
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                QUALITIES.forEach { (k, label, _) -> ToggleChip(label, k == quality) { vm.quality.value = k } }
            }
        } else Seg(listOf(128 to "128 kbps", 192 to "192 kbps", 320 to "320 kbps"), kbps) { vm.kbps.value = it }
        Spacer(Modifier.height(10.dp))
        Extras(vm)
        Spacer(Modifier.height(14.dp))
        CtaButton(
            if (sel == 0) "Select videos to download" else "Download $sel video${if (sel == 1) "" else "s"}",
            Modifier.fillMaxWidth(), enabled = sel > 0, icon = Ico.download, big = true, onClick = onDownload,
        )
    }
}

// ------------------------------------------------------------------ jobs
fun primaryFile(files: List<SavedFile>) = files.firstOrNull { it.mime.startsWith("video") || it.mime.startsWith("audio") } ?: files.firstOrNull()

@Composable
private fun JobCard(j: Job, onOpen: (SavedFile) -> Unit, onShare: (SavedFile) -> Unit) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val active = j.status in setOf(JobStatus.Queued, JobStatus.Running, JobStatus.Processing)
    val main = primaryFile(j.files)
    Panel(pad = 12.dp, modifier = Modifier.animateContentSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(92.dp).aspectRatio(16f / 9f)) {
                Thumb(j.req.thumb, Modifier.fillMaxSize(), radius = 10)
                if (j.req.quality == "mp3") Icon(Ico.music, null, Modifier.align(Alignment.TopStart).padding(5.dp).size(16.dp), tint = Color.White)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(j.req.title, style = T.bodyStrong.copy(fontSize = 14.sp, lineHeight = 18.sp), color = p.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(3.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Pill(qualityLabel(j.req.quality, j.req.audioKbps), p.muted)
                    Text(statusLine(j), style = T.mono, color = when (j.status) {
                        JobStatus.Failed -> p.bad; JobStatus.Done -> p.ok; else -> p.muted
                    }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            when {
                active -> IconBtn(Ico.close, "Cancel") { Downloads.cancel(j.id) }
                else -> IconBtn(Ico.close, "Dismiss", tint = p.faint) { Downloads.dismiss(j.id) }
            }
        }
        if (active) {
            Spacer(Modifier.height(10.dp))
            Bar(if (j.status == JobStatus.Running) j.percent else null)
        }
        if (j.status == JobStatus.Failed && j.error != null) {
            Spacer(Modifier.height(8.dp))
            Text(j.error, style = T.small, color = p.text, maxLines = 4, overflow = TextOverflow.Ellipsis)
        }
        if (j.status == JobStatus.Done && main != null || j.status == JobStatus.Failed) {
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (j.status == JobStatus.Done && main != null) {
                    CtaButton(if (main.mime.startsWith("audio")) "Play" else "Watch", icon = Ico.play) { onOpen(main) }
                    GhostButton("Share", icon = Ico.share) { onShare(main) }
                } else {
                    GhostButton("Try again", icon = Ico.retry) { Downloads.dismiss(j.id); Downloads.enqueue(ctx, j.req) }
                }
            }
        }
    }
}

private fun statusLine(j: Job): String {
    val n = if (j.count > 1) "${j.index}/${j.count} · " else ""
    return when (j.status) {
        JobStatus.Queued -> "Waiting in line"
        JobStatus.Running -> n + listOfNotNull(
            j.percent?.let { "${it.toInt()}%" } ?: "Starting…",
            j.speed?.takeIf { it > 0 }?.let { fmtBytes(it.toLong()) + "/s" },
            j.eta?.takeIf { it > 0 }?.let { fmtDur(it.toDouble()) + " left" },
        ).joinToString(" · ")
        JobStatus.Processing -> n + if (j.req.quality == "mp3") "Converting to MP3…" else "Merging video + audio…"
        JobStatus.Done -> "Saved · " + fmtBytes(j.size) + if (j.files.size > 1) " · ${j.files.size} files" else ""
        JobStatus.Failed -> "Failed"
        JobStatus.Cancelled -> "Cancelled"
    }
}
