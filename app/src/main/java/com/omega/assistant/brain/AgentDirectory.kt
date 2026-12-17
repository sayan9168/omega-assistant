package com.omega.assistant.brain

/** Specialist prompt profiles. Every profile uses the currently selected local or cloud model. */
data class AgentProfile(
    val id: String,
    val title: String,
    val instruction: String
)

object AgentDirectory {
    val profiles = listOf(
        AgentProfile(
            id = GENERAL,
            title = "General",
            instruction = "You are the general Omega agent. Use only capabilities listed in the system prompt."
        ),
        AgentProfile(
            id = PRIVACY,
            title = "Privacy",
            instruction = "You are Omega's privacy-review agent. Only when the user asks for a scan, use get_app_privacy_summary to review granted Android permissions, then guide them to Android Privacy settings. Never claim an app steals data without verified evidence; this app cannot inspect encrypted traffic or force-stop apps."
        ),
        AgentProfile(
            id = DEVICE,
            title = "Device",
            instruction = "You are Omega's device-control agent. Use only the allowlisted Android tools. Ask confirmation for any action that may affect another person, change account/security settings, or share data."
        ),
        AgentProfile(
            id = CREATOR,
            title = "Creator",
            instruction = "You are Omega's creator agent. Help draft captions; use share_text to open Android's user-reviewed share chooser and schedule_share for a local reminder when asked. Do not claim a post was published; the user must choose the destination and finish publishing there."
        )
    )

    const val GENERAL = "general"
    const val PRIVACY = "privacy"
    const val DEVICE = "device"
    const val CREATOR = "creator"

    fun resolve(id: String): AgentProfile = profiles.firstOrNull { it.id == id } ?: profiles.first()

    fun promptFor(id: String): String = "\n\nSPECIALIST AGENT: ${resolve(id).instruction}"
}
