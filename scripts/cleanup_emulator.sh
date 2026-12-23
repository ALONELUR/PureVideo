#!/usr/bin/env bash
set -eu

# Mandatory post-test security & environment cleanup for PICO emulator testing.
# Wipes app data/tokens, clears adb reverse forwards, kills temporary Emby SSH tunnel,
# and verifies local port 18096 is closed.
#
# Usage: bash scripts/cleanup_emulator.sh [device-serial]

SERIAL="${1:-emulator-5554}"
PKG="dev.njzy.purevideo"

if adb devices | grep -q "^${SERIAL}[[:space:]]"; then
  echo "Cleaning emulator ${SERIAL} (${PKG})..."
  adb -s "$SERIAL" shell am force-stop "$PKG" || true
  adb -s "$SERIAL" shell pm clear "$PKG"
  adb -s "$SERIAL" reverse --remove-all
else
  echo "Emulator ${SERIAL} not connected; skipping adb cleanup."
fi

pkill -f "ssh .*18096:.*:8096" || true
sleep 1

if lsof -iTCP:18096 -sTCP:LISTEN >/dev/null 2>&1; then
  echo "ERROR: Local port 18096 is still listening!" >&2
  exit 1
fi

echo "CLEANUP_OK: app data cleared, adb reverse removed, Emby SSH tunnel closed."
