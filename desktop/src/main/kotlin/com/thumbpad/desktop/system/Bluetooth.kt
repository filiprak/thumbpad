package com.thumbpad.desktop.system

import com.sun.jna.Native
import com.sun.jna.Structure
import com.sun.jna.platform.win32.Guid
import com.sun.jna.platform.win32.Kernel32
import com.sun.jna.platform.win32.WinBase
import com.sun.jna.platform.win32.WinNT
import com.sun.jna.win32.StdCallLibrary
import com.thumbpad.core.protocol.BtAction
import com.thumbpad.core.protocol.BtDevice
import com.thumbpad.core.protocol.BtKind
import com.thumbpad.core.protocol.BtSnapshot
import com.thumbpad.core.protocol.BtStatus
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Lists the PC's paired Bluetooth devices and connects or disconnects them, as the logged-in
 * user. Linux: BlueZ over D-Bus (through `busctl`, part of systemd; the active session may do
 * this under BlueZ's default policy). Windows: the Win32 Bluetooth API, which can connect and
 * disconnect only audio devices (by turning their audio services off and on).
 */
object Bluetooth {
    private val os = System.getProperty("os.name").lowercase()
    private val isLinux = os.contains("linux")
    private val isWindows = os.contains("win")

    private val unavailable = BtSnapshot(BtStatus.Unavailable, emptyList())

    /** Bluetooth's state and the paired devices (each one's [BtDevice.busy] false). */
    fun snapshot(): BtSnapshot = runCatching {
        when {
            isLinux -> Bluez.snapshot()
            isWindows -> WindowsBluetooth.snapshot()
            else -> unavailable
        }
    }.getOrDefault(unavailable)

    /** Connects or disconnects the device at [address]; true when it is done, false if it failed. */
    fun run(action: BtAction, address: Long): Boolean = runCatching {
        when {
            isLinux -> Bluez.run(action, address)
            isWindows -> WindowsBluetooth.run(action, address)
            else -> false
        }
    }.getOrDefault(false)

    /** The kind of device a Bluetooth Class of Device describes (major and minor class). */
    fun kindOfClass(cod: Int): BtKind {
        val minor = (cod shr 2) and 0x3F
        return when ((cod shr 8) and 0x1F) {
            1 -> BtKind.Computer
            2 -> BtKind.Phone
            4 -> when (minor) {
                1, 2, 6 -> BtKind.Headphones // headset, hands-free, headphones
                0 -> BtKind.Other
                else -> BtKind.Speaker // loudspeaker, portable or car audio, hi-fi...
            }
            5 -> when {
                minor and 0x30 == 0x20 -> BtKind.Mouse // pointing device
                minor and 0x30 != 0 -> BtKind.Keyboard // keyboard, or keyboard and pointer
                minor and 0x0F == 1 || minor and 0x0F == 2 -> BtKind.Gamepad // joystick, gamepad
                else -> BtKind.Other
            }
            else -> BtKind.Other
        }
    }

    /** The kind of device a BlueZ / freedesktop icon name describes, null if it says nothing. */
    fun kindOfIcon(icon: String?): BtKind? = when (icon) {
        "audio-headset", "audio-headphones" -> BtKind.Headphones
        "audio-card", "audio-speakers" -> BtKind.Speaker
        "input-keyboard" -> BtKind.Keyboard
        "input-mouse", "input-tablet" -> BtKind.Mouse
        "input-gaming" -> BtKind.Gamepad
        "phone" -> BtKind.Phone
        "computer" -> BtKind.Computer
        else -> null
    }

    // --- Linux: BlueZ ----------------------------------------------------------------------------

    internal object Bluez {
        private const val DEVICE = "org.bluez.Device1"
        private val json = Json { ignoreUnknownKeys = true }

        /** A paired device and its D-Bus object. */
        internal class Found(val path: String, val device: BtDevice)

        fun snapshot(): BtSnapshot {
            val objects = busctl("--json=short", "call", "org.bluez", "/", "org.freedesktop.DBus.ObjectManager", "GetManagedObjects")
                ?: return unavailable
            val (status, found) = parse(objects)
            return BtSnapshot(status, found.map { it.device })
        }

        fun run(action: BtAction, address: Long): Boolean {
            val objects = busctl("--json=short", "call", "org.bluez", "/", "org.freedesktop.DBus.ObjectManager", "GetManagedObjects")
                ?: return false
            val found = parse(objects).second.firstOrNull { it.device.address == address } ?: return false
            if (found.device.connected == (action == BtAction.Connect)) return true // BlueZ would call it an error
            val method = if (action == BtAction.Connect) "Connect" else "Disconnect"
            return busctl("--timeout=40", "call", "org.bluez", found.path, DEVICE, method, timeoutSeconds = 45) != null
        }

        /**
         * Reads `busctl --json=short call ... GetManagedObjects` output: the adapters' state (any
         * powered = ready) and the paired devices, sorted by name (so rows stay put as they connect).
         */
        internal fun parse(output: String): Pair<BtStatus, List<Found>> {
            val objects = json.parseToJsonElement(output).jsonObject["data"]!!.jsonArray[0].jsonObject
            val adapters = objects.values.mapNotNull { it.jsonObject["org.bluez.Adapter1"]?.jsonObject }
            val status = when {
                adapters.isEmpty() -> BtStatus.Unavailable
                adapters.any { it.bool("Powered") == true } -> BtStatus.Ready
                else -> BtStatus.Off
            }
            val found = objects.mapNotNull { (path, value) ->
                val interfaces = value.jsonObject
                val d = interfaces[DEVICE]?.jsonObject ?: return@mapNotNull null
                if (d.bool("Paired") != true && d.bool("Bonded") != true) return@mapNotNull null
                val address = BtDevice.parseAddress(d.string("Address") ?: return@mapNotNull null) ?: return@mapNotNull null
                val kind = kindOfIcon(d.string("Icon")) ?: d.int("Class")?.let(::kindOfClass) ?: BtKind.Other
                val battery = interfaces["org.bluez.Battery1"]?.jsonObject?.int("Percentage")
                val name = d.string("Alias") ?: d.string("Name") ?: BtDevice.formatAddress(address)
                Found(path, BtDevice(address, name, kind, connected = d.bool("Connected") == true, battery = battery))
            }
            return status to found.sortedBy { it.device.name.lowercase() }
        }

        /** A property's value: busctl writes variants as `{"type": "s", "data": ...}`. */
        private fun JsonObject.value(name: String): JsonElement? = this[name]?.jsonObject?.get("data")
        private fun JsonObject.string(name: String): String? = value(name)?.jsonPrimitive?.takeIf { it.isString }?.content
        private fun JsonObject.bool(name: String): Boolean? = value(name)?.jsonPrimitive?.booleanOrNull
        private fun JsonObject.int(name: String): Int? = value(name)?.jsonPrimitive?.intOrNull

        /** busctl's output, or null if it isn't there, failed or timed out. */
        private fun busctl(vararg args: String, timeoutSeconds: Long = 5): String? {
            val p = runCatching {
                ProcessBuilder("busctl", "--system", *args)
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start()
            }.getOrNull() ?: return null
            val out = p.inputStream.bufferedReader().use { reader ->
                val text = StringBuilder()
                val pump = Thread { runCatching { text.append(reader.readText()) } }.apply { isDaemon = true; start() }
                if (!p.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
                    p.destroyForcibly()
                    return null
                }
                pump.join(1_000)
                text.toString()
            }
            return out.takeIf { p.exitValue() == 0 }
        }
    }

    // --- Windows: Win32 Bluetooth API -----------------------------------------------------------

    private object WindowsBluetooth {
        /** Audio services toggled to connect / disconnect: A2DP sink, hands-free, headset. */
        private val audioServices = listOf("110B", "111E", "1108").map {
            Guid.GUID.fromString("{0000$it-0000-1000-8000-00805F9B34FB}")
        }
        private const val SERVICE_DISABLE = 0
        private const val SERVICE_ENABLE = 1

        @Suppress("FunctionName")
        private interface Api : StdCallLibrary {
            fun BluetoothFindFirstRadio(params: RadioParams, radio: WinNT.HANDLEByReference): WinNT.HANDLE?
            fun BluetoothFindRadioClose(find: WinNT.HANDLE): Boolean
            fun BluetoothFindFirstDevice(params: SearchParams, info: DeviceInfo): WinNT.HANDLE?
            fun BluetoothFindNextDevice(find: WinNT.HANDLE, info: DeviceInfo): Boolean
            fun BluetoothFindDeviceClose(find: WinNT.HANDLE): Boolean
            fun BluetoothGetDeviceInfo(radio: WinNT.HANDLE, info: DeviceInfo): Int
            fun BluetoothSetServiceState(radio: WinNT.HANDLE, info: DeviceInfo, service: Guid.GUID, flags: Int): Int
        }

        @Structure.FieldOrder("dwSize")
        class RadioParams : Structure() {
            @JvmField var dwSize = 0
            init { dwSize = size() }
        }

        @Structure.FieldOrder(
            "dwSize", "fReturnAuthenticated", "fReturnRemembered", "fReturnUnknown", "fReturnConnected",
            "fIssueInquiry", "cTimeoutMultiplier", "hRadio",
        )
        class SearchParams : Structure() {
            @JvmField var dwSize = 0
            @JvmField var fReturnAuthenticated = 1
            @JvmField var fReturnRemembered = 1
            @JvmField var fReturnUnknown = 0
            @JvmField var fReturnConnected = 1
            @JvmField var fIssueInquiry = 0
            @JvmField var cTimeoutMultiplier: Byte = 0
            @JvmField var hRadio: WinNT.HANDLE? = null
            init { dwSize = size() }
        }

        @Structure.FieldOrder(
            "dwSize", "Address", "ulClassofDevice", "fConnected", "fRemembered", "fAuthenticated",
            "stLastSeen", "stLastUsed", "szName",
        )
        class DeviceInfo : Structure() {
            @JvmField var dwSize = 0
            @JvmField var Address = 0L
            @JvmField var ulClassofDevice = 0
            @JvmField var fConnected = 0
            @JvmField var fRemembered = 0
            @JvmField var fAuthenticated = 0
            @JvmField var stLastSeen = WinBase.SYSTEMTIME()
            @JvmField var stLastUsed = WinBase.SYSTEMTIME()
            @JvmField var szName = CharArray(248)
            init { dwSize = size() }
        }

        private val api: Api by lazy {
            runCatching { Native.load("BluetoothApis", Api::class.java) }
                .getOrElse { Native.load("bthprops.cpl", Api::class.java) }
        }

        private fun <T> withRadio(block: (WinNT.HANDLE) -> T): T? {
            val radio = WinNT.HANDLEByReference()
            val find = api.BluetoothFindFirstRadio(RadioParams(), radio) ?: return null
            try {
                return block(radio.value)
            } finally {
                Kernel32.INSTANCE.CloseHandle(radio.value)
                api.BluetoothFindRadioClose(find)
            }
        }

        private fun DeviceInfo.toDevice(): BtDevice {
            val kind = kindOfClass(ulClassofDevice)
            return BtDevice(
                address = Address and 0xFFFFFFFFFFFF,
                name = Native.toString(szName),
                kind = kind,
                connected = fConnected != 0,
                controllable = kind == BtKind.Headphones || kind == BtKind.Speaker,
            )
        }

        fun snapshot(): BtSnapshot = withRadio { radio ->
            val devices = ArrayList<BtDevice>()
            val info = DeviceInfo()
            val find = api.BluetoothFindFirstDevice(SearchParams().apply { hRadio = radio }, info)
            if (find != null) {
                try {
                    do {
                        if (info.fRemembered != 0 || info.fAuthenticated != 0) devices += info.toDevice()
                        info.clear(); info.dwSize = info.size()
                    } while (api.BluetoothFindNextDevice(find, info))
                } finally {
                    api.BluetoothFindDeviceClose(find)
                }
            }
            BtSnapshot(BtStatus.Ready, devices.sortedBy { it.name.lowercase() })
        } ?: unavailable

        fun run(action: BtAction, address: Long): Boolean = withRadio { radio ->
            val info = DeviceInfo().apply { Address = address }
            if (api.BluetoothGetDeviceInfo(radio, info) != 0) return@withRadio false
            if (!info.toDevice().controllable) return@withRadio false
            // Turning the audio services off disconnects; off and on again makes Windows connect
            val results = audioServices.map { service ->
                val off = api.BluetoothSetServiceState(radio, info, service, SERVICE_DISABLE)
                if (action == BtAction.Connect) api.BluetoothSetServiceState(radio, info, service, SERVICE_ENABLE) else off
            }
            if (results.none { it == 0 }) return@withRadio false
            val want = action == BtAction.Connect
            repeat(WAIT_STEPS) {
                if (api.BluetoothGetDeviceInfo(radio, info) == 0 && (info.fConnected != 0) == want) return@withRadio true
                Thread.sleep(WAIT_STEP_MS)
            }
            false
        } ?: false

        private const val WAIT_STEPS = 30
        private const val WAIT_STEP_MS = 500L
    }
}
