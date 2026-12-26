package com.example.aste.ui.screens.home.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.aste.ui.components.FloatingChromePalette
import com.example.aste.ui.components.FloatingGlassMenu
import com.example.aste.ui.screens.home.HomeAccentGreen
import com.example.aste.ui.screens.home.MapLayerOption
import com.example.aste.ui.screens.home.availableMapLayers
import com.mapbox.maps.Style
import dev.chrisbanes.haze.HazeState

@Composable
internal fun MapLayersFloatingMenu(
    visible: Boolean,
    currentMapStyle: String,
    isLandscapeCompact: Boolean,
    hazeState: HazeState?,
    palette: FloatingChromePalette,
    onSelectLayer: (MapLayerOption) -> Unit,
    onDismiss: () -> Unit
) {
    FloatingGlassMenu(
        visible = visible,
        onDismiss = onDismiss,
        hazeState = hazeState,
        palette = palette,
        topOffset = if (isLandscapeCompact) 54.dp else 58.dp,
        endOffset = 60.dp,
        width = 232.dp
    ) {
        Text(
            text = "MAP LAYERS",
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.9.sp,
            color = palette.contentSecondary,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
        )

        availableMapLayers.forEach { layer ->
            MapLayerMenuRow(
                layer = layer,
                isSelected = currentMapStyle == layer.styleUri,
                palette = palette,
                onClick = { onSelectLayer(layer) }
            )
        }
    }
}

@Composable
private fun MapLayerMenuRow(
    layer: MapLayerOption,
    isSelected: Boolean,
    palette: FloatingChromePalette,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (isSelected) {
                    if (palette.isLight) Color.Black.copy(alpha = 0.06f) else Color.White.copy(alpha = 0.10f)
                } else {
                    Color.Transparent
                }
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(8.dp))
                .border(
                    width = if (isSelected) 1.5.dp else 0.75.dp,
                    color = if (isSelected) HomeAccentGreen else palette.border,
                    shape = RoundedCornerShape(8.dp)
                )
        ) {
            MapLayerThumbnail(
                styleUri = layer.styleUri,
                modifier = Modifier.fillMaxSize()
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = layer.title,
                fontSize = 13.5.sp,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                color = palette.contentPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = layer.description,
                fontSize = 10.sp,
                lineHeight = 12.sp,
                color = palette.contentSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (isSelected) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = "Selected",
                tint = HomeAccentGreen,
                modifier = Modifier.size(17.dp)
            )
        }
    }
}

@Composable
private fun MapLayerThumbnail(
    styleUri: String,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height

        when (styleUri) {
            Style.DARK -> {
                drawRect(Color(0xFF141821))
                drawRoundRect(
                    color = Color(0xFF1D283A),
                    topLeft = Offset(w * 0.62f, h * 0.56f),
                    size = Size(w * 0.45f, h * 0.52f),
                    cornerRadius = CornerRadius(14f, 14f)
                )
                drawLine(Color(0xFF2B3445), Offset(0f, h * 0.72f), Offset(w, h * 0.25f), strokeWidth = 5f, cap = StrokeCap.Round)
                drawLine(Color(0xFF232B3A), Offset(w * 0.22f, 0f), Offset(w * 0.62f, h), strokeWidth = 4f, cap = StrokeCap.Round)
                drawLine(Color(0xFF1E2532), Offset(0f, h * 0.30f), Offset(w, h * 0.42f), strokeWidth = 2.5f)
            }
            Style.SATELLITE_STREETS -> {
                drawRect(Color(0xFF1D3124))
                drawRoundRect(
                    color = Color(0xFF2B4330),
                    topLeft = Offset(w * 0.06f, h * 0.08f),
                    size = Size(w * 0.42f, h * 0.46f),
                    cornerRadius = CornerRadius(12f, 12f)
                )
                drawRoundRect(
                    color = Color(0xFF3A4935),
                    topLeft = Offset(w * 0.52f, h * 0.12f),
                    size = Size(w * 0.42f, h * 0.34f),
                    cornerRadius = CornerRadius(10f, 10f)
                )
                drawRoundRect(
                    color = Color(0xFF163547),
                    topLeft = Offset(w * 0.55f, h * 0.58f),
                    size = Size(w * 0.52f, h * 0.50f),
                    cornerRadius = CornerRadius(18f, 18f)
                )
                drawLine(Color.White.copy(alpha = 0.55f), Offset(0f, h * 0.75f), Offset(w, h * 0.28f), strokeWidth = 3f, cap = StrokeCap.Round)
                drawLine(Color.White.copy(alpha = 0.32f), Offset(w * 0.28f, 0f), Offset(w * 0.58f, h), strokeWidth = 2f)
            }
            Style.LIGHT -> {
                drawRect(Color(0xFFF0F2F5))
                drawRoundRect(
                    color = Color(0xFFDCEFD8),
                    topLeft = Offset(w * 0.08f, h * 0.14f),
                    size = Size(w * 0.30f, h * 0.34f),
                    cornerRadius = CornerRadius(10f, 10f)
                )
                drawRoundRect(
                    color = Color(0xFFBDDDF6),
                    topLeft = Offset(w * 0.64f, h * 0.54f),
                    size = Size(w * 0.42f, h * 0.54f),
                    cornerRadius = CornerRadius(14f, 14f)
                )
                drawLine(Color.White, Offset(0f, h * 0.74f), Offset(w, h * 0.26f), strokeWidth = 6f, cap = StrokeCap.Round)
                drawLine(Color.White, Offset(w * 0.24f, 0f), Offset(w * 0.64f, h), strokeWidth = 5f, cap = StrokeCap.Round)
                drawLine(Color(0xFFD8DEE8), Offset(0f, h * 0.30f), Offset(w, h * 0.42f), strokeWidth = 2f)
            }
            Style.TRAFFIC_NIGHT -> {
                drawRect(Color(0xFF10131A))
                drawLine(Color(0xFF00E676), Offset(0f, h * 0.78f), Offset(w * 0.50f, h * 0.48f), strokeWidth = 5f, cap = StrokeCap.Round)
                drawLine(Color(0xFFFFB74D), Offset(w * 0.50f, h * 0.48f), Offset(w * 0.78f, h * 0.32f), strokeWidth = 5f, cap = StrokeCap.Round)
                drawLine(Color(0xFFEF5350), Offset(w * 0.78f, h * 0.32f), Offset(w, h * 0.18f), strokeWidth = 5f, cap = StrokeCap.Round)
                drawLine(Color(0xFF00E676).copy(alpha = 0.85f), Offset(w * 0.20f, 0f), Offset(w * 0.60f, h), strokeWidth = 3.5f, cap = StrokeCap.Round)
                drawLine(Color(0xFF232A38), Offset(0f, h * 0.30f), Offset(w, h * 0.44f), strokeWidth = 2f)
            }
            else -> {
                // Standard 3D buildings preview
                drawRect(Color(0xFFE7EBF0))
                drawRoundRect(
                    color = Color(0xFFCADEC5),
                    topLeft = Offset(w * 0.66f, h * 0.10f),
                    size = Size(w * 0.28f, h * 0.34f),
                    cornerRadius = CornerRadius(10f, 10f)
                )
                drawLine(Color.White, Offset(0f, h * 0.76f), Offset(w, h * 0.30f), strokeWidth = 5.5f, cap = StrokeCap.Round)
                drawLine(Color.White, Offset(w * 0.34f, 0f), Offset(w * 0.62f, h), strokeWidth = 4.5f, cap = StrokeCap.Round)
                // Extruded 3D building blocks
                val buildings = listOf(
                    Triple(0.10f, 0.18f, Size(w * 0.18f, h * 0.30f)),
                    Triple(0.34f, 0.34f, Size(w * 0.15f, h * 0.24f)),
                    Triple(0.62f, 0.56f, Size(w * 0.22f, h * 0.28f))
                )
                buildings.forEach { (fx, fy, bSize) ->
                    drawRoundRect(
                        color = Color(0xFFB8C1CC),
                        topLeft = Offset(w * fx + 4f, h * fy + 5f),
                        size = bSize,
                        cornerRadius = CornerRadius(5f, 5f)
                    )
                    drawRoundRect(
                        color = Color(0xFFFFFFFF),
                        topLeft = Offset(w * fx, h * fy),
                        size = bSize,
                        cornerRadius = CornerRadius(5f, 5f)
                    )
                }
            }
        }
    }
}
