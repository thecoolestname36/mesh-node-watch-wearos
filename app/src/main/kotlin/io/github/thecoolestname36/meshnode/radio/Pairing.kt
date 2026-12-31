/*
 * Copyright (c) 2026 Meshtastic LLC
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 *
 * Changed for Mesh Node, 2026-12-30: asks for the PIN when the radio wants it, instead of taking it beforehand, and reports how far it is.
 */
package io.github.thecoolestname36.meshnode.radio

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** What pairing needs from Android for one radio. */
interface Bond {
    enum class State { None, Bonding, Bonded }

    fun state(): State

    /** Starts to pair. False when that is not possible, or when it is happening already. */
    fun create(): Boolean

    /** Tells of every change of the bond, and of every time the radio wants a PIN, until the returned handle is closed. */
    fun listen(onChange: (now: State, before: State) -> Unit, onPinWanted: (answer: (String) -> Boolean) -> Unit): AutoCloseable
}

/** Pairs with a radio. The radio shows a PIN on its screen, or has a fixed one, and the user types it on the watch. */
class Pairing(private val bond: Bond) {
    /** [NoAnswer] is a failure before the radio asked for its PIN. */
    enum class Step { Starting, PinWanted, Checking, Paired, Failed, NoAnswer }

    private val current = MutableStateFlow(Step.Starting)
    val step: StateFlow<Step> = current.asStateFlow()

    private var answer: ((String) -> Boolean)? = null
    private var wasAsked = false

    /** Runs until the radio is paired or that has failed. */
    suspend fun pair() {
        val paired = bond.state() == Bond.State.Bonded || withTimeoutOrNull(TIME_TO_PAIR) {
            val result = CompletableDeferred<Boolean>()
            bond.listen(
                onChange = { now, before ->
                    if (now == Bond.State.Bonded) result.complete(true)
                    if (now == Bond.State.None && before == Bond.State.Bonding) result.complete(false)
                },
                onPinWanted = { setPin ->
                    answer = setPin
                    wasAsked = true
                    current.value = Step.PinWanted
                },
            ).use { // before the radio is asked, so that nothing it says is missed
                if (bond.create() || bond.state() != Bond.State.None) await(result) else false
            }
        } ?: false
        current.value = when {
            paired || bond.state() == Bond.State.Bonded -> Step.Paired
            wasAsked -> Step.Failed
            else -> Step.NoAnswer
        }
    }

    /** Sends the PIN that the user typed. */
    fun enter(pin: String) {
        val send = answer ?: return
        answer = null
        current.value = Step.Checking
        send(pin) // when this is refused, Android asks for the PIN itself
    }

    /** Android does not always tell how it ended, so its state is looked at as well. */
    private suspend fun await(result: CompletableDeferred<Boolean>): Boolean {
        var hasBegun = false
        var stillNothing = 0
        while (true) {
            withTimeoutOrNull(LOOK_EVERY) { result.await() }?.let { return it }
            when (bond.state()) {
                Bond.State.Bonded -> return true
                Bond.State.Bonding -> hasBegun = true
                Bond.State.None -> if (hasBegun || ++stillNothing > PATIENCE) return false
            }
        }
    }
}

/** A radio waits 30 s for its PIN. The rest is for finding it. */
private val TIME_TO_PAIR = 90.seconds
private val LOOK_EVERY = 500.milliseconds

/** How often the bond may still be seen as not begun after it was asked for. */
private const val PATIENCE = 2
