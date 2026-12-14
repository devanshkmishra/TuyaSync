package app.tuyasync.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import app.tuyasync.core.ConnectionState
import app.tuyasync.core.Dp
import app.tuyasync.core.LightProfile

class SettingsActions(
    val back: () -> Unit = {},
    val reconnect: () -> Unit = {},
    val forget: () -> Unit = {},
    val addTile: (() -> Unit)? = null,
)

@Composable
fun SettingsScreen(profile: LightProfile, connection: ConnectionState, dps: Map<String, String>, act: SettingsActions) {
    var confirm by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(Ink.Bg).windowInsetsPadding(WindowInsets.safeDrawing).verticalScroll(rememberScrollState()).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RoundButton(G.Back, act.back, "Back")
            HSpace(12.dp)
            Text("Settings", style = MaterialTheme.typography.titleLarge, color = Ink.Text)
        }
        VSpace(18.dp)
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Ink.Surface).padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(Ink.Raised), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(28.dp, 6.dp).clip(RoundedCornerShape(3.dp)).background(Ink.On))
                }
                HSpace(14.dp)
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(profile.name, style = MaterialTheme.typography.titleMedium, color = Ink.Text)
                        HSpace(8.dp)
                        StatusDot(if (connection is ConnectionState.Connected) Ink.Ok else Ink.Danger)
                    }
                    Text(
                        "${profile.ipAddress.ifBlank { "Auto" }}  ·  v${profile.protocol}  ·  ${profile.deviceId.take(8)}…",
                        style = MaterialTheme.typography.labelMedium, color = Ink.Text2,
                    )
                }
            }
            if (connection is ConnectionState.Failed) {
                VSpace(12.dp)
                Text(connection.reason, style = MaterialTheme.typography.bodyMedium, color = Ink.Danger)
            }
            VSpace(16.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Pill("Reconnect", false, act.reconnect, leading = { Glyph(G.Refresh, Ink.Text2, 16.dp) })
                act.addTile?.let { Pill("Quick tile", false, it, leading = { Glyph(G.Power, Ink.Text2, 16.dp) }) }
                Box(Modifier.weight(1f))
                // Two taps to remove: the first arms the button.
                RoundButton(if (confirm) G.Check else G.Trash, { if (confirm) act.forget() else confirm = true }, "Remove light", size = 40.dp, on = confirm)
            }
        }
        VSpace(18.dp)
        Caption("Data points", Modifier.padding(start = 6.dp, bottom = 8.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Ink.Surface).padding(horizontal = 18.dp, vertical = 10.dp)) {
            if (dps.isEmpty()) Text("—", color = Ink.Text3, modifier = Modifier.padding(vertical = 8.dp))
            dps.toSortedMap(compareBy { it.toIntOrNull() ?: 999 }).forEach { (key, value) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
                    Text(Dp.NAMES[key] ?: "DP $key", style = MaterialTheme.typography.bodyMedium, color = Ink.Text2, modifier = Modifier.weight(1f))
                    Text(value, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace, color = Ink.Text, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}
