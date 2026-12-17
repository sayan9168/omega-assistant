package com.omega.assistant.tools

import com.omega.assistant.service.AccessibilityBridge
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Back navigation through the explicitly enabled accessibility service. */
class PressBackTool : Tool {
    override val name = "press_back"
    override val description = "Press Android Back using Omega's enabled accessibility service."
    override val parameterSchema = JsonObject(
        mapOf("type" to JsonPrimitive("object"), "properties" to JsonObject(emptyMap()))
    )
    override suspend fun execute(parameters: JsonObject): ToolResult {
        val result = AccessibilityBridge.pressBack()
        return ToolResult(result.success, result.message)
    }
}
