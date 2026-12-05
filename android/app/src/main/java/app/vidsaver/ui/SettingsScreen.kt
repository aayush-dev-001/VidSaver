@file:OptIn(ExperimentalLayoutApi::class)

package app.vidsaver.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.vidsaver.Engine
import app.vidsaver.MainViewModel
import app.vidsaver.QUALITIES
import app.vidsaver.Store
import kotlinx.coroutines.launch

private val LANGS = listOf(
    "en" to "English", "hi" to "Hindi", "bn" to "Bengali", "ta" to "Tamil", "te" to "Telugu", "mr" to "Marathi", "ur" to "Urdu",
    "es" to "Spanish", "fr" to "French", "de" to "German", "pt" to "Portuguese", "ar" to "Arabic", "ru" to "Russian",
    "ja" to "Japanese", "ko" to "Korean", "zh-Hans" to "Chinese",
)


@Composable
fun SettingsScreen(vm: MainViewModel, onOpenUrl: (String) -> Unit) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val s by Store.settings.collectAsState()
    val engine by Engine.state.collectAsState()
    val version by Engine.version.collectAsState()
    var updating by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var licenses by remember { mutableStateOf(false) }
    if (licenses) LicensesDialog(onDismiss = { licenses = false }, onOpenUrl = onOpenUrl)
    val appVersion = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "" }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Eyebrow("Booth controls")
        Text("Settings", style = T.page, color = p.text)
        Spacer(Modifier.height(2.dp))

        Card("Where files go") {
            listOf("Videos" to "Movies/VidSaver", "MP3" to "Music/VidSaver", "Subtitles, thumbnails" to "Download/VidSaver").forEach { (k, v) ->
                Row(Modifier.padding(vertical = 3.dp)) {
                    Text(k, style = T.small, color = p.muted, modifier = Modifier.width(140.dp))
                    Text(v, style = T.mono, color = p.text)
                }
            }
            Text("They also show up in Gallery, Photos and your music player.", style = T.small, color = p.faint, modifier = Modifier.padding(top = 6.dp))
        }

        Card("Default video quality") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                QUALITIES.forEach { (k, label, _) ->
                    ToggleChip(label, s.quality == k) { Store.update { it.copy(quality = k) }; vm.quality.value = k }
                }
            }
        }
        Card("MP3 bitrate") {
            Seg(listOf(128 to "128 kbps", 192 to "192 kbps", 320 to "320 kbps"), s.audioKbps) { k ->
                Store.update { it.copy(audioKbps = k) }; vm.kbps.value = k
            }
        }
        Card("Downloads at once") {
            Seg(listOf(1 to "1", 2 to "2", 3 to "3"), s.concurrent) { k -> Store.update { it.copy(concurrent = k) } }
        }
        Card("Theme") {
            Seg(listOf("system" to "System", "dark" to "Dark", "light" to "Light"), s.theme) { k -> Store.update { it.copy(theme = k) } }
        }
        Card("Extras by default") {
            SwitchRow("Subtitles", s.subtitles) { v -> Store.update { it.copy(subtitles = v) }; vm.subs.value = v }
            SwitchRow("Save thumbnail", s.saveThumb) { v -> Store.update { it.copy(saveThumb = v) }; vm.thumb.value = v }
        }
        Card("Subtitle languages") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LANGS.forEach { (code, name) ->
                    val on = code in s.subLangs
                    ToggleChip(name, on) {
                        val next = if (on) s.subLangs - code else s.subLangs + code
                        if (next.isNotEmpty()) { Store.update { it.copy(subLangs = next) }; vm.langs.value = next }
                    }
                }
            }
        }
        Card("Engine") {
            Text(
                when (engine) {
                    Engine.State.Preparing -> "Starting…"
                    Engine.State.Failed -> "Failed to start: ${Engine.initError ?: "unknown error"}"
                    Engine.State.Ready -> "yt-dlp $version"
                },
                style = T.mono, color = if (engine == Engine.State.Failed) p.bad else p.text,
            )
            Spacer(Modifier.height(4.dp))
            Text("Sites change often. If a link stops working, update the engine.", style = T.small, color = p.muted)
            Spacer(Modifier.height(12.dp))
            CtaButton("Update engine", loading = updating, enabled = engine == Engine.State.Ready && !updating, icon = Ico.bolt) {
                updating = true
                scope.launch {
                    vm.toast.value = try {
                        if (Engine.updateAsync(ctx.applicationContext) == "updated") "Engine updated to ${Engine.version.value}" else "Already on the latest engine"
                    } catch (e: Throwable) {
                        "Update failed: " + (e.message ?: "no connection?").take(80)
                    }
                    updating = false
                }
            }
        }
        Card(null) {
            Text(
                "Download only videos you own, Creative Commons videos, or videos you have permission to save. Respect each site's terms and creators' copyright. DRM-protected content is not supported.",
                style = T.small, color = p.muted,
            )
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                GhostButton("Open-source licenses") { licenses = true }
                Spacer(Modifier.weight(1f))
                Text("VidSaver $appVersion", style = T.mono, color = p.faint)
            }
        }
    }
}

@Composable
private fun Card(title: String?, content: @Composable () -> Unit) {
    val p = LocalPal.current
    Panel {
        if (title != null) {
            Text(title, style = T.h3, color = p.text)
            Spacer(Modifier.height(10.dp))
        }
        content()
    }
}
