package com.techwin.statushd

import kotlin.math.abs
import kotlin.math.roundToInt

object ProofFactsCalculator {
    fun calculate(
        sourceWidth: Int?,
        sourceHeight: Int?,
        sourceBytes: Long?,
        outputWidth: Int?,
        outputHeight: Int?,
        outputBytes: Long?,
        modeLabel: String
    ): ProofFacts {
        val validSourceWidth = sourceWidth?.takeIf { it > 0 }
        val validSourceHeight = sourceHeight?.takeIf { it > 0 }
        val validSourceBytes = sourceBytes?.takeIf { it > 0L }

        val validOutputWidth = outputWidth?.takeIf { it > 0 }
        val validOutputHeight = outputHeight?.takeIf { it > 0 }
        val validOutputBytes = outputBytes?.takeIf { it > 0L }

        val differenceBytes: Long?
        val differencePercent: Int?
        val outputLarger: Boolean

        if (validSourceBytes != null && validOutputBytes != null) {
            val diff = validOutputBytes - validSourceBytes
            differenceBytes = diff
            differencePercent = ((abs(diff).toDouble() / validSourceBytes.toDouble()) * 100.0)
                .roundToInt()
            outputLarger = diff > 0L
        } else {
            differenceBytes = null
            differencePercent = null
            outputLarger = false
        }

        var isCropped = false
        if (validSourceWidth != null && validSourceHeight != null && validOutputWidth != null && validOutputHeight != null) {
            val sourceAspect = validSourceWidth.toDouble() / validSourceHeight.toDouble()
            val outputAspect = validOutputWidth.toDouble() / validOutputHeight.toDouble()
            if (abs(sourceAspect - outputAspect) > 0.02) {
                isCropped = true
            }
        }

        return ProofFacts(
            sourceWidth = validSourceWidth,
            sourceHeight = validSourceHeight,
            sourceBytes = validSourceBytes,
            outputWidth = validOutputWidth,
            outputHeight = validOutputHeight,
            outputBytes = validOutputBytes,
            modeLabel = modeLabel,
            differenceBytes = differenceBytes,
            differencePercent = differencePercent,
            outputLarger = outputLarger,
            isCropped = isCropped
        )
    }
}
