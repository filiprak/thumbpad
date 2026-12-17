package com.thumbpad.android.touchpad

import com.thumbpad.core.protocol.MouseButton
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

/** What a recognized gesture does on the PC. */
interface PadOutput {
    fun move(dx: Float, dy: Float)
    fun scroll(dx: Float, dy: Float)
    fun click(button: MouseButton)
    fun button(button: MouseButton, down: Boolean)
}

/** Touchpad behaviour the user can tune (Settings). */
data class PadConfig(
    /** PC pixels per dp of slow finger travel; acceleration multiplies it for fast moves. */
    val pointerSpeed: Float = 1.5f,
    /** Wheel notches per [SCROLL_DP_PER_NOTCH] dp of two-finger travel. */
    val scrollSpeed: Float = 1f,
    /** Content follows the fingers, as on phones. */
    val naturalScroll: Boolean = true,
    val tapToClick: Boolean = true,
    /** Tap, then touch again and move: drags with the left button held (delays single taps a bit). */
    val tapAndDrag: Boolean = true,
) {
    companion object {
        const val SCROLL_DP_PER_NOTCH = 40f
    }
}

/**
 * Turns raw touches into mouse actions, laptop-touchpad style:
 * - one finger moves the pointer (with acceleration)
 * - two fingers scroll (both axes)
 * - tap = left click, two-finger tap = right click, three-finger tap = middle click
 * - tap then touch-and-move = drag (left button held until the finger lifts)
 *
 * Feed it every pointer event with [update] (positions in dp of all fingers currently down) and
 * call [tick] regularly so a deferred single tap is clicked. Pure logic: no Android types.
 */
class GestureDetector(var config: PadConfig, private val out: PadOutput) {
    private data class Finger(val x: Float, val y: Float)

    private enum class Mode { Undecided, Pointer, Scroll }

    private var fingers: Map<Long, Finger> = emptyMap()
    private val downAt = HashMap<Long, Finger>()
    private var gestureStart = 0L
    private var maxFingers = 0
    private var moved = false
    private var mode = Mode.Undecided
    private var lastMoveTime = 0L

    // Tap-and-drag
    private var pendingClickUntil: Long? = null
    private var dragCandidate = false
    private var dragging = false

    /** Fingers currently on the pad. */
    val fingerCount: Int get() = fingers.size

    fun update(timeMs: Long, current: Map<Long, Pair<Float, Float>>) {
        val now = current.mapValues { (_, p) -> Finger(p.first, p.second) }
        val prev = fingers
        if (prev.isEmpty() && now.isNotEmpty()) startGesture(timeMs)

        for (id in now.keys - prev.keys) downAt[id] = now.getValue(id)
        maxFingers = maxOf(maxFingers, now.size)

        val common = now.keys intersect prev.keys
        if (common.isNotEmpty()) {
            if (!moved && common.any { id -> dist(now.getValue(id), downAt.getValue(id)) > SLOP_DP }) moved = true
            if (moved) {
                var dx = 0f
                var dy = 0f
                for (id in common) {
                    dx += now.getValue(id).x - prev.getValue(id).x
                    dy += now.getValue(id).y - prev.getValue(id).y
                }
                dx /= common.size
                dy /= common.size
                // Fingers landing or lifting change the set; only fingers present in both frames count
                when (now.size) {
                    1 -> if (mode != Mode.Scroll) pointer(dx, dy, timeMs)
                    2 -> scroll(dx, dy)
                    else -> Unit
                }
            }
        }
        for (id in prev.keys - now.keys) downAt.remove(id)
        fingers = now
        if (now.isEmpty() && prev.isNotEmpty()) endGesture(timeMs)
    }

    /** Sends a deferred single tap once the tap-and-drag window passed. */
    fun tick(timeMs: Long) {
        val until = pendingClickUntil ?: return
        if (timeMs > until) {
            pendingClickUntil = null
            out.click(MouseButton.Left)
        }
    }

    private fun startGesture(t: Long) {
        gestureStart = t
        maxFingers = 0
        moved = false
        mode = Mode.Undecided
        lastMoveTime = t
        val until = pendingClickUntil
        if (until != null && t <= until) {
            pendingClickUntil = null
            dragCandidate = true
        }
    }

    private fun pointer(dx: Float, dy: Float, t: Long) {
        if (mode == Mode.Undecided) mode = Mode.Pointer
        if (dragCandidate && !dragging && maxFingers == 1) {
            dragging = true
            out.button(MouseButton.Left, true)
        }
        val dt = (t - lastMoveTime).coerceAtLeast(1)
        lastMoveTime = t
        val speed = hypot(dx, dy) / dt // dp per ms
        val gain = config.pointerSpeed * (1f + ACCELERATION * min(speed, MAX_ACCEL_SPEED))
        out.move(dx * gain, dy * gain)
    }

    private fun scroll(dx: Float, dy: Float) {
        mode = Mode.Scroll
        val k = config.scrollSpeed / PadConfig.SCROLL_DP_PER_NOTCH
        // Wheel: +y scrolls up, +x scrolls right. Natural: content moves with the fingers.
        val sign = if (config.naturalScroll) 1f else -1f
        val sy = sign * dy * k
        val sx = -sign * dx * k
        // Mostly-vertical swipes shouldn't drift sideways (and vice versa)
        if (abs(dy) >= abs(dx) * 2) out.scroll(0f, sy) else if (abs(dx) >= abs(dy) * 2) out.scroll(sx, 0f) else out.scroll(sx, sy)
    }

    private fun endGesture(t: Long) {
        val isTap = !moved && t - gestureStart <= TAP_MS
        when {
            dragging -> out.button(MouseButton.Left, false)
            dragCandidate -> {
                // The earlier tap's click was held back for a possible drag: deliver it now
                out.click(MouseButton.Left)
                if (isTap && maxFingers == 1) out.click(MouseButton.Left) // double tap = double click
                else if (isTap) tap(t)
            }
            isTap -> tap(t)
        }
        dragging = false
        dragCandidate = false
    }

    private fun tap(t: Long) {
        if (!config.tapToClick) return
        when (maxFingers) {
            1 -> if (config.tapAndDrag) pendingClickUntil = t + DRAG_WINDOW_MS else out.click(MouseButton.Left)
            2 -> out.click(MouseButton.Right)
            3 -> out.click(MouseButton.Middle)
        }
    }

    private fun dist(a: Finger, b: Finger) = hypot(a.x - b.x, a.y - b.y)

    companion object {
        const val SLOP_DP = 6f
        const val TAP_MS = 220L
        const val DRAG_WINDOW_MS = 200L
        const val ACCELERATION = 0.9f
        const val MAX_ACCEL_SPEED = 2.5f
    }
}
