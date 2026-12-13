package com.tactical.seccam.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tactical.seccam.data.Repository
import com.tactical.seccam.data.TvpnState
import com.tactical.seccam.ui.theme.Tac

/**
 * Warns that the server is on the TVPN but the TVPN isn't running, so neither the server nor the
 * cameras can be reached. Shows nothing otherwise.
 */
@Composable
fun TvpnBanner(repo: Repository, modifier: Modifier = Modifier) {
    val state by repo.tvpn.state.collectAsStateWithLifecycle()
    if (state != TvpnState.DOWN) return
    var notInstalled by remember { mutableStateOf(false) }
    GlassPanel(modifier.fillMaxWidth(), accent = Tac.Red, padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatusPip(Tac.Red, pulse = true)
            Column(Modifier.weight(1f)) {
                Text("TVPN NOT RUNNING", style = Tac.Label.copy(color = Tac.Red))
                Text(
                    if (notInstalled) "The TVPN app isn't installed on this phone."
                    else "The server is on the TVPN. Turn TVPN on to reach the server and cameras.",
                    style = Tac.DataSmall.copy(color = Tac.TextDim),
                )
            }
            TacButton("Open TVPN", { notInstalled = !repo.tvpn.openTvpnApp() }, primary = true)
        }
    }
}
