package com.omega.assistant.tools

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Phase 3 stub; Phase 4 routes this through OmegaAccessibilityService. */
class PressBackTool : Tool {
    override val name = "press_back"
    override val description = "Press the Android Back button (available in Phase 4)."
    override val parameterSchema = JsonObject(
        mapOf("type" to JsonPrimitive("object"), "properties" to JsonObject(emptyMap()))
    )
    override suspend fun execute(parameters: JsonObject) =
        ToolResult(false, "Back navigation needs the accessibility service, coming in Phase 4.")
}
