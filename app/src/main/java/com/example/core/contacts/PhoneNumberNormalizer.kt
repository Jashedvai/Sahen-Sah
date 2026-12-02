package com.example.core.contacts

import androidx.compose.runtime.Immutable

@Immutable
data class NormalizedPhoneResult(
    val rawDisplay: String,
    val normalizedKey: String,
    val isValid: Boolean,
    val isBangladesh: Boolean,
    val messagingDigits: String
)

/**
 * Normalizes and validates phone numbers for duplicate detection and messaging handoff
 * while preserving the original formatted display string.
 *
 * Bangladesh rules:
 * - Local mobile numbers starting with `01[3-9]` (11 digits) normalize to `+8801XXXXXXXXX`.
 * - `+88001XXXXXXXXX`, `008801XXXXXXXXX`, or `8801XXXXXXXXX` normalize to `+8801XXXXXXXXX`.
 * - Distinct international E.164 numbers (e.g. `+1...`, `+44...`) retain their country code so
 *   numbers from different countries never collide.
 */
object PhoneNumberNormalizer {

    fun normalize(input: String?): NormalizedPhoneResult {
        val raw = input?.trim().orEmpty()
        if (raw.isEmpty()) {
            return NormalizedPhoneResult(
                rawDisplay = "",
                normalizedKey = "",
                isValid = false,
                isBangladesh = false,
                messagingDigits = ""
            )
        }

        // Reject strings containing alphabetic characters or unexpected symbols
        for (ch in raw) {
            val allowed = ch.isDigit() || ch == '+' || ch == ' ' || ch == '-' || ch == '(' || ch == ')' || ch == '.'
            if (!allowed) {
                return NormalizedPhoneResult(
                    rawDisplay = raw,
                    normalizedKey = "",
                    isValid = false,
                    isBangladesh = false,
                    messagingDigits = ""
                )
            }
        }

        val sb = StringBuilder(raw.length)
        var sawPlus = false
        for ((index, ch) in raw.withIndex()) {
            when {
                ch == '+' -> {
                    // '+' is only valid as the leading character
                    if (index == 0 && !sawPlus) {
                        sb.append('+')
                        sawPlus = true
                    } else {
                        return invalidResult(raw)
                    }
                }
                ch.isDigit() -> sb.append(ch)
            }
        }

        var compact = sb.toString()
        if (compact.startsWith("00") && compact.length > 4) {
            compact = "+" + compact.drop(2)
        }

        val digitsOnly = if (compact.startsWith("+")) compact.drop(1) else compact
        if (digitsOnly.length < 6 || digitsOnly.length > 15) {
            return invalidResult(raw)
        }

        // Bangladesh normalization
        if (compact.startsWith("+880")) {
            val rest = compact.drop(4)
            val canonicalRest = when {
                rest.startsWith("01") && rest.length == 11 && isValidBdOperatorDigit(rest[2]) -> rest.drop(1)
                rest.startsWith("1") && rest.length == 10 && isValidBdOperatorDigit(rest[1]) -> rest
                rest.length in 7..11 -> rest
                else -> return invalidResult(raw)
            }
            val normalized = "+880$canonicalRest"
            return NormalizedPhoneResult(
                rawDisplay = raw,
                normalizedKey = normalized,
                isValid = true,
                isBangladesh = true,
                messagingDigits = normalized.drop(1)
            )
        }

        if (!compact.startsWith("+") && compact.startsWith("880") && compact.length >= 12) {
            val rest = compact.drop(3)
            val canonicalRest = when {
                rest.startsWith("01") && rest.length == 11 && isValidBdOperatorDigit(rest[2]) -> rest.drop(1)
                rest.startsWith("1") && rest.length == 10 && isValidBdOperatorDigit(rest[1]) -> rest
                else -> null
            }
            if (canonicalRest != null) {
                val normalized = "+880$canonicalRest"
                return NormalizedPhoneResult(
                    rawDisplay = raw,
                    normalizedKey = normalized,
                    isValid = true,
                    isBangladesh = true,
                    messagingDigits = normalized.drop(1)
                )
            }
        }

        if (!compact.startsWith("+") && compact.startsWith("01")) {
            return if (compact.length == 11 && isValidBdOperatorDigit(compact[2])) {
                val normalized = "+880${compact.drop(1)}"
                NormalizedPhoneResult(
                    rawDisplay = raw,
                    normalizedKey = normalized,
                    isValid = true,
                    isBangladesh = true,
                    messagingDigits = normalized.drop(1)
                )
            } else {
                invalidResult(raw)
            }
        }

        // International E.164 (non-Bangladesh) keeps explicit +<countryCode><subscriber>
        if (compact.startsWith("+")) {
            if (digitsOnly.length < 7) return invalidResult(raw)
            return NormalizedPhoneResult(
                rawDisplay = raw,
                normalizedKey = compact,
                isValid = true,
                isBangladesh = false,
                messagingDigits = digitsOnly
            )
        }

        // Domestic/other number without country code (never merged with +country numbers)
        return NormalizedPhoneResult(
            rawDisplay = raw,
            normalizedKey = digitsOnly,
            isValid = true,
            isBangladesh = false,
            messagingDigits = digitsOnly
        )
    }

    fun normalizedKeyOrEmpty(input: String?): String = normalize(input).normalizedKey

    fun areEquivalent(first: String?, second: String?): Boolean {
        val a = normalize(first)
        val b = normalize(second)
        return a.isValid && b.isValid && a.normalizedKey == b.normalizedKey
    }

    fun whatsappDigits(input: String?): String {
        val res = normalize(input)
        return if (res.isValid) res.messagingDigits else input.orEmpty().filter { it.isDigit() }
    }

    fun initials(name: String?): String {
        val parts = name?.trim().orEmpty().split(Regex("\\s+")).filter { it.isNotBlank() }
        return when {
            parts.isEmpty() -> "?"
            parts.size == 1 -> parts[0].take(2).uppercase()
            else -> "${parts.first().first()}${parts.last().first()}".uppercase()
        }
    }

    private fun isValidBdOperatorDigit(ch: Char): Boolean = ch in '3'..'9'

    private fun invalidResult(raw: String) = NormalizedPhoneResult(
        rawDisplay = raw,
        normalizedKey = "",
        isValid = false,
        isBangladesh = false,
        messagingDigits = ""
    )
}
