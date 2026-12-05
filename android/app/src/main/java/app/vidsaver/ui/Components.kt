package app.vidsaver.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ------------------------------------------------------------------ icons (24×24 stroke paths, as on desktop)
private fun strokeIcon(name: String, vararg d: String, fill: Boolean = false): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        d.forEach { path ->
            addPath(
                PathParser().parsePathString(path).toNodes(),
                fill = if (fill) SolidColor(Color.Black) else null,
                stroke = if (fill) null else SolidColor(Color.Black),
                strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
            )
        }
    }.build()

object Ico {
    val download = strokeIcon("download", "M12 3v12m0 0-5-5m5 5 5-5M4 17v2a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-2")
    val library = strokeIcon("library", "M5.5 4h13A2.5 2.5 0 0 1 21 6.5v11a2.5 2.5 0 0 1-2.5 2.5h-13A2.5 2.5 0 0 1 3 17.5v-11A2.5 2.5 0 0 1 5.5 4z", "M3 9h18M8 4v5m8-5v5m-6 4 4 2.5-4 2.5z")
    val settings = strokeIcon("settings",
        "M12 8.8a3.2 3.2 0 1 0 0 6.4a3.2 3.2 0 1 0 0-6.4z",
        "M19.4 15a1.7 1.7 0 0 0 .3 1.9l.1.1a2 2 0 1 1-2.8 2.8l-.1-.1a1.7 1.7 0 0 0-1.9-.3 1.7 1.7 0 0 0-1 1.5V21a2 2 0 1 1-4 0v-.1a1.7 1.7 0 0 0-1.1-1.6 1.7 1.7 0 0 0-1.9.3l-.1.1a2 2 0 1 1-2.8-2.8l.1-.1a1.7 1.7 0 0 0 .3-1.9 1.7 1.7 0 0 0-1.5-1H3a2 2 0 1 1 0-4h.1a1.7 1.7 0 0 0 1.6-1.1 1.7 1.7 0 0 0-.3-1.9l-.1-.1a2 2 0 1 1 2.8-2.8l.1.1a1.7 1.7 0 0 0 1.9.3H9a1.7 1.7 0 0 0 1-1.5V3a2 2 0 1 1 4 0v.1a1.7 1.7 0 0 0 1 1.5 1.7 1.7 0 0 0 1.9-.3l.1-.1a2 2 0 1 1 2.8 2.8l-.1.1a1.7 1.7 0 0 0-.3 1.9V9a1.7 1.7 0 0 0 1.5 1H21a2 2 0 1 1 0 4h-.1a1.7 1.7 0 0 0-1.5 1z")
    val link = strokeIcon("link", "M10 14a4.5 4.5 0 0 0 6.4 0l3-3a4.5 4.5 0 0 0-6.4-6.4l-1 1M14 10a4.5 4.5 0 0 0-6.4 0l-3 3a4.5 4.5 0 0 0 6.4 6.4l1-1")
    val arrow = strokeIcon("arrow", "M5 12h14m-6-6 6 6-6 6")
    val close = strokeIcon("close", "M6 6l12 12M18 6 6 18")
    val check = strokeIcon("check", "m5 12.5 4.5 4.5L19 7.5")
    val play = strokeIcon("play", "M8 5.5v13l10.5-6.5z")
    val share = strokeIcon("share", "M12 3v12M7.5 7.5 12 3l4.5 4.5M5 13v5.5A2.5 2.5 0 0 0 7.5 21h9a2.5 2.5 0 0 0 2.5-2.5V13")
    val retry = strokeIcon("retry", "M4 12a8 8 0 0 1 13.7-5.6L20 8.5M20 4v4.5h-4.5M20 12a8 8 0 0 1-13.7 5.6L4 15.5M4 20v-4.5h4.5")
    val search = strokeIcon("search", "M11 4.5a6.5 6.5 0 1 0 0 13a6.5 6.5 0 1 0 0-13z", "m20 20-4.2-4.2")
    val music = strokeIcon("music", "M9 18V5.5l11-2V16", "M6 15.5a3 3 0 1 0 0 6a3 3 0 1 0 0-6z", "M17 13.5a3 3 0 1 0 0 6a3 3 0 1 0 0-6z")
    val film = strokeIcon("film", "M4.5 3h15A1.5 1.5 0 0 1 21 4.5v15a1.5 1.5 0 0 1-1.5 1.5h-15A1.5 1.5 0 0 1 3 19.5v-15A1.5 1.5 0 0 1 4.5 3z", "M7 3v18M17 3v18M3 7.5h4M3 12h18M3 16.5h4M17 7.5h4M17 16.5h4")
    val clipboard = strokeIcon("clipboard", "M9 4h6v3H9z", "M15 5.5h2.5A1.5 1.5 0 0 1 19 7v12.5a1.5 1.5 0 0 1-1.5 1.5h-11A1.5 1.5 0 0 1 5 19.5V7a1.5 1.5 0 0 1 1.5-1.5H9")
    val trash = strokeIcon("trash", "M4 7h16M10 11v6m4-6v6M6 7l1 12.5A1.5 1.5 0 0 0 8.5 21h7a1.5 1.5 0 0 0 1.5-1.5L18 7M9 7V4.5A1.5 1.5 0 0 1 10.5 3h3A1.5 1.5 0 0 1 15 4.5V7")
    val bolt = strokeIcon("bolt", "M13 2 4 14h7l-1 8 9-12h-7z")
}

// ------------------------------------------------------------------ building blocks
@Composable
fun Eyebrow(text: String, modifier: Modifier = Modifier, rec: Boolean = false, color: Color = LocalPal.current.amber) {
    val p = LocalPal.current
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (rec) {
            val a by rememberInfiniteTransition(label = "rec").animateFloat(1f, 0.25f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "a")
            Box(Modifier.size(8.dp).alpha(a).background(p.amber2, CircleShape))
        }
        Text(text.uppercase(), style = T.eyebrow, color = color)
    }
}

@Composable
fun Panel(modifier: Modifier = Modifier, pad: Dp = 16.dp, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPal.current
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(p.panel)
            .border(1.dp, p.line, RoundedCornerShape(18.dp))
            .padding(pad),
        content = content,
    )
}

/** Amber gradient call-to-action, like `.go` on desktop. */
@Composable
fun CtaButton(
    text: String, modifier: Modifier = Modifier, enabled: Boolean = true, loading: Boolean = false,
    icon: ImageVector? = null, big: Boolean = false, onClick: () -> Unit,
) {
    val p = LocalPal.current
    val shape = RoundedCornerShape(if (big) 16.dp else 12.dp)
    Row(
        modifier
            .then(if (enabled) Modifier.shadow(if (big) 14.dp else 8.dp, shape, ambientColor = p.amber2, spotColor = p.amber2) else Modifier)
            .clip(shape)
            .background(if (enabled) p.cta else SolidColor(p.line2))
            .clickable(enabled = enabled && !loading, role = Role.Button, onClick = onClick)
            .heightIn(min = if (big) 54.dp else 44.dp)
            .padding(horizontal = if (big) 20.dp else 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        val ink = if (enabled) p.amberInk else p.muted
        Text(text, style = if (big) T.button.copy(fontSize = 16.sp) else T.button, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        when {
            loading -> CircularProgressIndicator(Modifier.size(16.dp), color = ink, strokeWidth = 2.dp)
            icon != null -> Icon(icon, null, Modifier.size(18.dp), tint = ink)
        }
    }
}


@Composable
fun GhostButton(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, color: Color? = null, onClick: () -> Unit) {
    val p = LocalPal.current
    Row(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, p.line2, RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 40.dp)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(16.dp), tint = color ?: p.text)
        Text(text, style = T.small.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), color = color ?: p.text)
    }
}

@Composable
fun IconBtn(icon: ImageVector, desc: String, tint: Color = LocalPal.current.muted, onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = desc, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, desc, Modifier.size(20.dp), tint = tint) }
}

/** Dashed-when-off, amber-when-on toggle chip (desktop `.chip-toggle`). */
@Composable
fun ToggleChip(text: String, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val p = LocalPal.current
    val c by animateColorAsState(if (on) p.amber else p.muted, label = "chip")
    Box(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (on) p.amber.copy(alpha = 0.10f) else Color.Transparent)
            .border(1.dp, if (on) p.amber else p.line2, RoundedCornerShape(10.dp))
            .clickable(role = Role.Checkbox, onClick = onClick)
            .heightIn(min = 36.dp)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = T.small.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), color = c) }
}

/** Segmented control (desktop `.seg`). */
@Composable
fun <K> Seg(options: List<Pair<K, String>>, value: K, modifier: Modifier = Modifier, onChange: (K) -> Unit) {
    val p = LocalPal.current
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(p.bg2)
            .border(1.dp, p.line, RoundedCornerShape(12.dp))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        options.forEach { (k, label) ->
            val on = k == value
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (on) p.panel2 else Color.Transparent)
                    .then(if (on) Modifier.border(1.dp, p.line2, RoundedCornerShape(9.dp)) else Modifier)
                    .clickable(role = Role.RadioButton) { onChange(k) }
                    .heightIn(min = 38.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = T.small.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
                    color = if (on) p.amber else p.muted, textAlign = TextAlign.Center, maxLines = 1)
            }
        }
    }
}

@Composable
fun SwitchRow(label: String, checked: Boolean, sub: String? = null, onChange: (Boolean) -> Unit) {
    val p = LocalPal.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(role = Role.Switch) { onChange(!checked) }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = T.body, color = p.text)
            if (sub != null) Text(sub, style = T.small, color = p.muted)
        }
        Switch(
            checked, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = p.amberInk, checkedTrackColor = p.amber, checkedBorderColor = p.amber,
                uncheckedThumbColor = p.muted, uncheckedTrackColor = p.bg2, uncheckedBorderColor = p.line2,
            ),
        )
    }
}

/** Thin amber progress bar; indeterminate shimmer when [value] is null. */
@Composable
fun Bar(value: Float?, modifier: Modifier = Modifier, color: Color = LocalPal.current.amber) {
    val p = LocalPal.current
    val t by rememberInfiniteTransition(label = "bar").animateFloat(0f, 1f, infiniteRepeatable(tween(1200, easing = LinearEasing)), label = "t")
    Canvas(modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(p.line)) {
        if (value != null) {
            drawRect(color, size = size.copy(width = size.width * (value / 100f).coerceIn(0f, 1f)))
        } else {
            val w = size.width * 0.3f
            drawRect(color, topLeft = androidx.compose.ui.geometry.Offset(-w + (size.width + w) * t, 0f), size = size.copy(width = w))
        }
    }
}

@Composable
fun Pill(text: String, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier.clip(RoundedCornerShape(6.dp)).background(color.copy(alpha = 0.14f)).padding(horizontal = 7.dp, vertical = 2.dp),
    ) { Text(text, style = T.mono.copy(fontSize = 10.5.sp), color = color) }
}


@Composable
fun SectionHead(title: String, count: String? = null, modifier: Modifier = Modifier, trailing: @Composable RowScope.() -> Unit = {}) {
    val p = LocalPal.current
    Row(modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = T.h2, color = p.text)
        if (count != null) {
            Box(Modifier.width(10.dp))
            Text(count, style = T.mono, color = p.muted)
        }
        Box(Modifier.weight(1f))
        trailing()
    }
}

val NoPad = PaddingValues(0.dp)
