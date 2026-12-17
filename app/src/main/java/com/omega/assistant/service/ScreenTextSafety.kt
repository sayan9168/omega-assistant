package com.omega.assistant.service

/** Pure helpers that keep secrets and sensitive screen text out of model context. */
object ScreenTextSafety {
    private val sensitiveLabel = Regex(
        "(?i)\\b(password|passcode|pin|one[ -]?time|otp|verification code|security code|cvv|cvc|card number|credit card|debit card|account number|id number|identity number|national id)\\b"
    )
    // Treat even short 4-digit runs as possible OTP/PINs; conservative by design.
    private val longDigitRun = Regex("(?<!\\d)(?:\\d[ -]?){4,20}(?!\\d)")
    private val otpLike = Regex("(?i)\\b(?:otp|code|verification)\\s*[:#-]?\\s*\\d{4,8}\\b")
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
    fun redact(value: String): String = otpLike.replace(value, "[REDACTED]")
        .let { longDigitRun.replace(it, "[REDACTED]") }
        .let { mixedIdentifier.replace(it, "[REDACTED]") }

    /** Escape delimiters/control chars before placing UI text inside the data wrapper. */
    fun sanitizeScreenLabel(value: String): String = redact(value)
        .replace(Regex("[\\r\\n\\t]+"), " ")
        .replace("<", "‹")
        .replace(">", "›")
        .replace(Regex("\\s{2,}"), " ")
        .trim()

    /** Only explicitly safe text can be typed into a node. */
    fun mayType(value: String): Boolean =
        value.isNotBlank() && !isSensitiveLabel(value) &&
            !otpLike.containsMatchIn(value) && !longDigitRun.containsMatchIn(value) &&
            !mixedIdentifier.containsMatchIn(value)
}
