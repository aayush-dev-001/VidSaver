package app.vidsaver.ui

import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.vidsaver.Downloads
import app.vidsaver.JobStatus
import app.vidsaver.MainViewModel
import app.vidsaver.SavedFile
import app.vidsaver.Store
import kotlinx.coroutines.delay

@Composable
fun VidSaverRoot(
    vm: MainViewModel,
    onPaste: () -> String?,
    onOpen: (SavedFile) -> Unit,
    onShare: (SavedFile) -> Unit,
    onBeforeDownload: () -> Unit,
    onOpenUrl: (String) -> Unit,
) {
    val settings by Store.settings.collectAsState()
    VidSaverTheme(settings.theme) {
        val p = LocalPal.current
        val activity = LocalActivity.current as? ComponentActivity
        LaunchedEffect(p.dark) {
            val t = android.graphics.Color.TRANSPARENT
            activity?.enableEdgeToEdge(
                statusBarStyle = if (p.dark) SystemBarStyle.dark(t) else SystemBarStyle.light(t, t),
                navigationBarStyle = if (p.dark) SystemBarStyle.dark(t) else SystemBarStyle.light(t, t),
            )
        }
        val tab by vm.tab.collectAsState()
        BackHandler(enabled = tab != 0) { vm.tab.value = 0 }

        Box(Modifier.fillMaxSize().background(p.bg)) {
            Beam()
            Column(Modifier.fillMaxSize()) {
                AnimatedContent(
                    tab, Modifier.weight(1f),
                    transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(120)) }, label = "tab",
                ) { t ->
                    when (t) {
                        0 -> GrabScreen(vm, onPaste, onOpen, onShare, onBeforeDownload)
                        1 -> LibraryScreen(vm, onOpen, onShare)
                        else -> SettingsScreen(vm, onOpenUrl)
                    }
                }
                BottomBar(tab) { vm.tab.value = it }
            }
            Toast(vm)
        }
    }
}

/** Projector-light glow in the corner, like `.beam` on desktop. */
@Composable
private fun Beam() {
    val p = LocalPal.current
    Canvas(Modifier.fillMaxSize()) {
        drawRect(
            Brush.radialGradient(
                listOf(p.amber.copy(alpha = if (p.dark) 0.13f else 0.16f), Color.Transparent),
                center = Offset(size.width * 0.95f, -size.width * 0.05f), radius = size.width * 1.05f,
            ),
        )
    }
}

@Composable
private fun BottomBar(tab: Int, onTab: (Int) -> Unit) {
    val p = LocalPal.current
    val jobs by Downloads.jobs.collectAsState()
    val active = jobs.count { it.status in setOf(JobStatus.Queued, JobStatus.Running, JobStatus.Processing) }
    Column(Modifier.fillMaxWidth().background(p.bg2)) {
        Sprockets()
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            NavItem(Ico.download, "Grab", tab == 0, badge = active) { onTab(0) }
            NavItem(Ico.library, "Library", tab == 1) { onTab(1) }
            NavItem(Ico.settings, "Settings", tab == 2) { onTab(2) }
        }
    }
}

/** A strip of film sprocket holes along the top edge of the nav bar. */
@Composable
private fun Sprockets() {
    val p = LocalPal.current
    Canvas(Modifier.fillMaxWidth().height(10.dp).background(p.panel)) {
        val w = 7.dp.toPx(); val h = 4.dp.toPx(); val gap = 9.dp.toPx()
        var x = gap / 2
        while (x < size.width) {
            drawRoundRect(p.bg, Offset(x, (size.height - h) / 2), Size(w, h), CornerRadius(1.5.dp.toPx()))
            x += w + gap
        }
    }
}

@Composable
private fun NavItem(icon: ImageVector, label: String, on: Boolean, badge: Int = 0, onClick: () -> Unit) {
    val p = LocalPal.current
    Column(
        Modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box {
            Box(
                Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (on) p.amber.copy(alpha = 0.14f) else Color.Transparent)
                    .padding(horizontal = 18.dp, vertical = 5.dp),
            ) { Icon(icon, label, Modifier.size(22.dp), tint = if (on) p.amber else p.muted) }
            if (badge > 0) {
                Box(
                    Modifier.align(Alignment.TopEnd).offset(x = 2.dp, y = (-2).dp).size(18.dp).clip(CircleShape).background(p.amber2),
                    contentAlignment = Alignment.Center,
                ) { Text("$badge", style = T.mono.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold), color = p.amberInk) }
            }
        }
        Text(label, style = T.small.copy(fontSize = 12.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium),
            color = if (on) p.text else p.muted, modifier = Modifier.padding(top = 3.dp))
    }
}

@Composable
private fun Toast(vm: MainViewModel) {
    val p = LocalPal.current
    val msg by vm.toast.collectAsState()
    var last by remember { mutableStateOf("") }
    if (msg != null) last = msg!!
    LaunchedEffect(msg) { if (msg != null) { delay(2600); vm.toast.value = null } }
    Box(Modifier.fillMaxSize().navigationBarsPadding().padding(bottom = 92.dp), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(msg != null, enter = fadeIn() + slideInVertically { it / 2 }, exit = fadeOut() + slideOutVertically { it / 2 }) {
            Text(
                last, style = T.bodyStrong, color = p.text,
                modifier = Modifier
                    .shadow(16.dp, RoundedCornerShape(14.dp))
                    .clip(RoundedCornerShape(14.dp))
                    .background(p.panel2)
                    .padding(horizontal = 18.dp, vertical = 12.dp),
            )
        }
    }
}
