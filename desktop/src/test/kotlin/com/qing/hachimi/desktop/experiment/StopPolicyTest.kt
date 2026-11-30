package com.qing.hachimi.desktop.experiment

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StopPolicyTest {

    @Test
    fun `three consecutive risk control responses pause the run`() {
        val policy = StopPolicy(maxConsecutive460 = 3, stopOnLoginRequired = false)
        assertNull(policy.evaluate(riskOutcome()))
        assertNull(policy.evaluate(riskOutcome()))
        assertEquals(StopDecision.CONSECUTIVE_RISK_CONTROL, policy.evaluate(riskOutcome()))
    }

    @Test
    fun `threshold is configurable`() {
        val policy = StopPolicy(maxConsecutive460 = 1, stopOnLoginRequired = false)
        assertEquals(StopDecision.CONSECUTIVE_RISK_CONTROL, policy.evaluate(riskOutcome()))
    }

    @Test
    fun `a normal response resets the consecutive counter`() {
        val policy = StopPolicy(maxConsecutive460 = 3, stopOnLoginRequired = false)
        policy.evaluate(riskOutcome())
        policy.evaluate(riskOutcome())
        assertNull(policy.evaluate(okOutcome(1)))
        assertNull(policy.evaluate(riskOutcome()))
        assertNull(policy.evaluate(riskOutcome()))
        assertEquals(StopDecision.CONSECUTIVE_RISK_CONTROL, policy.evaluate(riskOutcome()))
    }

    @Test
    fun `login required only stops when cookies are in use`() {
        val anonymous = StopPolicy(maxConsecutive460 = 3, stopOnLoginRequired = false)
        assertNull(anonymous.evaluate(loginOutcome()))

        val loggedIn = StopPolicy(maxConsecutive460 = 3, stopOnLoginRequired = true)
        assertEquals(StopDecision.LOGIN_REQUIRED, loggedIn.evaluate(loginOutcome()))
    }

    @Test
    fun `login required wins over the risk control counter`() {
        val policy = StopPolicy(maxConsecutive460 = 3, stopOnLoginRequired = true)
        policy.evaluate(riskOutcome())
        policy.evaluate(riskOutcome())
        assertEquals(StopDecision.LOGIN_REQUIRED, policy.evaluate(loginOutcome()))
    }
}
