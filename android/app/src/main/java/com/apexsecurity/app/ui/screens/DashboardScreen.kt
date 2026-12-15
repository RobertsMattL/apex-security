package com.apexsecurity.app.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.apexsecurity.app.data.Camera
import com.apexsecurity.app.data.DetectionEventItem
import com.apexsecurity.app.data.EventRef
import com.apexsecurity.app.data.Repository
import com.apexsecurity.app.ui.components.CameraSnapshot
import com.apexsecurity.app.ui.components.Chip
import com.apexsecurity.app.ui.components.EmptyState
import com.apexsecurity.app.ui.components.EventImage
import com.apexsecurity.app.ui.components.Fmt
import com.apexsecurity.app.ui.components.FullScreen
import com.apexsecurity.app.ui.components.GlassPanel
import com.apexsecurity.app.ui.components.IconTextButton
import com.apexsecurity.app.ui.components.LinkIndicator
import com.apexsecurity.app.ui.components.SectionHeader
import com.apexsecurity.app.ui.components.StatusPip
import com.apexsecurity.app.ui.components.ApexButton
import com.apexsecurity.app.ui.components.TopBar
import com.apexsecurity.app.ui.components.VpnBanner
import com.apexsecurity.app.ui.components.cornerBrackets
import com.apexsecurity.app.ui.components.streamColor
import com.apexsecurity.app.ui.theme.Apex

@Composable
fun DashboardScreen(
    repo: Repository,
    onCamera: (String) -> Unit,
    onAddCamera: () -> Unit,
    onAlerts: () -> Unit,
    onEvent: (String) -> Unit,
    onSettings: () -> Unit,
) {
    val cameras by repo.cameras.collectAsStateWithLifecycle()
    val alerts by repo.alerts.alerts.collectAsStateWithLifecycle()
    val activity by repo.activity.collectAsStateWithLifecycle()
    val link by repo.link.collectAsStateWithLifecycle()
    val error by repo.lastError.collectAsStateWithLifecycle()
    val unread = remember(alerts) { alerts.count { !it.read } }
    val lastByCamera = remember(activity) { activity.groupBy { it.cameraId }.mapValues { it.value.first() } }

    FullScreen {
        Column(Modifier.fillMaxSize()) {
            TopBar("APEX SECURITY", subtitle = repo.session.serverUrl.removePrefix("http://").removePrefix("https://")) {
                LinkIndicator(link)
                IconTextButton("ALERTS", color = if (unread > 0) Apex.Amber else Apex.Cyan, badge = unread, onClick = onAlerts)
                IconTextButton("SYS", color = Apex.TextDim, onClick = onSettings)
            }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(300.dp),
                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 32.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize().navigationBarsPadding(),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column {
                        VpnBanner(repo, Modifier.padding(top = 10.dp))
                        error?.let { Text("⚠ $it", style = Apex.DataSmall.copy(color = Apex.Amber), modifier = Modifier.padding(top = 10.dp)) }
                        StatsStrip(cameras, unread)
                        SectionHeader("Cameras") { Text("${cameras.size} UNITS", style = Apex.DataSmall) }
                    }
                }
                if (cameras.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        EmptyState("No cameras", "Add an RTSP camera to begin monitoring.") { ApexButton("+ Add camera", onAddCamera, primary = true) }
                    }
                } else {
                    items(cameras, key = { it.id }) { cam -> CameraCard(cam, lastByCamera[cam.id], onClick = { onCamera(cam.id) }) }
                    item { AddCameraCard(onAddCamera) }
                }
                item(span = { GridItemSpan(maxLineSpan) }) { SectionHeader("Recent activity") { Text("LAST ${activity.size}", style = Apex.DataSmall) } }
                if (activity.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) { Text("No detections yet.", style = Apex.Body.copy(color = Apex.TextFaint)) }
                } else {
                    items(activity, key = { "a" + it.id }, span = { GridItemSpan(maxLineSpan) }) { ev -> ActivityRow(ev) { repo.setEventSequence(activity.map { EventRef(it.id) }); onEvent(ev.id) } }
                }
            }
        }
    }
}

@Composable
private fun StatsStrip(cameras: List<Camera>, unread: Int) {
    val online = cameras.count { it.status.online }
    val detecting = cameras.count { it.status.detector == "running" }
    Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Metric("Online", "$online/${cameras.size}", if (online == cameras.size && cameras.isNotEmpty()) Apex.Green else if (online == 0 && cameras.isNotEmpty()) Apex.Red else Apex.Amber, Modifier.weight(1f))
        Metric("Detect", "$detecting", if (detecting > 0) Apex.Cyan else Apex.TextFaint, Modifier.weight(1f))
        Metric("Unread", "$unread", if (unread > 0) Apex.Amber else Apex.TextFaint, Modifier.weight(1f))
    }
}

@Composable
private fun Metric(label: String, value: String, color: Color, modifier: Modifier) {
    GlassPanel(modifier, padding = 11.dp) {
        Text(label.uppercase(), style = Apex.Label)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(value, style = Apex.Metric.copy(color = color))
        }
        Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(2.dp).background(Brush.horizontalGradient(listOf(color.copy(alpha = 0.7f), Color.Transparent))))
    }
}

@Composable
private fun CameraCard(cam: Camera, last: DetectionEventItem?, onClick: () -> Unit) {
    val sc = streamColor(cam.status.stream)
    GlassPanel(Modifier.fillMaxWidth().animateContentSize(), onClick = onClick, padding = 0.dp) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
            CameraSnapshot(cam.id, Modifier.fillMaxSize(), online = cam.status.online)
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color(0x99000000), Color.Transparent, Color.Transparent, Color(0xCC000000)))))
            Box(Modifier.matchParentSize().cornerBrackets(sc.copy(alpha = 0.8f), 12.dp, 1.5.dp, 8.dp))
            Row(Modifier.align(Alignment.TopStart).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                StatusPip(sc, pulse = cam.status.stream != "online", size = 6.dp)
                Text(cam.status.stream.uppercase(), style = Apex.DataSmall.copy(color = sc))
            }
            cam.status.tracks.firstOrNull()?.let {
                Text(it, style = Apex.DataSmall.copy(color = Apex.Text.copy(alpha = 0.7f)), modifier = Modifier.align(Alignment.TopEnd).padding(14.dp))
            }
            Column(Modifier.align(Alignment.BottomStart).padding(12.dp)) {
                Text(cam.name.uppercase(), style = Apex.Title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    last?.let { "LAST ${Fmt.kind(it.kind)} · ${Fmt.ago(it.createdAt)}" } ?: "NO RECENT DETECTIONS",
                    style = Apex.DataSmall.copy(color = if (last != null) Apex.kindColor(last.kind) else Apex.TextDim),
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            cam.listeners.forEach { l -> Chip(Fmt.kind(l.kind), if (l.enabled) Apex.kindColor(l.kind) else Apex.TextFaint, filled = l.enabled) }
            Spacer(Modifier.weight(1f))
            val det = cam.status.detector
            Text(
                "DET ${det.uppercase()}",
                style = Apex.DataSmall.copy(color = when (det) { "running" -> Apex.Cyan; "error" -> Apex.Red; "starting" -> Apex.Amber; else -> Apex.TextFaint }),
            )
            if (!cam.notificationsEnabled) Chip("MUTED", Apex.TextFaint)
        }
    }
}

@Composable
private fun AddCameraCard(onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(3.dp))
            .border(1.dp, Apex.Hairline, RoundedCornerShape(3.dp))
            .cornerBrackets(Apex.Cyan.copy(alpha = 0.5f), 12.dp, 1.5.dp, 8.dp)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("+", style = Apex.Headline.copy(color = Apex.Cyan))
            Text("ADD CAMERA", style = Apex.Label.copy(color = Apex.Cyan))
        }
    }
}

@Composable
fun ActivityRow(ev: DetectionEventItem, onClick: () -> Unit) {
    val c = Apex.kindColor(ev.kind)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(2.dp)).background(Apex.Charcoal.copy(alpha = 0.5f)).border(1.dp, Apex.HairlineDim, RoundedCornerShape(2.dp)).clickable(onClick = onClick).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(3.dp).height(40.dp).background(c))
        Spacer(Modifier.width(10.dp))
        EventImage(ev.id, ev.imageUrl, Modifier.size(width = 72.dp, height = 40.dp).clip(RoundedCornerShape(2.dp)))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("${Fmt.kind(ev.kind)} · ${ev.cameraName.uppercase()}", style = Apex.Data.copy(color = Apex.Text), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${ev.label} ${Fmt.pct(ev.confidence)}${ev.trackId?.let { " · TRK #$it" } ?: ""}", style = Apex.DataSmall)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(Fmt.clock(ev.createdAt), style = Apex.Data.copy(color = Apex.TextDim))
            Text(Fmt.ago(ev.createdAt), style = Apex.DataSmall.copy(color = Apex.TextFaint))
        }
    }
}
