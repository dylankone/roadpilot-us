package com.roadpilot.us.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Fastfood
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.roadpilot.us.data.network.FoodClient
import com.roadpilot.us.domain.model.FoodCategory
import com.roadpilot.us.domain.model.FoodPlace
import com.roadpilot.us.ui.NavigationIntentHelper
import com.roadpilot.us.ui.RoadPilotUiState
import com.roadpilot.us.ui.theme.AmberWarn
import com.roadpilot.us.ui.theme.CockpitBorder
import com.roadpilot.us.ui.theme.CockpitCard
import com.roadpilot.us.ui.theme.CyanAccent
import com.roadpilot.us.ui.theme.EmeraldSafe
import com.roadpilot.us.ui.theme.SlateMuted

@Composable
fun FoodScreen(
    state: RoadPilotUiState,
    onRefreshFood: () -> Unit,
    onSpeakText: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val allPlaces = state.nearbyFoodPlaces
    var filterMode by remember { mutableIntStateOf(0) } // 0 = All, 1 = Restaurants, 2 = Fast Food
    var pickedPlace by remember { mutableStateOf<FoodPlace?>(null) }

    LaunchedEffect(Unit) {
        if (allPlaces.isEmpty() && !state.isLoadingFood) {
            onRefreshFood()
        }
    }

    val restaurants = remember(allPlaces) { allPlaces.filter { it.category == FoodCategory.RESTAURANT } }
    val fastFood = remember(allPlaces) { allPlaces.filter { it.category == FoodCategory.FAST_FOOD } }

    val filtered = remember(allPlaces, restaurants, fastFood, filterMode) {
        when (filterMode) {
            1 -> restaurants
            2 -> fastFood
            else -> allPlaces
        }
    }

    fun pickRandom(category: FoodCategory) {
        val pick = FoodClient.pickRandomFood(allPlaces, category, excludeId = pickedPlace?.id) ?: return
        pickedPlace = pick
        val catWord = if (category == FoodCategory.FAST_FOOD) "fast food" else "restaurant"
        onSpeakText("RoadPilot picked $catWord: ${pick.name}, ${"%.1f".format(pick.distanceMiles)} miles away.")
    }

    Column(modifier = Modifier.fillMaxSize().padding(14.dp)) {
        // Header Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "NEARBY FOOD & DINING (${filtered.size})",
                    style = MaterialTheme.typography.labelMedium,
                    color = SlateMuted,
                )
                Text(
                    "${restaurants.size} Restaurants • ${fastFood.size} Fast Food",
                    style = MaterialTheme.typography.bodyMedium,
                    color = CyanAccent,
                )
            }
            FilledTonalButton(onClick = onRefreshFood, enabled = !state.isLoadingFood) {
                Icon(Icons.Default.Refresh, contentDescription = "Refresh Food", modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (state.isLoadingFood) "Loading" else "Refresh")
            }
        }

        if (state.isLoadingFood) {
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = CyanAccent)
        }

        Spacer(Modifier.height(8.dp))

        // Passenger Indecision Decider Card
        Card(
            colors = CardDefaults.cardColors(containerColor = CockpitCard),
            border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.65f)),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Casino, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "PASSENGER DECIDER • PICK FOR US",
                        style = MaterialTheme.typography.labelMedium,
                        color = CyanAccent,
                        fontWeight = FontWeight.Bold,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = { pickRandom(FoodCategory.RESTAURANT) },
                        enabled = restaurants.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CyanAccent,
                            contentColor = Color(0xFF041421),
                        ),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Default.Restaurant, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Random Restaurant", fontWeight = FontWeight.Bold)
                    }

                    Button(
                        onClick = { pickRandom(FoodCategory.FAST_FOOD) },
                        enabled = fastFood.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AmberWarn,
                            contentColor = Color(0xFF1F1300),
                        ),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Default.Fastfood, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Random Fast Food", fontWeight = FontWeight.Bold)
                    }
                }

                pickedPlace?.let { pick ->
                    val badgeColor = if (pick.category == FoodCategory.FAST_FOOD) AmberWarn else EmeraldSafe
                    val badgeText = if (pick.category == FoodCategory.FAST_FOOD) "FAST FOOD" else "RESTAURANT"
                    Surface(
                        color = badgeColor.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, badgeColor),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "WINNER: ${pick.name}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = badgeColor,
                                    modifier = Modifier.weight(1f),
                                )
                                Surface(
                                    color = badgeColor.copy(alpha = 0.22f),
                                    shape = RoundedCornerShape(6.dp),
                                ) {
                                    Text(
                                        badgeText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = badgeColor,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            Text(
                                "${"%.1f".format(pick.distanceMiles)} mi away • ${pick.cuisineType}" +
                                    (if (pick.address.isNotBlank()) " • ${pick.address}" else ""),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Button(
                                    onClick = { NavigationIntentHelper.openInGoogleMaps(context, pick.lat, pick.lon, pick.name) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = EmeraldSafe,
                                        contentColor = Color(0xFF052E16),
                                    ),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(Icons.Default.Navigation, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Go in Google Maps")
                                }
                                OutlinedButton(onClick = { pickRandom(pick.category) }) {
                                    Text("Spin Again")
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        // Category Filter Chips
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = filterMode == 0,
                onClick = { filterMode = 0 },
                label = { Text("All (${allPlaces.size})") },
            )
            FilterChip(
                selected = filterMode == 1,
                onClick = { filterMode = 1 },
                label = { Text("Restaurants (${restaurants.size})") },
            )
            FilterChip(
                selected = filterMode == 2,
                onClick = { filterMode = 2 },
                label = { Text("Fast Food (${fastFood.size})") },
            )
        }

        Spacer(Modifier.height(8.dp))

        if (filtered.isEmpty()) {
            Text(
                if (state.isLoadingFood) {
                    "Searching nearby restaurants & fast-food spots around your GPS..."
                } else {
                    "No food places loaded yet. Tap Refresh above to pull nearby restaurants & fast-food spots."
                },
                color = SlateMuted,
            )
            return
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(filtered, key = { it.id }) { place ->
                val isFast = place.category == FoodCategory.FAST_FOOD
                val tagColor = if (isFast) AmberWarn else CyanAccent
                val tagLabel = if (isFast) "FAST FOOD" else "RESTAURANT"

                Card(
                    colors = CardDefaults.cardColors(containerColor = CockpitCard),
                    border = BorderStroke(1.dp, if (pickedPlace?.id == place.id) EmeraldSafe else CockpitBorder),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(
                                    if (isFast) Icons.Default.Fastfood else Icons.Default.Restaurant,
                                    contentDescription = null,
                                    tint = tagColor,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    place.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            Surface(
                                color = tagColor.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(6.dp),
                            ) {
                                Text(
                                    text = tagLabel,
                                    color = tagColor,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                )
                            }
                        }

                        Text(
                            "${"%.1f".format(place.distanceMiles)} mi away • ${place.cuisineType}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = EmeraldSafe,
                        )

                        if (place.address.isNotBlank()) {
                            Text(
                                place.address,
                                style = MaterialTheme.typography.labelMedium,
                                color = SlateMuted,
                            )
                        }

                        Button(
                            onClick = { NavigationIntentHelper.openInGoogleMaps(context, place.lat, place.lon, place.name) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = EmeraldSafe,
                                contentColor = Color(0xFF052E16),
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Default.Navigation, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Navigate in Google Maps")
                        }
                    }
                }
            }
        }
    }
}
