package com.thumbpad.android

import com.thumbpad.android.touchpad.KeyOutput
import com.thumbpad.android.touchpad.KeyboardRelay
import com.thumbpad.core.protocol.KeyCode
import org.junit.Assert.assertEquals
import org.junit.Test

class KeyboardRelayTest {
    private val log = mutableListOf<String>()
    private val relay = KeyboardRelay(object : KeyOutput {
        override fun text(text: String) { log += "\"$text\"" }
        override fun key(key: KeyCode) { log += key.name }
    })

    @Test
    fun `committed text and keys go straight through`() {
        relay.commitText("a")
        relay.commitText("\n")
        relay.key(KeyCode.Left)
        relay.delete(2, 1)
        assertEquals(listOf("\"a\"", "\"\n\"", "Left", "Backspace", "Backspace", "Delete"), log)
    }

    @Test
    fun `composing sends only the difference`() {
        relay.setComposingText("h")
        relay.setComposingText("he")
        relay.setComposingText("hel")
        relay.setComposingText("help") // autocorrect-like change of the ending
        relay.setComposingText("hello".take(3) + "p") // same: nothing
        relay.commitText("hello ") // picked suggestion
        assertEquals(listOf("\"h\"", "\"e\"", "\"l\"", "\"p\"", "Backspace", "\"lo \""), log)
    }

    @Test
    fun `finished word stays, next composing starts fresh, emoji count as one`() {
        relay.setComposingText("hi")
        relay.finishComposing()
        relay.setComposingText("👍")
        relay.setComposingText("")
        assertEquals(listOf("\"hi\"", "\"👍\"", "Backspace"), log)
    }

    @Test
    fun `absurd delete requests are capped`() {
        relay.delete(Int.MAX_VALUE, 0)
        assertEquals(64, log.size)
    }
}
