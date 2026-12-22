#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
set -euo pipefail
cd "$(dirname "$0")/.."
: "${ANDROID_SERIAL:?Set the serial of a connected physical Android phone}"
case "$ANDROID_SERIAL" in emulator-*) echo "Use a physical phone, not an emulator" >&2; exit 1;; esac
adb -s "$ANDROID_SERIAL" get-state | grep -qx device
[[ "$(adb -s "$ANDROID_SERIAL" shell getprop ro.kernel.qemu | tr -d '\r')" != "1" ]]
bash scripts/build-native.sh
gradle --no-daemon :app:connectedDebugAndroidTest
echo "Instrumentation finished. Manually verify Bluetooth, background playback, Wi-Fi/VPN, cloud sync across devices, Jam and battery behavior."
