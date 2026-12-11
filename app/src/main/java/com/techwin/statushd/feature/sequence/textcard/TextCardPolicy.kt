package com.techwin.statushd.feature.sequence.textcard

sealed interface TextCardValidationResult {
    data class Valid(val normalizedTitle: String) : TextCardValidationResult
    data object EmptyTitle : TextCardValidationResult
    data object TooLong : TextCardValidationResult
    data object TooManyLines : TextCardValidationResult
    data object UnsupportedControlCharacter : TextCardValidationResult
}

object TextCardPolicy {
    const val MAX_LENGTH = 80
    const val MAX_LINES = 3
    const val MAX_DECK_TEXT_CARDS = 10
    const val TOTAL_DECK_CAPACITY = 20

    fun validateTitle(title: String): TextCardValidationResult {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return TextCardValidationResult.EmptyTitle

        var i = 0
        while (i < trimmed.length) {
            val cp = trimmed.codePointAt(i)
            if (Character.isISOControl(cp) && cp != '\n'.code) {
                return TextCardValidationResult.UnsupportedControlCharacter
            }
            i += Character.charCount(cp)
        }

        val collapsed = trimmed.replace(Regex("\\n{3,}"), "\n\n")

        val codePointCount = collapsed.codePointCount(0, collapsed.length)
        if (codePointCount > MAX_LENGTH) return TextCardValidationResult.TooLong

        val lines = collapsed.split('\n')
        if (lines.size > MAX_LINES) return TextCardValidationResult.TooManyLines

        return TextCardValidationResult.Valid(collapsed)
    }
}
