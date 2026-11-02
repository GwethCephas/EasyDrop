package com.cephcoding.easydrop.core.transfer.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TransferStateMachineTest {

    private val validEdges = mapOf(
        TransferState.QUEUED to setOf(TransferState.CONNECTING, TransferState.CANCELLED),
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
        TransferState.VERIFYING to setOf(TransferState.COMPLETED, TransferState.FAILED),
        TransferState.COMPLETED to emptySet(),
        TransferState.FAILED to emptySet(),
        TransferState.CANCELLED to emptySet()
    )

    @Test
    fun `every documented valid edge is accepted`() {
        for ((from, allowedTargets) in validEdges) {
            for (to in allowedTargets) {
                assertEquals("$from -> $to should be legal", to, TransferStateMachine.transition(from, to))
            }
        }
    }

    @Test
    fun `every edge not in the table is rejected`() {
        for (from in TransferState.entries) {
            val allowed = validEdges.getValue(from)
            for (to in TransferState.entries) {
                if (to in allowed) continue
                assertNull("$from -> $to should be illegal", TransferStateMachine.transition(from, to))
            }
        }
    }

    @Test
    fun `a cancelled transfer can never become completed`() {
        assertNull(TransferStateMachine.transition(TransferState.CANCELLED, TransferState.COMPLETED))
    }

    @Test
    fun `terminal states have no outgoing edges`() {
        assertTrue(TransferStateMachine.isTerminal(TransferState.COMPLETED))
        assertTrue(TransferStateMachine.isTerminal(TransferState.FAILED))
        assertTrue(TransferStateMachine.isTerminal(TransferState.CANCELLED))
        assertTrue(!TransferStateMachine.isTerminal(TransferState.TRANSFERRING))
    }
}
