package com.example.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StopDelayMathTest {

    private val hour = 60L * 60_000L
    private val delay = 24 * hour

    private fun clock(wall: Long, elapsed: Long, boot: Int = 7) = GateClock(wall, elapsed, boot)

    @Test
    fun `no delay configured means the action is open`() {
        val state = StopDelayMath.evaluate(0L, null, 0L, clock(0, 0))
        assertEquals(StopGateState.Open, state)
        assertTrue(state.canConfirm)
    }

    @Test
    fun `nothing requested is idle and cannot confirm`() {
        val state = StopDelayMath.evaluate(delay, null, delay, clock(0, 0))
        assertEquals(StopGateState.Idle, state)
        assertFalse(state.canConfirm)
    }

    @Test
    fun `waiting then ready then expired`() {
        val req = clock(1_000, 5_000)
        val waiting = StopDelayMath.evaluate(delay, req, delay, clock(1_000 + hour, 5_000 + hour))
        assertEquals(StopGateState.Waiting(delay - hour), waiting)
        assertFalse(waiting.canConfirm)

        val ready = StopDelayMath.evaluate(delay, req, delay, clock(0, 5_000 + delay + 10 * 60_000L))
        assertTrue(ready is StopGateState.Ready)
        assertTrue(ready.canConfirm)

        val expired = StopDelayMath.evaluate(delay, req, delay, clock(0, 5_000 + delay + 2 * hour))
        assertEquals(StopGateState.Idle, expired)
    }

    @Test
    fun `moving the wall clock forward does not shorten the wait within the same boot`() {
        val req = clock(wall = 1_000, elapsed = 5_000, boot = 3)
        // The person sets the date a week ahead; only one hour really passed.
        val now = clock(wall = 1_000 + 7 * 24 * hour, elapsed = 5_000 + hour, boot = 3)
        val state = StopDelayMath.evaluate(delay, req, delay, now)
        assertEquals(StopGateState.Waiting(delay - hour), state)
    }

    @Test
    fun `after a reboot only the wall clock counts and going back never shortens`() {
        val req = clock(wall = 10 * hour, elapsed = 5_000, boot = 3)
        // New boot: elapsed counter restarted. Clock moved backwards -> no time passed.
        val backwards = StopDelayMath.evaluate(delay, req, delay, clock(wall = 2 * hour, elapsed = 100, boot = 4))
        assertEquals(StopGateState.Waiting(delay), backwards)
        // Honest reboot after 25 hours of wall time.
        val honest = StopDelayMath.evaluate(delay, req, delay, clock(wall = 35 * hour, elapsed = 100, boot = 4))
        assertTrue(honest is StopGateState.Ready)
    }

    @Test
    fun `lowering the setting does not shorten a wait already running`() {
        val req = clock(0, 0)
        // Setting is now 15 minutes, but the request was made under 24 hours.
        val state = StopDelayMath.evaluate(15 * 60_000L, req, delay, clock(0, hour))
        assertEquals(StopGateState.Waiting(delay - hour), state)
    }
}
