package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Highlight
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Traffic
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.engine.CameraMode
import com.example.engine.GpsLandmark
import com.example.engine.TelemetrySnapshot
import com.example.engine.TimeOfDay
import com.example.engine.WorldMath
import com.example.ui.theme.CrimsonBrake
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.SaffronPrimary
import kotlin.math.cos
import kotlin.math.sin

/**
 * Ultra-clean, unobstructed driving HUD:
 * - Zero clumsy district/area banner clutter!
 * - Compact circular radar minimap top-left
 * - Live GPS directional arrow pill ONLY when a GPS route is set
 * - Prominent cyan GPS Arrow Button + crisp speed/gear + single Menu Drawer top-right
 * - Responsive simultaneous multi-touch Steering & Gas/Brake pedals at bottom corners
 */
@Composable
fun DrivingHudOverlay(
    state: DriveUiState,
    onOpenGpsMap: () -> Unit,
    onToggleMenu: () -> Unit,
    onCycleCamera: () -> Unit,
    onToggleHeadlights: () -> Unit,
    onHonkHorn: () -> Unit,
    onSelectTimeOfDay: (TimeOfDay) -> Unit,
    onToggleTraffic: () -> Unit,
    onToggleQuality: () -> Unit,
    onResetToRoad: () -> Unit,
    onReturnToShowroom: () -> Unit,
    onLeftChanged: (Boolean) -> Unit,
    onRightChanged: (Boolean) -> Unit,
    onBrakeChanged: (Boolean) -> Unit,
    onGasChanged: (Boolean) -> Unit,
) {
    Box(modifier = Modifier.fillMaxSize()) {
        // TOP BAR (clean, minimal, strictly within status bar safe insets)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            // Top-Left: Sleek Circular Radar Minimap (tapping also opens GPS Map!)
            CompactRadarMinimap(
                telemetry = state.telemetry,
                gpsTarget = state.activeGpsTarget,
                onClick = onOpenGpsMap,
            )

            // Top-Center: Dynamic GPS Guidance Arrow Pill (ONLY visible when a destination is set!)
            AnimatedVisibility(
                visible = state.activeGpsTarget != null && state.telemetry.gpsBearingDeg != null,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                val target = state.activeGpsTarget
                val bearing = state.telemetry.gpsBearingDeg ?: 0f
                if (target != null) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = ObsidianBg.copy(alpha = 0.78f),
                        border = BorderStroke(1.2.dp, CyanAccent.copy(alpha = 0.75f)),
                        modifier = Modifier
                            .testTag("gps_guidance_banner")
                            .clickable { onOpenGpsMap() },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Navigation,
                                contentDescription = null,
                                tint = CyanAccent,
                                modifier = Modifier
                                    .size(22.dp)
                                    .rotate(bearing),
                            )
                            Column {
                                Text(
                                    text = target.name,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White,
                                )
                                Text(
                                    text = "${state.telemetry.gpsDistanceM} m",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CyanAccent,
                                )
                            }
                        }
                    }
                }
            }

            // Top-Right: Compact Speed/Gear (hidden in Cockpit where 3D dash shows it!) + GPS Arrow Button + Menu
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (state.cameraMode != CameraMode.COCKPIT) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = ObsidianBg.copy(alpha = 0.72f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.testTag("hud_speed_pill"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = state.telemetry.speedKmh.toString(),
                                style = MaterialTheme.typography.headlineSmall,
                                color = Color.White,
                            )
                            Column {
                                Text(
                                    text = "KM/H",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CyanAccent,
                                    fontSize = 9.sp,
                                )
                                Text(
                                    text = "G ${state.telemetry.gear}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SaffronPrimary,
                                    fontSize = 10.sp,
                                )
                            }
                        }
                    }
                }

                // Dedicated Prominent GPS Arrow Button!
                Surface(
                    shape = CircleShape,
                    color = CyanAccent.copy(alpha = 0.20f),
                    border = BorderStroke(1.5.dp, CyanAccent),
                    modifier = Modifier
                        .testTag("gps_arrow_button")
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable { onOpenGpsMap() },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Navigation,
                            contentDescription = stringResource(R.string.cd_gps_arrow),
                            tint = CyanAccent,
                            modifier = Modifier
                                .size(24.dp)
                                .rotate(state.telemetry.gpsBearingDeg ?: 35f),
                        )
                    }
                }

                // Single Compact Quick-Menu Button
                Surface(
                    shape = CircleShape,
                    color = if (state.showQuickMenu) SaffronPrimary else ObsidianBg.copy(alpha = 0.75f),
                    border = BorderStroke(1.dp, if (state.showQuickMenu) SaffronPrimary else MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .testTag("quick_menu_button")
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable { onToggleMenu() },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = stringResource(R.string.cd_menu),
                            tint = if (state.showQuickMenu) ObsidianBg else Color.White,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
        }

        // Slide-down Floating Quick Menu Drawer (Time, Traffic, Quality, Reset, Showroom)
        AnimatedVisibility(
            visible = state.showQuickMenu,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(top = 68.dp, end = 14.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = ObsidianSurface.copy(alpha = 0.94f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .width(232.dp)
                    .testTag("quick_menu_drawer"),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "TIME OF DAY",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        TimeOfDay.entries.forEach { tod ->
                            val active = state.timeOfDay == tod
                            val icon = when (tod) {
                                TimeOfDay.DAY -> Icons.Rounded.WbSunny
                                TimeOfDay.SUNSET -> Icons.Rounded.WbTwilight
                                TimeOfDay.NIGHT -> Icons.Rounded.NightsStay
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (active) SaffronPrimary else ObsidianBg,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onSelectTimeOfDay(tod) },
                            ) {
                                Column(
                                    modifier = Modifier.padding(vertical = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Icon(
                                        icon,
                                        contentDescription = tod.label,
                                        tint = if (active) ObsidianBg else Color.White,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = tod.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (active) ObsidianBg else Color.White,
                                        fontSize = 10.sp,
                                    )
                                }
                            }
                        }
                    }

                    QuickMenuRow(
                        icon = Icons.Rounded.Traffic,
                        label = if (state.trafficEnabled) "Indian Traffic: ON" else "Indian Traffic: OFF",
                        accent = if (state.trafficEnabled) EmeraldOk else Color.Gray,
                        onClick = onToggleTraffic,
                    )
                    QuickMenuRow(
                        icon = Icons.Rounded.Speed,
                        label = "Graphics: ${state.graphicsQuality.label}",
                        accent = CyanAccent,
                        onClick = onToggleQuality,
                    )
                    QuickMenuRow(
                        icon = Icons.Rounded.Refresh,
                        label = stringResource(R.string.action_reset_car),
                        accent = Color.White,
                        onClick = onResetToRoad,
                    )
                    QuickMenuRow(
                        icon = Icons.Rounded.DirectionsCar,
                        label = "Car Showroom (14)",
                        accent = SaffronPrimary,
                        onClick = onReturnToShowroom,
                        tag = "return_showroom_button",
                    )
                }
            }
        }

        // BOTTOM DRIVING CONTROLS (cleanly anchored inside navigation bar insets, road center 100% open!)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .align(Alignment.BottomCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            // Bottom-Left: Multi-touch Left / Right Steering Pads
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                HoldControlButton(
                    icon = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                    contentDesc = stringResource(R.string.cd_steer_left),
                    accent = Color.White,
                    widthDp = 66,
                    heightDp = 62,
                    tag = "steer_left_button",
                    onHoldChanged = onLeftChanged,
                )
                HoldControlButton(
                    icon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDesc = stringResource(R.string.cd_steer_right),
                    accent = Color.White,
                    widthDp = 66,
                    heightDp = 62,
                    tag = "steer_right_button",
                    onHoldChanged = onRightChanged,
                )
            }

            // Bottom-Center: Minimal 3-Action Strip (Camera, Lights, Horn)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MiniActionPill(
                    icon = Icons.Rounded.Videocam,
                    label = state.cameraMode.label,
                    active = state.cameraMode == CameraMode.COCKPIT,
                    tag = "camera_cycle_button",
                    onClick = onCycleCamera,
                )
                MiniActionPill(
                    icon = Icons.Rounded.Highlight,
                    label = if (state.headlightsOn) "Beam" else "Off",
                    active = state.headlightsOn,
                    tag = "headlights_button",
                    onClick = onToggleHeadlights,
                )
                MiniActionPill(
                    icon = Icons.Rounded.Campaign,
                    label = "Horn",
                    active = false,
                    tag = "horn_button",
                    onClick = onHonkHorn,
                )
            }

            // Bottom-Right: Multi-touch Brake/Reverse & Gas Accelerator Pedals
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Bottom) {
                HoldPedalButton(
                    label = "BRAKE",
                    accent = CrimsonBrake,
                    widthDp = 64,
                    heightDp = 68,
                    tag = "brake_pedal",
                    onHoldChanged = onBrakeChanged,
                )
                HoldPedalButton(
                    label = "GAS",
                    accent = EmeraldOk,
                    widthDp = 68,
                    heightDp = 86,
                    tag = "gas_pedal",
                    onHoldChanged = onGasChanged,
                )
            }
        }
    }
}

@Composable
private fun CompactRadarMinimap(
    telemetry: TelemetrySnapshot,
    gpsTarget: GpsLandmark?,
    onClick: () -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = ObsidianBg.copy(alpha = 0.78f),
        border = BorderStroke(1.5.dp, CyanAccent.copy(alpha = 0.55f)),
        modifier = Modifier
            .testTag("radar_minimap")
            .size(84.dp)
            .clip(CircleShape)
            .clickable { onClick() },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            val scale = size.width / 1200f // 1.2 km radar span

            // Road grid relative to player position
            val roadLines = floatArrayOf(-1500f, -880f, 0f, 880f, 1500f)
            for (rx in roadLines) {
                val sx = cx + (rx - telemetry.carX) * scale
                drawLine(Color(0x5596A4BD), Offset(sx, 0f), Offset(sx, size.height), strokeWidth = 3f)
            }
            for (rz in roadLines) {
                val sy = cy + (rz - telemetry.carZ) * scale
                drawLine(Color(0x5596A4BD), Offset(0f, sy), Offset(size.width, sy), strokeWidth = 3f)
            }

            // Active GPS route line & marker
            if (gpsTarget != null) {
                val tx = (cx + (gpsTarget.x - telemetry.carX) * scale).coerceIn(8f, size.width - 8f)
                val ty = (cy + (gpsTarget.z - telemetry.carZ) * scale).coerceIn(8f, size.height - 8f)
                drawLine(CyanAccent, Offset(cx, cy), Offset(tx, ty), strokeWidth = 2.5f)
                drawCircle(CyanAccent, radius = 4.5f, center = Offset(tx, ty))
            }

            // Player heading triangle arrow in center
            val rad = Math.toRadians(telemetry.yawDeg.toDouble()).toFloat()
            val fx = sin(rad)
            val fz = cos(rad)
            val rx = -fz
            val rz = fx
            val arrow = Path().apply {
                moveTo(cx + fx * 10f, cy + fz * 10f)
                lineTo(cx - fx * 7f + rx * 6f, cy - fz * 7f + rz * 6f)
                lineTo(cx - fx * 7f - rx * 6f, cy - fz * 7f - rz * 6f)
                close()
            }
            drawPath(arrow, color = SaffronPrimary)
            drawCircle(Color(0x33FFFFFF), radius = size.width * 0.48f, style = Stroke(1.5f))
        }
    }
}

@Composable
private fun QuickMenuRow(
    icon: ImageVector,
    label: String,
    accent: Color,
    onClick: () -> Unit,
    tag: String? = null,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = ObsidianBg.copy(alpha = 0.72f),
        modifier = Modifier
            .fillMaxWidth()
            .then(if (tag != null) Modifier.testTag(tag) else Modifier)
            .clip(RoundedCornerShape(10.dp))
            .clickable { onClick() },
    ) {
        Row(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
            Text(text = label, style = MaterialTheme.typography.labelMedium, color = Color.White)
        }
    }
}

@Composable
private fun MiniActionPill(
    icon: ImageVector,
    label: String,
    active: Boolean,
    tag: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (active) SaffronPrimary.copy(alpha = 0.25f) else ObsidianBg.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, if (active) SaffronPrimary else MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .testTag(tag)
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(16.dp))
            .clickable { onClick() },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) SaffronPrimary else Color.White,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (active) SaffronPrimary else Color.White,
            )
        }
    }
}

@Composable
private fun HoldControlButton(
    icon: ImageVector,
    contentDesc: String,
    accent: Color,
    widthDp: Int,
    heightDp: Int,
    tag: String,
    onHoldChanged: (Boolean) -> Unit,
) {
    var pressed by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (pressed) SaffronPrimary.copy(alpha = 0.40f) else ObsidianBg.copy(alpha = 0.66f),
        border = BorderStroke(1.5.dp, if (pressed) SaffronPrimary else Color.White.copy(alpha = 0.30f)),
        modifier = Modifier
            .testTag(tag)
            .size(width = widthDp.dp, height = heightDp.dp)
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    pressed = true
                    onHoldChanged(true)
                    waitForUpOrCancellation()
                    pressed = false
                    onHoldChanged(false)
                }
            },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDesc,
                tint = if (pressed) SaffronPrimary else accent,
                modifier = Modifier.size(34.dp),
            )
        }
    }
}

@Composable
private fun HoldPedalButton(
    label: String,
    accent: Color,
    widthDp: Int,
    heightDp: Int,
    tag: String,
    onHoldChanged: (Boolean) -> Unit,
) {
    var pressed by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (pressed) accent.copy(alpha = 0.42f) else ObsidianBg.copy(alpha = 0.70f),
        border = BorderStroke(1.8.dp, if (pressed) accent else accent.copy(alpha = 0.65f)),
        modifier = Modifier
            .testTag(tag)
            .size(width = widthDp.dp, height = heightDp.dp)
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    pressed = true
                    onHoldChanged(true)
                    waitForUpOrCancellation()
                    pressed = false
                    onHoldChanged(false)
                }
            },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                color = if (pressed) Color.White else accent,
            )
        }
    }
}
