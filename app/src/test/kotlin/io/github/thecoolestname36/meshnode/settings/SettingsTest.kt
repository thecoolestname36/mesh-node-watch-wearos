// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.settings

import android.content.SharedPreferences
import io.github.thecoolestname36.meshnode.radio.Fix
import io.github.thecoolestname36.meshnode.radio.MaxAge
import java.lang.reflect.Proxy
import org.meshtastic.sdk.LatLng
import kotlin.test.Test
import kotlin.test.assertEquals

class SettingsTest {
    private val file = mutableMapOf<String, Any?>()
    private val one = ChosenRadio("01", "One")
    private val two = ChosenRadio("02", "Two")

    /** As the app finds them when it starts. */
    private fun settings() = Settings(inMemory(file))

    @Test
    fun `a radio that the user disconnected stays so after a new start, until the user connects`() {
        settings().choose(one)
        assertEquals(false, settings().isDisconnected.value)
        settings().disconnect(true)
        assertEquals(true, settings().isDisconnected.value)
        assertEquals(one, settings().radio.value, "it is still the one to connect to")
        settings().disconnect(false)
        assertEquals(false, settings().isDisconnected.value)
    }

    @Test
    fun `choosing a radio connects to it`() {
        val settings = settings()
        settings.choose(one)
        settings.disconnect(true)
        settings.choose(two)
        assertEquals(false to two, settings.isDisconnected.value to settings.radio.value)
    }

    @Test
    fun `each radio keeps its own channels, and what is about the map is for all`() {
        val settings = settings()
        settings.choose(one)
        settings.show(2, false)
        settings.showUpTo(MaxAge.Any)
        settings.keepFixChannels("01", mapOf(7 to 2))
        settings.choose(two)
        assertEquals(emptySet(), settings.hiddenChannels.value)
        assertEquals(emptyMap(), settings.fixChannels("02"))
        settings.choose(one)
        assertEquals(setOf(2), settings.hiddenChannels.value)
        assertEquals(mapOf(7 to 2), settings().fixChannels("01"))
        assertEquals(MaxAge.Any, settings().maxAge.value)
    }

    @Test
    fun `maps come by themselves only after the user chose so, and that stays until the user changes it`() {
        assertEquals(null, settings().automaticMaps.value, "not chosen yet, so the app asks at the first download")
        settings().downloadMaps(byItself = false)
        assertEquals(false, settings().automaticMaps.value, "and does not ask again")
        settings().downloadMaps(byItself = true)
        assertEquals(true, settings().automaticMaps.value)
        settings().choose(two)
        assertEquals(true, settings().automaticMaps.value, "with each radio")
    }

    @Test
    fun `all radios that were added are there again, under the names that they gave themselves`() {
        val settings = settings()
        settings.choose(two)
        settings.choose(one)
        settings.rename("01", "Zulu")
        settings.choose(one) // as it is called on Bluetooth
        assertEquals(listOf("Two", "Zulu"), settings().radios.value.map { it.name })
        assertEquals("Zulu", settings().radio.value?.name)
    }

    @Test
    fun `of a removed radio nothing is kept, and the others stay`() {
        val settings = settings()
        settings.choose(two)
        settings.choose(one)
        settings.show(2, false)
        settings.remove("01")
        assertEquals(null to listOf(two), settings().radio.value to settings().radios.value)
        settings.choose(one)
        assertEquals(emptySet(), settings.hiddenChannels.value)
    }

    @Test
    fun `the last place of each radio is there again, until the radio is removed`() {
        val exact = Fix(LatLng(45.1234567, -30.7654321), time = 900)
        val rough = Fix(LatLng(45.0, -30.0), time = 0, within = 364.5)
        settings().run {
            choose(one)
            keepOwnFix("01", exact)
            keepOwnFix("02", rough)
        }
        assertEquals(listOf(exact, rough, null), listOf("01", "02", "03").map(settings()::ownFix))
        settings().remove("01")
        assertEquals(null, settings().ownFix("01"))
    }

    @Test
    fun `the one radio of an earlier version is still there`() {
        file += mapOf("radioAddress" to "01", "radioName" to "One")
        assertEquals(one to listOf(one), settings().radio.value to settings().radios.value)
    }
}

/** What the app keeps, without Android: only what it uses of that. */
internal fun inMemory(content: MutableMap<String, Any?>): SharedPreferences {
    fun <T> made(type: Class<T>, call: (self: Any, name: String, args: Array<Any?>) -> Any?): T = type.cast(
        Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { self, method, args -> call(self, method.name, args ?: emptyArray()) },
    )
    val editor = made(SharedPreferences.Editor::class.java) { self, name, args ->
        if (name.startsWith("put")) content[args[0] as String] = args[1]
        if (name == "remove") content.remove(args[0])
        if (name == "apply") null else self
    }
    return made(SharedPreferences::class.java) { _, name, args ->
        when (name) {
            "edit" -> editor
            "contains" -> args[0] in content
            else -> content[args[0]] ?: args[1]
        }
    }
}
