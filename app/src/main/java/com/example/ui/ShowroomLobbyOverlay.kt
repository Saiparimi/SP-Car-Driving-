package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.engine.TimeOfDay
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.SaffronPrimary
import com.example.vehicle.PaintSwatch
import com.example.vehicle.VehicleCatalog
import com.example.vehicle.VehicleCategory
import com.example.vehicle.VehicleSpec

@Composable
fun ShowroomLobbyOverlay(
    state: DriveUiState,
    onSelectCategory: (VehicleCategory) -> Unit,
    onSelectCar: (VehicleSpec) -> Unit,
    onSelectPaint: (PaintSwatch) -> Unit,
    onSelectTimeOfDay: (TimeOfDay) -> Unit,
    onOrbitDrag: (Float) -> Unit,
    onStartDriving: () -> Unit,
) {
    val filteredCars = remember(state.selectedCategory) {
        if (state.selectedCategory == VehicleCategory.ALL) {
            VehicleCatalog.all
        } else {
            VehicleCatalog.all.filter { it.category == state.selectedCategory }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Subtle dusk showroom hero backdrop strip at very top fading cleanly into live 3D car viewport
        Image(
            painter = painterResource(id = R.drawable.img_showroom_hero_1797146418535),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
                .align(Alignment.TopCenter)
                .alpha(0.32f),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(160.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(ObsidianBg.copy(alpha = 0.85f), ObsidianBg.copy(alpha = 0.35f), Color.Transparent),
                    ),
                ),
        )

        // Interactive 360-degree drag zone over the live 3D rotating Indian car!
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectHorizontalDragGestures { _, dragAmount ->
                        onOrbitDrag(dragAmount * 0.45f)
                    }
                },
        )

        // Top Header Bar: Brand Title + Time-of-Day Start Selector
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text(
                    text = stringResource(R.string.app_name).uppercase(),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = "14 INDIAN CARS • OPEN WORLD",
                    style = MaterialTheme.typography.labelSmall,
                    color = SaffronPrimary,
                )
            }

            // Day / Sunset / Night selector pill
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = ObsidianSurface.copy(alpha = 0.86f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    TimeOfDay.entries.forEach { tod ->
                        val selected = state.timeOfDay == tod
                        val icon = when (tod) {
                            TimeOfDay.DAY -> Icons.Rounded.WbSunny
                            TimeOfDay.SUNSET -> Icons.Rounded.WbTwilight
                            TimeOfDay.NIGHT -> Icons.Rounded.NightsStay
                        }
                        Surface(
                            shape = CircleShape,
                            color = if (selected) SaffronPrimary else Color.Transparent,
                            modifier = Modifier
                                .testTag("time_chip_${tod.name.lowercase()}")
                                .clip(CircleShape)
                                .clickable { onSelectTimeOfDay(tod) },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = tod.label,
                                    tint = if (selected) ObsidianBg else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = tod.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) ObsidianBg else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Bottom Showroom Deck (frosted obsidian gradient over lower third, leaving 3D car crystal clear!)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, ObsidianBg.copy(alpha = 0.88f), ObsidianBg.copy(alpha = 0.97f)),
                    ),
                )
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(top = 24.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Selected Car Spotlight Info + Paint Swatches + DRIVE NOW CTA
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = state.selectedCar.name,
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = CyanAccent.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.45f)),
                        ) {
                            Text(
                                text = state.selectedCar.badge,
                                style = MaterialTheme.typography.labelSmall,
                                color = CyanAccent,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(Icons.Rounded.Speed, contentDescription = null, tint = SaffronPrimary, modifier = Modifier.size(14.dp))
                            Text(
                                text = "${state.selectedCar.topSpeedKmh.toInt()} KM/H • ${state.selectedCar.powerLabel}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(Icons.Rounded.Dashboard, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(14.dp))
                            Text(
                                text = state.selectedCar.dashboardStyle.displayName,
                                style = MaterialTheme.typography.labelSmall,
                                color = CyanAccent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                Spacer(Modifier.width(12.dp))

                Button(
                    onClick = onStartDriving,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SaffronPrimary,
                        contentColor = ObsidianBg,
                    ),
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                    modifier = Modifier
                        .testTag("drive_now_button")
                        .minimumInteractiveComponentSize(),
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.action_drive_now),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }
            }

            // Paint Color Swatches + Category Chips Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    items(VehicleCatalog.paintSwatches) { swatch ->
                        val active = swatch.name == state.selectedPaint.name
                        Box(
                            modifier = Modifier
                                .testTag("paint_${swatch.name}")
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color(swatch.hex))
                                .border(
                                    width = if (active) 2.5.dp else 1.dp,
                                    color = if (active) Color.White else Color.White.copy(alpha = 0.25f),
                                    shape = CircleShape,
                                )
                                .clickable { onSelectPaint(swatch) },
                        )
                    }
                }
            }

            // Category Filter Tabs
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(VehicleCategory.entries) { category ->
                    val active = state.selectedCategory == category
                    val count = if (category == VehicleCategory.ALL) {
                        VehicleCatalog.all.size
                    } else {
                        VehicleCatalog.all.count { it.category == category }
                    }
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = if (active) SaffronPrimary.copy(alpha = 0.22f) else ObsidianSurface.copy(alpha = 0.8f),
                        border = BorderStroke(1.dp, if (active) SaffronPrimary else MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .testTag("cat_${category.name.lowercase()}")
                            .clip(RoundedCornerShape(20.dp))
                            .clickable { onSelectCategory(category) },
                    ) {
                        Text(
                            text = "${category.label} ($count)",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (active) SaffronPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }

            // Horizontal Carousel of All 14 Sculpted Indian Cars
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(filteredCars, key = { it.id }) { car ->
                    val selected = car.id == state.selectedCar.id
                    val defaultSwatch = VehicleCatalog.paintSwatches[car.defaultPaintIndex]
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) ObsidianSurface else ObsidianSurface.copy(alpha = 0.72f),
                        border = BorderStroke(
                            width = if (selected) 2.dp else 1.dp,
                            color = if (selected) SaffronPrimary else MaterialTheme.colorScheme.outline,
                        ),
                        modifier = Modifier
                            .testTag("car_card_${car.id}")
                            .width(164.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onSelectCar(car) },
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(Color(defaultSwatch.hex)),
                                )
                                Text(
                                    text = car.drivetrain,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) CyanAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 10.sp,
                                )
                            }
                            Text(
                                text = car.name,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.DirectionsCar,
                                    contentDescription = null,
                                    tint = if (selected) SaffronPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(13.dp),
                                )
                                Text(
                                    text = "${car.powerLabel} • ${car.topSpeedKmh.toInt()} km/h",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
