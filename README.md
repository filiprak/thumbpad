<p align="center">
  <img src="docs/icon.svg" width="128" height="128" alt="Thumbpad app icon">
</p>
<h1 align="center">Thumbpad</h1>
<p align="center"><a href="https://filiprak.github.io/thumbpad/">filiprak.github.io/thumbpad</a></p>

Use your **Android phone as a wireless touchpad** for your **Linux or Windows** computer. Pair
once by scanning a QR code; after that the phone finds the computer on the network by itself.
Type on it with the phone's keyboard, change its volume, open your saved websites in its browser,
connect its Bluetooth headphones, copy its selected text to the phone or put it to sleep. Everything is end-to-end encrypted, so nobody else on the same network can move your mouse.

<p align="center">
  <img src="docs/screenshots/android-touchpad.jpg" width="200" alt="Android touchpad, connected">
  <img src="docs/screenshots/android-settings.jpg" width="200" alt="Android settings">
  <img src="docs/screenshots/desktop-main.jpg" width="260" alt="Desktop app with paired phones">
  <img src="docs/screenshots/desktop-pairing.jpg" width="260" alt="Desktop app showing the pairing QR code">
</p>

- **Gestures:** one finger moves the pointer (with adjustable acceleration), tap = left click,
  two-finger tap = right click, three-finger tap = middle click, two-finger scroll (both axes,
  natural or classic), one-finger scroll along the pad's right edge, tap-and-drag, three quick
  taps = click and open the keyboard. Below the pad, within the thumb's reach: power, keyboard,
  volume (down / mute / up), web shortcuts, Bluetooth (swipe the row sideways for the buttons
  that don't fit) and a Right button that can be held. Speeds, acceleration and
  scrolling are adjustable in Settings.
- **Keyboard and controls:** type on the computer with the phone's keyboard (including
  suggestions and swipe typing; touch the pad to close it), change its volume or mute it, and put it to sleep or shut it
  down (the phone asks first). On Linux, letters and symbols are typed as on a US-based keyboard
  layout; other characters (such as ą or é) go through Ctrl+Shift+U Unicode entry, which GTK
  and IBus apps understand.
- **Web shortcuts:** save websites on the phone (name and address) and tap one to open it in the
  computer's default browser. They show as a grid with each site's icon, fetched by the phone
  straight from the site; hold one to edit or delete it. Only `http`/`https` addresses are opened.
- **Bluetooth devices:** the Bluetooth button lists the devices paired with the computer
  (headphones, speakers, keyboards, mice, game controllers…) with their battery level where the
  computer knows it; tap one to connect or disconnect it. New devices are paired on the computer.
  Linux uses BlueZ (through `busctl`); on Windows only audio devices can be connected and
  disconnected (by turning their audio services off and on), other devices are listed.
- **Copy to the phone:** select text on the computer and tap the copy button at the top of the
  touchpad: the computer presses Ctrl+C and sends the copied text (up to 64 KB) to the phone's
  clipboard. In a terminal, where Ctrl+C stops the running program, copy with the terminal's own
  shortcut instead. On Wayland the computer reads its clipboard with `wl-paste` (the `.deb`
  recommends `wl-clipboard`).
- **Pairing:** the computer shows a QR code (valid 2 minutes, single use); scan it in the app,
  or with the phone's camera app (Thumbpad opens and asks you to confirm the computer's name and key).
- **Discovery:** the computer announces itself over mDNS (`_thumbpad._udp`); the QR code also
  carries its addresses and the phone remembers the last one, so it connects where mDNS is blocked.
- **Security:** only paired phones are accepted. Noise `IK` handshake (X25519, ChaCha20-Poly1305,
  SHA-256), the pairing secret used as a Noise PSK, replay protection, keys pinned on both sides.
  See [PROTOCOL.md](PROTOCOL.md).
- **Low latency:** UDP; pointer motion is best-effort (a lost packet never stalls the cursor),
  clicks and keystrokes are acknowledged and resent. A phone that disappears never leaves a button held down.
- **Linux:** a virtual mouse and keyboard through the kernel's uinput, so it works on **Wayland** and X11.
  The `.deb` installs a udev rule giving the logged-in user access to `/dev/uinput`.
- **Windows:** `SendInput` (pointer, keys and Unicode text). Per-user install, no admin rights.
- **Tray and autostart:** the computer app lives in the system tray; turn on **Start with the
  computer** in its main window to have it open in the tray when you log in.
- **Updates:** both apps update themselves from the GitHub "latest" release
  (phone: **Settings → Updates**; computer: **Updates** in the main window), verifying the
  download's SHA-256.

## Download

| | |
|---|---|
| **Android** 10+ | [thumbpad.apk](https://github.com/filiprak/thumbpad/releases/download/latest/thumbpad.apk) |
| **Linux** (Debian/Ubuntu, x86-64) | [thumbpad-linux-amd64.deb](https://github.com/filiprak/thumbpad/releases/download/latest/thumbpad-linux-amd64.deb), install with `sudo apt install ./thumbpad-linux-amd64.deb` |
| **Windows** 10/11 x64 | [thumbpad-windows-x64.msi](https://github.com/filiprak/thumbpad/releases/download/latest/thumbpad-windows-x64.msi) |

Built automatically from the newest version on `main`; versioned builds are on the
[Releases](https://github.com/filiprak/thumbpad/releases) page.

1. Install the app on the phone and the receiver on the computer (same network).
2. On the computer click **Pair a phone**.
3. On the phone tap **Pair a computer** and scan the code. The touchpad opens.

Windows asks to allow Thumbpad through the firewall on first start: allow it for private networks.

Build and architecture: see `CLAUDE.md`. Design system: see `DESIGN.md`. Wire protocol and
security: see `PROTOCOL.md`.

License: GPL-3.0.
