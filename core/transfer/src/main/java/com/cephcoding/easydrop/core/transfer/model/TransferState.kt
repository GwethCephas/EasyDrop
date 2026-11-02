package com.cephcoding.easydrop.core.transfer.model

enum class TransferState {
    QUEUED,
    CONNECTING,
    AWAITING_ACCEPTANCE,
    TRANSFERRING,
    PAUSED,
    INTERRUPTED,
    RETRYING,
    VERIFYING,
    COMPLETED,
    FAILED,
    CANCELLED
}

/**
 * Enforces the transfer state machine so an illegal transition (e.g. CANCELLED -> COMPLETED)
 * can never be silently applied. [transition] is the in-memory fast-fail check used while a
 * transfer is actively running; [TransferDao]'s `@Transaction` update methods re-check the same
 * table against the persisted row, since after process death the database is the sole authority.
 */
object TransferStateMachine {

    private val validTransitions: Map<TransferState, Set<TransferState>> = mapOf(
        TransferState.QUEUED to setOf(
            TransferState.CONNECTING,
            TransferState.CANCELLED
        ),
        TransferState.CONNECTING to setOf(
            TransferState.AWAITING_ACCEPTANCE,
            TransferState.TRANSFERRING,
            TransferState.FAILED,
            TransferState.CANCELLED,
            TransferState.INTERRUPTED
        ),
        TransferState.AWAITING_ACCEPTANCE to setOf(
            TransferState.TRANSFERRING,
            TransferState.FAILED,
            TransferState.CANCELLED,
            // A process restart while waiting on the other side's decision doesn't lose anything —
            // it's recoverable by re-polling /progress, same as any other interruption.
            TransferState.INTERRUPTED
        ),
        TransferState.TRANSFERRING to setOf(
            TransferState.PAUSED,
            TransferState.INTERRUPTED,
            TransferState.VERIFYING,
            TransferState.FAILED,
            TransferState.CANCELLED
        ),
        TransferState.PAUSED to setOf(
            TransferState.TRANSFERRING,
            TransferState.CANCELLED,
            // A pause that doesn't survive a process death is indistinguishable from an
            // interruption on restart — the reconciler folds it into the same resumable state.
            TransferState.INTERRUPTED
        ),
        TransferState.INTERRUPTED to setOf(
            TransferState.RETRYING,
            TransferState.CANCELLED,
            TransferState.FAILED
        ),
        TransferState.RETRYING to setOf(
            TransferState.CONNECTING,
            TransferState.TRANSFERRING,
            TransferState.FAILED,
            TransferState.CANCELLED
        ),
        TransferState.VERIFYING to setOf(
            TransferState.COMPLETED,
            TransferState.FAILED
        ),
        TransferState.COMPLETED to emptySet(),
        TransferState.FAILED to emptySet(),
        TransferState.CANCELLED to emptySet()
    )

    fun isValidTransition(current: TransferState, next: TransferState): Boolean =
        next in validTransitions.getValue(current)

    /** Returns [next] if the edge is legal, `null` otherwise. Callers must treat `null` as a logic error. */
    fun transition(current: TransferState, next: TransferState): TransferState? =
        if (isValidTransition(current, next)) next else null

    fun isTerminal(state: TransferState): Boolean = validTransitions.getValue(state).isEmpty()
}
