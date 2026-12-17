package com.omega.assistant.tools

import com.omega.assistant.service.AccessibilityBridge
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Home navigation through the explicitly enabled accessibility service. */
class PressHomeTool : Tool {
    override val name = "press_home"
    override val description = "Press Android Home using Omega's enabled accessibility service."
    override val parameterSchema = JsonObject(
        mapOf("type" to JsonPrimitive("object"), "properties" to JsonObject(emptyMap()))
    )
    override suspend fun execute(parameters: JsonObject): ToolResult {
        val result = AccessibilityBridge.pressHome()
        return ToolResult(result.success, result.message)
    }
}
