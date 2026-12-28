package com.roadpilot.us

import com.roadpilot.us.ai.GeminiCopilotClient
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiCopilotClientTest {

    @Test
    fun buildsValidInteractionsV1RequestWithCurrentModelAndTools() {
        val client = GeminiCopilotClient()
        val req = client.buildInteractionRequest(
            model = GeminiCopilotClient.DEFAULT_MODEL,
            input = JsonPrimitive("When should I stop before Chicago?"),
            previousInteractionId = "int_abc",
        )

        assertEquals("gemini-4-hydrogen", req["model"]?.jsonPrimitive?.content)
        assertEquals("int_abc", req["previous_interaction_id"]?.jsonPrimitive?.content)
        val tools = req["tools"]?.jsonArray
        assertTrue(tools != null && tools.size >= 6)
        assertEquals("function", tools!![0].jsonObject["type"]?.jsonPrimitive?.content)
    }

    @Test
    fun extractsTextFromModelOutputStepsSchema() {
        val client = GeminiCopilotClient()
        val steps: JsonArray = buildJsonArray {
            add(buildJsonObject {
                put("type", "thought")
                put("signature", "sig123")
            })
            add(buildJsonObject {
                put("type", "model_output")
                put("content", buildJsonArray {
                    add(buildJsonObject {
                        put("type", "text")
                        put("text", "Pull into Iowa 80 for 4 hours to clear the squall and hit Chicago at 1 AM.")
                    })
                })
            })
        }

        val text = client.extractModelOutputText(steps)
        assertEquals(
            "Pull into Iowa 80 for 4 hours to clear the squall and hit Chicago at 1 AM.",
            text,
        )
    }
}
