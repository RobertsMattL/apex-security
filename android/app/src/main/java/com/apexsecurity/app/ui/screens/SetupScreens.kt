package com.apexsecurity.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.apexsecurity.app.data.ProbeResult
import com.apexsecurity.app.data.Repository
import com.apexsecurity.app.ui.components.FullScreen
import com.apexsecurity.app.ui.components.GlassPanel
import com.apexsecurity.app.ui.components.KeyValue
import com.apexsecurity.app.ui.components.LinkIndicator
import com.apexsecurity.app.ui.components.SectionHeader
import com.apexsecurity.app.ui.components.Segmented
import com.apexsecurity.app.ui.components.StatusPip
import com.apexsecurity.app.ui.components.ApexButton
import com.apexsecurity.app.ui.components.ApexField
import com.apexsecurity.app.ui.components.ToggleRow
import com.apexsecurity.app.ui.components.TopBar
import com.apexsecurity.app.ui.theme.Apex
import kotlinx.coroutines.launch

/** Add-camera wizard: source → auth → link test → identify → listeners → deploy. */
@Composable
fun CameraSetupScreen(repo: Repository, onBack: () -> Unit, onCreated: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf("rtsp://") }
    var transport by remember { mutableStateOf("automatic") }
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var person by remember { mutableStateOf(true) }
    var animal by remember { mutableStateOf(false) }
    var probe by remember { mutableStateOf<ProbeResult?>(null) }
    var testing by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    // Any change to the source invalidates the previous test.
    LaunchedEffect(url, user, pass, transport) { probe = null }

    val urlOk = url.matches(Regex("^rtsps?://[^/\\s]+.*"))
    val tested = probe?.ok == true
    val step = when {
        !urlOk -> 1
        !tested -> 3
        name.isBlank() -> 4
        else -> 5
    }

    FullScreen {
        Column(Modifier.fillMaxSize()) {
            TopBar("Add camera", subtitle = "DEPLOY NEW SENSOR", onBack = onBack)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().navigationBarsPadding().padding(horizontal = 14.dp)) {
                StepRail(step)

                SectionHeader("01 · Source")
                GlassPanel(Modifier.fillMaxWidth()) {
                    ApexField("RTSP URL", url, { url = it.trim() }, placeholder = "rtsp://192.168.1.50:554/stream1", keyboard = KeyboardType.Uri)
                    Text("Credentials in the URL are moved to secure server storage.", style = Apex.DataSmall.copy(color = Apex.TextFaint))
                    Spacer(Modifier.height(10.dp))
                    Text("TRANSPORT", style = Apex.Label)
                    Spacer(Modifier.height(6.dp))
                    Segmented(listOf("automatic" to "AUTO", "tcp" to "TCP", "udp" to "UDP"), transport) { transport = it }
                }

                SectionHeader("02 · Authentication")
                GlassPanel(Modifier.fillMaxWidth()) {
                    Text("Optional. Stored encrypted on the server, never sent back to devices.", style = Apex.DataSmall.copy(color = Apex.TextFaint))
                    ApexField("Username", user, { user = it })
                    ApexField("Password", pass, { pass = it }, password = true)
                }

                SectionHeader("03 · Link test")
                GlassPanel(Modifier.fillMaxWidth(), accent = when (probe?.ok) { true -> Apex.Green; false -> Apex.Red; null -> null }) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ApexButton(if (testing) "Testing…" else "Run test", {
                            scope.launch {
                                testing = true; error = null
                                probe = runCatching { repo.api.testCamera(url, user, pass, transport) }.getOrElse {
                                    // The request never reached a camera: say it's the Apex server, not the camera, that is unreachable.
                                    val msg = if (it is com.apexsecurity.app.data.ApiException) it.message else "Apex server unreachable (${repo.session.serverUrl}): ${it.message}"
                                    ProbeResult(false, msg, null, 0)
                                }
                                testing = false
                            }
                        }, enabled = urlOk && !testing, primary = !tested)
                        if (testing) StatusPip(Apex.Amber, pulse = true)
                    }
                    probe?.let { p ->
                        Spacer(Modifier.height(10.dp))
                        if (p.ok) {
                            KeyValue("Result", "SIGNAL ACQUIRED", Apex.Green)
                            KeyValue("Video", p.summary ?: "—")
                            KeyValue("Latency", "${p.latencyMs} ms")
                        } else {
                            KeyValue("Result", "NO SIGNAL", Apex.Red)
                            Text(p.error ?: "unknown error", style = Apex.DataSmall.copy(color = Apex.Red))
                        }
                    }
                }

                SectionHeader("04 · Identify")
                GlassPanel(Modifier.fillMaxWidth()) {
                    ApexField("Camera name", name, { name = it.take(64) }, placeholder = "Driveway")
                }

                SectionHeader("05 · Detection listeners")
                GlassPanel(Modifier.fillMaxWidth()) {
                    ToggleRow("Human detection", "Alert when a person is detected", person, { person = it }, accent = Apex.Red)
                    ToggleRow("Animal detection", "Dogs, cats, birds, wildlife", animal, { animal = it }, accent = Apex.Amber)
                    Text("Each event records a 10s clip, then detection resumes. Clip length, thresholds and alerts can be tuned per camera after deployment.", style = Apex.DataSmall.copy(color = Apex.TextFaint))
                }

                AnimatedVisibility(error != null) { Text(error ?: "", style = Apex.DataSmall.copy(color = Apex.Red), modifier = Modifier.padding(top = 10.dp)) }
                Spacer(Modifier.height(16.dp))
                Text(
                    when { probe == null -> "Run the link test first."; probe?.ok == false -> "The test failed. You can still deploy; the server keeps retrying the camera."; name.isBlank() -> "Name the camera to deploy."; else -> "" },
                    style = Apex.DataSmall.copy(color = Apex.TextFaint),
                    modifier = Modifier.padding(bottom = 6.dp),
                )
                ApexButton(
                    when { creating -> "Deploying…"; probe?.ok == false -> "Deploy anyway"; else -> "Deploy camera" },
                    onClick = {
                        scope.launch {
                            creating = true; error = null
                            runCatching {
                                val cam = repo.api.createCamera(name.trim(), url, user, pass, transport)
                                val listeners = cam.listeners.map { l ->
                                    when (l.kind) { "person" -> l.copy(enabled = person); "animal" -> l.copy(enabled = animal); else -> l }
                                }
                                repo.api.updateSettings(cam.id, null, listeners)
                                repo.upsertCamera(repo.api.camera(cam.id))
                                cam.id
                            }.onSuccess(onCreated).onFailure { error = it.message }
                            creating = false
                        }
                    },
                    // A failed test doesn't block: the server keeps retrying the camera after it is added.
                    enabled = probe != null && name.isNotBlank() && !creating,
                    primary = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(40.dp))
            }
        }
    }
}

@Composable
private fun StepRail(step: Int) {
    Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        listOf("SRC", "AUTH", "TEST", "ID", "DET").forEachIndexed { i, label ->
            val n = i + 1
            val c = when { n < step -> Apex.Green; n == step -> Apex.Cyan; else -> Apex.TextFaint }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(8.dp).background(c))
                Text(label, style = Apex.DataSmall.copy(color = c), modifier = Modifier.padding(top = 4.dp))
            }
            if (i < 4) Box(Modifier.weight(1f).padding(horizontal = 6.dp).height(1.dp).background(if (n < step) Apex.Green.copy(alpha = 0.5f) else Apex.Hairline))
        }
    }
}

/** System panel: link status, device identity, sign-out. */
@Composable
fun SystemScreen(repo: Repository, onBack: () -> Unit) {
    val link by repo.link.collectAsStateWithLifecycle()
    val cams by repo.cameras.collectAsStateWithLifecycle()
    FullScreen {
        Column(Modifier.fillMaxSize()) {
            TopBar("System", subtitle = "CONSOLE STATUS", onBack = onBack)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 14.dp)) {
                SectionHeader("Uplink")
                GlassPanel(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) { Text("WEBSOCKET", style = Apex.Label, modifier = Modifier.width(112.dp)); LinkIndicator(link) }
                    KeyValue("Server", repo.session.serverUrl)
                    KeyValue("Operator", repo.session.username)
                    KeyValue("Device", (repo.session.deviceId ?: "—").take(8).uppercase())
                    KeyValue("Cameras", "${cams.size}")
                    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ApexButton("Reconnect", { repo.realtime.nudge() })
                    }
                }
                SectionHeader("Session")
                ApexButton("Sign out", { repo.signOut() }, accent = Apex.Red)
                Spacer(Modifier.height(30.dp))
                Text("Alerts are delivered over a persistent connection kept alive by a foreground service. Each alert is acknowledged on receipt and marked read when opened; the server retries until it hears back.", style = Apex.Body.copy(color = Apex.TextFaint))
                Spacer(Modifier.height(30.dp))
            }
        }
    }
}
