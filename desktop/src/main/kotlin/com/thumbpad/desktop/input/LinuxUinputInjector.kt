package com.thumbpad.desktop.input

import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.NativeLong
import com.sun.jna.Pointer
import com.thumbpad.core.protocol.KeyCode
import com.thumbpad.core.protocol.MouseButton
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * A virtual mouse and keyboard through the kernel's uinput (works on Wayland and X11 alike). Needs write
 * access to /dev/uinput, granted to the logged-in user by the udev rule the .deb installs
 * (packaging/linux/60-thumbpad-uinput.rules) or by [UinputAccess.grant].
 */
class LinuxUinputInjector : InputInjector {
    @Suppress("FunctionName")
    private interface LibC : Library {
        fun open(path: String, flags: Int): Int
        fun ioctl(fd: Int, request: NativeLong, arg: NativeLong): Int
        fun ioctl(fd: Int, request: NativeLong, arg: Pointer): Int
        fun write(fd: Int, buf: ByteArray, count: NativeLong): NativeLong
        fun close(fd: Int): Int
    }

    private val libc = Native.load("c", LibC::class.java)
    private val fd: Int
    private val x = Accumulator()
    private val y = Accumulator()
    private val wheelHiRes = Accumulator()
    private val hwheelHiRes = Accumulator()
    private val wheel = Accumulator()
    private val hwheel = Accumulator()

    init {
        fd = libc.open(UinputAccess.DEVICE, O_WRONLY or O_NONBLOCK)
        if (fd < 0) throw IOException("No access to ${UinputAccess.DEVICE}")
        try {
            set(UI_SET_EVBIT, EV_KEY)
            set(UI_SET_EVBIT, EV_REL)
            set(UI_SET_EVBIT, EV_SYN)
            (listOf(BTN_LEFT, BTN_RIGHT, BTN_MIDDLE) + LinuxKeymap.allCodes).forEach { set(UI_SET_KEYBIT, it) }
            listOf(REL_X, REL_Y, REL_WHEEL, REL_HWHEEL, REL_WHEEL_HI_RES, REL_HWHEEL_HI_RES).forEach { set(UI_SET_RELBIT, it) }
            // struct uinput_setup { struct input_id { u16 bustype, vendor, product, version }; char name[80]; u32 ff_effects_max; }
            val setup = Memory(92).apply { clear() }
            setup.setShort(0, BUS_VIRTUAL.toShort())
            setup.setShort(2, 0x7470) // "tp"
            setup.setShort(4, 0x0001)
            setup.setShort(6, 1)
            val name = "Thumbpad virtual input".toByteArray()
            setup.write(8, name, 0, name.size)
            check(libc.ioctl(fd, NativeLong(UI_DEV_SETUP), setup) >= 0) { "UI_DEV_SETUP failed" }
            check(libc.ioctl(fd, NativeLong(UI_DEV_CREATE), NativeLong(0)) >= 0) { "UI_DEV_CREATE failed" }
        } catch (e: Exception) {
            libc.close(fd)
            throw IOException("Could not create the virtual mouse: ${e.message}")
        }
    }

    private fun set(request: Long, value: Int) {
        check(libc.ioctl(fd, NativeLong(request), NativeLong(value.toLong())) >= 0) { "ioctl $request $value failed" }
    }

    override fun move(dx: Float, dy: Float) {
        val ix = x.take(dx)
        val iy = y.take(dy)
        if (ix == 0 && iy == 0) return
        emit(buildList {
            if (ix != 0) add(Triple(EV_REL, REL_X, ix))
            if (iy != 0) add(Triple(EV_REL, REL_Y, iy))
        })
    }

    override fun scroll(dx: Float, dy: Float) {
        // High-resolution wheel (120 per notch) for smooth scrolling, plus classic notches for
        // apps that only read those
        val events = ArrayList<Triple<Int, Int, Int>>()
        wheelHiRes.take(dy * 120).takeIf { it != 0 }?.let { events += Triple(EV_REL, REL_WHEEL_HI_RES, it) }
        hwheelHiRes.take(dx * 120).takeIf { it != 0 }?.let { events += Triple(EV_REL, REL_HWHEEL_HI_RES, it) }
        wheel.take(dy).takeIf { it != 0 }?.let { events += Triple(EV_REL, REL_WHEEL, it) }
        hwheel.take(dx).takeIf { it != 0 }?.let { events += Triple(EV_REL, REL_HWHEEL, it) }
        if (events.isNotEmpty()) emit(events)
    }

    override fun button(button: MouseButton, down: Boolean) {
        val code = when (button) {
            MouseButton.Left -> BTN_LEFT
            MouseButton.Right -> BTN_RIGHT
            MouseButton.Middle -> BTN_MIDDLE
        }
        emit(listOf(Triple(EV_KEY, code, if (down) 1 else 0)))
    }

    override fun key(key: KeyCode) = press(listOf(LinuxKeymap.code(key)))

    override fun copy() = press(listOf(LinuxKeymap.KEY_LEFTCTRL, LinuxKeymap.KEY_C))

    override fun text(text: String) {
        for (keys in LinuxKeymap.strokes(text)) {
            press(keys)
            Thread.sleep(STROKE_GAP_MS) // input methods (Ctrl+Shift+U) drop keys sent too fast
        }
    }

    /** Presses [keys] in order (modifiers first) and releases them in reverse. */
    private fun press(keys: List<Int>) {
        emit(keys.map { Triple(EV_KEY, it, 1) })
        emit(keys.reversed().map { Triple(EV_KEY, it, 0) })
    }

    @Synchronized
    private fun emit(events: List<Triple<Int, Int, Int>>) {
        // struct input_event { struct timeval time (16 bytes on 64-bit); u16 type; u16 code; s32 value; }
        val buf = ByteBuffer.allocate((events.size + 1) * EVENT_SIZE).order(ByteOrder.nativeOrder())
        for ((type, code, value) in events + Triple(EV_SYN, SYN_REPORT, 0)) {
            buf.putLong(0).putLong(0).putShort(type.toShort()).putShort(code.toShort()).putInt(value)
        }
        libc.write(fd, buf.array(), NativeLong(buf.capacity().toLong()))
    }

    override fun close() {
        libc.ioctl(fd, NativeLong(UI_DEV_DESTROY), NativeLong(0))
        libc.close(fd)
    }

    private companion object {
        const val O_WRONLY = 1
        const val O_NONBLOCK = 0x800
        const val EVENT_SIZE = 24
        const val STROKE_GAP_MS = 2L

        // _IOW('U', n, int) = 0x40045500 | n ; _IO('U', n) = 0x5500 | n
        const val UI_SET_EVBIT = 0x40045564L
        const val UI_SET_KEYBIT = 0x40045565L
        const val UI_SET_RELBIT = 0x40045566L
        const val UI_DEV_CREATE = 0x5501L
        const val UI_DEV_DESTROY = 0x5502L
        const val UI_DEV_SETUP = 0x405c5503L // _IOW('U', 3, struct uinput_setup), 92 bytes

        const val BUS_VIRTUAL = 0x06
        const val EV_SYN = 0
        const val EV_KEY = 1
        const val EV_REL = 2
        const val SYN_REPORT = 0
        const val REL_X = 0
        const val REL_Y = 1
        const val REL_HWHEEL = 6
        const val REL_WHEEL = 8
        const val REL_WHEEL_HI_RES = 11
        const val REL_HWHEEL_HI_RES = 12
        const val BTN_LEFT = 0x110
        const val BTN_RIGHT = 0x111
        const val BTN_MIDDLE = 0x112
    }
}
