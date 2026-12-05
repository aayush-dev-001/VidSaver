package app.vidsaver.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

private val NAMES = linkedMapOf(
    "THIRD_PARTY_NOTICES.md" to ("Third-party notices" to "Every bundled component, its license and source"),
    "GPL-3.0.txt" to ("GNU GPL v3" to "Covers the APK as a whole (youtubedl-android, FFmpeg)"),
    "LICENSE" to ("VidSaver" to "MIT License, the app's own code"),
)

/** Offline license viewer: the texts are copied into assets/licenses at build time (see app/build.gradle.kts). */
@Composable
fun LicensesDialog(onDismiss: () -> Unit, onOpenUrl: (String) -> Unit) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val files = remember {
        val all = ctx.assets.list("licenses")?.toList().orEmpty()
        NAMES.keys.filter { it in all } + all.filter { it !in NAMES }.sorted()
    }
    var open by remember { mutableStateOf<String?>(null) }

    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        BackHandler(open != null) { open = null }
        Column(Modifier.fillMaxSize().background(p.bg).statusBarsPadding().navigationBarsPadding().padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Eyebrow("Booth controls")
                    Text(open?.let { title(it) } ?: "Open-source licenses", style = T.h2, color = p.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                IconBtn(Ico.close, "Close", tint = p.text) { if (open != null) open = null else onDismiss() }
            }
            Spacer(Modifier.height(14.dp))
            val f = open
            if (f == null) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "VidSaver's own code is MIT. The app includes youtubedl-android (GPL-3.0), so this APK as a whole is distributed under the GNU GPL v3. The complete source is on GitHub.",
                        style = T.small, color = p.muted,
                    )
                    files.forEach { name ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(p.panel)
                                .border(1.dp, p.line, RoundedCornerShape(14.dp)).clickable(role = Role.Button) { open = name }.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(title(name), style = T.bodyStrong, color = p.text)
                                Text(NAMES[name]?.second ?: "SIL Open Font License 1.1", style = T.small, color = p.muted)
                            }
                            Icon(Ico.arrow, null, Modifier.size(18.dp), tint = p.faint)
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    GhostButton("Source code on GitHub", icon = Ico.link) { onOpenUrl("https://github.com/aayush-dev-001/VidSaver") }
                }
            } else {
                val text = remember(f) { runCatching { ctx.assets.open("licenses/$f").bufferedReader().use { reflow(it.readText()) } }.getOrDefault("") }
                SelectionContainer(Modifier.weight(1f)) {
                    Text(
                        text, style = T.mono.copy(fontSize = 11.5.sp, lineHeight = 16.sp), color = p.text,
                        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)).background(p.panel)
                            .verticalScroll(rememberScrollState()).padding(14.dp),
                    )
                }
            }
        }
    }
}

private fun title(file: String) = NAMES[file]?.first
    ?: file.removePrefix("OFL-").removeSuffix(".txt").replace(Regex("([a-z])([A-Z])"), "$1 $2") + " (font)"

/** License files are hard-wrapped at ~75 columns; join lines inside a paragraph so a phone screen wraps them cleanly. */
private fun reflow(t: String) = t.replace("\r\n", "\n").replace(Regex("""(?<=\S)\n(?=[^\s\n#*>|-])"""), " ")

