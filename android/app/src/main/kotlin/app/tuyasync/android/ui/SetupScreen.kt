package app.tuyasync.android.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import app.tuyasync.core.DiscoveredDevice

data class SetupState(val nearby: List<DiscoveredDevice> = emptyList(), val scanning: Boolean = false, val message: String? = null)

class SetupActions(
    val scanQr: () -> Unit = {},
    val openFile: () -> Unit = {},
    val findNearby: () -> Unit = {},
    val save: (name: String, deviceId: String, localKey: String, ip: String, protocol: String) -> Unit = { _, _, _, _, _ -> },
)

@Composable
fun SetupScreen(state: SetupState, act: SetupActions, startWithKeys: Boolean = false) {
    var keys by remember { mutableStateOf(startWithKeys) }
    Column(
        Modifier.fillMaxSize().background(Ink.Bg).windowInsetsPadding(WindowInsets.safeDrawing).imePadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Batten(listOf(Ink.On), 0f, false, false, Modifier.fillMaxWidth().height(150.dp))
        Text("Add your light", style = MaterialTheme.typography.headlineMedium, color = Ink.Text)
        VSpace(22.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigChoice(G.Qr, "Scan code", act.scanQr, Modifier.weight(1f))
            BigChoice(G.File, "Open file", act.openFile, Modifier.weight(1f))
        }
        VSpace(10.dp)
        BigChoice(G.Keys, "Enter keys", { keys = !keys }, Modifier.fillMaxWidth())
        state.message?.let {
            VSpace(14.dp)
            Text(it, style = MaterialTheme.typography.bodyMedium, color = Ink.Danger)
        }
        AnimatedVisibility(keys) { KeysForm(state, act) }
        VSpace(24.dp)
    }
}

@Composable
private fun KeysForm(state: SetupState, act: SetupActions) {
    var name by remember { mutableStateOf("Desk batten") }
    var deviceId by remember { mutableStateOf("") }
    var localKey by remember { mutableStateOf("") }
    var ip by remember { mutableStateOf("") }
    var protocol by remember { mutableStateOf("3.5") }
    var reveal by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(26.dp)).background(Ink.Surface2)
                .pressable(Role.Button, act.findNearby, enabled = !state.scanning).padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Glyph(G.Wifi, Ink.Text, 20.dp)
            HSpace(10.dp)
            Text(if (state.scanning) "Looking…" else "Find on Wi-Fi", style = MaterialTheme.typography.labelLarge, color = Ink.Text)
        }
        state.nearby.forEach { device ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (device.deviceId == deviceId) Ink.Raised else Ink.Surface)
                    .pressable(Role.Button, { deviceId = device.deviceId; ip = device.ip; protocol = device.version })
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(device.deviceId, style = MaterialTheme.typography.labelLarge, color = Ink.Text)
                    Text("${device.ip}  ·  v${device.version}", style = MaterialTheme.typography.labelMedium, color = Ink.Text2)
                }
                if (device.deviceId == deviceId) Glyph(G.Check, Ink.Ok, 20.dp)
            }
        }
        Field("Name", name, { name = it })
        Field("Device ID", deviceId, { deviceId = it.trim() })
        Field(
            "Local Key", localKey, { localKey = it }, keyboard = KeyboardType.Password,
            hidden = !reveal, trailing = { Box(Modifier.pressable(Role.Button, { reveal = !reveal }).padding(10.dp)) { Glyph(G.Keys, Ink.Text2, 20.dp) } },
            supporting = "${localKey.length}/16",
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.weight(2f)) { Field("Address", ip, { ip = it.trim() }, placeholder = "Auto", keyboard = KeyboardType.Uri) }
            Box(Modifier.weight(1f)) { Field("Protocol", protocol, { protocol = it.trim() }, keyboard = KeyboardType.Decimal) }
        }
        val ready = deviceId.isNotBlank() && localKey.length == 16
        Row(
            Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(28.dp)).background(if (ready) Ink.On else Ink.Surface2)
                .pressable(Role.Button, { act.save(name, deviceId, localKey, ip, protocol) }, enabled = ready),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) { Text("Connect", style = MaterialTheme.typography.titleMedium, color = if (ready) Ink.OnText else Ink.Text3) }
    }
}

@Composable
private fun Field(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    keyboard: KeyboardType = KeyboardType.Text,
    hidden: Boolean = false,
    placeholder: String? = null,
    supporting: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    OutlinedTextField(
        value, onChange,
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        supportingText = supporting?.let { { Text(it) } },
        singleLine = true,
        trailingIcon = trailing,
        visualTransformation = if (hidden) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        shape = RoundedCornerShape(16.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Ink.Text2, unfocusedBorderColor = Ink.Line, focusedLabelColor = Ink.Text2, unfocusedLabelColor = Ink.Text3,
            cursorColor = Ink.On, focusedContainerColor = Ink.Surface, unfocusedContainerColor = Ink.Surface,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}
