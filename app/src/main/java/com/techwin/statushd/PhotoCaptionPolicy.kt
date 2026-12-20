package com.techwin.statushd

object PhotoCaptionPolicy {
    const val MAX_CODE_POINTS = 200
    const val MAX_LINES = 4
    const val MIN_SIZE_FRACTION = 0.03f
    const val DEFAULT_SIZE_FRACTION = 0.05f
    const val MAX_SIZE_FRACTION = 0.10f

    fun validateText(text: String): PhotoCaptionValidation {
        if (text.isBlank()) return PhotoCaptionValidation.EMPTY_CAPTION

        val codePointCount = text.codePointCount(0, text.length)
        if (codePointCount > MAX_CODE_POINTS) return PhotoCaptionValidation.TOO_LONG

        val lineCount = text.split('\n', '\r').count()
        if (lineCount > MAX_LINES) return PhotoCaptionValidation.TOO_MANY_LINES

        for (i in text.indices) {
            val char = text[i]
            if (char.isISOControl() && char != '\n' && char != '\r' && char != '\t') {
                return PhotoCaptionValidation.UNSUPPORTED_CHARACTER
            }
        }

        return PhotoCaptionValidation.VALID
    }

    fun applyCasing(text: String, style: PhotoCaptionStyle): String {
        return when (style) {
            PhotoCaptionStyle.SIGNAL -> text.uppercase()
            PhotoCaptionStyle.JOURNAL, PhotoCaptionStyle.TERMINAL -> text
        }
    }

    fun clampSizeFraction(sizeFraction: Float): Float {
        return sizeFraction.coerceIn(MIN_SIZE_FRACTION, MAX_SIZE_FRACTION)
    }
}
