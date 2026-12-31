package com.example.aste.ui.screens.history.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.aste.utils.TripAnalytics
import com.example.aste.utils.formatDuration

@Composable
internal fun ReplayControlRow(
    isReplaying: Boolean,
    isReplayActive: Boolean,
    progress: Float,
    speedMultiplier: Int,
    followCamera: Boolean,
    elapsedSeconds: Long,
    totalSeconds: Long,
    onTogglePlay: () -> Unit,
    onSeek: (Float) -> Unit,
    onCycleSpeed: () -> Unit,
    onToggleFollow: () -> Unit,
    onStopReplay: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color(TripAnalytics.COLOR_GREEN))
                    .clickable(onClick = onTogglePlay),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isReplaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (isReplaying) "Pause replay" else "Play replay",
                    tint = Color(0xFF071A10),
                    modifier = Modifier.size(20.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                val sliderState = androidx.compose.runtime.remember {
                    androidx.compose.material3.SliderState(value = progress)
                }
                androidx.compose.runtime.LaunchedEffect(progress) {
                    if (sliderState.value != progress) {
                        sliderState.value = progress
                    }
                }
                Slider(
                    state = sliderState,
                    onValueChange = { newValue ->
                        sliderState.value = newValue
                        onSeek(newValue)
                    },
                    onValueChangeFinished = null,
                    modifier = Modifier.height(22.dp),
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = Color(TripAnalytics.COLOR_GREEN),
                        inactiveTrackColor = Color.White.copy(alpha = 0.16f)
                    )
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = formatDuration(elapsedSeconds),
                        fontSize = 10.sp,
                        color = Color.White.copy(alpha = 0.62f)
                    )
                    Text(
                        text = "Replay",
                        fontSize = 10.sp,
                        color = Color.White.copy(alpha = 0.45f)
                    )
                    Text(
                        text = formatDuration(totalSeconds),
                        fontSize = 10.sp,
                        color = Color.White.copy(alpha = 0.62f)
                    )
                }
            }

            // Speed multiplier toggle chip
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White.copy(alpha = 0.10f))
                    .clickable(onClick = onCycleSpeed)
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "${speedMultiplier}×",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }

            // Follow camera toggle
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(
                        if (followCamera) Color(TripAnalytics.COLOR_GREEN).copy(alpha = 0.22f)
                        else Color.White.copy(alpha = 0.08f)
                    )
                    .clickable(onClick = onToggleFollow),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.MyLocation,
                    contentDescription = "Follow replay on map",
                    tint = if (followCamera) Color(TripAnalytics.COLOR_GREEN) else Color.White.copy(alpha = 0.65f),
                    modifier = Modifier.size(16.dp)
                )
            }

            if (isReplayActive) {
                IconButton(onClick = onStopReplay, modifier = Modifier.size(26.dp)) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Exit replay",
                        tint = Color.White.copy(alpha = 0.6f),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}
