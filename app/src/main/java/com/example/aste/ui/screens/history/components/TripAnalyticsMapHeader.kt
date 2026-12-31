package com.example.aste.ui.screens.history.components

import android.content.Context
import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.aste.data.db.entity.RideSessionEntity
import com.example.aste.data.db.entity.TrackPointEntity
import com.example.aste.ui.theme.PlusJakartaSansFontFamily
import com.example.aste.ui.theme.pressScale
import com.example.aste.ui.theme.rememberPressInteractionSource
import com.example.aste.utils.GpxExporter

internal fun shareTripGpx(
    context: Context,
    session: RideSessionEntity,
    trackPoints: List<TrackPointEntity>
) {
    if (trackPoints.isEmpty()) {
        Toast.makeText(context, "No GPS points to export", Toast.LENGTH_SHORT).show()
    } else {
        GpxExporter.shareGpx(context, session, trackPoints).onFailure { err ->
            Toast.makeText(context, "Export failed: ${err.message}", Toast.LENGTH_LONG).show()
        }
    }
}

@Composable
internal fun MapOverlayHeader(
    title: String,
    subtitle: String,
    transportMode: String,
    modeIcon: ImageVector,
    onBack: () -> Unit,
    onShare: () -> Unit,
    menuExpanded: Boolean,
    onMenuExpandedChange: (Boolean) -> Unit,
    onDeleteClick: () -> Unit,
    solidHeaderProgress: Float = 0f,
    useDarkMapOverlay: Boolean = false
) {
    val colors = AnalyticsPalette
    // When map is Dark/Satellite while sheet is collapsed, keep white text over dark scrim;
    // once sheet scrolls up to solid, or on Light map, match the active app theme!
    val lightForeground = !colors.isLight || (useDarkMapOverlay && solidHeaderProgress < 0.55f)
    val fgPrimary by animateColorAsState(
        targetValue = if (lightForeground) Color.White else Color(0xFF0F172A),
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "headerFgPrimary"
    )
    val fgSecondary by animateColorAsState(
        targetValue = if (lightForeground) Color.White.copy(alpha = 0.78f) else Color(0xFF64748B),
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "headerFgSecondary"
    )
    val modeColor = colors.modeAccent(transportMode)
    val scrimColor = if (lightForeground) Color.Black.copy(alpha = 0.60f) else colors.scrimTop

    Box(modifier = Modifier.fillMaxWidth()) {
        // Gradient scrim for readable text over the live map
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            scrimColor,
                            scrimColor.copy(alpha = 0.25f),
                            Color.Transparent
                        )
                    )
                )
        )
        // Smooth solid theme backdrop crossfade when bottom sheet expands
        Box(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer { alpha = solidHeaderProgress.coerceIn(0f, 1f) }
                .background(colors.background)
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = fgPrimary
                )
            }

            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(modeColor.copy(alpha = if (lightForeground) 0.24f else 0.14f))
                    .border(1.2.dp, modeColor.copy(alpha = 0.65f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = modeIcon,
                    contentDescription = transportMode,
                    tint = modeColor,
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontFamily = PlusJakartaSansFontFamily,
                    fontSize = 16.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.2).sp,
                    color = fgPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    fontFamily = PlusJakartaSansFontFamily,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = fgSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(onClick = onShare) {
                Icon(
                    imageVector = Icons.Outlined.IosShare,
                    contentDescription = "Share trip",
                    tint = fgPrimary
                )
            }

            Box {
                IconButton(onClick = { onMenuExpandedChange(true) }) {
                    Icon(
                        imageVector = Icons.Outlined.MoreVert,
                        contentDescription = "More options",
                        tint = fgPrimary
                    )
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { onMenuExpandedChange(false) },
                    containerColor = colors.surface
                ) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                "Delete Trip",
                                fontFamily = PlusJakartaSansFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.red
                            )
                        },
                        leadingIcon = {
                            Icon(Icons.Outlined.Delete, contentDescription = null, tint = colors.red)
                        },
                        onClick = {
                            onMenuExpandedChange(false)
                            onDeleteClick()
                        }
                    )
                }
            }
        }
    }
}

@Composable
internal fun MapSquareActionButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = AnalyticsPalette.textPrimary,
    isActive: Boolean = false,
    activeTint: Color = AnalyticsPalette.green
) {
    val colors = AnalyticsPalette
    val haptics = LocalHapticFeedback.current
    val interactionSource = rememberPressInteractionSource()
    val bg by animateColorAsState(
        targetValue = if (isActive) activeTint.copy(alpha = if (colors.isLight) 0.16f else 0.22f) else colors.floatingSurface,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "mapBtnBg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (isActive) activeTint.copy(alpha = 0.65f) else colors.border,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "mapBtnBorder"
    )
    val iconColor by animateColorAsState(
        targetValue = if (isActive) activeTint else tint,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "mapBtnTint"
    )

    Box(
        modifier = modifier
            .size(40.dp)
            .pressScale(interactionSource)
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(12.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current
            ) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = iconColor,
            modifier = Modifier.size(20.dp)
        )
    }
}

/**
 * Clean themed Share bottom sheet allowing the user to pick Summary Card PNG or GPX export.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TripShareBottomSheet(
    gpxFileName: String,
    isExportingPng: Boolean,
    onDismiss: () -> Unit,
    onShareSummaryCard: () -> Unit,
    onExportGpx: () -> Unit
) {
    val colors = AnalyticsPalette
    val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surface,
        contentColor = colors.textPrimary,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Share Trip",
                fontFamily = PlusJakartaSansFontFamily,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = colors.textPrimary
            )
            Text(
                text = "Privacy note: Route images and GPX files may reveal home, work, or frequent locations.",
                fontFamily = PlusJakartaSansFontFamily,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = colors.textSecondary
            )

            Spacer(modifier = Modifier.height(2.dp))

            ShareOptionCard(
                icon = Icons.Outlined.Image,
                accent = colors.blue,
                title = if (isExportingPng) "Rendering Summary Card…" else "Share Summary Card",
                subtitle = "1080×1350 PNG matching active Light/Dark theme",
                enabled = !isExportingPng,
                onClick = onShareSummaryCard
            )

            ShareOptionCard(
                icon = Icons.Outlined.Route,
                accent = colors.green,
                title = "Export GPX File",
                subtitle = gpxFileName,
                enabled = !isExportingPng,
                onClick = onExportGpx
            )
        }
    }
}

@Composable
private fun ShareOptionCard(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val colors = AnalyticsPalette
    val haptics = LocalHapticFeedback.current
    val interactionSource = rememberPressInteractionSource()
    Surface(
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        enabled = enabled,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceElevated,
        border = BorderStroke(1.dp, colors.border),
        modifier = Modifier
            .fillMaxWidth()
            .pressScale(interactionSource)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontFamily = PlusJakartaSansFontFamily,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary
                )
                Text(
                    text = subtitle,
                    fontFamily = PlusJakartaSansFontFamily,
                    fontSize = 11.5.sp,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
