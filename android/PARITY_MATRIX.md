# Aeri Android feature audit

Reference [Aeri PC 2a2c345](https://github.com/grapedjuice/ytm-rs/tree/2a2c3451edd3a24f8174ca4f01e1eb3cb8d5e2aa) reviewed on 2026-12-22. Compare the [desktop feature list](../README.md#features), [pages, library tabs and player panels](../src/ui/mod.rs), [settings inventory](SETTINGS_MATRIX.md) and [current build evidence](DEVELOPMENT_STATUS.md). Android work stays on android-port. Source inspection establishes implementation only. A device result applies exclusively to the build and route named in the report.

- **Partial** means usable code exists with missing coverage or acceptance.
- **Probe** means an isolated path exists outside regular playback.
- **Blocked** means the provider integration needs documented permission or another external requirement.
- **Open** means the port or evidence is missing. **Platform** identifies desktop-only behavior needing a mobile decision.

## Sound and delivery

| Feature | State | Current path or next evidence |
| --- | --- | --- |
| Independent local playback | Partial | Document picker and Media3. Test persistent access after reboot. |
| Authorized HTTPS audio | Partial | Direct URL and catalog. Verify the supplier's right to stream each selection. |
| YouTube Music standalone audio | Blocked | No supported standalone stream contract identified. See [provider boundary](PLAYBACK_PARITY.md). |
| YouTube video metadata | Partial | Data API with a session key. Test a real project with quota. |
| YouTube links | Partial | Rust song ID and timestamp. Authorized exact library match only. |
| InnerTube | Blocked | Offline response parsing only. No private client requests. |
| Public add-on search | Partial | Original matching and fallback. Need live manifest from an authorized operator. |
| Expiring URLs | Partial | Reopen through a renewable endpoint. Inline URLs require a fresh search. |
| DASH | Partial | AAC segments tested with fixtures. Need live authorized manifest. |
| HLS | Partial | Media3 dependency for regular URLs. Need a live playlist test. |
| Lossless | Partial | FLAC decoder enabled. Verify actual output format and resampling. |
| Opus and premium quality | Blocked | Desktop Opus decoded a local transcode on the host. Premium delivery requires provider authorization. |
| Multi-source upgrade | Open | No playback-generation-aware handoff between suppliers. |
| Persistent audio cache | Open | Buffering and licensed downloads only. Need a provider-specific retention policy. |
| Rodio / Symphonia | Probe | Decode bounded clips into stereo at 48 kHz. Validate full streams, trim and seek. |
| CPAL / AAudio | Probe | Fixed stereo float output. Device callback progress alone cannot establish audible output. |
| Ten-band EQ | Partial | Original Rust filters, presets, manual gains and headroom in Media3 PCM16. Check route changes and clipping on hardware. |
| System fallback EQ | Partial | Available for builds without the JNI library. Device-dependent bands. |
| Playback speed | Partial | Media3 controls. Measure pitch and drift. |
| Independent pitch / transpose | Open | No separate mobile pitch control. |
| Volume normalization | Open | EQ headroom does not measure loudness. Need trusted loudness data or an analyzer and limiter. |
| Mono / balance / crossfeed | Open | Evaluate desktop stereo processor against channel layouts. |
| Reverb and vocal separation | Open | Need DSP integration and mobile memory profile for models. |
| A–B repeat | Partial | Service checks a minimum half-second loop. Check seek precision and transition reset. |
| Sleep timer | Partial | In-service delayed pause. Check deep sleep and process restarts. |
| Library queue | Partial | Move, remove, add and restore. Check stale file grants and duplicate IDs. |
| Add-on queue | Partial | Up to 50 temporary tickets. Only opaque IDs reach MediaSession. Mixed queues stay out of preferences. |
| Preload | Partial | Five-second Media3 target. Measure actual bytes and metered-network cost. |
| Automatic advance | Partial | API 35 checked automatic transition and completion for two IDs of one recording. Check distinct long tracks on hardware. |
| Gapless | Open | Need waveform capture of contiguous tracks with known encoder padding. |
| Crossfade | Open | Original EQ glide exists. Two-source overlap, fade style and silence detection are missing. |
| Shuffle and repeat | Partial | Media3 state, including saved library queues. Test restore. |
| Smart shuffle / autoplay radio | Open | Requires related-track selection and queue policies. |
| Skip silence | Open | Verify end detection before trimming quiet music. |
| Connection recovery | Partial | Bounded HTTP retries. Verify connectivity loss and recovery on device. |
| Audio focus and interruptions | Partial | Media3 manages focus. Check incoming calls, alarm and resume. |
| Background service | Partial | MediaSessionService and local wake mode. Test uninterrupted playback under One UI. |
| Lock screen | Partial | MediaSession. Test screen-off pause, skip, seek and resume. |
| Bluetooth | Partial | System route. Test disconnect, reconnect and remote controls. |
| Wired / USB headphones | Partial | Noisy route handling. Verify disconnect pauses playback. |
| Android media controls | Partial | Session with system notification. Verify artwork and controls on phone. |
| Chromecast | Open | No Cast sender, receiver or authorized delivery route verified. |
| AirPlay | Open | Assess compatible sender and discovery with a receiver. |

## Music, library and social features

| Feature | State | Current path or next evidence |
| --- | --- | --- |
| Home / listen again | Partial | Recent tracks and library-based recommendations. |
| Personalized mixes | Blocked | Requires an authorized account feed. |
| Explore | Open | No full browse page or mood filters. |
| New releases | Open | Need licensed catalog metadata and paging. |
| Charts | Open | Need an authorized charts provider. |
| Search | Partial | Local title, artist and album, provider search and optional bridge. |
| Search result pagination | Partial | API continuation tokens. Check region and quota failures. |
| Artist pages | Open | Local text search only. |
| Album pages | Open | Local metadata only. |
| Playlist pages | Partial | Local playlist contents and import by song ID. |
| Library | Partial | Persistent local metadata and portable backup. Test large libraries. |
| Favorites | Partial | Local likes and portable sync. |
| Dislikes and explicit filters | Open | Missing rating policies and source flags. |
| Saved albums | Open | No independent album collection. |
| Artist subscriptions | Blocked | No authorized account integration. |
| Podcast shows | Open | Requires episode and resume state. |
| Playlists | Partial | Create, delete, add and remove. Missing full reorder and cover editing. |
| Drag and drop | Open | Queue buttons exist. No shared touch drag behavior. |
| Find in list | Partial | Search tab filters the library. No per-list find. |
| Listening history | Partial | Desktop import, played time threshold and latest date. No complete event timeline. |
| Statistics | Partial | Totals and play counts. Missing detailed time series. |
| Uploads | Blocked | Local import exists. No provider upload API configured. |
| Authorized downloads | Partial | Requires explicit permission in the catalog. Check cancellation and storage pressure. |
| Offline playback | Partial | Local URI preferred. Test airplane mode and device reboot. |
| Tagged exports / conversion | Open | No AAC/Opus tagging or MP3 conversion workflow. |
| Kept playlists | Open | No automatic signed-source renewal or cleanup. |
| Related tracks | Open | Need authorized recommendations. |
| Comments | Open | No comments panel or provider integration. |
| Music video switching | Open | Automatic WebView fallback removed. |
| SponsorBlock | Open | No video timeline integration. |
| Song recognition | Open | No microphone or playback-capture flow. |
| Jam | Partial | Host, guest, queue requests, reconnect and ticks. Need PC interop and drift measurements on two devices. |
| Encrypted cloud sync | Partial | Preserve existing conflict handling, credentials and portable metadata. Test simultaneous real-device changes. |
| Desktop bridge | Partial | Optional remote control and library transfer. Check LAN and VPN handoff. |
| Last.fm | Open | Need approved client registration, consent, session handling and scrobble queue. |
| ListenBrainz | Open | Need opt-in credentials, submission retries and deduplication. |
| Discord presence | Open | Desktop IPC unavailable on Android. Evaluate supported mobile mechanisms. |
| Spotify transfer | Open | Desktop JSON import does not connect to Spotify. Need authorized export matching and reporting. |
| Other service links | Open | No generic music-service resolver. |
| Provider accounts | Blocked | Need approved mobile authorization and scopes for each service. |

## Visual interface and platform

| Feature | State | Current path or next evidence |
| --- | --- | --- |
| Rust egui UI | Partial | egui 0.37 color types and original preset code. Compose still owns layout and rendering. |
| eframe and winit | Open | Need Android activity, surface lifecycle, touch, IME, back and inset integration. |
| Desktop shell | Open | Split service-dependent state from [shell](../src/ui/shell.rs) and [app](../src/ui/mod.rs). |
| Pages and cards | Open | Port [pages](../src/ui/pages.rs) and [widgets](../src/ui/widgets.rs) for narrow widths. |
| Now playing | Partial | Existing mobile player. Original [nowplaying](../src/ui/nowplaying.rs) layout pending. |
| Queue drawer | Partial | Mobile list only. Check current upstream full-height behavior. |
| Jam screen | Partial | Existing settings controls. Shared [Jam UI](../src/ui/jam.rs) pending. |
| Menus and dialogs | Partial | Mobile dialogs remain. [Shared dialogs](../src/ui/dialogs.rs) pending. |
| Theme presets | Partial | 30 original definitions. Selected dark colors, radii and font families cross JNI. |
| Theme marketplace | Open | Desktop install code present in preset module. No mobile store or asset installation. |
| Theme file / custom colors | Open | Alternative palette removed. No desktop theme.conf import. |
| Light mode | Open | Current bridge uses dark mode. |
| Original fonts | Partial | Five bundled families and licenses. Need full weight and script fallback parity. |
| Original icons | Partial | Lucide navigation glyphs. Remaining controls use Material icons. |
| Languages | Partial | 23 catalogs feed selected labels. Full Fluent formatting and app-wide translation remain open. |
| Animated background | Open | [Shader](../src/shader.rs) and GPU lifecycle pending. |
| Shadows / glass / transitions | Open | Need original renderer and comparable captures. |
| Visualizer | Open | No spectrum renderer wired to playback. |
| Lyrics by line | Partial | Local LRC and permitted catalog lyrics. |
| Lyrics by word | Partial | Enhanced LRC timestamps and highlighting. Test offsets and seeking. |
| Karaoke | Partial | Shared [karaoke renderer](../src/ui/karaoke.rs) and animation pending. |
| Romanization | Open | No mobile provider fallback. |
| Lyrics translation | Open | Requires authorized service and language settings. |
| Per-song sound and lyric timing | Open | No persistent per-song profiles. |
| Touch gestures | Partial | Scrolling and sliders. Test system back and one-handed reach. |
| Mini player | Partial | In-app compact bar only. Desktop floating window behavior differs. |
| Command palette | Open | No mobile equivalent yet. |
| Global shortcuts / title bar / tray | Platform | Android media keys and service replace some desktop actions. |
| Proxy | Partial | Add-ons use direct connections. No proxy selector. |
| Updates | Platform | Development artifacts only. No publisher-signed update channel. |
| Battery, startup, memory and graphics | Open | Collect comparable A35 traces with the same tracks and screen brightness. |
