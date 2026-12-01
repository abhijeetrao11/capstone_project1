package com.disastermesh.app.util

import java.util.UUID

object SosValidator {
    const val MAX_WORDS = 20

    fun countWords(input: String): Int {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return 0
        return trimmed.split(Regex("\\s+")).size
    }

    fun validateMessage(input: String): ValidationResult {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) {
            return ValidationResult(
                isValid = false,
                wordCount = 0,
                errorMessage = "Emergency message cannot be empty."
            )
        }
        val words = countWords(trimmed)
        if (words > MAX_WORDS) {
            return ValidationResult(
                isValid = false,
                wordCount = words,
                errorMessage = "Emergency message must not exceed $MAX_WORDS words ($words entered)."
            )
        }
        return ValidationResult(
            isValid = true,
            wordCount = words,
            errorMessage = null
        )
    }

    fun generateAlertId(): String = UUID.randomUUID().toString()
}

data class ValidationResult(
    val isValid: Boolean,
    val wordCount: Int,
    val errorMessage: String?
)
