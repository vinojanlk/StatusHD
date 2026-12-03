package com.techwin.statushd

object BatchResultSummaryPolicy {
    fun compute(snapshot: BatchPhotoQueueSnapshot, stringResolver: (Int) -> String): BatchResultSummary {
        var preparedCount = 0
        var failedCount = 0
        var skippedCount = 0
        var incompleteCount = 0

        val uniqueOutputs = mutableSetOf<String>()
        val failures = mutableListOf<BatchFailureSummary>()

        var totalPreparedBytes = 0L
        val totalOriginalBytes: Long? = null // Authoritative metadata for original bytes is not present in snapshot

        for (item in snapshot.items) {
            when (val status = item.status) {
                is BatchItemStatus.Done -> {
                    preparedCount++
                    val outId = status.outputData.outputIdentifier
                    if (outId.isNotBlank()) {
                        if (uniqueOutputs.add(outId)) {
                            try {
                                totalPreparedBytes = Math.addExact(totalPreparedBytes, status.outputData.outputSize)
                            } catch (_: ArithmeticException) {
                                // Ignore on overflow
                            }
                        }
                    }
                }
                is BatchItemStatus.Failed -> {
                    failedCount++
                    failures.add(
                        BatchFailureSummary(
                            itemIndex = item.originalOrderIndex + 1,
                            safeReason = mapFailureToSafeReason(status.failureCategory, stringResolver)
                        )
                    )
                }
                is BatchItemStatus.Skipped -> {
                    skippedCount++
                }
                BatchItemStatus.Processing,
                BatchItemStatus.Waiting -> {
                    incompleteCount++
                }
            }
        }

        val uniqueOutputCount = uniqueOutputs.size
        val preparedBytes = if (uniqueOutputCount > 0) totalPreparedBytes else null
        
        var differenceBytes: Long? = null
        var differencePercent: Int? = null
        var outputLarger = false

        if (totalOriginalBytes != null && preparedBytes != null) {
            differenceBytes = preparedBytes - totalOriginalBytes
            outputLarger = differenceBytes > 0
            if (totalOriginalBytes > 0) {
                val diffAbs = Math.abs(differenceBytes)
                differencePercent = ((diffAbs * 100) / totalOriginalBytes).toInt()
            }
        }

        return BatchResultSummary(
            preparedCount = preparedCount,
            failedCount = failedCount,
            skippedCount = skippedCount,
            incompleteCount = incompleteCount,
            uniqueOutputCount = uniqueOutputCount,
            originalBytes = totalOriginalBytes,
            preparedBytes = preparedBytes,
            differenceBytes = differenceBytes,
            differencePercent = differencePercent,
            outputLarger = outputLarger,
            failures = failures.toList()
        )
    }

    private fun mapFailureToSafeReason(failure: PhotoProcessingFailure, stringResolver: (Int) -> String): String {
        val resId = when (failure) {
            PhotoProcessingFailure.SourceUnavailable -> R.string.batch_failure_source_unavailable
            PhotoProcessingFailure.UnsupportedFormat -> R.string.batch_failure_unsupported
            PhotoProcessingFailure.SourceTooLarge -> R.string.batch_failure_too_large
            PhotoProcessingFailure.OutOfMemory -> R.string.batch_failure_out_of_memory
            PhotoProcessingFailure.SaveFailed -> R.string.batch_failure_save_failed
            is PhotoProcessingFailure.ProcessingFailed -> R.string.batch_failure_processing
            PhotoProcessingFailure.Canceled -> R.string.batch_failure_canceled
        }
        return stringResolver(resId)
    }
}

