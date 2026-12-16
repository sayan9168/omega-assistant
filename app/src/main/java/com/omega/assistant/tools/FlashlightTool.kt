package com.omega.assistant.tools

import android.content.Context
import android.hardware.camera2.CameraManager
import android.os.Build
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** Toggle the device torch using the standard CameraManager API. */
class FlashlightTool(private val app: Context) : Tool {
    override val name = "flashlight"
    override val description = "Turn the phone flashlight on or off. Parameters: {\"on\": true|false}."
    override val parameterSchema: JsonObject = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") { putJsonObject("on") { put("type", "boolean") } }
        put("required", kotlinx.serialization.json.buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive("on")) })
    }

    override suspend fun execute(parameters: JsonObject): ToolResult {
        return try {
        val on = parameters["on"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull()
            ?: return ToolResult(false, "Specify flashlight parameter on as true or false.")
        val manager = app.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            ?: return ToolResult(false, "Flashlight control isn't available on this device.")
        val cameraId = manager.cameraIdList.firstOrNull { id ->
            manager.getCameraCharacteristics(id)
                .get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: return ToolResult(false, "This device doesn't have a flashlight.")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            manager.setTorchMode(cameraId, on)
            ToolResult(true, if (on) "Flashlight on." else "Flashlight off.")
        } else {
            ToolResult(false, "Flashlight control needs Android 6.0 or newer.")
        }
    } catch (error: SecurityException) {
        ToolResult(false, "Android blocked flashlight access. Enable Camera permission in App Settings, then try again.")
    } catch (error: Exception) {
        ToolResult(false, "Could not change the flashlight: ${error.localizedMessage ?: "try again"}")
        }
    }
}
