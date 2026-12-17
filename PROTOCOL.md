# Thumbpad protocol and security

Goal: only phones the PC's owner paired can move the PC's mouse, even with an attacker on the
same network who can sniff, inject, replay and spoof any packet (including mDNS).

Code: `core/src/main/kotlin/com/thumbpad/core/` (`crypto/`, `protocol/`, `net/`, `pairing/`).

## Identities

Each PC and each phone has a long-term **X25519 key pair**, created on first start and kept in
private storage (PC: `~/.config/thumbpad/identity.key` or `%APPDATA%\Thumbpad\identity.key`,
mode 0600; phone: app-private preferences, excluded from backup). A key's **key id** is the first
8 bytes of its SHA-256, shown as a fingerprint in both apps.

## Discovery (untrusted)

The PC advertises `_thumbpad._udp` over mDNS with TXT `id=<key id>` and `v=<protocol version>`.
The phone uses it only as a hint of where to send handshakes; a spoofed record can at most
make the phone try a wrong address, because only the holder of the pinned PC key can complete
the handshake.

## Pairing

1. The PC user clicks **Pair a phone**. The PC creates a random 32-byte **pairing secret**, valid
   for 2 minutes and for one successful pairing, and shows a QR code:
   `thumbpad://pair?v=1&k=<PC public key>&s=<secret>&p=<UDP port>&a=<IPv4 list>&n=<PC name>`.
2. The phone scans it, so it learns the PC's public key out of band (it is then pinned) and the
   secret. The secret never crosses the network.
3. The phone runs **`Noise_IKpsk1_25519_ChaChaPoly_SHA256`** with the secret as the PSK. Message 1
   carries the phone's static key encrypted to the PC; the PC accepts it only if it decrypts
   with the current secret, then stores the phone's public key as trusted and closes the
   pairing window.

Someone who only sees the QR code later, or sniffs the traffic, cannot pair: the window is
single-use and short-lived, and the PSK is mixed into the key schedule (wrong secret → message
1 fails to decrypt, the PC stays silent).

## Connecting (paired)

**`Noise_IK_25519_ChaChaPoly_SHA256`**: the phone knows the PC's static key; message 1 carries
the phone's static key (encrypted) and a timestamp; the PC answers only if that key is in its
trusted list. Result: mutual authentication and fresh session keys (forward secrecy from the
ephemeral keys). The prologue binds protocol version, packet type and session index.

Handshake replay: the PC rejects a message 1 whose timestamp isn't newer than the last one from
that phone while a session with it is live. Handshakes are rate-limited (30/s).

## Packets (UDP, default port 47474)

```
HANDSHAKE_INIT  0x01 | initiator index u32 | Noise IK message 1
PAIR_INIT       0x02 | initiator index u32 | Noise IKpsk1 message 1
HANDSHAKE_RESP  0x03 | initiator index u32 | Noise message 2 (payload: responder index, PC name)
DATA            0x04 | receiver index u32 | counter u64 | ChaCha20-Poly1305(payload)
```

DATA: nonce = counter, associated data = the 13-byte header. The receiver drops anything that
fails authentication, isn't for a live session, or repeats a counter (64-packet sliding window).

Payload = messages back to back: `Move(dx,dy)`, `Scroll(dx,dy)` (best effort), `Button(seq,
button, down)` (resent every 40 ms until `Ack(seq)`, applied exactly once in order),
`Ping`/`Pong` (1 s keepalive), `Bye`. The PC ends a session after 6 s of silence or on `Bye`,
releasing any button that session holds. Removing a phone on the PC ends its session at once.

## Updates

Both apps download from the repository's GitHub "latest" release over HTTPS and check the
asset's SHA-256 digest published by GitHub. Android additionally refuses an APK not signed with
the installed app's key.

## Out of scope

Someone with the unlocked phone, or with access to the PC user's account, can use Thumbpad as
that user. Traffic analysis can tell that a touchpad is in use and roughly how actively.
