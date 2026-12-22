# Original Aeri catalog search on Android

This is a port of the checked-out Aeri PC catalog parser, not a new music catalog.
It deliberately does not ship a default connection to an undocumented service.

## Original architecture

- `src/backend.rs`, `Backend::search`: concurrently requests the lead result,
  songs, videos, artists, albums, playlists, community playlists and (when
  enabled) podcasts and episodes. `SearchResults` separates tracks and cards.
- `src/ytm.rs`: `Filter::params`, `search_songs_page`, `search_videos_page`,
  `search_more`, `search_page_rows`, `track_page`, `list_item`, `list_card`,
  `parse_lead`, and helpers parse the original response. Cards retain their
  target type and ID; tracks retain all linked credits, album ID, duration,
  thumbnail URLs and sizes, video/explicit flags, count and track number.
- `src/model.rs`: original `Track`, `Link`, `Thumb`, `Card`, `Target`.
- `src/ytmapi.rs`: desktop network implementation for the private WEB_REMIX
  InnerTube endpoint, including web-client version/visitor discovery, cookie
  session, account state, retry and regional checks. `src/innertube.rs` is
  associated with playback clients, rather than the search parser.
- `src/sources.rs`, `src/stream.rs`, `src/ytdlp.rs`, `src/audio.rs`:
  source matching, stream resolution, external extractor and playback are
  separate concerns. Rodio/Symphonia/CPAL decoding and Media3 do not themselves
  grant rights to retrieve a provider's audio.

## Android boundary

`android/core/build.rs` compiles the portable declarations directly from those
original Rust source files. The mobile adapter in `music_search.rs` accepts
a category and either a query/cursor (plan) or provider response (parse).
Signed-in PC cache side effects are deliberately no-ops; the original card
and track metadata remain intact. JNI format 0 carries UTF-8 JSON bytes.
Kotlin `MusicSearch.kt` maps the original structures into typed DTOs, performs
bounded HTTPS transport and renders categories in the existing search screen.
Search results never contain or imply an audio URL. No alternative catalog is
queried as a fallback. On selection only an independently authorized library
audio item explicitly associated with the same video ID can be played. The
queue contains only independently authorized matches, not search results
without audio. Media3 remains the service player.

## Authorization and limitations

YouTube's public Data API `search.list` provides videos, channels and playlists,
not the complete YouTube Music catalog response and its linked music metadata.
YouTube's developer policies prohibit scraping, undocumented services/access
without permission, separating audio from video, and background playback of
the YouTube player outside the permitted experience. See:
- https://developers.google.com/youtube/terms/developer-policies
- https://developers.google.com/youtube/terms/developer-policies-guide
- https://developers.google.com/youtube/data/reference/rest/v3/search/list

A GPL license for Aeri's desktop code does not grant these provider permissions.
No permission or licensed original catalog endpoint has been supplied to this
project. The fork does not port the private transport, scrape the web client,
extract YouTube audio, circumvent any challenge or redirect to another app.
A build with no authorized catalog endpoint explicitly reports that access is
unavailable. An APK build passing does not establish real search or playback.

If YouTube expressly authorizes original-catalog delivery, the publisher may
configure `AERI_AUTHORIZED_YTM_SEARCH_URL` at Android build time for that
authorized HTTPS service. This is an integration contract, not a deployed
service, proxy, or grant of rights. It accepts a POST with the original
Rust-generated request as `request` and the original category as `category`
and returns the corresponding original catalog response JSON. No credentials
are committed, no endpoint is shipped by default, direct private YouTube API
origins are refused, and redirects and private-network DNS are refused.
The transport is separated so a documented provider-approved API can replace
the adapter without changing the original metadata parser or player.
Authorization for search is separate from any permission to deliver audio.

Tests of the parser use the original Aeri PC trimmed response fixture for
Blinding Lights. They are offline regression fixtures, **not** evidence of a
live catalog search or a playable YouTube Music recording. The CI workflow
runs native parser tests, JNI and playback-engine regressions, not a test of
live YouTube Music playback. It no longer publishes an APK on fixture success.
