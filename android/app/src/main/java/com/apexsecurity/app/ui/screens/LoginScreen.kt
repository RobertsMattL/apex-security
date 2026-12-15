package com.apexsecurity.app.ui.screens

import com.apexsecurity.app.BuildConfig

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.apexsecurity.app.data.Repository
import com.apexsecurity.app.data.VpnMonitor
import com.apexsecurity.app.ui.components.FullScreen
import com.apexsecurity.app.ui.components.GlassPanel
import com.apexsecurity.app.ui.components.StatusPip
import com.apexsecurity.app.ui.components.ApexButton
import com.apexsecurity.app.ui.components.ApexField
import com.apexsecurity.app.ui.components.cornerBrackets
import com.apexsecurity.app.ui.theme.Apex
import kotlinx.coroutines.launch

/** Pair this device with a server. First run on a fresh server creates the admin account. */
@Composable
fun LoginScreen(repo: Repository) {
    val scope = rememberCoroutineScope()
    var server by remember { mutableStateOf(repo.session.serverUrl.ifBlank { BuildConfig.DEFAULT_SERVER_URL }) }
    var user by remember { mutableStateOf(repo.session.username.ifBlank { "admin" }) }
    var pass by remember { mutableStateOf("") }
    var setupRequired by remember { mutableStateOf<Boolean?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    // Start with the reason the app signed itself out (e.g. the server rejected the saved login), if any.
    var error by remember { mutableStateOf(repo.signOutReason.value) }

    fun probe() = scope.launch {
        busy = true; error = null; status = null
        runCatching { repo.api.health(normalize(server)) }
            .onSuccess { setupRequired = it.optBoolean("setupRequired"); status = if (setupRequired == true) "SERVER FOUND · FIRST RUN" else "SERVER FOUND" }
            .onFailure { e ->
                setupRequired = null
                error = if (vpnDown(normalize(server))) "Server unreachable: it's on the VPN, and the VPN isn't running. Turn the VPN on and try again."
                else "Server unreachable: ${e.message}"
            }
        busy = false
    }

    FullScreen {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(48.dp))
            Box(Modifier.size(72.dp).cornerBrackets(Apex.Cyan, 18.dp, 2.dp), contentAlignment = Alignment.Center) {
                StatusPip(Apex.Amber, pulse = true, size = 8.dp)
            }
            Spacer(Modifier.height(18.dp))
            Text("APEX SECURITY", style = Apex.Headline)
            Text("SURVEILLANCE CONSOLE · LINK SETUP", style = Apex.Label)
            Spacer(Modifier.height(32.dp))

            GlassPanel(Modifier.fillMaxWidth().widthIn(max = 460.dp), accent = Apex.Cyan.copy(alpha = 0.6f), padding = 18.dp) {
                Text("// UPLINK", style = Apex.Label.copy(color = Apex.Cyan))
                ApexField("Server address", server, { server = it; setupRequired = null; status = null }, placeholder = BuildConfig.DEFAULT_SERVER_URL.ifBlank { "http://192.168.1.20:8780" }, keyboard = KeyboardType.Uri)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ApexButton("Probe", { probe() }, enabled = !busy)
                    status?.let { Text(it, style = Apex.DataSmall.copy(color = Apex.Green)) }
                }
                Spacer(Modifier.height(10.dp))
                Text(if (setupRequired == true) "// CREATE ADMIN ACCOUNT" else "// OPERATOR", style = Apex.Label.copy(color = if (setupRequired == true) Apex.Amber else Apex.Cyan))
                ApexField("Username", user, { user = it })
                ApexField("Password", pass, { pass = it }, password = true, placeholder = if (setupRequired == true) "min. 8 characters" else "")
                error?.let { Text(it, style = Apex.DataSmall.copy(color = Apex.Red), modifier = Modifier.padding(vertical = 6.dp)) }
                Spacer(Modifier.height(8.dp))
                ApexButton(
                    if (setupRequired == true) "Create & connect" else "Connect",
                    onClick = {
                        scope.launch {
                            busy = true; error = null
                            runCatching { repo.signIn(normalize(server), user.trim(), pass, createAccount = setupRequired == true) }
                                .onFailure { error = it.message ?: "sign-in failed" }
                            busy = false
                        }
                    },
                    enabled = !busy && user.isNotBlank() && pass.isNotBlank() && server.isNotBlank(),
                    primary = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(16.dp))
            Text(
                "Run the server on your LAN and enter its address. Camera credentials stay on the server; this device only receives short-lived stream tokens.",
                style = Apex.Body.copy(color = Apex.TextFaint),
                modifier = Modifier.widthIn(max = 460.dp),
            )
        }
    }
}

private fun normalize(s: String) = s.trim().trimEnd('/').let { if (it.startsWith("http://") || it.startsWith("https://")) it else "http://$it" }

/** The server is on a VPN address and no VPN address is up on this phone. Does DNS: call off the main thread. */
private suspend fun vpnDown(url: String): Boolean = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
    VpnMonitor.hostOnVpn(url) == true && !VpnMonitor.vpnAddressUp()
}
