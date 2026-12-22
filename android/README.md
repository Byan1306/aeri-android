# Aeri Android compatibility layer

This branch is based on the original desktop source, not the previous mobile UI.
The `core` crate compiles the original model, translations, preset parser, Opus decoder,
EQ, stereo, reverb, limiter, tempo and spectrum modules directly using path attributes.
The original playlist exporter delegates to the shared file serializer. Android
provides the data directory and app-readable files; original fonts, icons and theme
assets are packaged by the compatibility library. The Tokio runtime is initialized once.

Build native ARM64: `bash android/scripts/build-original.sh` with Android NDK configured.
Build the Android library: `gradle -p android :compat:assembleDebug` with JDK 17 and SDK 35.
The Java JNI API is in `compat/src/main/java/dev/byan/aeri/compat/NativeCore.java`.

This is a compatibility library, not an installable app. It does not yet connect to
the desktop backend, full library/history service, desktop egui UI, or Android MediaSession, audio focus and route recovery. Rodio/CPAL now has a native
file playback adapter with the original mixer-side DSP, seek, pause, volume and EQ. Decoder input is a seekable, app-readable file; Android SAF
descriptor adaptation and network input remain pending. The source and DSP are
reused, not replaced. No builds or device tests were run during this implementation pass.

## Original music search port (uncompiled)

The Android core now directly includes the original `src/ytm.rs` parser and
`src/model.rs` metadata models. `catalog.rs` exposes the original song
search with continuation, filtered categories (songs/videos/albums/artists/
playlists/community/podcasts/episodes), and the original unfiltered Top result
and spelling correction. JNI `NativeCore.searchMusic`, `searchMore` and
`searchLead` return structured JSON rather than inventing a separate catalog.

`ytm_transport.rs` is an Android-only adapter to Aeri's WEB_REMIX request
contract; it does **not** yet reuse the full desktop `ytmapi.rs` logic.
Authentication, secure account persistence, signed-in library and stream
resolution are not wired: signed-in requests deliberately return errors rather
than silently dropping to a different provider. The original `src/ytm.rs`
algorithm is compiled by path; minimal collection/artist types copied from
`src/backend.rs` remain a transitional dependency until the backend is split
into platform-independent modules. The existing Rodio/CPAL/Opus/DSP file
playback path remains unchanged. Search results do not imply that audio can be
resolved or legally streamed.

No builds, device tests, live request validations, or audio playback checks
were performed for these commits. A host Android app, lifecycle, MediaSession,
audio focus, SAF, original egui UI and secure account integration remain pending.

## Follow-up integration (not yet verified)
- Original desktop collection/artist backend structures moved to `src/backend_types.rs` and re-exported on both platforms.
- Original album, artist and playlist details now exposed via JNI, including playlist continuation.
- Original egui theme engine and bidirectional text helper linked directly; OS hooks adapted, no desktop shader declared active. Android renderer and full screen tree still pending.
- GoogleAuthorization uses Google Play Services consent for the public YouTube Data API, requiring application registration. It does not grant a private InnerTube session or music streaming access.
- Explicit direct HTTPS files can be staged on disk (128 MiB limit) and played by the original decoder/output. This is not progressive streaming or playback of search result IDs.
- A dedicated branch workflow checks original parser tests, real anonymous searches and ARM64 build. The initial run failed before starting jobs; no test passed claim.
