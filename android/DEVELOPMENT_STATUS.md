# Android development handoff · android-port only

Base d361e52 · [Actions 50979341077](https://github.com/Byan1306/aeri-android/actions/runs/50979341077). Rust, Kotlin/lint, cloud and desktop tests passed. APK job failed resolving Maven Central dependencies (HTTP 429). Device job pending review.

- 🟢 Regenerated core/Cargo.lock with Cargo 1.100.1, restored --locked for tests and all four ABIs. Five host tests passed.
- 🟡 Search request and page parser exist. Audio metadata, JNI music bridge, online sync, Jam reconnect, device coverage and playback need further work.
- 🔴 Production signing and physical device acceptance pending. No release authorized.

## Resume

Check git branch --show-current and git log -5 on android-port. From android/ run cargo test --locked --manifest-path core/Cargo.toml, then ANDROID_NDK_HOME="$ANDROID_HOME/ndk/27.2.12479018" bash scripts/build-native.sh, then gradle --no-daemon :app:testDebugUnitTest :app:lintDebug :app:assembleDebug. Run gradle :app:connectedDebugAndroidTest on API 35 with x86_64. Inspect each Actions job and android-development-unreleased before reporting an APK. Use the manual signing environment only after device checks. Never commit keys or modify main.

- 7ff7c63 · [Actions 50980282771](https://github.com/Byan1306/aeri-android/actions/runs/50980282771) checks the lock. For HTTP 429, try the Google-hosted Maven Central mirror first on Actions only. Validate with the next integration push.

- be8cceb · CI mirror. Both previous d361e52 Android jobs hit HTTP 429 before running Android checks.
- 🟢 Host JNI bridge tested via Java 21 -Xcheck:jni with real Commons JSON, oversized and malformed byte arrays. Seven locked Rust tests passed. 🟡 Android loading and UI integration pending. The public search path uses documented providers only, never WEB_REMIX HTTP or separated YouTube audio.

- 71d6e2f · Rust/JNI. A live Beethoven query yielded 12 rows, 6 eligible. A ranged HTTPS read of the first resolved URL decoded as Vorbis 44100 Hz in ffprobe.
- 🟡 Search → Search open audio uses paginated Commons metadata, native filtering, local library and Media3. YouTube Music opens the official service without credentials. Optional YouTube Data API music video search uses a session key; no live key tested. No extraction, background YouTube playback or account sync. Run MusicEngineTest and listen on device.

- 9c9e71f · [Actions 50980785214](https://github.com/Byan1306/aeri-android/actions/runs/50980785214). 🟡 Cloud now retries conflicts against fresh revisions up to three attempts, refuses to recreate a disappeared confirmed backup and preserves local-only ordering on unchanged playlists. Worker protocol test passed locally. Run CloudConflictTest, then confirm a two-phone edit/delete cycle with a disposable group. No production data touched.

- a0a8b6c · cloud CAS. 🟡 Jam reconnect now ignores stale listeners, times out missing welcomes, replays a full host snapshot and accepts a guest next request. Added JamReconnectTest using a fake WebSocket. Live interoperability, host migration, per-guest queue accounting and extended controls still need checks.

- 1c46d25 · [Actions 50981122081](https://github.com/Byan1306/aeri-android/actions/runs/50981122081) Jam + cloud tests. 🟢 7ff7c63 passed all six jobs, including emulator and [debug APK](https://github.com/Byan1306/aeri-android/actions/runs/50980282771/artifacts/17514059116); this baseline predates music JNI.
- 🟢 Eight locked Rust tests and strict Clippy on host. Imported Aeri rows now borrow JSON instead of cloning every item, select the active tab and carry artist credits, album and duration. 🟡 Other result types remain outside this song parser.

- cc4a735 · parser. 🟡 Position updates now stop in the background or on pause. The A–B loop timer sleeps on pause. Release shrinking is enabled with JNI names kept. Validate release separately; no size or battery reduction measured. PlaybackEngineTest exercises a native result and a generated offline WAV to end-of-stream on ExoPlayer.

- 65d44af · playback and R8. CI now checks strict Clippy, APK signature, four packaged native libraries, SHA-256 and a separate unsigned release build. It never loads signing credentials on push.

- a2c8af7 · [Actions 50981465618](https://github.com/Byan1306/aeri-android/actions/runs/50981465618) adds release validation. 9c9e71f passed all six jobs.
- 🟢 Live protocol smoke tests from a separate client. A disposable Cloudflare library accepted a create/read/update, rejected a stale write with 412, retained the newer blob and was deleted (204 followed by 404). The live Jam relay delivered state and ticks on two joins to a temporary room, then received end. Neither test used personal data.
- 🟡 Android host now publishes occurrence IDs and fallback owner maps, limits waiting requests to five per guest and sends fewer ticks when idle. Verify with JamReconnectTest, then desktop and phone together. Guest seek controls use ten-second increments.

- 82ed83d · [Actions 50981919298](https://github.com/Byan1306/aeri-android/actions/runs/50981919298) queue metadata. 1c46d25 passed all 6 jobs and 19 instrumented tests.
- Commons intermittently returned HTTP 200 with cirrussearch-too-busy-error. Use 12 rows, one cancellable delayed retry and a provider-specific message. Nine Rust tests and strict Clippy passed. Recheck with bash android/scripts/smoke-music.sh on Linux with JDK 17+, curl, Python 3, Rust and ffprobe.

## Playback priority checkpoint

- 03517d5 · [Actions 50982377196](https://github.com/Byan1306/aeri-android/actions/runs/50982377196) still running at the priority change. 82ed83d passed all seven jobs. The live JNI smoke test returned 12 eligible tracks across two pages and Vorbis at 44.1 kHz.
- Two Kotlin clients on a host JVM reached the live Cloudflare and Jam servers. Add, unlike, delete and cleanup passed. After dropping the guest WebSocket the client automatically rejoined and recovered the queue. Host Android framework types were substituted for these network checks. No physical-device claim.
- The stricter JVM JSON implementation threw on the numeric Commons offset in getString. Read it with optString, still range-check it. Pause unrelated work. Focus on a native authorized audio path and visible in-app YouTube playback. Never send a watch page to ExoPlayer.

- f5c17af · fixed pagination. The rerun with Kotlin, OkHttp, the host JNI library and the live Commons service produced 6 tracks on each of two pages. Rust now parses upstream song links with start times and discards tracking parameters. Ten local Rust tests and strict Clippy passed. PlaybackRouteTest still needs Android execution.

- 70a5443 · Rust song links and exact ID routing. 03517d5 completed all 7 jobs with 20 instrumented tests, [APK](https://github.com/Byan1306/aeri-android/actions/runs/50982377196/artifacts/17514818105).
- 🟢 Host core compiles selected original desktop source functions from the full checkout via core/build.rs. 22 locked tests passed, including 10 desktop tests, and strict Clippy passed. Retain src/sources.rs, src/transfer/mod.rs and src/link.rs when building. The script uses declaration markers and fails on missing boundaries. The Android source adapter and actual playback still need integration.

- 5fd1daa · reuse of desktop Rust engine and fixtures. 🟡 Search now has Play link in Aeri. Pasted links and paired desktop rows prefer a local authorized video ID match. Otherwise use the official visible embed with the package Referer. Data API results request embeddable videos and play through the official UI. EmbeddedPlayerTest checks the request and WebView settings, not real provider playback. Test a permitted video on a phone before claiming playback parity.

- c865b62 · [Android build 50983919120](https://github.com/Byan1306/aeri-android/actions/runs/50983919120). Reuse the desktop address classification on every DNS answer and nested media URL. 23 locked host tests and Clippy passed. Android CI now watches all three desktop source inputs.

- c2949b2 · shared address checks and CI path filters. Host JVM ran two Kotlin → JNI tests with scripted source replies. Matching, title fallback, ticket renewal, refusal of expired inline DASH and opaque media IDs passed. Live Commons returned 6 tracks on each of two pages. The new source client still needs a Media3 loader and UI. No live add-on was used.

- e7fc050 · Kotlin source client. 🟡 Integrated Search an Aeri PC source, Media3's OkHttp loader and DASH module. MediaSession only receives an opaque URI for one active source track. Exercise PlaybackEngineTest with synthetic WAV bytes and both AeriSourceTest cases on API 35. Verify a real authorized add-on and DASH independently. c865b62 built [debug APK](https://github.com/Byan1306/aeri-android/actions/runs/50983919120/artifacts/17516750115) before this integration.

- 3586a5f · [Media3 integration](https://github.com/Byan1306/aeri-android/actions/runs/50984882535). The preceding [emulator report](https://github.com/Byan1306/aeri-android/actions/runs/50983919120/artifacts/17515204897) finished with 21/22 passed. PlayerInstrumentedTest looked for a retired placeholder. Test the editable field and Play link button state before and after input. Keep the home and library assertions. The integration run also predates this fix.

- fbc5dfd · [navigation test](https://github.com/Byan1306/aeri-android/actions/runs/50985074077). The Android core now takes expires() from the checked-in desktop ytdlp.rs and counts() from history.rs directly. No duplicate copies, external executable or login state. 23 tests passed with --locked and strict Clippy, including expiration without expiresAt.

- 480046a · shared desktop expiry and history code. Added an instrumented DASH test that resolves an MPD, relative initialization and media fragments through the same Media3 factory as PlaybackService. The generated 500 ms silent test fixture contains mono AAC at 48 kHz per ffprobe and lives only in androidTest. An emulator pass is still required.

- f0d2298 · [DASH test build](https://github.com/Byan1306/aeri-android/actions/runs/50985395086). Host live smoke rerun passed for 12 unique Commons recordings and a Vorbis probe at 44.1 kHz. Added a separate opt-in test of a six-second public-domain clip (Wikimedia Commons page 160946030, Vorbis 48 kHz, 222643 bytes locally). The test supplies scripted add-on metadata and exercises the actual Android service, network loader, UI and decoder. Enable live_audio in Actions, or pass -Pandroid.testInstrumentationRunnerArguments.aeriLive=true to connectedDebugAndroidTest. Unverified until the emulator report confirms execution.

- d4b04cd · [live audio run 50985773586](https://github.com/Byan1306/aeri-android/actions/runs/50985773586) requested. See PLAYBACK_PARITY.md for the source-by-source analysis, branch requirements and known differences. Playback takes priority over further unrelated development.
