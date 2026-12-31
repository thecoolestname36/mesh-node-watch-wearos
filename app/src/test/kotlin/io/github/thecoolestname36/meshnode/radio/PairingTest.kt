// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.radio

import io.github.thecoolestname36.meshnode.radio.Pairing.Step
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class PairingTest {

    /** A radio that wants [pin], or that does something odd. */
    private class FakeBond(private val pin: String = "123456", var now: Bond.State = Bond.State.None) : Bond {
        var canStart = true
        var isListenedTo = false
        var asks = true
        lateinit var change: (Bond.State, Bond.State) -> Unit

        override fun state() = now

        override fun create(): Boolean {
            check(isListenedTo) { "the radio was asked before anybody listened" }
            if (!canStart) return false
            now = Bond.State.Bonding
            if (asks) {
                wantPin { typed ->
                    val before = now
                    now = if (typed == pin) Bond.State.Bonded else Bond.State.None
                    change(now, before)
                    true
                }
            }
            return true
        }

        private lateinit var wantPin: ((String) -> Boolean) -> Unit

        override fun listen(onChange: (Bond.State, Bond.State) -> Unit, onPinWanted: ((String) -> Boolean) -> Unit): AutoCloseable {
            change = onChange
            wantPin = onPinWanted
            isListenedTo = true
            return AutoCloseable { isListenedTo = false }
        }
    }

    private fun pairWith(bond: FakeBond, typed: String?): Step = runBlocking {
        withTimeout(10.seconds) {
            val pairing = Pairing(bond)
            val job = launch { pairing.pair() }
            if (typed != null) {
                pairing.step.first { it == Step.PinWanted }
                pairing.enter(typed)
            }
            job.join()
            assertFalse(bond.isListenedTo, "it stops listening")
            pairing.step.value
        }
    }

    @Test
    fun `the right PIN pairs`() = assertEquals(Step.Paired, pairWith(FakeBond(), typed = "123456"))

    @Test
    fun `a wrong PIN fails`() = assertEquals(Step.Failed, pairWith(FakeBond(), typed = "654321"))

    @Test
    fun `a radio that is paired already is not asked again`() =
        assertEquals(Step.Paired, pairWith(FakeBond(now = Bond.State.Bonded).apply { canStart = false }, typed = null))

    @Test
    fun `a radio that cannot be reached fails, and nobody is told that the PIN was wrong`() =
        assertEquals(Step.NoAnswer, pairWith(FakeBond().apply { canStart = false }, typed = null))

    @Test
    fun `an end that Android does not tell of is noticed`() = runBlocking {
        withTimeout(10.seconds) {
            val bond = FakeBond().apply { asks = false }
            val pairing = Pairing(bond)
            val job = launch { pairing.pair() }
            while (bond.now != Bond.State.Bonding) kotlinx.coroutines.delay(10)
            bond.now = Bond.State.Bonded // without a word
            job.join()
            assertEquals(Step.Paired, pairing.step.value)
        }
    }

    @Test
    fun `a PIN is sent only once`() = runBlocking {
        var sent = 0
        val bond = object : Bond {
            override fun state() = if (sent > 0) Bond.State.Bonded else Bond.State.Bonding
            override fun create() = true
            override fun listen(onChange: (Bond.State, Bond.State) -> Unit, onPinWanted: ((String) -> Boolean) -> Unit): AutoCloseable {
                onPinWanted { sent++; true }
                return AutoCloseable { }
            }
        }
        withTimeout(10.seconds) {
            // It is bonding already, started from somewhere else.
            val pairing = Pairing(bond)
            val job = launch { pairing.pair() }
            pairing.step.first { it == Step.PinWanted }
            pairing.enter("123456")
            pairing.enter("123456")
            job.join()
            assertEquals(1, sent)
            assertTrue(pairing.step.value == Step.Paired)
        }
    }
}
