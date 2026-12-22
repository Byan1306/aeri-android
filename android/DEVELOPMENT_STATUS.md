# Android development handoff · android-port only

Base d361e52 · [Actions 50979341077](https://github.com/Byan1306/aeri-android/actions/runs/50979341077). Rust, Kotlin/lint, cloud and desktop tests passed. APK job failed resolving Maven Central dependencies (HTTP 429). Device job pending review.

- 🟢 Regenerated core/Cargo.lock with Cargo 1.100.1, restored --locked for tests and all four ABIs. Five host tests passed.
- 🟡 Search request and page parser exist. Audio metadata, JNI music bridge, online sync, Jam reconnect, device coverage and playback need further work.
- 🔴 Production signing and physical device acceptance pending. No release authorized.

## Resume

Check git branch --show-current and git log -5 on android-port. From android/ run cargo test --locked --manifest-path core/Cargo.toml, then ANDROID_NDK_HOME="$ANDROID_HOME/ndk/27.2.12479018" bash scripts/build-native.sh, then gradle --no-daemon :app:testDebugUnitTest :app:lintDebug :app:assembleDebug. Run gradle :app:connectedDebugAndroidTest on API 35 with x86_64. Inspect each Actions job and android-development-unreleased before reporting an APK. Use the manual signing environment only after device checks. Never commit keys or modify main.

- 7ff7c63 · [Actions 50980282771](https://github.com/Byan1306/aeri-android/actions/runs/50980282771) checks the lock. For HTTP 429, try the Google-hosted Maven Central mirror first on Actions only. Validate with the next integration push.
