package com.omega.assistant.tools

import android.content.Context
import com.omega.assistant.brain.ActionType
import com.omega.assistant.brain.LlmSettings
import com.omega.assistant.safety.ActionWhitelist
import kotlinx.serialization.json.JsonObject

/**
 * Holds every tool Omega may call and renders the tool list that is injected
 * into the system prompt at `{{TOOLS_INJECTED_BY_APP}}`.
 *
 * The registry only looks tools up and runs them. Safety decisions (whitelist,
 * confirmation) live in `safety/` and are enforced by the ViewModel before
 * [execute] is ever reached.
 */
class ToolRegistry(private val tools: List<Tool>) {

    fun get(name: String?): Tool? = tools.firstOrNull { it.name == name }

    /** Text injected into the system prompt. */
    fun toolDescriptions(): String =
        tools.joinToString("\n") { tool ->
            "- ${tool.name}: ${tool.description} Parameters: ${tool.parameterSchema}"
        }

    /** Run a tool by name. Unknown names and tool errors become readable results. */
    suspend fun execute(
        name: String?,
        parameters: JsonObject,
        actionType: String = ActionType.LOCAL_TOOL
    ): ToolResult {
        // Defense in depth: the registry itself refuses calls not approved by
        // the code-owned whitelist, even if a caller forgets to check first.
        val decision = ActionWhitelist.check(actionType, name, parameters)
        if (!decision.allowed) return ToolResult(false, decision.reason)
        val tool = get(name)
            ?: return ToolResult(false, "I don't know a tool called '${name ?: "nothing"}'.")
        return try {
            tool.execute(parameters)
        } catch (error: Exception) {
            ToolResult(
                false,
                "The ${tool.name} tool failed: ${error.localizedMessage ?: "unknown error"}"
            )
        }
    }

    companion object {
        /** Standard-intent and opt-in accessibility tools. */
        fun default(context: Context, settings: LlmSettings): ToolRegistry {
            val app = context.applicationContext
            return ToolRegistry(
                listOf(
                    LaunchIntentTool(app),
                    FlashlightTool(app),
                    GetScreenContextTool(),
                    AccessibilityClickTool(),
                    AccessibilityInputTool(),
                    AccessibilityScrollTool(),
                    AccessibilitySwipeTool(),
                    AccessibilityBackTool(),
                    AccessibilityHomeTool(),
                    ShareTextTool(app, settings),
                    ScheduleShareTool(app, settings),
                    GetAppPrivacySummaryTool(app)
                )
            )
        }
    }
}
