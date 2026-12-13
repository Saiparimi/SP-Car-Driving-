package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.engine.GpsLandmark
import com.example.engine.WorldMath
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.SaffronPrimary
import kotlin.math.hypot

@Composable
fun GpsMapSheet(
    state: DriveUiState,
    onSetRoute: (GpsLandmark) -> Unit,
    onFastTravel: (GpsLandmark) -> Unit,
    onClearRoute: () -> Unit,
    onDismiss: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg.copy(alpha = 0.94f))
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(16.dp)
            .testTag("gps_map_sheet"),
    ) {
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Navigation, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(24.dp))
                    Text(
                        text = stringResource(R.string.gps_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = Color.White,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (state.activeGpsTarget != null) {
                        OutlinedButton(
                            onClick = onClearRoute,
                            border = BorderStroke(1.dp, CyanAccent),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text(stringResource(R.string.gps_clear_route), color = CyanAccent, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("gps_close_button")) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close GPS Map", tint = Color.White)
                    }
                }
            }

            // Full 4km x 4km Interactive Map Overview
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = ObsidianSurface,
                border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.4f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp),
            ) {
                Canvas(modifier = Modifier.fillMaxSize().padding(14.dp)) {
                    val half = WorldMath.WORLD_HALF
                    fun toScreen(wx: Float, wz: Float): Offset = Offset(
                        x = ((wx + half) / (half * 2f)) * size.width,
                        y = ((wz + half) / (half * 2f)) * size.height,
                    )

                    // Arabian Sea tint along southern coast
                    val seaTop = toScreen(-half, 1060f)
                    drawRect(
                        color = Color(0x3300A8E8),
                        topLeft = Offset(0f, seaTop.y),
                        size = androidx.compose.ui.geometry.Size(size.width, size.height - seaTop.y),
                    )

                    // Highway Grid
                    val roads = floatArrayOf(-1500f, -880f, 0f, 880f, 1500f)
                    for (r in roads) {
                        drawLine(Color(0x885A6B88), toScreen(r, -1500f), toScreen(r, 940f), strokeWidth = 4f)
                        drawLine(Color(0x885A6B88), toScreen(-1500f, r), toScreen(1500f, r), strokeWidth = 4f)
                    }

                    // Active GPS route vector
                    val carPt = toScreen(state.telemetry.carX, state.telemetry.carZ)
                    state.activeGpsTarget?.let { target ->
                        drawLine(CyanAccent, carPt, toScreen(target.x, target.z), strokeWidth = 4f)
                    }

                    // Landmark Dots
                    WorldMath.landmarks.forEach { lm ->
                        val p = toScreen(lm.x, lm.z)
                        val isTarget = state.activeGpsTarget?.id == lm.id
                        drawCircle(
                            color = Color(lm.accentHex),
                            radius = if (isTarget) 9f else 6f,
                            center = p,
                        )
                    }

                    // Player Live Pin
                    drawCircle(Color.White, radius = 9f, center = carPt)
                    drawCircle(SaffronPrimary, radius = 6f, center = carPt)
                }
            }

            // Landmarks List with Set Route + Instant Fast Travel
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(WorldMath.landmarks, key = { it.id }) { lm ->
                    val distM = hypot(lm.x - state.telemetry.carX, lm.z - state.telemetry.carZ).toInt()
                    val selected = state.activeGpsTarget?.id == lm.id
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) CyanAccent.copy(alpha = 0.14f) else ObsidianSurface,
                        border = BorderStroke(1.dp, if (selected) CyanAccent else MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("gps_landmark_${lm.id}"),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(Color(lm.accentHex)),
                                )
                                Column {
                                    Text(text = lm.name, style = MaterialTheme.typography.titleMedium, color = Color.White)
                                    Text(
                                        text = "${lm.district} • ${distM} m away",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { onSetRoute(lm) },
                                    border = BorderStroke(1.dp, CyanAccent),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                ) {
                                    Icon(Icons.Rounded.Navigation, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Route", color = CyanAccent, style = MaterialTheme.typography.labelMedium)
                                }
                                Button(
                                    onClick = { onFastTravel(lm) },
                                    colors = ButtonDefaults.buttonColors(containerColor = SaffronPrimary, contentColor = ObsidianBg),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                ) {
                                    Icon(Icons.Rounded.FlashOn, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(2.dp))
                                    Text("Go", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
