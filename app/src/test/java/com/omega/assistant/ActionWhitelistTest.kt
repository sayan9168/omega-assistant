package com.omega.assistant

import com.omega.assistant.brain.ActionType
import com.omega.assistant.safety.ActionWhitelist
import com.omega.assistant.safety.ConfirmationManager
import com.omega.assistant.safety.ConfirmationResult
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ActionWhitelistTest {
    @Test fun rejectsNonLocalActionType() {
        assertFalse(ActionWhitelist.check(ActionType.RESPOND_TEXT, "flashlight", obj("on" to true)).allowed)
    }

    @Test fun rejectsUnknownTool() {
        assertFalse(ActionWhitelist.check(ActionType.LOCAL_TOOL, "send_money", JsonObject(emptyMap())).allowed)
    }

    @Test fun acceptsFlashlightWithBoolean() {
        assertTrue(ActionWhitelist.check(ActionType.LOCAL_TOOL, "flashlight", obj("on" to true)).allowed)
    }

    @Test fun rejectsFlashlightWithoutBoolean() {
        assertFalse(ActionWhitelist.check(ActionType.LOCAL_TOOL, "flashlight", JsonObject(emptyMap())).allowed)
    }

    @Test fun malformedFlashlightParameterIsRejectedWithoutThrowing() {
        val malformed = kotlinx.serialization.json.buildJsonObject {
            put("on", kotlinx.serialization.json.buildJsonObject { put("nested", true) })
        }
        assertFalse(ActionWhitelist.check(ActionType.LOCAL_TOOL, "flashlight", malformed).allowed)
    }

    @Test fun acceptsSafeHttpsUrl() {
        assertTrue(ActionWhitelist.check(ActionType.LOCAL_TOOL, "launch_intent", obj("action" to "open_url", "url" to "https://example.com")).allowed)
    }

    @Test fun rejectsJavascriptUrl() {
        assertFalse(ActionWhitelist.check(ActionType.LOCAL_TOOL, "launch_intent", obj("action" to "open_url", "url" to "javascript:alert(1)")).allowed)
    }

    @Test fun rejectsUnlistedLaunchAction() {
        assertFalse(ActionWhitelist.check(ActionType.LOCAL_TOOL, "launch_intent", obj("action" to "uninstall")).allowed)
    }

    @Test fun validatesAlarmRange() {
        assertTrue(ActionWhitelist.check(ActionType.LOCAL_TOOL, "launch_intent", obj("action" to "set_alarm", "hour" to 8, "minute" to 15)).allowed)
        assertFalse(ActionWhitelist.check(ActionType.LOCAL_TOOL, "launch_intent", obj("action" to "set_alarm", "hour" to 25, "minute" to 15)).allowed)
    }

    @Test fun dialAlwaysNeedsConfirmation() {
        assertTrue(ActionWhitelist.requiresConfirmation("launch_intent", obj("action" to "dial")))
        assertFalse(ActionWhitelist.requiresConfirmation("launch_intent", obj("action" to "open_url")))
    }

    @Test fun screenClickAndInputAlwaysNeedConfirmation() {
        assertTrue(ActionWhitelist.requiresConfirmation("accessibility_click", obj("node_id" to 2)))
        assertTrue(ActionWhitelist.requiresConfirmation("accessibility_input", obj("node_id" to 2, "text" to "Hello")))
    }

    @Test fun sensitiveTextIsBlockedBeforeToolRuns() {
        assertFalse(ActionWhitelist.check(
            ActionType.LOCAL_TOOL,
            "accessibility_input",
            obj("node_id" to 2, "text" to "1234")
        ).allowed)
    }

    private fun obj(vararg pairs: Pair<String, Any>): JsonObject = buildJsonObject {
        for ((key, value) in pairs) when (value) {
            is String -> put(key, value)
            is Int -> put(key, value)
            is Boolean -> put(key, value)
        }
    }
}

class ConfirmationManagerTest {
    @Test fun exactYesApprovesAndConsumesRequest() {
        val manager = ConfirmationManager()
        manager.request("launch_intent", JsonObject(emptyMap()), "Open the dial screen?")
        assertEquals(ConfirmationResult.APPROVED, manager.answer("YES"))
        assertEquals(ConfirmationResult.NO_PENDING, manager.answer("yes"))
    }

    @Test fun anythingOtherThanExactYesIsDenied() {
        for (answer in listOf("no", "yeah", "yes please", "", " ", "timeout")) {
            val manager = ConfirmationManager()
            manager.request("launch_intent", JsonObject(emptyMap()), "Confirm?")
            assertEquals("answer=$answer", ConfirmationResult.DENIED, manager.answer(answer))
        }
    }

    @Test fun silenceAndCancellationFailClosed() {
        val manager = ConfirmationManager()
        manager.request("launch_intent", JsonObject(emptyMap()), "Confirm?")
        assertEquals(ConfirmationResult.DENIED, manager.answer(null))
        manager.request("launch_intent", JsonObject(emptyMap()), "Confirm?")
        manager.cancel()
        assertEquals(ConfirmationResult.NO_PENDING, manager.answer("yes"))
    }
}
