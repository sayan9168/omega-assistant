package com.omega.assistant

import com.omega.assistant.service.BackgroundGreeting
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackgroundGreetingTest {
    @Test
    fun `answers common greetings without launching the app`() {
        val expected = "Hello! Omega is here. What can I help you with?"
        assertEquals(expected, BackgroundGreeting.replyTo("hello"))
        assertEquals(expected, BackgroundGreeting.replyTo("Hi!"))
        assertEquals(expected, BackgroundGreeting.replyTo("HEY Omega"))
        assertEquals(expected, BackgroundGreeting.replyTo("Namaste Omega"))
    }

    @Test
    fun `does not pretend to process general commands in background`() {
        assertNull(BackgroundGreeting.replyTo("What is the weather today?"))
    }
}
