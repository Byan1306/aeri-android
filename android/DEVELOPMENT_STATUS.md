# Aeri Android development handoff

## Session 2026-12-22 · Native engine continuation

Repository update verified: `grapedjuice/ytm-rs` is at `64013465633b47a5571377937e301a7be4128304`, branch `main`; `Byan1306/aeri-android:android-port` is at `7de47fda0a60f32bdbc00db9b9add4748711c779`. This session started the `android-port` branch locally from that remote tip. No commit or push was made to `main` or upstream. GitHub Actions run `50994977832` completed all seven jobs successfully at the known tip.

### T01 YouTube Music

**Initial:** partial. The desktop audit found no authorized standalone account extractor or private player transport. **Final:** partial. Public/official embeddable video and Data API metadata remain separate from playback; no account cookies or private InnerTube state are used. **Impediment:** a supported YouTube Music playback API or explicit provider authorization is still required for standalone audio.

### T02 InnerTube

**Initial:** partial. Offline search-row and continuation parsing existed. **Final:** partial. The original portable request and row parsers remain isolated and documented. **Blocked:** no private `WEB_REMIX` request, cookie import or account state.

### T03 yt-dlp

**Initial:** partial. Only URL expiry and stream metadata parsing were reused. **Final:** partial. No yt-dlp executable, Python runtime or restriction-bypass path is bundled. **Blocked:** runtime packaging would not itself provide provider authorization.

### T04 Node.js

**Initial:** partial. Desktop Node bootstrap was not bundled. **Final:** completed for the design decision. Node is not required for authorized direct/media3 paths; no JS runtime or APK size increase is needed for the current implementation.

### T05 RQuickJS

**Initial:** pending. **Final:** blocked. Reusing RQuickJS would require a provider-specific worker and native ABI build, but no authorized provider API is available in this session. No QuickJS code or private script execution was added.

### T06 Original search

**Initial:** partial. Commons and Data API search plus offline InnerTube row parsing existed. **Final:** partial. Existing search implementation and tests remain intact; no alternative search provider was introduced.

### T07 Source resolution

**Initial:** partial. Tickets, expiry renewal, DNS checks and HTTPS-only resolving sources existed. **Final:** partial. `SourceHttp.json` now retries transient 408/429/500/502/503/504 and bounded connection I/O failures using the existing one/two/four/eight-second schedule. 401/403/404 and other permanent statuses stop immediately. Cache, ticket renewal and Exo preload remain bounded by the existing ticket/Media3 implementation. **Pending:** live source cache hit metrics and a physical A35 queue test.

### T08 Symphonia

**Initial:** partial. Rodio and Symphonia decoded bounded previews and metadata tests. **Final:** partial. The native engine module now creates a continuous decoded sample iterator, and keeps MP4/Opus/Vorbis fixture coverage. Full-duration streaming and real seek/route tests remain pending.

### T09 Rodio

**Initial:** partial. DSP and the ten-band EQ processor existed. **Final:** partial. The existing DSP and EQ paths are preserved. New native engine modules reuse the same Rodio/Symphonia stack for continuous decoding, but ExoPlayer remains the default player.

### T10 CPAL and AAudio

**Initial:** partial. CPAL/AAudio backed a bounded preview callback. **Final:** partial. The native output module now owns a fixed stereo ring, a 48 kHz callback path and pause/error state with no JNI call or allocation in callback code. The implementation is not the default and no Samsung Galaxy A35 physical route test is available in this environment.

### T11 Main Rust engine

**Initial:** partial. Rust handled DSP, parsing and bounded preview. **Final:** partial. Rust now exposes load, pause, resume, seek, stop and position engine controls through JNI and starts a fixed ring/decoder thread when loaded on Android. ExoPlayer and MediaSession remain the live fallback and media session owner. `SimpleBasePlayer` integration remains pending.

### T12 Full independence

**Initial:** blocked for direct YTM. **Final:** blocked for direct standalone YouTube Music audio. Local authorized catalogs, direct HTTPS audio and public-domain Commons playback remain independent of a PC. Embedded YouTube remains a visible embed and not a substitute audio engine.

### New files

- `android/core/src/engine/mod.rs`
- `android/core/src/engine/source.rs`
- `android/core/src/engine/decode.rs`
- `android/core/src/engine/output.rs`
- `android/core/src/engine/jni.rs`

### Modified files

- `android/core/src/lib.rs`: registers the native engine modules and improves the mobile Opus memory block boundary.
- `android/app/src/main/java/dev/byan/aeri/AeriSource.kt`: adds bounded transient resolution retries.
- `android/app/src/main/java/dev/byan/aeri/NativeCore.kt`: exposes native engine load/control/seek methods.
- `android/app/src/test/java/dev/byan/aeri/RetryScheduleTest.kt`: extends transient HTTP schedule coverage.

### Added dependencies

None. Existing Rodio 0.23.0, Symphonia 0.5.5, CPAL 0.18.2, JNI 0.21.1 and OkHttp 4.12.0 are reused.

### Native route phase 1.2

- Added `ProgressiveCache.kt` to stream authorized HTTPS audio into a 250 MiB temporary file with 64 KiB I/O blocks instead of retaining a complete track in JVM memory.
- Added `NativePlaybackRoute.kt` to select the native Rust route and return explicitly to ExoPlayer on native load failure.
- Rust `DecodedSource` now opens a seekable file or memory cursor; native seek rebuilds a Rodio/Symphonia decoder instead of retaining only a preview `Vec`.
- Media3 `MediaSession.Callback` does not expose play/pause/seek overrides for this integration; the prior unverified callback methods were removed.
- ExoPlayer remains the only active `MediaSession` player. Native route selection and fallback helpers exist but are not yet switched as a real `SimpleBasePlayer` implementation.
- Android compilation and physical media routes remain pending; the native route must not be reported as complete until the SDK build and device tests pass.

### Tests run

- `cargo test --manifest-path android/core/Cargo.toml --locked`: passed, 66 Rust tests including memory-source seek and native ring/output tests.
- `cargo clippy --manifest-path android/core/Cargo.toml --locked --all-targets -- -D warnings`: passed.
- `git diff --check`: passed.
- Android Gradle build/lint was not runnable locally because Gradle and `ANDROID_HOME` were unavailable in this session.
- No Samsung Galaxy A35, instrumented device, live YTM source or signed publisher APK was available locally.

### Commits

- `7fe4e91` — bounded transient source-resolution retries.
- `de2fcbb` — native engine controls, fixed ring/output modules and JNI exports.
- `eab3efb` — native ELF export verification and memory-source seek test.

### Pull request

- https://github.com/Byan1306/aeri-android/pull/1 — open, targeting `android-port` only.

### GitHub Actions on the work branch

- Run `51004802878` (`Tests`) ended in `action_required`; no jobs were available from the returned run snapshot.
- Run `51004802956` (`Pull request labels`) ended in `startup_failure`; no jobs started.
- Run `51004929863` (`Tests`) on the final documentation commit ended in `action_required`; no jobs were available.
- Run `51004923746` (`Pull request labels`) on the final documentation commit ended in `startup_failure`; no jobs started.
- The previously known run `50994977832` remains successful at the known `7de47fd` tip, with seven jobs passed.

Only `Byan1306/aeri-android:android-port`. Start from the remote branch tip, including documentation commits. No changes to main or to upstream. [Playback comparison and architecture](PLAYBACK_PARITY.md) · [Build and user guide](README.md).

## Latest tested code · d4b04cd

🟢 [Actions 50985773586](https://github.com/Byan1306/aeri-android/actions/runs/50985773586) completed all seven jobs successfully on 2026-12-22 UTC. The branch tip includes documentation-only commits after [this build](https://github.com/Byan1306/aeri-android/commit/d4b04cd6967c1d79b8199735e6d4a522118b0038).

- [Development APK in ZIP](https://github.com/Byan1306/aeri-android/actions/runs/50985773586/artifacts/17516552849) · app-debug.apk · 24,720,150 bytes · debug signature v2 verified in CI. SHA-256 after downloading matched CI, `f85f715e2df8ad639277293a3b20ff8bbf59448d297bf140bece77214edd1253`. Verified JNI export in arm64-v8a, armeabi-v7a, x86 and x86_64, and no DASH fixtures packaged. The separate R8 unsigned release check produced 6,275,139 bytes. It is not the downloadable debug build.
- [Emulator HTML report](https://github.com/Byan1306/aeri-android/actions/runs/50985773586/artifacts/17516858689) · [job](https://github.com/Byan1306/aeri-android/actions/runs/50985773586/job/157405291137) · Android 15 API 35 x86_64 · 27 passed, zero failures and zero ignored. LivePlaybackTest ran with aeriLive=true and passed in 9.143 seconds. It exercised the original source protocol via scripted manifest/search/stream JSON, Rust JNI, MediaController, PlaybackService and the production HTTPS loader. Media3 played a six-second public-domain [Für Elise sample](https://commons.wikimedia.org/wiki/Special:Redirect/page/160946030) to completion. The test checked playing state, final position, track ID and the visible title. It does not prove live add-on discovery, YouTube playback, physical audio output or PC parity.

## Evidence and priority

The priority is standalone in-app playback with the portable desktop logic. Keep the existing Jam, cloud, search and performance work. Full PC parity remains open.

- 🟢 [fbc5dfd](https://github.com/Byan1306/aeri-android/actions/runs/50985074077) passed all seven jobs. [25 Android tests passed](https://github.com/Byan1306/aeri-android/actions/runs/50985074077/artifacts/17516861091) on API 35 x86_64 with zero ignored. The two PlaybackEngineTest paths used generated PCM. [Debug APK](https://github.com/Byan1306/aeri-android/actions/runs/50985074077/artifacts/17516142387).
- 🟢 [f0d2298](https://github.com/Byan1306/aeri-android/actions/runs/50985395086) passed seven jobs and [26/26 emulator tests](https://github.com/Byan1306/aeri-android/actions/runs/50985395086/artifacts/17517256160), including relative DASH fragments and AAC decoding to end of stream. The [debug APK](https://github.com/Byan1306/aeri-android/actions/runs/50985395086/artifacts/17517226328) SHA-256 matched 3bc7800b80e3f79259d54c75a3fb89199f584a7014681644c5eea87b3a89442e after download. All four ELF libraries export nativePage. No DASH fixtures in the APK.
- 🟢 23 host Rust tests including 10 original desktop tests, strict Clippy and locked builds. The five shared source files were compared byte for byte with [upstream 6401346](https://github.com/grapedjuice/ytm-rs/tree/64013465633b47a5571377937e301a7be4128304). CI checks Kotlin unit tests, lint, 15 desktop bridge tests, two Python cloud tests, one Worker test, all four native ABIs, the debug signature and an optimized unsigned release.
- 🟢 Host JNI with Java -Xcheck:jni rejected malformed and oversized input. The live Commons script returned 12 eligible recordings over two pages and probed Vorbis at 44.1 kHz. A separate host JVM with Android types substituted ran the Kotlin client and JNI, fetched six tracks on each page and downloaded a six-second Vorbis sample (Commons 160946030, 48 kHz, 222643 bytes). FFmpeg decoded the complete file. The add-on metadata for this sample was simulated.
- 🟡 Desktop add-on protocol over public HTTPS. Native selection, version matching, duration filtering, endpoint construction, renewal, URL and DNS checks are implemented. Confirm a real authorized add-on, provider-specific options, automatic inline renewal and consecutive tracks. Selection currently plays one temporary track. No automatic multi-source takeover, PC cache or gapless handoff.
- 🟡 YouTube links and optional Data API search stay inside Aeri. Tests cover link parsing, local associations, headers, WebView configuration and request filters. Playback of a real embeddable video, key-based search and a physical phone remain unverified. Embedded playback requires a visible player. Do not connect private WEB_REMIX requests or transfer desktop cookies. The offline parser supports songs, not all Aeri PC pages.
- 🟡 Cloud conflict handling and Jam reconnect. A disposable live cloud group handled create/read/update, refused stale writes (412) and was deleted (204 then 404). Two host Kotlin clients tested add, unlike and delete. The live relay carried queue state and ticks, and a guest rejoined after its socket dropped. Verify two physical devices, host migration, guest controls and actual audio timing against Aeri PC.
- 🟡 Playback timers sleep on pause and UI polling stops when inactive. The artwork cache remains in place. Battery, RAM and playback latency still need measurements on real hardware.
- 🔴 Direct standalone YouTube Music audio in Media3 and account library sync lack an authorized integration. No desktop extractor or Node.js binary is bundled. Production signing and physical acceptance are outstanding. The push workflow never uses the publisher key.

## Changes in order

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

## Resume here

1. Check `git remote -v`, `git branch --show-current`, `git status --short`, `git log -6 --oneline` and `git fetch origin android-port`. Verify account Byan1306 and a clean, up-to-date android-port before edits. Never force-push. Read the latest Actions report and this file before repeating work.
2. From the full checkout on Linux x86_64 use JDK 17, Gradle 8.13, SDK 35, NDK 27.2.12479018 and stable Rust. Run the following at the repository root with an API 35 x86_64 emulator connected.

```sh
cargo test --manifest-path android/core/Cargo.toml --locked
cargo clippy --manifest-path android/core/Cargo.toml --locked --all-targets -- -D warnings
ANDROID_NDK_HOME="$ANDROID_HOME/ndk/27.2.12479018" bash android/scripts/build-native.sh
gradle -p android --no-daemon :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
gradle -p android --no-daemon :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.aeriLive=true
bash android/scripts/smoke-music.sh
```

3. To run network checks on Actions, select Android development build on android-port and enable live_audio. A push containing `[live audio]` also enables the fixed public sample. The live test is explicitly skipped in ordinary offline runs. Check the HTML report for actual executions. Never use personal data or print signed URLs.
4. First validate phone-only playback with the PC off. Search open audio for Beethoven, seek, lock the screen, pause from the notification and change output. Paste a permitted video link into Play link in Aeri and tap the visible player. Check background stop and a restricted video. Test one trusted add-on with inline and stream responses. Record device, OS, format, position and redacted failures. Use `ANDROID_SERIAL` and `ANDROID_NDK_HOME` with `bash android/scripts/device-test.sh` for a connected phone.
5. Next address remaining source handoff and queue parity. Resume full Jam, cloud and performance validation after playback. Use the manual Sign Android release candidate workflow only with publisher-owned signing credentials and separate release approval. Keep this handoff current after each functional commit.
