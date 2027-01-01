package com.example.aste.ui.screens.home

import android.content.Context
import android.util.Log
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import com.example.aste.ui.theme.pressScale
import com.example.aste.ui.theme.rememberPressInteractionSource
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.aste.ui.components.FloatingChromePalette
import com.mapbox.android.gestures.ShoveGestureDetector
import com.mapbox.bindgen.Value
import com.mapbox.geojson.Point
import com.mapbox.maps.CameraOptions
import com.mapbox.maps.EdgeInsets
import com.mapbox.maps.Style
import com.mapbox.maps.extension.compose.MapEffect
import com.mapbox.maps.extension.compose.MapboxMapComposable
import com.mapbox.maps.extension.compose.animation.viewport.MapViewportState
import com.mapbox.maps.extension.style.atmosphere.generated.atmosphere
import com.mapbox.maps.extension.style.atmosphere.generated.removeAtmosphere
import com.mapbox.maps.extension.style.atmosphere.generated.setAtmosphere
import com.mapbox.maps.extension.style.expressions.generated.Expression
import com.mapbox.maps.extension.style.layers.addLayer
import com.mapbox.maps.extension.style.layers.addLayerBelow
import com.mapbox.maps.extension.style.layers.generated.fillExtrusionLayer
import com.mapbox.maps.extension.style.sources.addSource
import com.mapbox.maps.extension.style.sources.generated.rasterDemSource
import com.mapbox.maps.extension.style.terrain.generated.removeTerrain
import com.mapbox.maps.extension.style.terrain.generated.setTerrain
import com.mapbox.maps.extension.style.terrain.generated.terrain
import com.mapbox.maps.plugin.animation.MapAnimationOptions
import com.mapbox.maps.plugin.gestures.OnShoveListener
import com.mapbox.maps.plugin.gestures.gestures
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay

private const val TAG_3D = "HomeMap3dView"
private const val PREFS_NAME = "home_map_prefs"
private const val KEY_IS_3D_ENABLED = "is_3d_enabled"

private const val TERRAIN_DEM_SOURCE_ID = "aste-terrain-dem-source"
private const val TERRAIN_DEM_URL = "mapbox://mapbox.mapbox-terrain-dem-v1"
private const val BUILDINGS_3D_LAYER_ID = "aste-3d-buildings-layer"
private const val STANDARD_IMPORT_ID = "basemap"
private const val STANDARD_SHOW_3D_OBJECTS_CONFIG = "show3dObjects"
internal const val STYLE_STANDARD_URI = "mapbox://styles/mapbox/standard"

const val DEFAULT_3D_PITCH_DEGREES = 55.0
private const val PITCH_ENTER_3D_THRESHOLD = 20.0
private const val PITCH_EXIT_3D_THRESHOLD = 5.0
internal const val PITCH_ANIMATION_MS = 550L

internal enum class Style3dDecision {
    SKIP_STYLE_MISMATCH,
    STANDARD_3D,
    STANDARD_2D,
    CLASSIC_3D,
    CLASSIC_2D
}

internal fun resolve3dStateFromPitch(currentIs3d: Boolean, pitch: Double): Boolean = when {
    !currentIs3d && pitch >= PITCH_ENTER_3D_THRESHOLD -> true
    currentIs3d && pitch <= PITCH_EXIT_3D_THRESHOLD -> false
    else -> currentIs3d
}

internal fun compute3dStyleDecision(
    loadedStyleUri: String,
    expectedStyleUri: String,
    is3dEnabled: Boolean
): Style3dDecision {
    if (loadedStyleUri.isNotBlank() && loadedStyleUri != expectedStyleUri) {
        return Style3dDecision.SKIP_STYLE_MISMATCH
    }
    val isStandard = loadedStyleUri == STYLE_STANDARD_URI || expectedStyleUri == STYLE_STANDARD_URI
    return if (isStandard) {
        if (is3dEnabled) Style3dDecision.STANDARD_3D else Style3dDecision.STANDARD_2D
    } else {
        if (is3dEnabled) Style3dDecision.CLASSIC_3D else Style3dDecision.CLASSIC_2D
    }
}

fun readPersisted3dEnabled(context: Context): Boolean {
    return context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getBoolean(KEY_IS_3D_ENABLED, false)
}

@Stable
class Map3dController internal constructor(
    private val mapViewportState: MapViewportState,
    initialEnabled: Boolean,
    private val onPersist: (Boolean) -> Unit
) {
    var is3dEnabled by mutableStateOf(initialEnabled)
        private set

    internal var onPitchTransitionRequested: ((
        targetPitchDegrees: Double,
        animate: Boolean,
        anchorCenter: Point?,
        targetPadding: EdgeInsets?
    ) -> Unit)? = null

    fun set3dEnabled(
        enabled: Boolean,
        animate: Boolean = true,
        anchorCenter: Point? = null,
        targetPadding: EdgeInsets? = null
    ) {
        if (is3dEnabled != enabled) {
            is3dEnabled = enabled
            onPersist(enabled)
        }
        val targetPitch = if (enabled) DEFAULT_3D_PITCH_DEGREES else 0.0
        val delegate = onPitchTransitionRequested
        if (delegate != null) {
            delegate(targetPitch, animate, anchorCenter, targetPadding)
            return
        }
        val builder = CameraOptions.Builder().pitch(targetPitch)
        if (anchorCenter != null) builder.center(anchorCenter)
        if (targetPadding != null) builder.padding(targetPadding)
        val options = builder.build()
        if (animate) {
            mapViewportState.easeTo(
                cameraOptions = options,
                animationOptions = MapAnimationOptions.mapAnimationOptions {
                    duration(PITCH_ANIMATION_MS)
                    interpolator(SMOOTH_CAMERA_INTERPOLATOR)
                }
            )
        } else {
            mapViewportState.setCameraOptions(options)
        }
    }

    fun toggle3d(
        anchorCenter: Point? = null,
        targetPaddingProvider: ((targetIs3d: Boolean) -> EdgeInsets)? = null
    ) {
        val next = !is3dEnabled
        set3dEnabled(
            enabled = next,
            anchorCenter = anchorCenter,
            targetPadding = targetPaddingProvider?.invoke(next)
        )
    }

    fun syncFromCameraPitch(pitch: Double) {
        val next = resolve3dStateFromPitch(is3dEnabled, pitch)
        if (next != is3dEnabled) {
            is3dEnabled = next
            onPersist(next)
        }
    }
}

@Composable
fun rememberMap3dController(
    mapViewportState: MapViewportState,
    initialEnabled: Boolean? = null
): Map3dController {
    val context = LocalContext.current
    val prefs = remember(context) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }
    return remember(mapViewportState, prefs) {
        Map3dController(
            mapViewportState = mapViewportState,
            initialEnabled = initialEnabled ?: prefs.getBoolean(KEY_IS_3D_ENABLED, false),
            onPersist = { enabled ->
                prefs.edit().putBoolean(KEY_IS_3D_ENABLED, enabled).apply()
            }
        )
    }
}

private class Applied3dStyleState(
    var styleUri: String? = null,
    var is3dEnabled: Boolean? = null
)

/**
 * Applies Mapbox 3D DEM terrain, horizon atmosphere, extruded buildings on classic vector styles,
 * toggles `show3dObjects` on `Style.STANDARD`, and syncs two-finger shove tilt gestures with [Map3dController].
 */
@Composable
@MapboxMapComposable
fun Map3dEffect(
    is3dEnabled: Boolean,
    currentMapStyle: String,
    onGesturePitchChanged: (Double) -> Unit,
    onShoveBegin: () -> Unit = {},
    onShoveEnd: () -> Unit = {}
) {
    val lastAppliedState = remember { Applied3dStyleState() }

    MapEffect(Unit) { mapView ->
        val listener = object : OnShoveListener {
            override fun onShoveBegin(detector: ShoveGestureDetector) {
                onShoveBegin()
            }

            override fun onShove(detector: ShoveGestureDetector) {}

            override fun onShoveEnd(detector: ShoveGestureDetector) {
                onGesturePitchChanged(mapView.mapboxMap.cameraState.pitch)
                onShoveEnd()
            }
        }
        try {
            mapView.gestures.pitchEnabled = true
            mapView.gestures.addOnShoveListener(listener)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG_3D, "Failed to configure 3D shove gestures", e)
        }
        try {
            awaitCancellation()
        } finally {
            try {
                mapView.gestures.removeOnShoveListener(listener)
            } catch (_: Exception) {
            }
        }
    }

    MapEffect(is3dEnabled, currentMapStyle) { mapView ->
        val styleLoadedSub = mapView.mapboxMap.subscribeStyleLoaded {
            mapView.mapboxMap.getStyle { style ->
                if (apply3dStyleState(style, currentMapStyle, is3dEnabled)) {
                    lastAppliedState.styleUri = currentMapStyle
                    lastAppliedState.is3dEnabled = is3dEnabled
                }
            }
        }

        try {
            // Delay flattening on a live 3D -> 2D toggle on the same style so terrain/buildings
            // stay visible until the camera pitch animation lands top-down at 0°.
            val isLiveDisableOnSameStyle = lastAppliedState.styleUri == currentMapStyle &&
                lastAppliedState.is3dEnabled == true &&
                !is3dEnabled
            if (isLiveDisableOnSameStyle) {
                delay(PITCH_ANIMATION_MS)
            }

            mapView.mapboxMap.getStyle { style ->
                if (apply3dStyleState(style, currentMapStyle, is3dEnabled)) {
                    lastAppliedState.styleUri = currentMapStyle
                    lastAppliedState.is3dEnabled = is3dEnabled
                }
            }

            awaitCancellation()
        } finally {
            styleLoadedSub.cancel()
        }
    }
}

private fun apply3dStyleState(
    style: Style,
    currentMapStyle: String,
    is3dEnabled: Boolean
): Boolean {
    val decision = compute3dStyleDecision(
        loadedStyleUri = style.styleURI,
        expectedStyleUri = currentMapStyle,
        is3dEnabled = is3dEnabled
    )
    if (decision == Style3dDecision.SKIP_STYLE_MISMATCH) {
        return false
    }

    try {
        // Always rebuild extruded building layer so style palette updates take effect cleanly.
        if (style.styleLayerExists(BUILDINGS_3D_LAYER_ID)) {
            style.removeStyleLayer(BUILDINGS_3D_LAYER_ID)
        }

        val isStandard = decision == Style3dDecision.STANDARD_3D || decision == Style3dDecision.STANDARD_2D
        var standardConfigOk = true
        if (isStandard) {
            try {
                val expected = style.setStyleImportConfigProperty(
                    STANDARD_IMPORT_ID,
                    STANDARD_SHOW_3D_OBJECTS_CONFIG,
                    Value.valueOf(is3dEnabled)
                )
                if (expected.isError) {
                    Log.w(TAG_3D, "Failed to set Standard show3dObjects=$is3dEnabled: ${expected.error}")
                    standardConfigOk = false
                }
            } catch (e: Exception) {
                Log.w(TAG_3D, "Exception setting Standard show3dObjects=$is3dEnabled", e)
                standardConfigOk = false
            }
        }

        if (!is3dEnabled) {
            style.removeTerrain()
            style.removeAtmosphere()
            if (style.styleSourceExists(TERRAIN_DEM_SOURCE_ID)) {
                style.removeStyleSource(TERRAIN_DEM_SOURCE_ID)
            }
            return standardConfigOk
        }

        if (!style.styleSourceExists(TERRAIN_DEM_SOURCE_ID)) {
            style.addSource(
                rasterDemSource(TERRAIN_DEM_SOURCE_ID) {
                    url(TERRAIN_DEM_URL)
                    tileSize(514)
                }
            )
        }
        style.setTerrain(
            terrain(TERRAIN_DEM_SOURCE_ID) {
                exaggeration(1.25)
            }
        )

        val isLight = currentMapStyle == Style.LIGHT || isStandard
        style.setAtmosphere(
            atmosphere {
                if (isLight) {
                    color("#DCE9F7")
                    highColor("#6BA3E0")
                    spaceColor("#243B61")
                    horizonBlend(0.08)
                    starIntensity(0.0)
                } else {
                    color("#1C2638")
                    highColor("#0E1524")
                    spaceColor("#07090F")
                    horizonBlend(0.10)
                    starIntensity(0.35)
                }
            }
        )

        // Style.STANDARD already includes native 3D buildings/landmarks controlled via show3dObjects.
        if (!isStandard && style.styleSourceExists("composite")) {
            val buildingColor = when (currentMapStyle) {
                Style.LIGHT -> "#D4DAE3"
                Style.SATELLITE_STREETS -> "#C9D0D8"
                else -> "#2A3142"
            }
            val buildingOpacity = when (currentMapStyle) {
                Style.LIGHT -> 0.72
                Style.SATELLITE_STREETS -> 0.55
                else -> 0.78
            }
            val layer = fillExtrusionLayer(BUILDINGS_3D_LAYER_ID, "composite") {
                sourceLayer("building")
                minZoom(14.5)
                filter(Expression.eq(Expression.get("extrude"), Expression.literal("true")))
                fillExtrusionColor(buildingColor)
                fillExtrusionOpacity(buildingOpacity)
                fillExtrusionHeight(
                    Expression.coalesce(Expression.get("height"), Expression.literal(0.0))
                )
                fillExtrusionBase(
                    Expression.coalesce(Expression.get("min_height"), Expression.literal(0.0))
                )
                fillExtrusionVerticalGradient(true)
            }

            if (style.styleLayerExists(LIVE_ROUTE_CASING_LAYER_ID)) {
                style.addLayerBelow(layer, LIVE_ROUTE_CASING_LAYER_ID)
            } else {
                style.addLayer(layer)
            }
        }
        return standardConfigOk
    } catch (e: Exception) {
        Log.w(TAG_3D, "Failed to apply 3D style state (enabled=$is3dEnabled, style=$currentMapStyle)", e)
        return false
    }
}

@Composable
fun Map3dToggleButton(
    is3dEnabled: Boolean,
    size: Dp,
    palette: FloatingChromePalette,
    glassModifier: Modifier,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val label = if (is3dEnabled) "3D" else "2D"
    val description = if (is3dEnabled) "Switch map to 2D view" else "Switch map to 3D view"
    val fillColor by animateColorAsState(
        targetValue = if (is3dEnabled) palette.activePill else Color.Transparent,
        animationSpec = androidx.compose.material3.MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "map3dFillColor"
    )

    val interactionSource = rememberPressInteractionSource()
    Box(
        modifier = modifier
            .size(size)
            .pressScale(interactionSource)
            .clip(CircleShape)
            .then(glassModifier)
            .background(fillColor)
            .border(width = 1.dp, color = palette.border, shape = CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick
            )
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        val labelEffects = androidx.compose.material3.MaterialTheme.motionScheme.fastEffectsSpec<Float>()
        val labelSpatial = androidx.compose.material3.MaterialTheme.motionScheme.fastSpatialSpec<Float>()
        AnimatedContent(
            targetState = label,
            transitionSpec = {
                (fadeIn(labelEffects) + scaleIn(initialScale = 0.85f, animationSpec = labelSpatial)) togetherWith
                    (fadeOut(labelEffects) + scaleOut(targetScale = 0.85f, animationSpec = labelSpatial))
            },
            label = "map3dLabel"
        ) { currentLabel ->
            val currentIs3d = currentLabel == "3D"
            Text(
                text = currentLabel,
                fontSize = if (size <= 40.dp) 11.5.sp else 13.sp,
                fontWeight = if (currentIs3d) FontWeight.Bold else FontWeight.SemiBold,
                color = if (currentIs3d) palette.contentPrimary else palette.contentSecondary,
                maxLines = 1
            )
        }
    }
}
