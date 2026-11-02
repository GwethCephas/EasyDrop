package com.cephcoding.easydrop.core.transfer.model

/**
 * Centralizes the knobs the milestone spec calls out as needing to be easy to benchmark —
 * chunk size in particular (default ~1 MiB, swap to 2/4 MiB to compare).
 */
data class TransferTuning(
    val chunkSizeBytes: Int = 1 * 1024 * 1024,
    val maxConcurrentTransfers: Int = 2,
    val acceptancePollIntervalMillis: Long = 1_000L,
    val acceptancePollTimeoutMillis: Long = 5 * 60_000L
)
