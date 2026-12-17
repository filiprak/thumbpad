package com.thumbpad.android

import com.thumbpad.android.touchpad.GestureDetector
import com.thumbpad.android.touchpad.PadConfig
import com.thumbpad.android.touchpad.PadOutput
import com.thumbpad.core.protocol.MouseButton
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GestureDetectorTest {
    private val log = mutableListOf<String>()
    private var moved = 0f to 0f
    private var scrolled = 0f to 0f
    private val out = object : PadOutput {
        override fun move(dx: Float, dy: Float) { moved = moved.first + dx to moved.second + dy }
        override fun scroll(dx: Float, dy: Float) { scrolled = scrolled.first + dx to scrolled.second + dy }
        override fun click(button: MouseButton) { log += "click $button" }
        override fun button(button: MouseButton, down: Boolean) { log += "$button ${if (down) "down" else "up"}" }
    }

    private fun detector(config: PadConfig = PadConfig()) = GestureDetector(config, out)
    private fun GestureDetector.at(t: Long, vararg f: Pair<Long, Pair<Float, Float>>) = update(t, f.toMap())

    @Test
    fun `single tap clicks after the drag window`() {
        val d = detector()
        d.at(0, 1L to (10f to 10f))
        d.at(80)
        assertTrue(log.isEmpty())
        d.tick(80 + GestureDetector.DRAG_WINDOW_MS + 1)
        assertEquals(listOf("click Left"), log)
    }

    @Test
    fun `tap is immediate without tap-and-drag`() {
        val d = detector(PadConfig(tapAndDrag = false))
        d.at(0, 1L to (10f to 10f))
        d.at(80)
        assertEquals(listOf("click Left"), log)
    }

    @Test
    fun `double tap is a double click`() {
        val d = detector()
        d.at(0, 1L to (10f to 10f)); d.at(80)
        d.at(150, 2L to (10f to 10f)); d.at(220)
        d.tick(1_000)
        assertEquals(listOf("click Left", "click Left"), log)
    }

    @Test
    fun `tap then touch and move drags`() {
        val d = detector()
        d.at(0, 1L to (10f to 10f)); d.at(80)
        d.at(150, 2L to (10f to 10f))
        d.at(170, 2L to (30f to 10f))
        d.at(190, 2L to (50f to 10f))
        d.at(400)
        d.tick(1_000)
        assertEquals(listOf("Left down", "Left up"), log)
        assertTrue(moved.first > 0)
    }

    @Test
    fun `two finger tap right-clicks, three finger tap middle-clicks`() {
        val d = detector()
        d.at(0, 1L to (10f to 10f), 2L to (40f to 10f)); d.at(100)
        d.at(500, 3L to (10f to 10f), 4L to (40f to 10f), 5L to (70f to 10f)); d.at(600)
        assertEquals(listOf("click Right", "click Middle"), log)
    }

    @Test
    fun `one finger moves with acceleration, no click`() {
        val d = detector(PadConfig(pointerSpeed = 1f))
        d.at(0, 1L to (0f to 0f))
        d.at(100, 1L to (10f to 0f)) // slow: 0.1 dp/ms
        val slow = moved.first
        moved = 0f to 0f
        d.at(104, 1L to (20f to 0f)) // fast: 2.5 dp/ms
        assertTrue("fast moves go further per dp", moved.first > slow * 2)
        d.at(200)
        d.tick(1_000)
        assertTrue(log.isEmpty())
    }

    @Test
    fun `two fingers scroll with natural direction`() {
        val d = detector()
        d.at(0, 1L to (10f to 100f), 2L to (50f to 100f))
        d.at(16, 1L to (10f to 140f), 2L to (50f to 140f)) // fingers move down 40dp
        d.at(100)
        assertEquals(0f, scrolled.first)
        assertTrue("content follows fingers down = wheel up", scrolled.second > 0)
        assertEquals(0f to 0f, moved)
        assertTrue(log.isEmpty())
    }

    @Test
    fun `lifting one finger after scrolling does not move the pointer`() {
        val d = detector()
        d.at(0, 1L to (10f to 100f), 2L to (50f to 100f))
        d.at(16, 1L to (10f to 140f), 2L to (50f to 140f))
        d.at(32, 1L to (10f to 140f))
        d.at(48, 1L to (60f to 180f))
        assertEquals(0f to 0f, moved)
    }
}
