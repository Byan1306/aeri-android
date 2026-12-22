# Android port — development branch only

This native Kotlin/Compose and Media3 companion is under development. It is not a release and is not yet feature-equivalent to the desktop app. It is derived from Aeri's project and distributed under the root GPL-3.0 license; keep original notices and the corresponding source. New mobile files are marked GPL-3.0-only.

Build with JDK 17, Android SDK 35 and Gradle 8.13:
```sh
gradle :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

The app is intentionally provider-agnostic for the first implementation: import audio that you are permitted to play or use an authorized HTTPS audio URL. Local documents use Android's Storage Access Framework. Aeri's private service adapters, desktop integrations and phone-to-PC pairing require separate work; do not expose the original unauthenticated localhost remote port to the network. No service credentials are shipped.

Not a production build. A release requires device and accessibility testing, media source authorization, security review, upstream license review, and end-to-end feature parity verification.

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

## Optional Jamendo search

The Search tab also supports the official Jamendo v3 read-only tracks API. Create an application at https://developer.jamendo.com/ and enter your client ID in the app (not in this public repository). It is held in memory. Search results use the stream URL, artist and track attribution, images, available lyrics and the track's license link. Downloads use the separate download URL **only** if the API explicitly allows them. Respect Jamendo's API terms and each track's license. This is an alternative catalog; it does not include the YouTube Music catalog or sync a YouTube account. Provider responses are tested with fixtures; live search needs a valid client ID. The app does not use the documentation's test-only ID for production.

API references: https://developer.jamendo.com/v3.0/tracks and https://developer.jamendo.com/v3.0/authentication.

## Publisher signing (not a published release)
Android release signing is configured when all four environment variables are provided on the publisher's private build machine: `AERI_KEYSTORE` (absolute keystore path), `AERI_STORE_PASSWORD`, `AERI_KEY_ALIAS`, and `AERI_KEY_PASSWORD`. Do not commit the keystore or secrets; keep a secure backup. Create the keystore in Android Studio on your own machine. With those variables set privately, run `gradle :app:assembleRelease :app:bundleRelease` and verify the result with Android SDK `apksigner verify --verbose`. Builds without those variables remain unsigned release builds; debug APKs are signed by the standard development key only. See https://developer.android.com/build/building-cmdline for signing instructions. Do not publish this development branch as a final release.

## Local + online private sync

Configure one or both addresses of the same PC bridge: Wi-Fi LAN and a private VPN across the internet. The app can use the other address when one is unreachable, with both listeners sharing the same paired TLS identity and portable library. The user can enable a one-minute auto-merge while Android is foregrounded; music on the phone remains independent. See [companion setup](companion/README.md). This is private remote access, not a hosted cloud service: the PC must be running, and the user must configure a VPN on both devices.

## Original Rust desktop catalog bridge (optional)

A matching fork desktop build can serve a bounded metadata-only search using its existing Aeri Rust search parser through the private, paired bridge. Android can open the returned track in the official YouTube Music app/browser or send it to Aeri's actual PC queue. It never exports credentials or media URLs. Both catalog flags must be opted into; review service authorization before enabling. See [desktop catalog setup](companion/README.md). Full standalone native YouTube Music streaming and account-level sync remain unimplemented. Jam protocol interoperability is described below.

## Cloud library, Jam and Rust extraction

- Cloud library works with a separate ciphertext-only HTTPS storage service. A Python server and Cloudflare Worker deployment are in [cloud/](cloud/README.md). Generate one random private key for your own devices; share only Jam codes with friends. The beta default is https://aeri-library-sync.oso36676.workers.dev, overridable through `AERI_CLOUD_URL`. Live two-client tests covered addition, unlike and deletion; the merge uses encrypted per-device baselines. Android hardware testing is still required.
- Jam uses Aeri's original v1 relay wire protocol. Create or join a room in Settings, share its six-character code, control guest permissions, and follow the host with locally available authorized tracks matched by video ID. Missing tracks pause playback; guests can request queue additions only if the host has the authorized audio. Foreground-only beta with manual reconnect; live original relay smoke tests passed host/guest join, control permissions, queue state, guest seek request, playback tick and room closure using synthetic metadata. Physical audio synchronization remains unverified. Use the original relay only if permitted, or deploy the upstream `server/` on infrastructure you control.
- The small GPL Rust crate under `core/` extracts the original listening count, Jam code and video-ID validation, and bounded playback-clock calculations. The Android app calls it through JNI with Kotlin fallback in local developer builds; CI packages four Android ABIs using the NDK. This is not the complete original Rust streaming/account backend. No private media extraction or account secrets are included.
- Publisher-owned release signing is supported by `scripts/build-release.sh` (requires JDK, Gradle, SDK/NDK, Rust and private environment variables). `scripts/device-test.sh` runs Android instrumentation on an explicitly selected physical phone. No signing key or phone is available to the development environment; neither script constitutes a performed production release.
