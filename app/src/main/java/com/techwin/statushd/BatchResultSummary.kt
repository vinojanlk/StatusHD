package com.techwin.statushd

data class BatchFailureSummary(
    val itemIndex: Int,
    val safeReason: String
)

data class BatchResultSummary(
    val preparedCount: Int,
    val failedCount: Int,
    val skippedCount: Int,
    val incompleteCount: Int,
    val uniqueOutputCount: Int,
    val originalBytes: Long?,
    val preparedBytes: Long?,
    val differenceBytes: Long?,
    val differencePercent: Int?,
    val outputLarger: Boolean,
    val failures: List<BatchFailureSummary>
)
