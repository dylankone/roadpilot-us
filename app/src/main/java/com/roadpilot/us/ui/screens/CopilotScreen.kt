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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.roadpilot.us.ui.RoadPilotUiState
import com.roadpilot.us.ui.theme.CockpitBorder
import com.roadpilot.us.ui.theme.CockpitCard
import com.roadpilot.us.ui.theme.CrimsonAlert
import com.roadpilot.us.ui.theme.CyanAccent
import com.roadpilot.us.ui.theme.EmeraldSafe
import com.roadpilot.us.ui.theme.SlateMuted

@Composable
fun CopilotScreen(
    state: RoadPilotUiState,
    onSendQuery: (String) -> Unit,
    onVoiceAsk: () -> Unit,
    onStopVoice: () -> Unit,
    onToggleAutoSpeak: (Boolean) -> Unit,
) {
    var inputText by remember { mutableStateOf("") }
    val quickPrompts = listOf(
        "When should I pull over or sleep to dodge the storm?",
        "Time Chicago for a 1 AM winter pass",
        "Any high wind, ice, or fuel gaps ahead?",
        "Best overnight stop in the next 120 miles?",
        "What police/DOT scanners are near me?",
    )

    Column(modifier = Modifier.fillMaxSize().padding(14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text("AI ROAD CO-PILOT", style = MaterialTheme.typography.labelMedium, color = CyanAccent)
                Text(
                    if (state.geminiApiKey.isBlank()) "Offline Rule Engine (add Gemini key in Setup)"
                    else "Live Gemini (${state.geminiModel})",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SlateMuted,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Speak", style = MaterialTheme.typography.labelMedium, color = SlateMuted)
                Spacer(Modifier.width(6.dp))
                Switch(checked = state.autoSpeak, onCheckedChange = onToggleAutoSpeak)
            }
        }

        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            quickPrompts.forEach { prompt ->
                AssistChip(
                    onClick = { onSendQuery(prompt) },
                    label = { Text(prompt) },
                )
            }
        }

        if (state.isCopilotThinking) {
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = CyanAccent)
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(state.chatMessages, key = { it.id }) { msg ->
                val bg = if (msg.isUser) CyanAccent.copy(alpha = 0.16f) else CockpitCard
                val border = if (msg.isUser) CyanAccent else CockpitBorder
                Card(
                    colors = CardDefaults.cardColors(containerColor = bg),
                    border = BorderStroke(1.dp, border),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = if (msg.isUser) "YOU" else "ROADPILOT",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (msg.isUser) CyanAccent else EmeraldSafe,
                        )
                        Text(msg.text, style = MaterialTheme.typography.bodyMedium)
                        if (msg.toolCallsUsed.isNotEmpty()) {
                            Text(
                                text = "Tools: ${msg.toolCallsUsed.joinToString(", ")}",
                                style = MaterialTheme.typography.labelMedium,
                                color = SlateMuted,
                            )
                        }
                    }
                }
            }
        }

        Button(
            onClick = if (state.isSpeaking) onStopVoice else onVoiceAsk,
            colors = ButtonDefaults.buttonColors(
                containerColor = if (state.isListening || state.isSpeaking) CrimsonAlert else CyanAccent,
                contentColor = Color(0xFF041421),
            ),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            Icon(if (state.isSpeaking) Icons.Default.Stop else Icons.Default.Mic, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(
                when {
                    state.isSpeaking -> "STOP SPEAKING"
                    state.isListening -> "Listening... ${state.partialTranscript}".trim()
                    else -> "TAP TO SPEAK HANDS-FREE"
                }
            )
        }

        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = { Text("Ask about storms, rest stops, Chicago timing...") },
                modifier = Modifier.weight(1f),
                singleLine = true,
            )
            IconButton(
                onClick = {
                    val q = inputText
                    inputText = ""
                    onSendQuery(q)
                },
                modifier = Modifier.size(48.dp),
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", tint = CyanAccent)
            }
        }
    }
}
