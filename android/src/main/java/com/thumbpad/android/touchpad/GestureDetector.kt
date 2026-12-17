package com.thumbpad.android.touchpad

import com.thumbpad.core.protocol.MouseButton
import kotlin.math.abs
import kotlin.math.hypot

/** What a recognized gesture does on the PC. */
interface PadOutput {
    fun move(dx: Float, dy: Float)
    fun scroll(dx: Float, dy: Float)
    fun click(button: MouseButton)
    fun button(button: MouseButton, down: Boolean)
    /** Three quick taps: open the phone keyboard (the PC got one click, to focus where to type). */
    fun keyboard()
}

/** Touchpad behaviour the user can tune (Settings). */
data class PadConfig(
    /** PC pixels per dp of slow finger travel; [acceleration] multiplies it for fast moves. */
    val pointerSpeed: Float = 1.5f,
    /** How much faster finger moves speed the pointer up: 0 = constant speed, 1 = default. */
    val acceleration: Float = 1f,
    /** Wheel notches per [SCROLL_DP_PER_NOTCH] dp of two-finger travel. */
    val scrollSpeed: Float = 1f,
    /** Content follows the fingers, as on phones. */
    val naturalScroll: Boolean = true,
    val tapToClick: Boolean = true,
    /** Tap, then touch again and move: drags with the left button held (delays single taps a bit). */
    val tapAndDrag: Boolean = true,
    /** One finger sliding in the strip along the pad's right edge scrolls vertically. */
    val scrollStrip: Boolean = true,
    /** Width of that strip, in dp from the pad's right edge. */
    val scrollStripWidth: Float = 40f,
) {
    companion object {
        const val SCROLL_DP_PER_NOTCH = 40f
    }
}

/**
 * Turns raw touches into mouse actions, laptop-touchpad style:
 * - one finger moves the pointer (accelerated only above [ACCEL_FROM_SPEED], so slow moves stay
 *   precise)
 * - two fingers scroll (both axes); one finger scrolls in the strip along the right edge
 * - tap = left click, two-finger tap = right click, three-finger tap = middle click
 * - tap then touch-and-move = drag (left button held until the finger lifts)
 * - three quick taps = one click (puts the cursor where to type) and the phone keyboard opens;
 *   for that a double tap's second click waits [DRAG_WINDOW_MS] for a possible third tap
 *
 * Feed it every pointer event with [update] (positions in dp of all fingers currently down) and
 * call [tick] regularly so a deferred single tap is clicked. Pure logic: no Android types.
 */
class GestureDetector(var config: PadConfig, private val out: PadOutput) {
    private data class Finger(val x: Float, val y: Float)

    private enum class Mode { Undecided, Pointer, Scroll, Strip }

    private var fingers: Map<Long, Finger> = emptyMap()
    private val downAt = HashMap<Long, Finger>()
    private var gestureStart = 0L
    private var maxFingers = 0
    private var moved = false
    private var mode = Mode.Undecided
    private var lastMoveTime = 0L
    private var speed = 0f

    // Tap-and-drag
    private var pendingClickUntil: Long? = null
    private var dragCandidate = false
    private var dragging = false

    // Triple tap: a double tap's second click, held back until this time
    private var pendingSecondClickUntil: Long? = null
    private var tripleCandidate = false
    // Without tap-and-drag clicks are immediate: count quick single taps instead
    private var quickTaps = 0
    private var lastTapEnd = Long.MIN_VALUE

    /** The pad's width in dp (where the right-edge scroll strip starts); 0 until known. */
    var padWidth: Float = 0f

    /** Fingers currently on the pad. */
    val fingerCount: Int get() = fingers.size

    fun update(timeMs: Long, current: Map<Long, Pair<Float, Float>>) {
        val now = current.mapValues { (_, p) -> Finger(p.first, p.second) }
        val prev = fingers
        if (prev.isEmpty() && now.isNotEmpty()) {
            startGesture(timeMs)
            // A gesture that starts in the edge strip with one finger scrolls
            if (config.scrollStrip && padWidth > 0 && now.size == 1 && now.values.first().x >= padWidth - config.scrollStripWidth) {
                mode = Mode.Strip
            }
        }

        for (id in now.keys - prev.keys) downAt[id] = now.getValue(id)
        maxFingers = maxOf(maxFingers, now.size)

        val common = now.keys intersect prev.keys
        if (common.isNotEmpty()) {
            if (!moved && common.any { id -> dist(now.getValue(id), downAt.getValue(id)) > SLOP_DP }) {
                moved = true
                // Not a third tap after all: the double click completes before the pointer moves
                if (tripleCandidate) {
                    tripleCandidate = false
                    out.click(MouseButton.Left)
                }
            }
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
                    1 -> when (mode) {
                        Mode.Strip -> stripScroll(dy)
                        Mode.Scroll -> Unit
                        else -> pointer(dx, dy, timeMs)
                    }
                    2 -> scroll(dx, dy)
                    else -> Unit
                }
            }
        }
        for (id in prev.keys - now.keys) downAt.remove(id)
        fingers = now
        if (now.isEmpty() && prev.isNotEmpty()) endGesture(timeMs)
    }

    /** Sends deferred clicks once their window passed (call regularly). */
    fun tick(timeMs: Long) {
        pendingClickUntil?.let { if (timeMs > it) { pendingClickUntil = null; out.click(MouseButton.Left) } }
        pendingSecondClickUntil?.let { if (timeMs > it) { pendingSecondClickUntil = null; out.click(MouseButton.Left) } }
    }

    private fun startGesture(t: Long) {
        tick(t) // a window that ran out before the last tick: its click comes first
        gestureStart = t
        maxFingers = 0
        moved = false
        mode = Mode.Undecided
        lastMoveTime = t
        speed = 0f
        val until = pendingClickUntil
        if (until != null && t <= until) {
            pendingClickUntil = null
            dragCandidate = true
        }
        val second = pendingSecondClickUntil
        if (second != null && t <= second) {
            pendingSecondClickUntil = null
            tripleCandidate = true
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
        // dp per ms, smoothed so one jittery event doesn't jerk the pointer
        speed = SPEED_SMOOTHING * speed + (1 - SPEED_SMOOTHING) * (hypot(dx, dy) / dt)
        // No speed-up below ACCEL_FROM_SPEED: small, slow moves stay 1:1 and precise; above it the
        // gain grows linearly up to the same maximum as before at MAX_ACCEL_SPEED
        val boost = (speed.coerceIn(ACCEL_FROM_SPEED, MAX_ACCEL_SPEED) - ACCEL_FROM_SPEED) / (MAX_ACCEL_SPEED - ACCEL_FROM_SPEED)
        val gain = config.pointerSpeed * (1f + ACCELERATION * config.acceleration * MAX_ACCEL_SPEED * boost)
        out.move(dx * gain, dy * gain)
    }

    /** One finger in the edge strip: vertical scrolling, same direction setting as two fingers. */
    private fun stripScroll(dy: Float) {
        val sign = if (config.naturalScroll) 1f else -1f
        out.scroll(0f, sign * dy * config.scrollSpeed / PadConfig.SCROLL_DP_PER_NOTCH)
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
            tripleCandidate -> {
                if (isTap && maxFingers == 1 && config.tapToClick) {
                    out.keyboard() // third tap: one click so far, now type
                } else {
                    out.click(MouseButton.Left) // the held-back second click of the double tap
                    if (isTap) tap(t)
                }
            }
            dragCandidate -> {
                // The earlier tap's click was held back for a possible drag: deliver it now
                out.click(MouseButton.Left)
                // Double tap = double click; its second click waits for a possible third tap
                if (isTap && maxFingers == 1) pendingSecondClickUntil = t + DRAG_WINDOW_MS
                else if (isTap) tap(t)
            }
            isTap -> tap(t)
        }
        dragging = false
        dragCandidate = false
        tripleCandidate = false
    }

    private fun tap(t: Long) {
        if (!config.tapToClick) return
        when (maxFingers) {
            1 -> if (config.tapAndDrag) pendingClickUntil = t + DRAG_WINDOW_MS else immediateTap(t)
            2 -> out.click(MouseButton.Right)
            3 -> out.click(MouseButton.Middle)
        }
    }

    /** Without tap-and-drag: click at once; the third quick tap opens the keyboard instead. */
    private fun immediateTap(t: Long) {
        quickTaps = if (gestureStart - lastTapEnd <= DRAG_WINDOW_MS) quickTaps + 1 else 1
        lastTapEnd = t
        if (quickTaps == 3) {
            quickTaps = 0
            out.keyboard()
        } else {
            out.click(MouseButton.Left)
        }
    }

    private fun dist(a: Finger, b: Finger) = hypot(a.x - b.x, a.y - b.y)

    companion object {
        const val SLOP_DP = 6f
        const val TAP_MS = 220L
        const val DRAG_WINDOW_MS = 200L
        const val ACCELERATION = 0.9f
        const val MAX_ACCEL_SPEED = 2.5f
        /** Finger speed (dp/ms) below which the pointer is never accelerated. */
        const val ACCEL_FROM_SPEED = 0.3f
        const val SPEED_SMOOTHING = 0.4f
    }
}
