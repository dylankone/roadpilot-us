package com.roadpilot.us.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.roadpilot.us.domain.model.TimelinePointEvaluation
import com.roadpilot.us.ui.RoadPilotUiState
import com.roadpilot.us.ui.theme.AmberWarn
import com.roadpilot.us.ui.theme.CockpitBorder
import com.roadpilot.us.ui.theme.CockpitCard
import com.roadpilot.us.ui.theme.CrimsonAlert
import com.roadpilot.us.ui.theme.CyanAccent
import com.roadpilot.us.ui.theme.EmeraldSafe
import com.roadpilot.us.ui.theme.SlateMuted
import kotlin.math.roundToInt

@Composable
fun TimelineScreen(
    state: RoadPilotUiState,
    timeline: List<TimelinePointEvaluation>,
    onSelectScenario: (String) -> Unit,
) {
    val intel = state.intelligence
    if (intel == null) {
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Load or refresh a route first to view the time-shifted weather timeline.", color = SlateMuted)
        }
        return
    }

    val activeId = state.selectedScenarioId ?: intel.topRecommendation.id
    val selectedScenario = intel.scenarios.firstOrNull { it.id == activeId } ?: intel.topRecommendation

    Column(modifier = Modifier.fillMaxSize().padding(14.dp)) {
        Text("TIME-SHIFTED SCENARIOS", style = MaterialTheme.typography.labelMedium, color = SlateMuted)
        Spacer(Modifier.height(6.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            intel.scenarios.forEach { scenario ->
                FilterChip(
                    selected = scenario.id == activeId,
                    onClick = { onSelectScenario(scenario.id) },
                    label = { Text(scenario.title) },
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        Card(
            colors = CardDefaults.cardColors(containerColor = CockpitCard),
            border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.6f)),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(selectedScenario.headline, style = MaterialTheme.typography.titleMedium)
                Text(selectedScenario.rationale, style = MaterialTheme.typography.bodyMedium, color = SlateMuted)
            }
        }

        Spacer(Modifier.height(10.dp))
        Text(
            "FUTURE ARRIVAL WEATHER & METRO WINDOWS (${timeline.size} checkpoints)",
            style = MaterialTheme.typography.labelMedium,
            color = SlateMuted,
        )
        Spacer(Modifier.height(6.dp))

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(timeline, key = { it.samplePoint.index }) { item ->
                val sevColor = when {
                    item.stormSeverityScore >= 60 -> CrimsonAlert
                    item.stormSeverityScore >= 30 -> AmberWarn
                    else -> EmeraldSafe
                }
                Card(
                    colors = CardDefaults.cardColors(containerColor = CockpitCard),
                    border = BorderStroke(1.dp, CockpitBorder),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Mile ${item.samplePoint.cumulativeMiles.roundToInt()} • ${item.localTimeFormatted} ${item.timeZoneAbbr}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Surface(
                                color = sevColor.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(6.dp),
                            ) {
                                Text(
                                    text = "Risk ${item.stormSeverityScore}/100",
                                    color = sevColor,
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }

                        LinearProgressIndicator(
                            progress = { (item.stormSeverityScore / 100f).coerceIn(0f, 1f) },
                            color = sevColor,
                            trackColor = CockpitBorder,
                            modifier = Modifier.fillMaxWidth().height(5.dp),
                        )

                        val slot = item.weatherSlot
                        if (slot != null) {
                            Text(
                                text = "Temp ${slot.tempF.roundToInt()}°F • Wind ${slot.windMph.roundToInt()} mph (gust ${slot.windGustMph.roundToInt()} mph) • Precip ${"%.2f".format(slot.precipInches)} in • Fuel est ${item.fuelRemainingMiles.roundToInt()} mi",
                                style = MaterialTheme.typography.bodyMedium,
                                color = SlateMuted,
                            )
                        }

                        if (!item.metroStatus.isNullOrBlank()) {
                            val metroColor = if (item.metroStatus.contains("Optimal")) EmeraldSafe else AmberWarn
                            Text(
                                text = item.metroStatus,
                                color = metroColor,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }

                        if (item.hazardTags.isNotEmpty()) {
                            Text(
                                text = item.hazardTags.joinToString(" • "),
                                style = MaterialTheme.typography.labelMedium,
                                color = CyanAccent,
                            )
                        }
                    }
                }
            }
        }
    }
}
