package com.example.aste.ui.screens.home

import androidx.activity.compose.BackHandler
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
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.aste.data.db.entity.RideSessionEntity
import com.example.aste.data.db.entity.TrackPointEntity
import com.example.aste.ui.theme.AstePalette
import com.example.aste.ui.theme.astePaletteFor
import com.example.aste.ui.viewmodel.LocationViewModel
import com.example.aste.utils.AchievementDefinition
import com.example.aste.utils.GeoJsonRouteParser
import com.example.aste.utils.SessionQualityValidator
import com.example.aste.utils.TripSummaryTitleGenerator
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun TripSavedScreen(
    uiState: LocationViewModel.TripSavedUiState,
    isLightTheme: Boolean,
    onRetry: (sessionId: Long) -> Unit,
    onSaveMetadata: suspend (sessionId: Long, title: String?, note: String?, effortLevel: Int?) -> Result<RideSessionEntity>,
    onSharePng: (title: String) -> Unit,
    onShareGpx: () -> Unit,
    onViewAnalytics: (sessionId: Long) -> Unit,
    onDone: () -> Unit
) {
    when (uiState) {
        LocationViewModel.TripSavedUiState.Hidden -> Unit
        is LocationViewModel.TripSavedUiState.Loading -> {
            val palette = remember(isLightTheme) { astePaletteFor(isLightTheme, "Walk") }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(palette.background),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = palette.modeAccent)
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("Preparing your trip summary…", color = palette.textSecondary, fontSize = 14.sp)
                }
            }
        }
        is LocationViewModel.TripSavedUiState.Error -> {
            val palette = remember(isLightTheme) { astePaletteFor(isLightTheme, "Walk") }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(palette.background)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    color = palette.surface,
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Could not load trip summary",
                            color = palette.textPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(text = uiState.message, color = palette.textSecondary, fontSize = 13.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedButton(
                                onClick = onDone,
                                border = BorderStroke(1.dp, palette.border)
                            ) {
                                Text("Close", color = palette.textPrimary)
                            }
                            Button(
                                onClick = { onRetry(uiState.sessionId) },
                                colors = ButtonDefaults.buttonColors(containerColor = palette.modeAccent)
                            ) {
                                Text("Retry")
                            }
                        }
                    }
                }
            }
        }
        is LocationViewModel.TripSavedUiState.Ready -> {
            TripSavedReadyContent(
                state = uiState,
                isLightTheme = isLightTheme,
                onSaveMetadata = onSaveMetadata,
                onSharePng = onSharePng,
                onShareGpx = onShareGpx,
                onViewAnalytics = onViewAnalytics,
                onDone = onDone
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TripSavedReadyContent(
    state: LocationViewModel.TripSavedUiState.Ready,
    isLightTheme: Boolean,
    onSaveMetadata: suspend (sessionId: Long, title: String?, note: String?, effortLevel: Int?) -> Result<RideSessionEntity>,
    onSharePng: (title: String) -> Unit,
    onShareGpx: () -> Unit,
    onViewAnalytics: (sessionId: Long) -> Unit,
    onDone: () -> Unit
) {
    val result = state.result
    val session = result.session
    val palette = remember(isLightTheme, session.transportMode) {
        astePaletteFor(isLight = isLightTheme, transportMode = session.transportMode)
    }
    val scope = rememberCoroutineScope()

    val defaultTitle = remember(session.id, session.title) {
        session.title?.takeIf { it.isNotBlank() }
            ?: TripSummaryTitleGenerator.generateDefaultTitle(session.transportMode, session.startTimeMillis)
    }
    val headline = remember(session.id) {
        TripSummaryTitleGenerator.generateGreetingHeadline(session.transportMode, session.startTimeMillis)
    }

    var titleText by rememberSaveable(session.id) { mutableStateOf(defaultTitle) }
    var noteText by rememberSaveable(session.id) { mutableStateOf(session.note.orEmpty()) }
    var effortLevel by rememberSaveable(session.id) { mutableStateOf(session.effortLevel) }
    var isDirty by rememberSaveable(session.id) { mutableStateOf(false) }
    var detailsExpanded by rememberSaveable(session.id) { mutableStateOf(false) }
    var showShareDialog by remember { mutableStateOf(false) }
    var visible by remember { mutableStateOf(false) }

    val isSaving = state.metadataSaveState is LocationViewModel.MetadataSaveState.Saving
    val isExporting = state.exportState is LocationViewModel.ExportState.Exporting
    val isBusy = isSaving || isExporting

    fun persistAndThen(action: () -> Unit) {
        if (isBusy) return
        if (!isDirty) {
            action()
            return
        }
        scope.launch {
            onSaveMetadata(
                session.id,
                titleText,
                noteText,
                effortLevel
            ).onSuccess {
                isDirty = false
                action()
            }
        }
    }

    BackHandler {
        persistAndThen(onDone)
    }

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
                    enabled = !isBusy,
                    onClick = { persistAndThen(onDone) }
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Save and close trip summary",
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

            // Hero centerpiece: Route preview card (with aspect-ratio-preserving silhouette) + Hero distance
            Surface(
                color = palette.surface,
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, palette.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    RouteSilhouetteCanvas(
                        routeGeoJson = session.routeGeoJson,
                        trackPoints = result.trackPoints,
                        palette = palette,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(168.dp)
                            .semantics { contentDescription = "${session.transportMode} route preview" }
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    val heroDistance = if (session.distanceMeters >= 1000.0) {
                        String.format(Locale.US, "%.2f km", session.distanceMeters / 1000.0)
                    } else {
                        String.format(Locale.US, "%.0f m", session.distanceMeters.coerceAtLeast(0.0))
                    }
                    Text(
                        text = heroDistance,
                        color = palette.textPrimary,
                        fontSize = 36.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = titleText.ifBlank { defaultTitle },
                        color = palette.textSecondary,
                        fontSize = 14.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Stats Grid (includes distinct Current vs Longest Streak)
            val avgOrPaceLabel = if (session.transportMode == "Walk") "Avg Pace" else "Avg Speed"
            val avgOrPaceValue = if (session.transportMode == "Walk" && session.avgSpeedKmH > 0.0) {
                val totalSeconds = Math.round(3600.0 / session.avgSpeedKmH).coerceAtLeast(0L)
                String.format(Locale.US, "%d:%02d /km", totalSeconds / 60L, totalSeconds % 60L)
            } else {
                String.format(Locale.US, "%.1f km/h", session.avgSpeedKmH.coerceAtLeast(0.0))
            }
            val durHours = session.durationSeconds / 3600
            val durMins = (session.durationSeconds % 3600) / 60
            val durSecs = session.durationSeconds % 60
            val durText = if (durHours > 0) {
                String.format(Locale.US, "%dh %02dm", durHours, durMins)
            } else {
                String.format(Locale.US, "%dm %02ds", durMins, durSecs)
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCell("Duration", durText, palette, Modifier.weight(1f))
                    StatCell(avgOrPaceLabel, avgOrPaceValue, palette, Modifier.weight(1f))
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCell("Max Speed", String.format(Locale.US, "%.1f km/h", session.maxSpeedKmH.coerceAtLeast(0.0)), palette, Modifier.weight(1f))
                    StatCell("Climb", String.format(Locale.US, "%.0f m", session.elevationGainMeters.coerceAtLeast(0.0)), palette, Modifier.weight(1f))
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCell(
                        "Current Streak",
                        "${result.currentStreakDays} day${if (result.currentStreakDays == 1) "" else "s"}",
                        palette,
                        Modifier.weight(1f)
                    )
                    StatCell(
                        "Longest Streak",
                        "${result.longestStreakDays} day${if (result.longestStreakDays == 1) "" else "s"}",
                        palette,
                        Modifier.weight(1f)
                    )
                }
            }

            // First-in-mode badge (calm milestone, distinct from numeric Personal Records)
            if (result.personalRecords.isFirstInMode) {
                Spacer(modifier = Modifier.height(16.dp))
                Surface(
                    color = palette.modeAccentSoft,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, palette.modeAccent.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "First ${session.transportMode} Logged",
                            color = palette.modeAccent,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Your baseline is set — future ${session.transportMode.lowercase(Locale.US)} trips will track personal records against this.",
                            color = palette.textSecondary,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            // Numeric Personal Records section
            if (result.personalRecords.hasAnyRecord) {
                Spacer(modifier = Modifier.height(16.dp))
                Surface(
                    color = palette.prGoldSoft,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, palette.prGold.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "New Personal Records",
                            color = palette.prGold,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        result.personalRecords.records.forEach { pr ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .semantics {
                                        contentDescription = "${pr.label}: ${pr.previousBestFormatted ?: "none"} to ${pr.newBestFormatted}"
                                    },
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
            if (result.newlyUnlockedAchievements.isNotEmpty()) {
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
                            result.newlyUnlockedAchievements.forEach { ach ->
                                val def = AchievementDefinition.fromId(ach.id)
                                Surface(
                                    color = palette.modeAccentSoft,
                                    shape = RoundedCornerShape(999.dp),
                                    modifier = Modifier.semantics {
                                        contentDescription = "${def?.title ?: ach.id}: ${def?.description.orEmpty()}"
                                    }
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

            // Inline Collapsible Trip Details Card with explicit save/error states & bounded inputs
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
                        Column {
                            Text(
                                text = "Trip Details (Title, Effort, Note)",
                                color = palette.textPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            val statusLabel = when (val s = state.metadataSaveState) {
                                LocationViewModel.MetadataSaveState.Idle -> if (isDirty) "Unsaved changes" else null
                                LocationViewModel.MetadataSaveState.Saving -> "Saving…"
                                LocationViewModel.MetadataSaveState.Saved -> if (isDirty) "Unsaved changes" else "Saved"
                                is LocationViewModel.MetadataSaveState.Error -> s.message
                            }
                            if (statusLabel != null) {
                                val statusColor = if (state.metadataSaveState is LocationViewModel.MetadataSaveState.Error) {
                                    palette.prGold
                                } else {
                                    palette.textSecondary
                                }
                                Text(text = statusLabel, color = statusColor, fontSize = 11.sp)
                            }
                        }
                        Icon(
                            imageVector = if (detailsExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = if (detailsExpanded) "Collapse trip details" else "Expand trip details",
                            tint = palette.textSecondary
                        )
                    }

                    if (detailsExpanded) {
                        Spacer(modifier = Modifier.height(12.dp))
                        OutlinedTextField(
                            value = titleText,
                            onValueChange = {
                                titleText = it.take(SessionQualityValidator.MAX_TITLE_LENGTH)
                                isDirty = true
                            },
                            label = { Text("Title (${titleText.length}/${SessionQualityValidator.MAX_TITLE_LENGTH})") },
                            singleLine = true,
                            enabled = !isSaving,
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
                                    enabled = !isSaving,
                                    onClick = {
                                        effortLevel = if (selected) null else level
                                        isDirty = true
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
                                noteText = it.take(SessionQualityValidator.MAX_NOTE_LENGTH)
                                isDirty = true
                            },
                            label = { Text("Note (${noteText.length}/${SessionQualityValidator.MAX_NOTE_LENGTH})") },
                            minLines = 2,
                            maxLines = 4,
                            enabled = !isSaving,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = palette.textPrimary,
                                unfocusedTextColor = palette.textPrimary,
                                focusedBorderColor = palette.modeAccent,
                                unfocusedBorderColor = palette.border
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )

                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = { persistAndThen {} },
                            enabled = isDirty && !isSaving,
                            colors = ButtonDefaults.buttonColors(containerColor = palette.modeAccent),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (isSaving) "Saving…" else "Save Details")
                        }
                    }
                }
            }

            if (state.exportState is LocationViewModel.ExportState.Error) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = state.exportState.message,
                    color = palette.prGold,
                    fontSize = 12.sp
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Primary Share Action
            Button(
                onClick = { showShareDialog = true },
                enabled = !isBusy,
                colors = ButtonDefaults.buttonColors(containerColor = palette.modeAccent),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                if (isExporting) {
                    CircularProgressIndicator(
                        color = palette.background,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Preparing Share…", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                } else {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Share Summary Card", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedButton(
                onClick = { persistAndThen { onViewAnalytics(session.id) } },
                enabled = !isBusy,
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
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Choose how you'd like to share this trip.")
                    Text(
                        text = "Privacy note: Route previews and GPX files may reveal home, work, or other frequently visited places.",
                        fontSize = 12.sp,
                        color = palette.textSecondary
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !isBusy,
                    onClick = {
                        showShareDialog = false
                        val shareTitle = titleText.trim().ifBlank { defaultTitle }
                        persistAndThen { onSharePng(shareTitle) }
                    }
                ) {
                    Text("PNG Summary Card")
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isBusy,
                    onClick = {
                        showShareDialog = false
                        persistAndThen(onShareGpx)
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
    trackPoints: List<TrackPointEntity>,
    palette: AstePalette,
    modifier: Modifier = Modifier
) {
    val segments = remember(routeGeoJson, trackPoints) {
        GeoJsonRouteParser.resolveRouteSegments(routeGeoJson, trackPoints)
    }
    Box(
        modifier = modifier
            .background(palette.surfaceElevated, RoundedCornerShape(16.dp))
            .padding(14.dp),
        contentAlignment = Alignment.Center
    ) {
        if (segments.isEmpty()) {
            Text("Route preview unavailable", color = palette.textSecondary, fontSize = 12.sp)
        } else {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val projected = GeoJsonRouteParser.projectSegmentsToBox(
                    segments = segments,
                    width = size.width,
                    height = size.height,
                    padding = 8.dp.toPx()
                )
                projected.forEach { seg ->
                    if (seg.size >= 2) {
                        val path = Path()
                        seg.forEachIndexed { idx, pt ->
                            if (idx == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
                        }
                        drawPath(
                            path = path,
                            color = palette.modeAccent,
                            style = Stroke(
                                width = 5.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                        )
                    }
                }
                val startPt = projected.firstOrNull()?.firstOrNull()
                val endPt = projected.lastOrNull()?.lastOrNull()
                startPt?.let {
                    drawCircle(
                        color = palette.modeAccent,
                        radius = 5.dp.toPx(),
                        center = androidx.compose.ui.geometry.Offset(it.x, it.y)
                    )
                }
                endPt?.let {
                    drawCircle(
                        color = palette.textPrimary,
                        radius = 5.dp.toPx(),
                        center = androidx.compose.ui.geometry.Offset(it.x, it.y)
                    )
                }
            }
        }
    }
}
