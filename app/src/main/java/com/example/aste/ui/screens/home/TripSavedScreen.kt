package com.example.aste.ui.screens.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.aste.data.db.entity.RideSessionEntity
import com.example.aste.ui.components.AsteLoadingIndicator
import com.example.aste.ui.screens.home.components.AchievementsMedalCarousel
import com.example.aste.ui.screens.home.components.FirstInModeRosetteCard
import com.example.aste.ui.screens.home.components.PersonalRecordsRosetteCard
import com.example.aste.ui.screens.home.components.TripSavedHeroMap
import com.example.aste.ui.screens.home.components.TripSavedStatsGrid
import java.util.concurrent.TimeUnit
import nl.dionsegijn.konfetti.compose.KonfettiView
import nl.dionsegijn.konfetti.compose.OnParticleSystemUpdateListener
import nl.dionsegijn.konfetti.core.Party
import nl.dionsegijn.konfetti.core.PartySystem
import nl.dionsegijn.konfetti.core.Position
import nl.dionsegijn.konfetti.core.emitter.Emitter
import com.example.aste.ui.screens.home.components.transportModeIcon
import com.example.aste.ui.theme.PlusJakartaSansFontFamily
import com.example.aste.ui.theme.StaggeredSlideReveal
import com.example.aste.ui.theme.astePaletteFor
import com.example.aste.ui.theme.pressScale
import com.example.aste.ui.theme.rememberPressInteractionSource
import com.example.aste.ui.theme.rememberPressMorphShape
import com.example.aste.ui.viewmodel.LocationViewModel
import com.example.aste.utils.SessionQualityValidator
import com.example.aste.utils.TripSummaryTitleGenerator
import com.mapbox.maps.Style
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun TripSavedScreen(
    uiState: LocationViewModel.TripSavedUiState,
    isLightTheme: Boolean,
    mapStyleUri: String = if (isLightTheme) Style.LIGHT else Style.DARK,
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
            // 100% opaque surface from frame 1 so Home never bleeds through while saving
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(palette.background),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    AsteLoadingIndicator(
                        color = palette.modeAccent,
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = if (uiState.sessionId == -1L) "Saving your trip…" else "Preparing your trip summary…",
                        fontFamily = PlusJakartaSansFontFamily,
                        color = palette.textSecondary,
                        fontSize = 14.sp
                    )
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
                            fontFamily = PlusJakartaSansFontFamily,
                            color = palette.textPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = uiState.message,
                            fontFamily = PlusJakartaSansFontFamily,
                            color = palette.textSecondary,
                            fontSize = 13.sp
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedButton(
                                onClick = onDone,
                                border = BorderStroke(1.dp, palette.border)
                            ) {
                                Text("Close", fontFamily = PlusJakartaSansFontFamily, color = palette.textPrimary)
                            }
                            Button(
                                onClick = { onRetry(uiState.sessionId) },
                                colors = ButtonDefaults.buttonColors(containerColor = palette.modeAccent)
                            ) {
                                Text("Retry", fontFamily = PlusJakartaSansFontFamily)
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
                mapStyleUri = mapStyleUri,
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
    mapStyleUri: String,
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
    val headlineEmoji = remember(
        session.id,
        result.personalRecords.hasAnyRecord,
        result.personalRecords.isFirstInMode,
        result.newlyUnlockedAchievements.size
    ) {
        TripSummaryTitleGenerator.generateGreetingEmoji(
            transportMode = session.transportMode,
            startTimeMillis = session.startTimeMillis,
            hasPersonalRecord = result.personalRecords.hasAnyRecord,
            isFirstInMode = result.personalRecords.isFirstInMode,
            newlyUnlockedCount = result.newlyUnlockedAchievements.size
        )
    }

    var titleText by rememberSaveable(session.id) { mutableStateOf(defaultTitle) }
    var noteText by rememberSaveable(session.id) { mutableStateOf(session.note.orEmpty()) }
    var effortLevel by rememberSaveable(session.id) { mutableStateOf(session.effortLevel) }
    var isDirty by rememberSaveable(session.id) { mutableStateOf(false) }
    var detailsExpanded by rememberSaveable(session.id) { mutableStateOf(false) }
    var showShareDialog by remember { mutableStateOf(false) }
    var revealed by remember(session.id) { mutableStateOf(false) }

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

    BackHandler { persistAndThen(onDone) }

    val shouldCelebrate = remember(
        session.id,
        result.personalRecords.hasAnyRecord,
        result.personalRecords.isFirstInMode,
        result.newlyUnlockedAchievements.isNotEmpty()
    ) {
        result.personalRecords.hasAnyRecord ||
            result.personalRecords.isFirstInMode ||
            result.newlyUnlockedAchievements.isNotEmpty()
    }
    var hasCelebrated by rememberSaveable(session.id) { mutableStateOf(false) }
    var showKonfetti by remember(session.id) { mutableStateOf(false) }

    LaunchedEffect(session.id, shouldCelebrate) {
        revealed = true
        if (shouldCelebrate && !hasCelebrated) {
            hasCelebrated = true
            showKonfetti = true
        }
    }

    val celebrationParties = remember {
        listOf(
            Party(
                speed = 8f,
                maxSpeed = 28f,
                damping = 0.9f,
                spread = 110,
                angle = 90,
                colors = listOf(
                    0xFF38BDF8.toInt(), // cyan
                    0xFFFB923C.toInt(), // orange
                    0xFFFACC15.toInt(), // gold
                    0xFFA855F7.toInt()  // purple
                ),
                timeToLive = 1700L,
                emitter = Emitter(duration = 1600, TimeUnit.MILLISECONDS).max(52),
                position = Position.Relative(0.5, 0.0)
            )
        )
    }

    // 100% opaque surface from frame 1 so the Home map, button, and navbar never bleed through
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
    ) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
    ) {
        // Group 1 (0ms): Header pill + close button + headline + map preview
        StaggeredSlideReveal(visible = revealed, delayMillis = 0) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = palette.modeAccentSoft,
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, palette.modeAccent.copy(alpha = 0.42f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = transportModeIcon(session.transportMode),
                                contentDescription = null,
                                tint = palette.modeAccent,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = session.transportMode.uppercase(Locale.US),
                                fontFamily = PlusJakartaSansFontFamily,
                                color = palette.modeAccent,
                                fontSize = 11.sp,
                                lineHeight = 13.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.5.sp
                            )
                        }
                    }

                    Surface(
                        onClick = { persistAndThen(onDone) },
                        enabled = !isBusy,
                        shape = CircleShape,
                        color = palette.closeButtonBg,
                        border = BorderStroke(1.dp, palette.border),
                        modifier = Modifier.size(34.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Save and close trip summary",
                                tint = palette.textPrimary,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                }

                Text(
                    text = "$headline $headlineEmoji",
                    fontFamily = PlusJakartaSansFontFamily,
                    color = palette.textPrimary,
                    fontSize = 25.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.5).sp,
                    lineHeight = 30.sp,
                    modifier = Modifier.padding(horizontal = 20.dp)
                )

                Spacer(modifier = Modifier.height(10.dp))

                TripSavedHeroMap(
                    routeGeoJson = session.routeGeoJson,
                    trackPoints = result.trackPoints,
                    transportMode = session.transportMode,
                    distanceMeters = session.distanceMeters,
                    title = titleText.ifBlank { defaultTitle },
                    mapStyleUri = mapStyleUri,
                    palette = palette
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        // Group 2 (50ms): 2×3 stats grid + PR & achievement milestone cards
        val avgOrPaceLabel = if (session.transportMode == "Walk") "Avg Pace" else "Avg Speed"
        val avgOrPaceValue = when {
            session.transportMode == "Walk" && session.avgSpeedKmH > 0.0 -> {
                val totalSeconds = Math.round(3600.0 / session.avgSpeedKmH).coerceAtLeast(0L)
                String.format(Locale.US, "%d:%02d min/km", totalSeconds / 60L, totalSeconds % 60L)
            }
            session.transportMode == "Walk" -> "--:-- min/km"
            else -> String.format(Locale.US, "%.1f km/h", session.avgSpeedKmH.coerceAtLeast(0.0))
        }
        val durHours = session.durationSeconds / 3600
        val durMins = (session.durationSeconds % 3600) / 60
        val durSecs = session.durationSeconds % 60
        val durText = if (durHours > 0) {
            String.format(Locale.US, "%dh %02dm", durHours, durMins)
        } else {
            String.format(Locale.US, "%dm %02ds", durMins, durSecs)
        }

        StaggeredSlideReveal(visible = revealed, delayMillis = 50) {
            Column(modifier = Modifier.fillMaxWidth()) {
                TripSavedStatsGrid(
                    durationText = durText,
                    avgOrPaceLabel = avgOrPaceLabel,
                    avgOrPaceValue = avgOrPaceValue,
                    maxSpeedText = String.format(Locale.US, "%.1f km/h", session.maxSpeedKmH.coerceAtLeast(0.0)),
                    climbText = String.format(Locale.US, "%.0f m", session.elevationGainMeters.coerceAtLeast(0.0)),
                    currentStreakDays = result.currentStreakDays,
                    longestStreakDays = result.longestStreakDays,
                    palette = palette,
                    modifier = Modifier.padding(horizontal = 20.dp)
                )

                if (result.personalRecords.isFirstInMode) {
                    Spacer(modifier = Modifier.height(16.dp))
                    FirstInModeRosetteCard(
                        transportMode = session.transportMode,
                        palette = palette,
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
                }

                if (result.personalRecords.hasAnyRecord) {
                    Spacer(modifier = Modifier.height(16.dp))
                    PersonalRecordsRosetteCard(
                        records = result.personalRecords.records,
                        palette = palette,
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
                }

                if (result.newlyUnlockedAchievements.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(22.dp))
                    AchievementsMedalCarousel(
                        achievements = result.newlyUnlockedAchievements,
                        palette = palette
                    )
                }
            }
        }

        // Group 3 (100ms): Smooth Trip Details accordion + Share / Analytics CTAs
        StaggeredSlideReveal(visible = revealed, delayMillis = 100) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Spacer(modifier = Modifier.height(20.dp))
                val chevronRotationState = animateFloatAsState(
                    targetValue = if (detailsExpanded) 180f else 0f,
                    animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                    label = "detailsChevronRotation"
                )
                Surface(
                    color = palette.surface,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, palette.hairline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .animateContentSize(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec())
                            .padding(14.dp)
                    ) {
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
                                    fontFamily = PlusJakartaSansFontFamily,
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
                                    Text(
                                        text = statusLabel,
                                        fontFamily = PlusJakartaSansFontFamily,
                                        color = statusColor,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                            Icon(
                                imageVector = Icons.Default.ExpandMore,
                                contentDescription = if (detailsExpanded) "Collapse trip details" else "Expand trip details",
                                tint = palette.textSecondary,
                                modifier = Modifier.graphicsLayer { rotationZ = chevronRotationState.value }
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
                                label = {
                                    Text(
                                        "Title (${titleText.length}/${SessionQualityValidator.MAX_TITLE_LENGTH})",
                                        fontFamily = PlusJakartaSansFontFamily
                                    )
                                },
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
                            Text(
                                text = "Effort",
                                fontFamily = PlusJakartaSansFontFamily,
                                color = palette.textSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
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
                                        label = {
                                            Text(label, fontFamily = PlusJakartaSansFontFamily, fontSize = 12.sp)
                                        },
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
                                label = {
                                    Text(
                                        "Note (${noteText.length}/${SessionQualityValidator.MAX_NOTE_LENGTH})",
                                        fontFamily = PlusJakartaSansFontFamily
                                    )
                                },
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
                                Text(
                                    text = if (isSaving) "Saving…" else "Save Details",
                                    fontFamily = PlusJakartaSansFontFamily,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                if (state.exportState is LocationViewModel.ExportState.Error) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = state.exportState.message,
                        fontFamily = PlusJakartaSansFontFamily,
                        color = palette.prGold,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))

                // Primary Share Action with tactile press scale + shape morph
                val shareInteraction = rememberPressInteractionSource()
                val shareShape = rememberPressMorphShape(
                    interactionSource = shareInteraction,
                    restCornerRadius = 18.dp,
                    pressedCornerRadius = 10.dp
                )
                Button(
                    onClick = { showShareDialog = true },
                    enabled = !isBusy,
                    interactionSource = shareInteraction,
                    colors = ButtonDefaults.buttonColors(containerColor = palette.modeAccent),
                    shape = shareShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .height(52.dp)
                        .pressScale(shareInteraction)
                ) {
                    if (isExporting) {
                        AsteLoadingIndicator(
                            color = palette.background,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Preparing Share…",
                            fontFamily = PlusJakartaSansFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp
                        )
                    } else {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Share Summary Card",
                            fontFamily = PlusJakartaSansFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                val analyticsInteraction = rememberPressInteractionSource()
                OutlinedButton(
                    onClick = { persistAndThen { onViewAnalytics(session.id) } },
                    enabled = !isBusy,
                    interactionSource = analyticsInteraction,
                    border = BorderStroke(1.dp, palette.border),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .height(48.dp)
                        .pressScale(analyticsInteraction)
                ) {
                    Text(
                        text = "View Analytics",
                        fontFamily = PlusJakartaSansFontFamily,
                        color = palette.textPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    if (showKonfetti) {
        KonfettiView(
            modifier = Modifier.fillMaxSize(),
            parties = celebrationParties,
            updateListener = object : OnParticleSystemUpdateListener {
                override fun onParticleSystemEnded(system: PartySystem, activeSystems: Int) {
                    if (activeSystems == 0) {
                        showKonfetti = false
                    }
                }
            }
        )
    }
    }

    if (showShareDialog) {
        AlertDialog(
            onDismissRequest = { showShareDialog = false },
            title = { Text("Share Trip", fontFamily = PlusJakartaSansFontFamily, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Choose how you'd like to share this trip.",
                        fontFamily = PlusJakartaSansFontFamily
                    )
                    Text(
                        text = "Privacy note: Route previews and GPX files may reveal home, work, or other frequently visited places.",
                        fontFamily = PlusJakartaSansFontFamily,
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
                    Text("PNG Summary Card", fontFamily = PlusJakartaSansFontFamily, fontWeight = FontWeight.SemiBold)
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
                    Text("GPX File", fontFamily = PlusJakartaSansFontFamily, fontWeight = FontWeight.Medium)
                }
            }
        )
    }
}
