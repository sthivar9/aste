package com.example.aste.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.aste.data.db.entity.AchievementEntity
import com.example.aste.ui.theme.AstePalette
import com.example.aste.ui.theme.astePaletteFor
import com.example.aste.utils.AchievementCategory
import com.example.aste.utils.AchievementDefinition

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AchievementsShelfCard(
    achievements: List<AchievementEntity>,
    modifier: Modifier = Modifier,
    palette: AstePalette = astePaletteFor(isLight = false, transportMode = "Walk")
) {
    val grouped = remember(achievements) {
        achievements
            .mapNotNull { entity ->
                val def = AchievementDefinition.fromId(entity.id) ?: return@mapNotNull null
                def to entity
            }
            .groupBy { it.first.category }
    }

    Surface(
        color = palette.surface,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, palette.border),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Achievements",
                    color = palette.textPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${achievements.size} / ${AchievementDefinition.entries.size}",
                    color = palette.textSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.semantics {
                        contentDescription = "${achievements.size} of ${AchievementDefinition.entries.size} achievements unlocked"
                    }
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            if (grouped.isEmpty()) {
                Text(
                    text = "Complete your first trip to unlock milestone badges.",
                    color = palette.textSecondary,
                    fontSize = 13.sp
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    AchievementCategory.entries.forEach { category ->
                        val items = grouped[category].orEmpty()
                        if (items.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = category.label,
                                    color = palette.textSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    items.forEach { (def, _) ->
                                        Surface(
                                            color = palette.modeAccentSoft,
                                            shape = RoundedCornerShape(999.dp),
                                            modifier = Modifier.semantics {
                                                contentDescription = "${def.title}: ${def.description}"
                                            }
                                        ) {
                                            Text(
                                                text = def.title,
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
                }
            }
        }
    }
}
