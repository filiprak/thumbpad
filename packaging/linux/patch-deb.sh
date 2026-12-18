#!/usr/bin/env bash
# Adds what jpackage can't to the Thumbpad .deb: the udev rule giving the logged-in user access
# to /dev/uinput (needed to move the mouse, also on Wayland), loading uinput at boot, maintainer
# scripts that apply/remove the rule, and a recommended wl-clipboard (reading the clipboard on
# Wayland, for copying to the phone).
#
#   packaging/linux/patch-deb.sh <input.deb> <output.deb>
set -euo pipefail
IN=$(realpath "$1")
OUT=$(realpath -m "$2")
HERE=$(cd "$(dirname "$0")" && pwd)
WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT

dpkg-deb -R "$IN" "$WORK/pkg"
install -Dm644 "$HERE/60-thumbpad-uinput.rules" "$WORK/pkg/usr/lib/udev/rules.d/60-thumbpad-uinput.rules"
install -Dm644 /dev/stdin "$WORK/pkg/usr/lib/modules-load.d/thumbpad.conf" <<<"uinput"
grep -q '^Recommends:' "$WORK/pkg/DEBIAN/control" || sed -i '/^Depends:/a Recommends: wl-clipboard' "$WORK/pkg/DEBIAN/control"

append() { # script, body
  local f="$WORK/pkg/DEBIAN/$1"
  if [ ! -f "$f" ]; then printf '#!/bin/sh\nset -e\n' > "$f"; fi
  # jpackage scripts end with "exit 0": insert before it
  if grep -q '^exit 0' "$f"; then
    sed -i "/^exit 0/i $2" "$f"
  else
    printf '%s\n' "$2" >> "$f"
  fi
  chmod 755 "$f"
}
append postinst 'modprobe uinput 2>/dev/null || true; if command -v udevadm >/dev/null; then udevadm control --reload-rules || true; udevadm trigger --name-match=uinput || true; fi'
append postrm 'if command -v udevadm >/dev/null; then udevadm control --reload-rules || true; fi'

dpkg-deb --root-owner-group -b "$WORK/pkg" "$OUT" >/dev/null
echo "Patched: $OUT"
