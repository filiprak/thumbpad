package com.thumbpad.desktop

import com.thumbpad.core.protocol.BtKind
import com.thumbpad.core.protocol.BtStatus
import com.thumbpad.desktop.system.Bluetooth
import org.junit.Assert.assertEquals
import org.junit.Test

class BluetoothTest {
    private fun device(address: String, name: String?, icon: String?, paired: Boolean, connected: Boolean, cls: Int? = null) = buildString {
        append("\"org.bluez.Device1\":{\"Address\":{\"type\":\"s\",\"data\":\"$address\"}")
        if (name != null) append(",\"Alias\":{\"type\":\"s\",\"data\":\"$name\"}")
        if (icon != null) append(",\"Icon\":{\"type\":\"s\",\"data\":\"$icon\"}")
        if (cls != null) append(",\"Class\":{\"type\":\"u\",\"data\":$cls}")
        append(",\"Paired\":{\"type\":\"b\",\"data\":$paired},\"Connected\":{\"type\":\"b\",\"data\":$connected}}")
    }

    private fun objects(powered: Boolean?, vararg devices: Pair<String, String>) = buildString {
        append("{\"type\":\"a{oa{sa{sv}}}\",\"data\":[{\"/org/bluez\":{\"org.bluez.AgentManager1\":{}}")
        if (powered != null) append(",\"/org/bluez/hci0\":{\"org.bluez.Adapter1\":{\"Powered\":{\"type\":\"b\",\"data\":$powered}}}")
        for ((path, ifaces) in devices) append(",\"$path\":{$ifaces}")
        append("}]}")
    }

    @Test
    fun `reads paired devices and adapter state from busctl output`() {
        val battery = ",\"org.bluez.Battery1\":{\"Percentage\":{\"type\":\"y\",\"data\":80}}"
        val json = objects(
            true,
            "/org/bluez/hci0/dev_AA" to device("AA:BB:CC:DD:EE:01", "Zebra speaker", "audio-card", paired = true, connected = false),
            "/org/bluez/hci0/dev_BB" to device("AA:BB:CC:DD:EE:02", "Headphones", "audio-headset", paired = true, connected = true) + battery,
            "/org/bluez/hci0/dev_CC" to device("AA:BB:CC:DD:EE:03", "Stranger", null, paired = false, connected = false),
            "/org/bluez/hci0/dev_DD" to device("AA:BB:CC:DD:EE:04", "Apple mouse", null, paired = true, connected = false, cls = 0x002580),
        )
        val (status, found) = Bluetooth.Bluez.parse(json)
        assertEquals(BtStatus.Ready, status)
        // By name; unpaired devices left out
        assertEquals(listOf("Apple mouse", "Headphones", "Zebra speaker"), found.map { it.device.name })
        assertEquals(listOf(BtKind.Mouse, BtKind.Headphones, BtKind.Speaker), found.map { it.device.kind })
        assertEquals(listOf(false, true, false), found.map { it.device.connected })
        assertEquals(80, found[1].device.battery)
        assertEquals(0xAABBCCDDEE02, found[1].device.address)
        assertEquals("/org/bluez/hci0/dev_BB", found[1].path)

        assertEquals(BtStatus.Off, Bluetooth.Bluez.parse(objects(false)).first)
        assertEquals(BtStatus.Unavailable, Bluetooth.Bluez.parse(objects(null)).first)
    }

    @Test
    fun `class of device gives the kind`() {
        assertEquals(BtKind.Headphones, Bluetooth.kindOfClass(0x240404)) // headset
        assertEquals(BtKind.Headphones, Bluetooth.kindOfClass(0x240418)) // headphones
        assertEquals(BtKind.Speaker, Bluetooth.kindOfClass(0x240414)) // loudspeaker
        assertEquals(BtKind.Keyboard, Bluetooth.kindOfClass(0x002540))
        assertEquals(BtKind.Mouse, Bluetooth.kindOfClass(0x002580))
        assertEquals(BtKind.Gamepad, Bluetooth.kindOfClass(0x002508))
        assertEquals(BtKind.Phone, Bluetooth.kindOfClass(0x5a020c))
        assertEquals(BtKind.Computer, Bluetooth.kindOfClass(0x00010c))
        assertEquals(BtKind.Other, Bluetooth.kindOfClass(0))
    }
}
