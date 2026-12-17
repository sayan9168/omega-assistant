package com.omega.assistant

import com.omega.assistant.service.foregroundServiceFailureMessage
import org.junit.Assert.assertTrue
import org.junit.Test

class ForegroundServiceFailureMessageTest {
    @Test fun securityFailurePointsToPermissionsAndRestart() {
        val message = foregroundServiceFailureMessage(SecurityException("denied"))
        assertTrue(message.contains("microphone and notification permissions"))
        assertTrue(message.contains("start it again"))
    }

    @Test fun otherFailureGivesSafeRecoverySteps() {
        val message = foregroundServiceFailureMessage(IllegalStateException("not allowed"))
        assertTrue(message.contains("Keep Omega open"))
        assertTrue(message.contains("permissions"))
    }
}
