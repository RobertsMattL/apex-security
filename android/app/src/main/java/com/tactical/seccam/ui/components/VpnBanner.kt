package com.tactical.seccam.ui.components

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
import com.tactical.seccam.data.Repository
import com.tactical.seccam.data.VpnState
import com.tactical.seccam.ui.theme.Tac

/**
 * Warns that the server is on the VPN but the VPN isn't running, so neither the server nor the
 * cameras can be reached. Shows nothing otherwise.
 */
@Composable
fun VpnBanner(repo: Repository, modifier: Modifier = Modifier) {
    val state by repo.vpn.state.collectAsStateWithLifecycle()
    if (state != VpnState.DOWN) return
    GlassPanel(modifier.fillMaxWidth(), accent = Tac.Red, padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatusPip(Tac.Red, pulse = true)
            Column(Modifier.weight(1f)) {
                Text("VPN NOT RUNNING", style = Tac.Label.copy(color = Tac.Red))
                Text(
                    "The server is on the VPN. Turn the VPN on to reach the server and cameras.",
                    style = Tac.DataSmall.copy(color = Tac.TextDim),
                )
            }
            TacButton("Open VPN", { repo.vpn.openVpnSettings() }, primary = true)
        }
    }
}
