package com.omega.assistant.tools

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Phase 3 stub; Phase 4 routes this through OmegaAccessibilityService. */
class PressHomeTool : Tool {
    override val name = "press_home"
    override val description = "Press the Android Home button (available in Phase 4)."
    override val parameterSchema = JsonObject(
        mapOf("type" to JsonPrimitive("object"), "properties" to JsonObject(emptyMap()))
    )
    override suspend fun execute(parameters: JsonObject) =
        ToolResult(false, "Home navigation needs the accessibility service, coming in Phase 4.")
}
