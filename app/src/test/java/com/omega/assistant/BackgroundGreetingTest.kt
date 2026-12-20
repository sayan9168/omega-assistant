package com.omega.assistant

import com.omega.assistant.service.BackgroundGreeting
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackgroundGreetingTest {
    @Test
    fun `answers common English and transliterated greetings`() {
        val expected = "Hello! Omega is here. What can I help you with?"
        assertEquals(expected, BackgroundGreeting.replyTo("hello"))
        assertEquals(expected, BackgroundGreeting.replyTo("Hi!"))
        assertEquals(expected, BackgroundGreeting.replyTo("HEY Omega"))
        assertEquals(expected, BackgroundGreeting.replyTo("Namaste Omega"))
    }

    @Test
    fun `answers Bengali greetings in Bengali`() {
        assertEquals("হ্যালো! ওমেগা শুনছে। কীভাবে সাহায্য করতে পারি?", BackgroundGreeting.replyTo("হ্যালো"))
    }

    @Test
    fun `answers Hindi greetings in Hindi`() {
        assertEquals("नमस्ते! ओमेगा सुन रहा है। मैं आपकी कैसे मदद कर सकता हूँ?", BackgroundGreeting.replyTo("नमस्ते"))
    }

    @Test
    fun `does not pretend to process general commands in background`() {
        assertNull(BackgroundGreeting.replyTo("What is the weather today?"))
    }
}
