# Samsung Galaxy A35 acceptance and signing

This is a test procedure. No physical-device result has been recorded. Use owned music or material licensed for the test. Record the build hash, device model, Android and One UI versions, route, power settings and timestamps. Omit account IDs, tokens and signed URLs.

## Installation

1. For ARM64 use aeri-arm64-preview.apk. Download one APK from [the latest test report](DEVELOPMENT_STATUS.md). Verify its SHA-256 after unzipping. On Windows use `Get-FileHash .\aeri-arm64-preview.apk -Algorithm SHA256`. APK and ZIP hashes differ.
2. Export a portable backup in Aeri before changing signing identities. Keep the original media. The backup cannot recreate Android file grants, offline downloads or private credentials.
3. On the A35 open the APK from My Files. Grant the installer permission for this installation only if required. Alternatively use `adb -s SERIAL install -r aeri-arm64-preview.apk` from a trusted workstation. If an installed build has a different signer, preserve its data and use a separate test device. Do not automate an uninstall.
4. Start with the computer and any bridge switched off. Use Home → Import music and select two playable files. Try a direct licensed HTTPS stream separately.

## Pass criteria

| Test | What to record |
| --- | --- |
| Local playback | Audibly correct start, pause, resume and seek. Repeat after a reboot in airplane mode. |
| Queue | Play both files, reorder, skip back, shuffle, repeat and restore. For an authorized source, append another selection and check automatic advance. |
| Continuity | Play consecutive lossless tracks cut from one recording. Inspect captured output at the join for missing samples or inserted silence. Record any discontinuity. |
| Focus | Lock the phone for 30 minutes. Use lock-screen and notification controls. Interrupt with a call and observe ducking and resume. |
| Routes | Test speaker, Bluetooth and USB-C headphones. Check remote buttons, disconnection pause and reconnect. Avoid unexpected loudspeaker output. |
| Recovery | Disable Wi-Fi during an uncached stream, restore it during the retry window, then test a longer outage. Confirm that a deliberate pause remains paused. |
| Sound | Check flat, bass, vocal, manual gains, persistence, rapid changes, off, speed and A–B. Listen for clipping, channel bleed and clicks. |
| Timer | Set 15 minutes and lock the screen. Check the actual pause time and cancellation. |
| Offline | Use a catalog that explicitly allows downloading. Play a saved track with network disabled. Remove the copy and verify the library entry remains. |
| Lyrics | Test supplied LRC and enhanced LRC against a recording with known timestamps. Seek while highlighting a word. |
| Jam | Two real devices and an authorized matching recording. Check join, guest queue permissions, host seek, drift, network loss, recovery and closure. |
| Sync | Two test devices with a private test group. Check favorite changes, deletions, offline edits and conflict retries. Never include the key in the report. |
| Visual | Capture home, search, queue, now playing and settings. Check text scaling, cutout, keyboard, rotation and each bundled theme. Compare to the same content on PC. |
| R8 | Repeat cold start, JNI loading, playback, theme selection, sync and Jam on the optimized package. A debug test run cannot certify this package. |

## Measurements

Run the same playlist and route for both builds. Record cold start three times, then collect idle and 30-minute playback traces on battery at the same brightness and temperature. Keep private device logs local. Do not reset device-wide counters.

```sh
adb -s "$ANDROID_SERIAL" shell am start -W -n dev.byan.aeri/.MainActivity
adb -s "$ANDROID_SERIAL" shell dumpsys meminfo dev.byan.aeri
adb -s "$ANDROID_SERIAL" shell dumpsys gfxinfo dev.byan.aeri framestats
adb -s "$ANDROID_SERIAL" shell dumpsys batterystats dev.byan.aeri
```

Use Android Studio Profiler or Perfetto for CPU, wakeups, frame times and time from tap to first audible output. For a source build, run `ANDROID_SERIAL=SERIAL ANDROID_NDK_HOME=/path/to/ndk bash android/scripts/device-test.sh` on a dedicated device with no irreplaceable data. Instrumentation can install and remove test packages.

## Final signature

Use the [private signing procedure](scripts/RELEASE.md) and a stable publisher-owned key stored outside Git. Set AERI_KEYSTORE, AERI_STORE_PASSWORD, AERI_KEY_ALIAS and AERI_KEY_PASSWORD securely in the build environment. With ANDROID_HOME and ANDROID_NDK_HOME configured, run `bash android/scripts/build-release.sh` from the repository root. Verify the APK with `apksigner verify --verbose --print-certs`, check the expected certificate fingerprint and repeat physical acceptance. The preview key is temporary and cannot issue future updates. Do not publish a preview as a production release.
