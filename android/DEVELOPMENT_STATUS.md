# Aeri Android development handoff

All changes are confined to `Byan1306/aeri-android:android-port`. The desktop [reference 2a2c345](https://github.com/grapedjuice/ytm-rs/tree/2a2c3451edd3a24f8174ca4f01e1eb3cb8d5e2aa) and main are read-only. Start at the latest branch tip, including documentation commits.

[Build and playback](README.md) · [Audio architecture](PLAYBACK_PARITY.md) · [114 feature areas](PARITY_MATRIX.md) · [134 settings](SETTINGS_MATRIX.md) · [Samsung Galaxy A35 acceptance](A35_ACCEPTANCE.md)

## Tested code · 7de47fd · 2026-12-22

[Actions 50994977832](https://github.com/Byan1306/aeri-android/actions/runs/50994977832) passed all seven jobs for [7de47fd](https://github.com/Byan1306/aeri-android/commit/7de47fda0a60f32bdbc00db9b9add4748711c779). The following are development APKs. Extract one APK from its ZIP. Hashes of the downloaded APKs matched the CI logs.

| Artifact | APK bytes | SHA-256 of APK |
| --- | ---: | --- |
| [ARM64 R8 preview](https://github.com/Byan1306/aeri-android/actions/runs/50994977832/artifacts/17520048130) | 7,548,941 | `7866a12805e9e46552e04ce6dd051ce19d0eb43e09f1d79d2758b0e8654de8c2` |
| [Universal R8 preview](https://github.com/Byan1306/aeri-android/actions/runs/50994977832/artifacts/17520551998) | 19,317,224 | `5f8951de4b12f1170cdadf5bc419524a3356fd92d26c03df2c3e914ee1ba7109` |
| [Universal debug](https://github.com/Byan1306/aeri-android/actions/runs/50994977832/artifacts/17519599110) | 37,829,682 | `bfb8f3bbf378a7266289f8eea494bcf75d2765c73a0610f48fa12d6c6a27dfba` |

CI verified v2 and v3 signatures on both R8 builds. Their shared temporary certificate has SHA-256 `3E53F6C19E3666D912C06E401FF708F04936F22B9C5CE50655E291C6E842994B`. Debug and other runs can use different keys. Back up the library and retain the original media before changing signers. No publisher credentials were used. [Final signing](scripts/RELEASE.md) requires a stable owner-controlled key.

## Evidence and limits

- [Android report](https://github.com/Byan1306/aeri-android/actions/runs/50994977832/artifacts/17520723709) · API 35 x86_64 emulator, debug, 31 tests, 0 failures, 0 ignored, 31.522 seconds. Includes JNI, the Media3 EQ processor, channel isolation, flush, source handling, DASH fixtures, Jam reconnect, cloud conflicts and merges. The universal R8 build passed a separate [launch check](https://github.com/Byan1306/aeri-android/actions/runs/50994977832/artifacts/17520412937). The ARM64 build has not run on physical hardware.
- With `aeriLive=true`, [LivePlaybackTest](app/src/androidTest/java/dev/byan/aeri/LivePlaybackTest.kt) used a real [public-domain Für Elise recording](https://commons.wikimedia.org/wiki/Special:Redirect/page/160946030). The service test took 14.837 s. It checked playback, automatic transition between two opaque IDs for the same excerpt, end position and visible title. The add-on manifest and metadata were scripted. A live supplier and gapless output remain unverified.
- The second live test took 9.269 s. Rodio, Symphonia and CPAL sent exactly 288047 stereo frames to the AAudio callback after checking the recording hash. The instrumented decoder accepts at most 2 MiB and renders up to 10 seconds. No acoustic measurement was made. ExoPlayer remains the default.
- 63 Rust tests passed in CI and locally in debug and release. Strict Clippy, Kotlin unit tests, lint, 15 bridge tests, two Python cloud tests and one Worker test passed. The universal APKs include arm64-v8a, armeabi-v7a, x86 and x86_64. Checked ELF LOAD alignment of 16384, JNI exports for page, preset, PCM and preview, AAudio linkage and uncompressed native ZIP offsets. Actual 16 KiB devices remain untested.
- [Android screenshots](https://github.com/Byan1306/aeri-android/actions/runs/50994977832/artifacts/17519944158) compared with the published desktop [home](../docs/readme/home.jpg) and [search](../docs/readme/search.jpg) references. Android has a bottom navigation bar and a library import screen. The desktop sidebar, cover rows, cards and player are still different. These are different libraries. No pixel-level match is claimed.

## Current scope

1. Media3 owns background playback, queue and Android controls. The desktop ten-band Rust EQ runs on supported PCM16 with presets and persisted manual gains. The source queue retains up to 50 temporary tickets. Five seconds of preload are configured. Measure actual preloading, reconnection and energy use on hardware.
2. Import owned files from Home or supply permitted HTTPS media. Search supports library matches, optional metadata and trusted add-ons. Standalone Commons and Jamendo searches and the automatic WebView route were removed from the UI. No provider is preconfigured. The public sample is only test evidence. There is no authorized standalone YouTube Music stream or account integration in this build.
3. Rust compiles desktop presets and egui 0.37 colors. Tests cover 30 IDs and locale selection from 23 catalogs. APKs include 21 font files and six license files. Only selected strings and visual properties are applied. Compose still renders the screens. Shared eframe and winit views, shaders, full localization, theme marketplace and karaoke rendering remain open.

## Resume here

1. Fetch android-port, check the branch, status and latest job results. Use the full checkout with JDK 17, Gradle 8.13, SDK 35, NDK 27.2.12479018 and stable Rust. From the repository root on Linux with a dedicated API 35 emulator connected run the following.

```sh
cargo test --manifest-path android/core/Cargo.toml --locked
cargo clippy --manifest-path android/core/Cargo.toml --locked --all-targets -- -D warnings
ANDROID_NDK_HOME="$ANDROID_HOME/ndk/27.2.12479018" bash android/scripts/build-native.sh
gradle -p android --no-daemon :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
gradle -p android --no-daemon :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.aeriLive=true
```

2. For Actions enable live_audio or add `[live audio]` to the push message. Confirm both live tests executed in the HTML report. Keep generated audio fixtures separate from live evidence.
3. Follow [physical checks](A35_ACCEPTANCE.md) with the computer off. Prioritize long tracks, screen lock, route changes and network loss. Check two-device Jam and encrypted sync. Record battery, RAM and latency, excluding private URLs and credentials.
4. Extend the bounded native path with streaming, a bounded ring buffer, cancellation, seeking and route restarts under one MediaSession. Retain ExoPlayer until long-form and recovery tests pass. Measure sample continuity, then add normalization and crossfade. Isolate the desktop shell from desktop services before hosting it with eframe on Android.

## Earlier builds and regressions

| Commits | Evidence or follow-up |
| --- | --- |
| d361e52 → 7ff7c63, be8cceb | [Baseline](https://github.com/Byan1306/aeri-android/actions/runs/50979341077) hit Maven Central HTTP 429. Regenerated Cargo.lock and restored --locked. Added the CI mirror. [Locked build](https://github.com/Byan1306/aeri-android/actions/runs/50980282771) passed. |
| 71d6e2f, 9c9e71f | [Bounded JNI and open audio](https://github.com/Byan1306/aeri-android/actions/runs/50980785214). The initial external player action was superseded by c865b62. |
| a0a8b6c, 1c46d25 | [Cloud conflicts, Jam stale socket isolation and automatic rejoin](https://github.com/Byan1306/aeri-android/actions/runs/50981122081). |
| cc4a735, 65d44af, a2c8af7 | [Parser, idle work, R8 and APK checks](https://github.com/Byan1306/aeri-android/actions/runs/50981465618). |
| 82ed83d, 03517d5 | [Queue ownership](https://github.com/Byan1306/aeri-android/actions/runs/50981919298), [Commons overload retry and live smoke](https://github.com/Byan1306/aeri-android/actions/runs/50982377196). 20 emulator tests passed on the latter. |
| f5c17af, 70a5443, 5fd1daa, c865b62 | Numeric pagination fix after a host JSON exception, timestamped links, shared Rust source engine and embedded player. [21/22 passed](https://github.com/Byan1306/aeri-android/actions/runs/50983919120). An old UI test expected the previous search placeholder. |
| c2949b2, e7fc050, 3586a5f | [DNS, Kotlin source protocol and Media3 loader](https://github.com/Byan1306/aeri-android/actions/runs/50984882535). 24/25 passed with the same placeholder assertion. |
| fbc5dfd, 480046a, f0d2298 | The UI test now types a link and checks button state. Shared desktop history and URL expiry. Added generated test-only AAC and MPD. |
| d4b04cd, 2f73333 | Opt-in live playback, consistent add-on user agent and desktop parity audit. |
| 6bc7b7c, 9210723 | Test results, resume commands and independent APK checks. |
