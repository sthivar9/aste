package com.example.aste.ui.components

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LoadingIndicatorDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

/**
 * Isolates the single remaining `@ExperimentalMaterial3ExpressiveApi` opt-in for
 * Material 3 Expressive's morphing [LoadingIndicator] so call sites stay clean.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AsteLoadingIndicator(
    color: Color,
    modifier: Modifier = Modifier
) {
    LoadingIndicator(
        modifier = modifier,
        color = color,
        polygons = LoadingIndicatorDefaults.IndeterminateIndicatorPolygons
    )
}
