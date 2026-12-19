# Thumbpad protocol and security

Goal: only phones the PC's owner paired can move the PC's mouse (or type, change the volume,
open a web page, connect its Bluetooth devices or put the PC to sleep), even with an attacker on the same network who can sniff, inject, replay
and spoof any packet (including mDNS).

Code: `core/src/main/kotlin/com/thumbpad/core/` (`crypto/`, `protocol/`, `net/`, `pairing/`).

## Identities

Each PC and each phone has a long-term **X25519 key pair**, created on first start and kept in
private storage (PC: `~/.config/thumbpad/identity.key` or `%APPDATA%\Thumbpad\identity.key`,
mode 0600; phone: app-private preferences, excluded from backup and from device-to-device
transfer, so a new phone gets its own key and is paired again). A key's **key id** is the first
8 bytes of its SHA-256, shown as a fingerprint in both apps.

## Discovery (untrusted)

The PC advertises `_thumbpad._udp` over mDNS with TXT `id=<key id>` and `v=<protocol version>`.
The phone uses it only as a hint of where to send handshakes; a spoofed record can at most
make the phone try a wrong address, because only the holder of the pinned PC key can complete
the handshake.

## Pairing

1. The PC user clicks **Pair a phone**. The PC creates a random 32-byte **pairing secret**, valid
   for 2 minutes and for one successful pairing, and shows a QR code (timeouts use a monotonic
   clock, so changing the system time can't extend the window):
   `thumbpad://pair?v=1&k=<PC public key>&s=<secret>&p=<UDP port>&a=<IPv4 list>&n=<PC name>`.
2. The phone scans it, so it learns the PC's public key out of band (it is then pinned) and the
   secret. The secret never crosses the network. The same code opened as a link (from the
   camera app) is only used after the user confirms the PC's name and key fingerprint: any web
   page or app can open a `thumbpad://pair` link, with the key of a PC its author controls.
3. The phone runs **`Noise_IKpsk1_25519_ChaChaPoly_SHA256`** with the secret as the PSK. Message 1
   carries the phone's static key encrypted to the PC; the PC accepts it only if it decrypts
   with the current secret, then stores the phone's public key as trusted and closes the
   pairing window to every other phone. Until the window expires, that phone may repeat the
   handshake (its retry when the PC's answer is lost), as long as it is still trusted.

Someone who only sees the QR code later, or sniffs the traffic, cannot pair: the window is
single-use and short-lived, and the PSK is mixed into the key schedule (wrong secret → message
1 fails to decrypt, the PC stays silent).

## Connecting (paired)

**`Noise_IK_25519_ChaChaPoly_SHA256`**: the phone knows the PC's static key; message 1 carries
the phone's static key (encrypted) and a timestamp; the PC answers only if that key is in its
trusted list. Result: mutual authentication and fresh session keys (forward secrecy from the
ephemeral keys). The prologue binds protocol version, packet type and session index.

Handshake replay: the PC rejects a message 1 whose timestamp isn't newer than the last one it
accepted from that phone, which it keeps in `phones.json` across restarts. The phone's timestamps
are wall-clock milliseconds, but always above the last one it sent (kept in its preferences), so
a clock going back doesn't lock it out. Handshakes are rate-limited per source
address (10/s) and overall (300/s), so one flooding sender can't lock real phones out. (A
sender forging many source addresses can still use up the overall budget.)

Device names (the phone's in message 1, the PC's in message 2 and the QR code) are shown and
stored only after control characters, invisible format characters such as bidi overrides, and
line breaks are removed, so a name can't pose as another.

## Packets (UDP, default port 47474)

```
HANDSHAKE_INIT  0x01 | initiator index u32 | Noise IK message 1
PAIR_INIT       0x02 | initiator index u32 | Noise IKpsk1 message 1
HANDSHAKE_RESP  0x03 | initiator index u32 | Noise message 2 (payload: responder index, PC name)
DATA            0x04 | receiver index u32 | counter u64 | ChaCha20-Poly1305(payload)
```

DATA: nonce = counter, associated data = the 13-byte header. The receiver drops anything that
fails authentication, isn't for a live session, or repeats a counter (64-packet sliding window).

Payload = messages back to back (protocol version 5):

```
Move    0x01 | dx f32 | dy f32              best effort, PC pixels
Scroll  0x02 | dx f32 | dy f32              best effort, wheel notches
Button  0x03 | seq u32 | button u8 | down u8   reliable
Ack     0x04 | seq u32                      every reliable message up to seq arrived
Ping    0x05 | id u32       Pong 0x06 | id u32       1 s keepalive
Bye     0x07                                the phone leaves
Key     0x08 | seq u32 | key u8             reliable: tap a key (editing keys, arrows, volume)
Text    0x09 | seq u32 | len u8 | UTF-8     reliable: typed text, at most 64 bytes
Power   0x0A | seq u32 | action u8          reliable: 1 = shut down, 2 = sleep
OpenUrl 0x0B | seq u32 | len u16 | UTF-8    reliable: web address, at most 800 bytes
CopyReq 0x0C | seq u32                      reliable: copy the selection, send it back
Clip    0x0D | seq u32 | flags u8 | len u16 | UTF-8
                                            reliable, PC → phone: clipboard text, at most
                                            800 bytes a piece; flags 1 = last piece,
                                            2 = cut at 64 KiB
BtListReq 0x0E | seq u32                    reliable: send the paired Bluetooth devices back
BtCommand 0x0F | seq u32 | action u8 | address u48
                                            reliable: 1 = connect, 2 = disconnect that device
BtList  0x10 | seq u32 | flags u8 | status u8 | count u8 | devices
                                            reliable, PC → phone: at most 8 devices a piece;
                                            flags 1 = last piece; status 0 = on, 1 = off,
                                            2 = unavailable
        device = address u48 | kind u8 | state u8 | battery u8 | len u8 | UTF-8 name (≤ 64)
                 kind 0 other, 1 headphones, 2 speaker, 3 keyboard, 4 mouse, 5 gamepad,
                 6 phone, 7 computer; state bits 1 connected, 2 busy (connecting or
                 disconnecting), 4 can be connected/disconnected, 8 the last attempt failed;
                 battery 0-100 %, 255 unknown
```

Reliable messages from the phone (`Button`, `Key`, `Text`, `Power`, `OpenUrl`, `CopyReq`,
`BtListReq`, `BtCommand`) share one sequence: resent every 40 ms
until `Ack(seq)`, applied exactly once and in order; a packet carries at most 900 bytes of them
(longer text is split). An unknown key or action code is acknowledged and skipped. The PC ends a
session after 6 s of silence or on `Bye`, releasing any button that session holds. Removing a
phone on the PC ends its session at once.

`Power` is only sent after the user confirms it on the phone. It grants nothing a paired phone
couldn't already do with the pointer: the PC runs it as the logged-in user (systemd-logind on
Linux, `shutdown` / `SetSuspendState` on Windows).

The PC's own reliable messages (`Clip`, `BtList`) have their own sequence, resent and acknowledged the
same way in the other direction (an `Ack` always refers to the receiver's own sequence); each
new session starts both sequences at zero.

`CopyReq` makes the PC press Ctrl+C (copying the selection in the focused app), read the text
on its clipboard (on Wayland with `wl-paste`, else through AWT) and send it back as `Clip`
pieces, up to 64 KiB; the phone puts it on its own clipboard. The PC sends clipboard text only
in answer to a request and only inside the encrypted session. This does let a paired phone
read what is on the PC's clipboard (a password just copied there, too): that is part of what
pairing a phone grants, and the PC shows a notice each time.

`BtListReq` makes the PC list the Bluetooth devices paired with it (at most 64; the phone asks
every 3 s while its Bluetooth panel is open). `BtCommand` connects or disconnects one of them:
the PC answers with the list at once (that device busy) and again when it is done (marked
failed if it didn't work). Linux uses BlueZ over D-Bus (`busctl`, as the logged-in user, which
BlueZ allows for the active session); Windows the Win32 Bluetooth API, connecting and
disconnecting audio devices only, by turning their audio services (A2DP sink, hands-free,
headset) off and on. The phone can't pair new devices, turn Bluetooth on or off, or reach a
device that isn't paired; device names are cleaned like the PCs' names. This shows a paired
phone what is paired with the PC, and lets it disconnect, say, a Bluetooth keyboard: a paired
phone could already type and click anything, so it grants nothing it couldn't do through the
PC's Bluetooth settings.

`OpenUrl` opens a web address the user saved as a shortcut on the phone in the PC's default
browser (`xdg-open` on Linux, the shell on Windows, never through a command shell). Both sides
accept only `http`/`https` addresses with a host and no whitespace, control or invisible
format characters (`WebUrl`); the PC skips anything else, so a phone can't open local files,
`javascript:` or other apps' URL schemes. A paired phone could already type any address into a
browser, so this grants nothing new.

## Updates

Both apps download from the repository's GitHub "latest" release over HTTPS and check the
asset's SHA-256 digest; an asset without one is refused. They read the release (version and
digests) from its `release.json` asset, which CI writes in the format of GitHub's API and which
the download CDN serves without the API's rate limit, else from the API itself. Android
additionally refuses an APK not signed with the installed app's key.

## Out of scope

Someone with the unlocked phone, or with access to the PC user's account, can use Thumbpad as
that user. Traffic analysis can tell that a touchpad is in use and roughly how actively.
