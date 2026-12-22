# Aeri Android development build

This Kotlin, Rust and Media3 port is under development on `android-port`. Preserve the upstream notices and corresponding source under the root GPL-3.0 license. See [playback parity](PLAYBACK_PARITY.md) for the desktop integration and [test evidence](DEVELOPMENT_STATUS.md) for release status.

## Build from the full checkout

Use Linux x86_64, Rust with rustup, JDK 17, Gradle 8.13, Android SDK 35 and NDK 27.2.12479018. Start at the repository root.

```sh
cd android
export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/27.2.12479018"
bash scripts/build-native.sh
gradle --no-daemon :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

Building Gradle alone on a fresh checkout omits the native engine. The APK is in `app/build/outputs/apk/debug/`. The Actions artifact contains a debug-signed APK. Debug certificates can differ across runners. Back up your library before removing an existing installation.

## Play on the phone without a PC

- **Home → Import music** opens the system document picker. Select files you may play. Tap a track to start playback. Direct HTTPS URLs and catalog links should be permanent addresses you can store and sync.
- **Search → Search an Aeri PC source** uses an authorized add-on with the original source protocol. Supply a trusted public HTTPS manifest. No source is preconfigured. Select a recording or add it to the queue. Up to 50 temporary tickets stay in process memory. Forget address clears the search field. Active tickets retain the information needed to renew playback during the session.
- **Search → Play link in Aeri** reads a song ID and timestamp. Playback requires an explicit matching video ID on audio you have the right to play. The original YouTube Music search parser is compiled from Aeri PC and exposes its categories and metadata through JNI. Live catalog access requires express provider authorization; with no authorized endpoint configured, search is explicitly unavailable. There is no alternate catalog or streaming fallback. See [original search port](ORIGINAL_SEARCH_PORT.md).
- **Now playing → EQ** offers the desktop presets and ten band sliders. Apply saves the manual curve. Select Off to return to the original signal. The primary route is Media3 with a Rust PCM processor. The separate Rodio/AAudio test path is limited to short recordings.
- **Settings → Themes** selects a desktop preset. The mobile shell reads some colors, fonts and radii. See [feature status](PARITY_MATRIX.md) and [settings](SETTINGS_MATRIX.md) for remaining work.

Experimental PC control is available via the separately started [TLS bridge](companion/README.md). It uses the original desktop's remote commands, pairs with a certificate fingerprint and a per-process random token, and does not stream audio. The portable-library protocol below transfers metadata separately.

## Authorized catalog and offline audio

The Search/Settings catalog button accepts HTTPS JSON from a provider you control or have permission to use. It is not a YouTube Music login, extraction or streaming integration. Example format (placeholder URLs, not playable):

```json
{"version":1,"tracks":[{"title":"My recording","artist":"Artist","album":"Album","audioUrl":"https://music.example.org/recording.mp3","artworkUrl":"https://music.example.org/cover.jpg","lyrics":"[00:01.00]Original lyrics","downloadAllowed":true}]}
```

Supply your own direct media URLs; downloadable tracks must be explicitly licensed for offline use and served as an audio MIME type. Optional `videoId` (11-character upstream video ID) matches authorized audio to desktop metadata. No content is bundled. Catalog lyrics are supplied by the provider, not scraped. Catalog refresh preserves favorites and listening stats. Recommendations are local artist-based suggestions, not the desktop service's recommendation engine.

## Portable sync and listening together

Pair with the TLS desktop bridge as before. Its optional `--library PATH` stores a private portable JSON library on the PC. Settings → Sync portable library merges authorized HTTPS tracks, playlist memberships, favorites and latest listening date. Concurrent writes are rejected by revision; retry after refreshing. It deliberately does **not** write to the desktop application's YouTube account, synchronize deletions, or copy local file permissions/audio. Play counts merge by maximum, not per-event history. Use export/import for portable backups. Import an upstream desktop playlist exported as JSON: tracks are matched by `videoId`, and unmatched rows are reported. Never expose the bridge or pairing token to the internet.

Follow PC playback is an experimental LAN listening mode: each paired phone follows the desktop state where a licensed audio match exists; position is corrected approximately, not sample-accurately. Continue on phone pauses the PC and starts the matched track at its last reported position. The independent encrypted cloud library and Jam beta are described below.

## Release status

Development branch only. The original desktop app remains untouched. Full provider/account integration, native upstream Jam, Rust core integration, and physical-device testing are not yet complete. A distribution release must be built, tested and signed with a publisher-owned key; do not commit signing keys.

Catalog tracks may alternatively supply `lyricsUrl` pointing to a permitted HTTPS text/LRC file; opening the Lyrics panel fetches it only if no local lyrics are present. Upstream desktop history exports (JSON lines) can be imported in Settings; matched tracks' counts and last-listened dates merge idempotently by maximum. The playback service applies the desktop listening threshold (at least half the track or four minutes, excluding tracks shorter than 30 seconds) independently of whether the UI is foregrounded. Queue and position are restored without autoplay. Phone-to-PC handoff is available only when the same matched track is already loaded on the desktop.

## Existing libraries

The independent Commons and Jamendo search controls and automatic embedded video fallback have been retired. Existing library entries, license links and downloaded files remain in place. The public-domain sample in live instrumentation is a test recording only.

## Install a development build

Open the [current build report](DEVELOPMENT_STATUS.md). Download either the development artifact or the smaller R8 preview, extract the ZIP and open the APK on the phone. Both use package `dev.byan.aeri`. These are different temporary signing identities. Back up your library before switching builds. If Android rejects an update, preserve the old installation until your data is backed up. Local document permissions and offline files may need to be restored separately.

For device acceptance use [the A35 checklist](A35_ACCEPTANCE.md). Production signing is separate from preview verification.

## Publisher signing (not a published release)
Android release signing is configured when all four environment variables are provided on the publisher's private build machine: `AERI_KEYSTORE` (absolute keystore path), `AERI_STORE_PASSWORD`, `AERI_KEY_ALIAS`, and `AERI_KEY_PASSWORD`. Do not commit the keystore or secrets; keep a secure backup. Create the keystore in Android Studio on your own machine. With those variables set privately, run `gradle :app:assembleRelease :app:bundleRelease` and verify the result with Android SDK `apksigner verify --verbose`. Builds without those variables remain unsigned release builds; debug APKs are signed by the standard development key only. See https://developer.android.com/build/building-cmdline for signing instructions. Do not publish this development branch as a final release.

## Local + online private sync

Configure one or both addresses of the same PC bridge: Wi-Fi LAN and a private VPN across the internet. The app can use the other address when one is unreachable, with both listeners sharing the same paired TLS identity and portable library. The user can enable a one-minute auto-merge while Android is foregrounded; music on the phone remains independent. See [companion setup](companion/README.md). This is private remote access, not a hosted cloud service: the PC must be running, and the user must configure a VPN on both devices.

## Original Rust desktop catalog bridge (optional)

A matching fork desktop build can serve a bounded metadata-only search using its existing Aeri Rust search parser through the private, paired bridge. Use Play in Aeri for an authorized local match. The separate PC queue actions control desktop playback. It never exports credentials or media URLs. Both catalog flags must be opted into; review service authorization before enabling. See [desktop catalog setup](companion/README.md). Full standalone native YouTube Music streaming and account-level sync remain unimplemented. Jam protocol interoperability is described below.

## Cloud library, Jam and Rust extraction

- Cloud library works with a separate ciphertext-only HTTPS storage service. A Python server and Cloudflare Worker deployment are in [cloud/](cloud/README.md). Generate one random private key for your own devices; share only Jam codes with friends. The beta default is https://aeri-library-sync.oso36676.workers.dev, overridable through `AERI_CLOUD_URL`. Live two-client tests covered addition, unlike and deletion; the merge uses encrypted per-device baselines. Android hardware testing is still required.
- Jam uses Aeri's original v1 relay wire protocol. Create or join a room in Settings, share its six-character code, control guest permissions, and follow the host with locally available authorized tracks matched by video ID. Missing tracks pause playback; guests can request queue additions only if the host has the authorized audio. The foreground client retries a dropped connection up to six times and requests fresh state. Rejoin manually if retries run out. Earlier live original relay smoke tests passed host/guest join, control permissions, queue state, guest seek request, playback tick and room closure using synthetic metadata. Physical audio synchronization remains unverified. Use the original relay only if permitted, or deploy the upstream `server/` on infrastructure you control.
- The Rust core reuses desktop add-on, link, expiry, history and matching code. It also handles Jam validation and clock calculations. Only a subset has a Kotlin fallback. Search, source resolution and native link parsing require JNI. CI packages four Android ABIs using the NDK. This is not the complete original Rust streaming/account backend. No account secrets are included.
- Publisher-owned release signing is supported by `scripts/build-release.sh` (requires JDK, Gradle, SDK/NDK, Rust and private environment variables). `scripts/device-test.sh` runs Android instrumentation on an explicitly selected physical phone. No signing key or phone is available to the development environment; neither script constitutes a performed production release.
