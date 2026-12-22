# Desktop settings inventory

134 portable preferences

Source keys from [settings_file.rs](../src/ui/settings_file.rs) at Aeri PC 2a2c345. Android has no desktop settings importer. Machine-specific settings such as output device, download location and sign-in fall outside this list. See the [feature audit](PARITY_MATRIX.md) for those flows.

## Playback

| Key | State | Android coverage or open work |
| --- | --- | --- |
| `autoplay` | Partial | Media3 advances within the current queue. No generated radio. |
| `double_click_to_play` | Open | No equivalent verified on Android. |
| `smart_shuffle` | Open | No equivalent verified on Android. |
| `shuffle_unplayed_albums` | Open | No equivalent verified on Android. |
| `normalize` | Open | No equivalent verified on Android. |
| `log_volume` | Open | No equivalent verified on Android. |
| `volume_step` | Open | No equivalent verified on Android. |
| `pause_fade` | Open | No equivalent verified on Android. |
| `skip_silence` | Open | No equivalent verified on Android. |
| `pick_up_queue` | Partial | Library IDs and position restored. No preference switch. |
| `resume_on_open` | Partial | Restores paused. No automatic start switch. |
| `keep_screen_on` | Open | No equivalent verified on Android. |
| `high_quality` | Open | No equivalent verified on Android. |
| `backup_stream` | Open | No equivalent verified on Android. |
| `music_premium` | Blocked | Requires authorized provider support. |
| `play_songs` | Blocked | Requires authorized provider support. |
| `show_video` | Blocked | Requires authorized provider support. |
| `video_quality` | Blocked | Requires authorized provider support. |
| `video_fill` | Open | No equivalent verified on Android. |
| `ambient_light` | Open | No equivalent verified on Android. |
| `animated_covers` | Open | No equivalent verified on Android. |
| `sponsorblock` | Open | No equivalent verified on Android. |
| `gapless` | Open | Media3 preloads. Exact continuity needs captured samples. |
| `crossfade` | Open | No equivalent verified on Android. |
| `crossfade_secs` | Open | No equivalent verified on Android. |
| `crossfade_style` | Open | No equivalent verified on Android. |
| `crossfade_skips` | Open | No equivalent verified on Android. |
| `eq` | Partial | Ten desktop presets and off through PlaybackService. |
| `eq_gains` | Partial | Ten manual gains from −12 to +12 dB saved locally. |
| `eq_no_clip` | Partial | Always enabled for Rust PCM. No user toggle. |
| `crossfeed` | Open | No equivalent verified on Android. |
| `mono` | Open | No equivalent verified on Android. |
| `balance` | Open | No equivalent verified on Android. |
| `tempo` | Partial | Media3 speed from 0.5 to 2.0. |
| `keep_pitch` | Partial | Default speed control. No separate pitch mode. |
| `reverb_room` | Open | No equivalent verified on Android. |
| `sing_on` | Open | No equivalent verified on Android. |
| `sing_level` | Open | No equivalent verified on Android. |
| `sing_model` | Open | No equivalent verified on Android. |

## Content

| Key | State | Android coverage or open work |
| --- | --- | --- |
| `hide_search_videos` | Open | No equivalent verified on Android. |
| `home_videos` | Blocked | Requires authorized provider support. |
| `home_video_widescreen` | Blocked | Requires authorized provider support. |
| `hide_explicit` | Open | No equivalent verified on Android. |
| `playlist_suggestions` | Blocked | Requires authorized provider support. |
| `podcasts` | Open | No equivalent verified on Android. |
| `comments` | Open | No equivalent verified on Android. |
| `restricted_mode` | Blocked | Requires authorized provider support. |
| `content_language` | Open | No equivalent verified on Android. |
| `content_country` | Open | No equivalent verified on Android. |
| `hidden_home_sections` | Open | No equivalent verified on Android. |
| `hidden_tracks` | Open | No equivalent verified on Android. |
| `start_page` | Partial | Always starts at Home. |
| `youtube_links` | Partial | Authorized library matches by video ID. |

## Likes and dislikes

| Key | State | Android coverage or open work |
| --- | --- | --- |
| `ratings_player_button` | Partial | Local favorite action. |
| `ratings_list_icons` | Open | No equivalent verified on Android. |
| `ratings_dim_disliked` | Open | No equivalent verified on Android. |
| `ratings_skip_disliked` | Open | No equivalent verified on Android. |
| `ratings_confirm_unlike` | Open | No equivalent verified on Android. |
| `ratings_unlike_notices` | Open | No equivalent verified on Android. |
| `ratings_dislike_notices` | Open | No equivalent verified on Android. |
| `ratings_unlike_hold_ms` | Open | No equivalent verified on Android. |

## Downloads

| Key | State | Android coverage or open work |
| --- | --- | --- |
| `download_liked` | Open | No equivalent verified on Android. |
| `keep_downloaded_playlists` | Open | No equivalent verified on Android. |
| `kept_cleanup` | Open | No equivalent verified on Android. |
| `download_folder_per_list` | Open | No equivalent verified on Android. |
| `download_folder_per_artist` | Open | No equivalent verified on Android. |
| `download_lyrics` | Open | No equivalent verified on Android. |
| `download_format` | Open | No equivalent verified on Android. |
| `download_opus_only` | Open | No equivalent verified on Android. |
| `sources_downloads` | Partial | Only opted-in catalog tracks. Temporary add-on streams excluded. |

## Storage

| Key | State | Android coverage or open work |
| --- | --- | --- |
| `audio_cache` | Open | Media3 buffering only. Licensed offline files have separate storage. |
| `audio_cache_gb` | Open | No equivalent verified on Android. |
| `listening_history` | Partial | Play threshold and counters. No full timeline selector. |

## Look

| Key | State | Android coverage or open work |
| --- | --- | --- |
| `language` | Partial | System locale maps to selected desktop labels. |
| `appearance` | Partial | Dark mode only. |
| `custom_accent` | Open | No equivalent verified on Android. |
| `theme` | Partial | Selected preset saved. Subset of visual properties. |
| `font` | Partial | Bundled family follows preset. No custom font choice. |
| `accent_controls` | Partial | Fixed preset or desktop base accent used in controls. |
| `anim_bg` | Open | No equivalent verified on Android. |
| `bg_speed` | Open | No equivalent verified on Android. |
| `bg_brightness` | Open | No equivalent verified on Android. |
| `anim_speed` | Open | No equivalent verified on Android. |
| `flat_bg` | Open | No equivalent verified on Android. |
| `flat_color` | Open | No equivalent verified on Android. |
| `glass_on` | Open | No equivalent verified on Android. |
| `classic_titlebar` | Platform | Decide Android behavior separately. |
| `reactive_bg` | Open | No equivalent verified on Android. |
| `visualizer` | Open | No equivalent verified on Android. |
| `dim_bright` | Open | No equivalent verified on Android. |
| `smooth_scroll` | Open | No equivalent verified on Android. |
| `rubber_band` | Open | No equivalent verified on Android. |
| `seek_knob_always` | Open | No equivalent verified on Android. |
| `centered_search_bar` | Open | No equivalent verified on Android. |
| `artist_column` | Open | No equivalent verified on Android. |
| `time_left` | Open | No equivalent verified on Android. |
| `sidebar_collapsed` | Open | No equivalent verified on Android. |
| `np_art` | Open | No equivalent verified on Android. |

## Lyrics

| Key | State | Android coverage or open work |
| --- | --- | --- |
| `show_roman` | Open | No equivalent verified on Android. |
| `roman_only` | Open | No equivalent verified on Android. |
| `show_trans` | Open | No equivalent verified on Android. |
| `quick_lyric_scroll` | Open | No equivalent verified on Android. |
| `lyrics_full_rate` | Open | No equivalent verified on Android. |
| `lyric_providers` | Partial | Embedded LRC and authorized HTTPS catalog lyrics. |
| `lyric_lang` | Open | No equivalent verified on Android. |
| `lyric_skip_languages` | Open | No equivalent verified on Android. |
| `lyric_offset` | Partial | Reads LRC offset. No persistent manual slider. |
| `lyric_trim_word` | Open | No equivalent verified on Android. |
| `lyric_trim_line` | Open | No equivalent verified on Android. |
| `lyric_scale` | Open | No equivalent verified on Android. |
| `lyric_weight` | Open | No equivalent verified on Android. |
| `lyric_deco_scale` | Open | No equivalent verified on Android. |
| `lyric_look` | Open | No equivalent verified on Android. |
| `lyric_font` | Open | Separate lyric font selector missing. |

## Window, mini player, tray

| Key | State | Android coverage or open work |
| --- | --- | --- |
| `close_to_tray` | Platform | Decide Android behavior separately. |
| `tray_click_plays` | Platform | Decide Android behavior separately. |
| `song_notifications` | Partial | Foreground playback notification. |
| `media_controls` | Partial | Android MediaSession. No disable preference. |
| `auto_mini_on_focus_loss` | Platform | Decide Android behavior separately. |
| `mini_pinned` | Platform | Decide Android behavior separately. |
| `mini_all_spaces` | Platform | Decide Android behavior separately. |
| `mini_lyrics` | Open | No lyrics in the compact bar. |
| `mini_translation` | Open | No equivalent verified on Android. |
| `mini_lyrics_autohide` | Open | No equivalent verified on Android. |
| `mini_swipe_to_corner` | Platform | Decide Android behavior separately. |
| `mini_cover_bg` | Open | No equivalent verified on Android. |
| `mini_pill_extended` | Open | No equivalent verified on Android. |
| `mini_cover_blur` | Open | No equivalent verified on Android. |
| `mini_cover_opacity` | Open | No equivalent verified on Android. |
| `mini_pill_opacity` | Open | No equivalent verified on Android. |

## Updates and Discord

| Key | State | Android coverage or open work |
| --- | --- | --- |
| `auto_update` | Platform | Decide Android behavior separately. |
| `update_channel` | Platform | Decide Android behavior separately. |
| `discord_enabled` | Open | No equivalent verified on Android. |
| `discord` | Open | No equivalent verified on Android. |
