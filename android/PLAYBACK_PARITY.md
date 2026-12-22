# Playback parity with Aeri PC

Based on [grapedjuice/ytm-rs at 2a2c345](https://github.com/grapedjuice/ytm-rs/tree/2a2c3451edd3a24f8174ca4f01e1eb3cb8d5e2aa). Upstream is read-only. All Android changes belong on `Byan1306/aeri-android`, branch `android-port`. See [development status](DEVELOPMENT_STATUS.md) for evidence and open tests.

## What happens when the user presses Play

On PC, [backend.rs](../src/backend.rs) coordinates the selection. `start_playback` keeps a generation for the requested track, decides which recording to use and cancels stale work. `find_stream` considers a download, a user's source, the disk cache and remote resolution. `resolve` and `resolve_from` select among provider clients. A delayed higher-quality source can replace the initial stream. [lookups.rs](../src/lookups.rs) shares work between prefetch and playback. The decoder can seek into a shared download and stage the next recording.

Android keeps the existing MediaSessionService and ExoPlayer. One Media3 player handles local music, the library, eligible recordings and authorized add-ons. The application has no automatic WebView fallback. The separate native preview runs only in instrumentation. The PC bridge is optional.

| PC component | Reused or adapted on Android | Limits |
| --- | --- | --- |
| [sources.rs](../src/sources.rs) and [transfer/mod.rs](../src/transfer/mod.rs) | The Rust build compiles the original manifest parser, settings, URL builders, title cleanup, artist comparison, recording version and duration checks, scoring, stream parsing and IP classification. | One public HTTPS add-on at a time. No local-network add-ons, automatic fallback across servers, saved provider secrets or downloads. |
| [link.rs](../src/link.rs), [history.rs](../src/history.rs), [ytdlp.rs](../src/ytdlp.rs) | The checked-out timestamp, listening threshold and URL expiration functions are compiled directly. The Android link parser validates song IDs and drops unrelated query parameters. | Album, playlist and channel links need separate handling. Add-on tracks are temporary and have no persistent listening history. |
| [ytm.rs](../src/ytm.rs) and [ytmapi.rs](../src/ytmapi.rs) | Adapted song rows, continuation tokens, localized metadata and request construction in [music_search.rs](core/src/music_search.rs). OkHttp handles documented services. | The WEB_REMIX builder is offline code. No outgoing request to the private music API. The optional Data API searches embeddable videos. It does not grant access to a music account. |
| [webmusic.rs](../src/webmusic.rs), [innertube.rs](../src/innertube.rs), [login.rs](../src/login.rs), [node.rs](../src/node.rs), [jsc.rs](../src/jsc.rs) | Session-only Data API search supplies metadata. The app does not copy session cookies or run external scripts. | No imported PC session, account library or private player client. A login, region restriction, age check or disabled embed can prevent playback. |
| [stream.rs](../src/stream.rs), [dash.rs](../src/dash.rs), [hls.rs](../src/hls.rs), [audio_cache.rs](../src/audio_cache.rs) | Media3 handles buffering, byte ranges, seeking, progressive formats and DASH. Library items use the existing local/offline route. | No PC shared download cache, gapless prefetch coordinator or mid-track source upgrade. Add-ons follow the original format check for progressive files and DASH. The regular Media3 factory retains HLS support. |
| [audio.rs](../src/audio.rs), [quality.rs](../src/quality.rs) and [media.rs](../src/media.rs) | Media3 handles playback focus, system controls, speed and output. The service installs a PCM16 processor using [the original EQ](../src/audio/eq.rs) and optional system EQ fallback if JNI is missing. | The native preview is bounded to ten seconds. Codec availability depends on the device. Desktop visualization, exclusive output and quality reporting are incomplete. No comparative battery benchmark. |
| [jam.rs](../src/jam.rs), history and sync | Existing queue, guest permissions, reconnection, listening thresholds and encrypted portable library remain independent of the resolver. | Guests need their own matching audio. Source URLs and YouTube embed sessions are never Jam media. Cross-device audio timing still needs hardware tests. |

## Integration boundary

[build.rs](core/build.rs) selects Rust declarations from the checked-out sources in the full checkout. It writes only to Cargo's output directory. A missing boundary stops the build. Review each selected declaration and run the upstream fixtures when updating the desktop snapshot. A self-contained copy of the Android subdirectory cannot build the core alone.

1. Search an Aeri PC source accepts a trusted add-on address. Rust normalizes it and builds the manifest and search URLs. Kotlin makes cancellable requests with a 2 MiB limit. Empty results can trigger the original title-only query. Providing an artist enables the original recording matcher, which needs duration information from at least one side. A free search leaves selection to the user.
2. [AeriSource.kt](app/src/main/java/dev/byan/aeri/AeriSource.kt) asks [sources.rs](core/src/sources.rs) over JNI to validate inline audio or build the selected track's stream request. Rust rejects explicit encryption, errors, insecure origins, stale links and unsupported manifests. Configure only sources you have permission to use. A valid response alone cannot establish rights to a recording.
3. The session receives a random ID, opaque URI, title and artist. [SourcePlayback.kt](app/src/main/java/dev/byan/aeri/SourcePlayback.kt) resolves the URI on the Media3 loader thread. The resolver passes only metadata over JNI. A separate DSP call processes decoded PCM from the Media3 sink. A reopened stream can renew an expiring endpoint without changing the container. An expired inline URL requires a new search. DASH segment URLs and DNS answers are checked again. Redirects are disabled.
4. A pasted song link first checks for an authorized library match with the exact video ID, preferring an offline copy. An unmatched ID ends with a message. Search results also require a library match. No video is sent to an extractor.

## Audio paths in this branch

1. Media3 1.8 owns the service, audio focus, audio track, queue and notifications. [DesktopEq](app/src/main/java/dev/byan/aeri/DesktopEq.kt) processes compatible 16-bit PCM via a direct buffer. Rust holds the filters per playback thread and resets state on flush. The native library receives the ten gains without retaining the Java buffer. Passthrough and offload cannot be assumed to run this processor.
2. [Native preview](core/src/preview.rs) decodes a maximum of 2 MiB of input and ten seconds of PCM ahead of time. Rodio 0.23.0 uses Symphonia 0.5.5. Converters consume the first nonempty packet even for Vorbis headers with no frames. CPAL 0.18.2 uses [AAudio](https://developer.android.com/ndk/guides/audio/aaudio/aaudio) on Android. A process-wide application context is initialized once for CPAL's AudioManager queries. AAudio callbacks copy prepared samples and update an atomic frame counter. There is no decoding, network I/O or allocation in the application callback.
3. Next, make one session-owned renderer stream through a bounded ring buffer with cancellation, generation-aware seek, route rebuilds and focus handling. Account for codec delay and padding. Keep Media3 until an A35 run demonstrates long playback, transitions and recovery. The test function must never be called on the main thread or used as a full-track player.

| Dependency | Android decision |
| --- | --- |
| InnerTube | Keep offline parsing isolated. No private provider requests or imported account state. |
| yt-dlp | Only the original expiration parser is shared. The PC Python subprocess and its extraction logic are outside mobile playback. |
| Node.js | Desktop executable bootstrap is unsuitable for the APK. No JS runtime is required to use authorized direct URLs. |
| RQuickJS 0.14 | Native compilation would require a per-ABI QuickJS C build, runtime limits and lifecycle ownership. The current PC worker is tied to provider scripts and is excluded. |
| Tokio 1.53 | Network and timer tasks could share a scoped runtime, provided native cancellation follows MediaSession. The current adapter uses coroutines, OkHttp and Media3 loader threads. No second async runtime is started. |
| Desktop cache | No persistence of signed media URLs. Range requests and endpoint renewal are separate from local licensed downloads. The PC shared download and quality-switch coordinator is still open. |

## Decoder measurements for 7de47fd

The [native preview](core/src/preview.rs) reuses desktop [Opus](../src/opus.rs), [MP4 edit-list trimming](../src/stream.rs) and [box parsing](../src/video.rs). Single-stream Vorbis uses the final granule position. The Linux release example decoded an actual [public-domain excerpt](https://commons.wikimedia.org/wiki/Special:Redirect/page/160946030) and six local conversions. All peaks were nonzero. Counts are stereo frames at 48 kHz.

| Input | Rust | FFmpeg raw PCM |
| --- | ---: | ---: |
| Original Vorbis, 48 kHz | 288047 | 288047 |
| Opus, 48 kHz | 288047 | 288047 |
| FLAC, 48 kHz | 288047 | 288047 |
| AAC in M4A, 48 kHz | 288048 | 288768 |
| ALAC in M4A, 44.1 kHz | 288048 | 288048 |
| MP3, 44.1 kHz | 288048 | 288048 |
| PCM16 mono WAV, 44.1 kHz | 288048 | 288048 |

The AAC file reports 288048 ticks at 1/48000 s. The Rust result agrees with its presentation duration, one frame longer than the original. FFmpeg emitted 720 additional frames for this conversion. Recheck other encoders and capture a real track boundary before claiming gapless playback. Duration alone cannot establish waveform accuracy.

Set CLIP to a permitted short file and run from the checkout root. Divide FFmpeg's byte count by four for stereo frames.

```sh
cargo run --locked --release --manifest-path android/core/Cargo.toml --example check_recording -- "$CLIP"
ffprobe -v error -show_entries stream=codec_name,channels,sample_rate,duration_ts,time_base "$CLIP"
ffmpeg -v error -i "$CLIP" -ar 48000 -ac 2 -f s16le - | wc -c
```

## Why the PC executables stay outside the APK

The desktop Node.js bootstrap downloads a program to a writable data folder and runs it alongside yt-dlp. Android [restricts execution from app home directories](https://developer.android.com/about/versions/10/behavior-changes-10#execute-permission) for this target. Packaging an interpreter for each ABI would add maintenance and provide no service authorization. The Android NDK already builds the portable Rust functions for four ABIs. A provider offering an authorized direct stream can use the add-on contract without an interpreter.

[YouTube developer policies](https://developers.google.com/youtube/terms/developer-policies) cover undocumented APIs, separate audio and background players. [Embed requirements](https://developers.google.com/youtube/terms/required-minimum-functionality) specify the app identity and minimum visible area. [Data API search](https://developers.google.com/youtube/v3/docs/search/list) supplies metadata. A Data API key, OAuth sign-in or paid subscription alone is insufficient evidence of permission to supply standalone audio to ExoPlayer. Any future direct integration needs a supported playback API or documented provider authorization.

Implementation references include [Android JNI guidance](https://developer.android.com/training/articles/perf-jni), [Media3 data source customization](https://developer.android.com/media/media3/exoplayer/customization), [DASH](https://developer.android.com/media/media3/exoplayer/dash) and [background playback](https://developer.android.com/media/media3/session/background-playback).
