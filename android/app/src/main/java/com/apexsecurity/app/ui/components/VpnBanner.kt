package com.apexsecurity.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.apexsecurity.app.data.Repository
import com.apexsecurity.app.data.VpnState
import com.apexsecurity.app.ui.theme.Apex

/**
 * Warns that the server is on the VPN but the VPN isn't running, so neither the server nor the
 * cameras can be reached. Shows nothing otherwise.
 */
@Composable
fun VpnBanner(repo: Repository, modifier: Modifier = Modifier) {
    val state by repo.vpn.state.collectAsStateWithLifecycle()
    if (state != VpnState.DOWN) return
    GlassPanel(modifier.fillMaxWidth(), accent = Apex.Red, padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatusPip(Apex.Red, pulse = true)
            Column(Modifier.weight(1f)) {
                Text("VPN NOT RUNNING", style = Apex.Label.copy(color = Apex.Red))
                Text(
                    "The server is on the VPN. Turn the VPN on to reach the server and cameras.",
                    style = Apex.DataSmall.copy(color = Apex.TextDim),
                )
            }
            ApexButton("Open VPN", { repo.vpn.openVpnSettings() }, primary = true)
        }
    }
}
