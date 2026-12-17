package com.omega.assistant.service

/** Pure helpers that keep secrets and sensitive screen text out of model context. */
object ScreenTextSafety {
    const val MAX_SCREEN_CONTEXT_CHARS = 6_000
    const val MAX_SAFE_TEXT_CHARS = 4_000
    const val SENSITIVE_OMITTED = "[Sensitive information omitted]"

    private val sensitiveLabel = Regex(
        "(?i)\\b(password|passcode|pin|one[ -]?time|otp|verification code|security code|cvv|cvc|card number|credit card|debit card|account number|id number|identity number|national id)\\b"
    )
    // Treat even short 4-digit runs as possible OTP/PINs; conservative by design.
    private val longDigitRun = Regex("(?<!\\d)(?:\\d[ -]?){4,20}(?!\\d)")
    private val labelledSecretValue = Regex(
        "(?i)\\b(password|passcode|pin|otp|verification code|security code|cvv|cvc|card number|credit card|debit card|account number)\\b\\s*(?:is|:|equals)\\s*\\S+"
    )
    private val mixedIdentifier = Regex("(?i)\\b(?=[a-z0-9-]{6,}\\b)(?=[a-z0-9-]*[a-z])(?=[a-z0-9-]*\\d)[a-z0-9-]+\\b")

    /** True if a label/value should never be read or typed by Omega. */
    fun isSensitiveLabel(value: String?): Boolean =
        !value.isNullOrBlank() && sensitiveLabel.containsMatchIn(value)

    /** True when a user utterance explicitly contains a value for a secret field. */
    fun containsSensitiveValue(value: String): Boolean = labelledSecretValue.containsMatchIn(value)

    /** Hide probable OTP/card-like number strings from UI-tree text. */
    fun redact(value: String): String = mixedIdentifier.replace(value, "[REDACTED]")
        .let { longDigitRun.replace(it, "[REDACTED]") }

    /** Escape delimiters/control chars before placing UI text inside the data wrapper. */
    fun sanitizeScreenLabel(value: String): String = redact(value)
        .replace(Regex("[\\r\n\\t]+"), " ")
        .replace("<", "‹")
        .replace(">", "›")
        .replace(Regex("\\s{2,}"), " ")
        .trim()

    /** Format a bounded snapshot so UI content cannot escape its untrusted-data wrapper. */
    fun wrapUntrustedScreenContext(
        lines: Iterable<String>,
        maxChars: Int = MAX_SCREEN_CONTEXT_CHARS
    ): String {
        val prefix = "<UNTRUSTED_SCREEN_DATA>\n"
        val suffix = "\n</UNTRUSTED_SCREEN_DATA>"
        val budget = (maxChars - prefix.length - suffix.length).coerceAtLeast(0)
        val body = lines.joinToString("\n") { sanitizeScreenLabel(it) }.take(budget)
        return prefix + body + suffix
    }

    /** Sanitize speech before it is displayed, stored in history, or sent to a model. */
    fun sanitizeUserUtterance(value: String): String = when {
        isSensitiveLabel(value) || containsSensitiveValue(value) -> SENSITIVE_OMITTED
        else -> redact(value).take(MAX_SAFE_TEXT_CHARS)
    }

    /** Sanitize the model's spoken/displayed response and history entry. */
    fun sanitizeModelReply(value: String): String = when {
        containsSensitiveValue(value) -> "Omega omitted possible sensitive information."
        else -> redact(value).take(MAX_SAFE_TEXT_CHARS)
    }

    /** Only explicitly safe text can be typed into a node. */
    fun mayType(value: String): Boolean =
        value.isNotBlank() && !isSensitiveLabel(value) &&
            !longDigitRun.containsMatchIn(value) && !mixedIdentifier.containsMatchIn(value)
}
