package com.example.aste.ui.screens.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.aste.data.db.entity.AchievementEntity
import com.example.aste.data.db.entity.RideSessionEntity
import com.example.aste.ui.theme.AstePalette
import com.example.aste.ui.theme.astePaletteFor
import com.example.aste.utils.AchievementDefinition
import com.example.aste.utils.PersonalRecordEvaluation
import com.example.aste.utils.TripSummaryCardExporter
import com.example.aste.utils.TripSummaryTitleGenerator
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TripSavedScreen(
    session: RideSessionEntity,
    isLightTheme: Boolean,
    personalRecords: PersonalRecordEvaluation,
    unlockedAchievements: List<AchievementEntity>,
    activeStreakDays: Int,
    onSaveMetadata: (title: String?, note: String?, effortLevel: Int?) -> Unit,
    onSharePng: (title: String) -> Unit,
    onShareGpx: () -> Unit,
    onViewAnalytics: () -> Unit,
    onDone: () -> Unit
) {
    val palette = remember(isLightTheme, session.transportMode) {
        astePaletteFor(isLight = isLightTheme, transportMode = session.transportMode)
    }

    val defaultTitle = remember(session.id) {
        session.title?.takeIf { it.isNotBlank() }
            ?: TripSummaryTitleGenerator.generateDefaultTitle(session.transportMode, session.startTimeMillis)
    }
    val headline = remember(session.id) {
        TripSummaryTitleGenerator.generateGreetingHeadline(session.transportMode, session.startTimeMillis)
    }

    var titleText by remember(session.id) { mutableStateOf(defaultTitle) }
    var noteText by remember(session.id) { mutableStateOf(session.note.orEmpty()) }
    var effortLevel by remember(session.id) { mutableStateOf(session.effortLevel) }
    var detailsExpanded by remember { mutableStateOf(false) }
    var showShareDialog by remember { mutableStateOf(false) }
    var visible by remember { mutableStateOf(false) }

    LaunchedEffect(session.id) {
        visible = true
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = tween(durationMillis = 420))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.background)
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = palette.modeAccentSoft,
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = session.transportMode.uppercase(Locale.US),
                        color = palette.modeAccent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
                IconButton(
                    onClick = {
                        onSaveMetadata(
                            titleText.trim().ifBlank { null },
                            noteText.trim().ifBlank { null },
                            effortLevel
                        )
                        onDone()
                    }
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Done",
                        tint = palette.textPrimary
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Calm greeting headline
            Text(
                text = headline,
                color = palette.textPrimary,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 32.sp
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Hero centerpiece: Route preview card + Hero distance
            Surface(
                color = palette.surface,
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, palette.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    RouteSilhouetteCanvas(
                        routeGeoJson = session.routeGeoJson,
                        palette = palette,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp)
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    val heroDistance = if (session.distanceMeters >= 1000.0) {
                        String.format(Locale.US, "%.2f km", session.distanceMeters / 1000.0)
                    } else {
                        String.format(Locale.US, "%.0f m", session.distanceMeters)
                    }
                    Text(
                        text = heroDistance,
                        color = palette.textPrimary,
                        fontSize = 36.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = titleText,
                        color = palette.textSecondary,
                        fontSize = 14.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 6-Stat Grid
            val avgOrPaceLabel = if (session.transportMode == "Walk") "Avg Pace" else "Avg Speed"
            val avgOrPaceValue = if (session.transportMode == "Walk" && session.avgSpeedKmH > 0.0) {
                val pace = 60.0 / session.avgSpeedKmH
                val m = pace.toInt()
                val s = ((pace - m) * 60).toInt().coerceIn(0, 59)
                String.format(Locale.US, "%d:%02d /km", m, s)
            } else {
                String.format(Locale.US, "%.1f km/h", session.avgSpeedKmH)
            }
            val durMins = session.durationSeconds / 60
            val durSecs = session.durationSeconds % 60
            val durText = String.format(Locale.US, "%dm %02ds", durMins, durSecs)

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    StatCell("Duration", durText, palette, Modifier.weight(1f))
                    StatCell(avgOrPaceLabel, avgOrPaceValue, palette, Modifier.weight(1f))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    StatCell("Max Speed", String.format(Locale.US, "%.1f km/h", session.maxSpeedKmH), palette, Modifier.weight(1f))
                    StatCell("Climb", String.format(Locale.US, "%.0f m", session.elevationGainMeters), palette, Modifier.weight(1f))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    StatCell("Distance", String.format(Locale.US, "%.2f km", session.distanceMeters / 1000.0), palette, Modifier.weight(1f))
                    StatCell("Active Streak", "$activeStreakDays day${if (activeStreakDays == 1) "" else "s"}", palette, Modifier.weight(1f))
                }
            }

            // Personal Records section
            if (personalRecords.isFirstInMode || personalRecords.hasAnyRecord) {
                Spacer(modifier = Modifier.height(16.dp))
                Surface(
                    color = palette.prGoldSoft,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, palette.prGold.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = if (personalRecords.isFirstInMode) "First ${session.transportMode} Recorded" else "New Personal Records",
                            color = palette.prGold,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        personalRecords.records.forEach { pr ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(pr.label, color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                val comparison = if (pr.previousBestFormatted != null) {
                                    "${pr.previousBestFormatted} → ${pr.newBestFormatted}"
                                } else {
                                    pr.newBestFormatted
                                }
                                Text(comparison, color = palette.prGold, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            // Newly Unlocked Achievements
            if (unlockedAchievements.isNotEmpty()) {
                Spacer(modifier = Modifier.height(16.dp))
                Surface(
                    color = palette.surface,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Achievements Unlocked",
                            color = palette.modeAccent,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            unlockedAchievements.forEach { ach ->
                                val def = AchievementDefinition.fromId(ach.id)
                                Surface(
                                    color = palette.modeAccentSoft,
                                    shape = RoundedCornerShape(999.dp)
                                ) {
                                    Text(
                                        text = def?.title ?: ach.id,
                                        color = palette.modeAccent,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Inline Collapsible Trip Details Card
            Spacer(modifier = Modifier.height(16.dp))
            Surface(
                color = palette.surface,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, palette.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { detailsExpanded = !detailsExpanded },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Trip Details (Title, Effort, Note)",
                            color = palette.textPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Icon(
                            imageVector = if (detailsExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = null,
                            tint = palette.textSecondary
                        )
                    }

                    if (detailsExpanded) {
                        Spacer(modifier = Modifier.height(12.dp))
                        OutlinedTextField(
                            value = titleText,
                            onValueChange = {
                                titleText = it
                                onSaveMetadata(it.trim().ifBlank { null }, noteText.trim().ifBlank { null }, effortLevel)
                            },
                            label = { Text("Title") },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = palette.textPrimary,
                                unfocusedTextColor = palette.textPrimary,
                                focusedBorderColor = palette.modeAccent,
                                unfocusedBorderColor = palette.border
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )

                        Spacer(modifier = Modifier.height(12.dp))
                        Text("Effort", color = palette.textSecondary, fontSize = 12.sp)
                        Spacer(modifier = Modifier.height(6.dp))
                        val efforts = listOf(1 to "Easy", 2 to "Light", 3 to "Steady", 4 to "Hard", 5 to "Max")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            efforts.forEach { (level, label) ->
                                val selected = effortLevel == level
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        effortLevel = if (selected) null else level
                                        onSaveMetadata(
                                            titleText.trim().ifBlank { null },
                                            noteText.trim().ifBlank { null },
                                            effortLevel
                                        )
                                    },
                                    label = { Text(label, fontSize = 12.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = palette.modeAccentSoft,
                                        selectedLabelColor = palette.modeAccent
                                    )
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedTextField(
                            value = noteText,
                            onValueChange = {
                                noteText = it
                                onSaveMetadata(titleText.trim().ifBlank { null }, it.trim().ifBlank { null }, effortLevel)
                            },
                            label = { Text("Note (optional)") },
                            minLines = 2,
                            maxLines = 4,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = palette.textPrimary,
                                unfocusedTextColor = palette.textPrimary,
                                focusedBorderColor = palette.modeAccent,
                                unfocusedBorderColor = palette.border
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Actions: Primary Share Summary Card + Secondary View Analytics
            Button(
                onClick = { showShareDialog = true },
                colors = ButtonDefaults.buttonColors(containerColor = palette.modeAccent),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Share Summary Card", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedButton(
                onClick = {
                    onSaveMetadata(
                        titleText.trim().ifBlank { null },
                        noteText.trim().ifBlank { null },
                        effortLevel
                    )
                    onViewAnalytics()
                },
                border = BorderStroke(1.dp, palette.border),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text("View Analytics", color = palette.textPrimary, fontWeight = FontWeight.Medium)
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    if (showShareDialog) {
        AlertDialog(
            onDismissRequest = { showShareDialog = false },
            title = { Text("Share Trip") },
            text = { Text("Choose how you'd like to share this trip.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showShareDialog = false
                        onSharePng(titleText.trim().ifBlank { defaultTitle })
                    }
                ) {
                    Text("PNG Summary Card")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showShareDialog = false
                        onShareGpx()
                    }
                ) {
                    Text("GPX File")
                }
            }
        )
    }
}

@Composable
private fun StatCell(
    label: String,
    value: String,
    palette: AstePalette,
    modifier: Modifier = Modifier
) {
    Surface(
        color = palette.surface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, palette.border),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(text = label, color = palette.textSecondary, fontSize = 12.sp)
            Spacer(modifier = Modifier.height(4.dp))
            Text(text = value, color = palette.textPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun RouteSilhouetteCanvas(
    routeGeoJson: String,
    palette: AstePalette,
    modifier: Modifier = Modifier
) {
    val points = remember(routeGeoJson) {
        TripSummaryCardExporter.parseGeoJsonPoints(routeGeoJson)
    }
    Box(
        modifier = modifier
            .background(palette.surfaceElevated, RoundedCornerShape(16.dp))
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        if (points.size < 2) {
            Text("Route preview unavailable", color = palette.textSecondary, fontSize = 12.sp)
        } else {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val minLat = points.minOf { it.first }
                val maxLat = points.maxOf { it.first }
                val minLon = points.minOf { it.second }
                val maxLon = points.maxOf { it.second }
                val latSpan = (maxLat - minLat).coerceAtLeast(1e-5)
                val lonSpan = (maxLon - minLon).coerceAtLeast(1e-5)

                val path = Path()
                var startOffset = Offset.Zero
                var endOffset = Offset.Zero

                points.forEachIndexed { idx, (lat, lon) ->
                    val x = ((lon - minLon) / lonSpan).toFloat() * size.width
                    val y = size.height - ((lat - minLat) / latSpan).toFloat() * size.height
                    if (idx == 0) {
                        path.moveTo(x, y)
                        startOffset = Offset(x, y)
                    } else {
                        path.lineTo(x, y)
                        endOffset = Offset(x, y)
                    }
                }
                drawPath(
                    path = path,
                    color = palette.modeAccent,
                    style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
                drawCircle(color = palette.modeAccent, radius = 5.dp.toPx(), center = startOffset)
                drawCircle(color = palette.textPrimary, radius = 5.dp.toPx(), center = endOffset)
            }
        }
    }
}
