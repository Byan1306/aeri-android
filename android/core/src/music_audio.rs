// SPDX-License-Identifier: GPL-3.0-only
//! Transport-independent audio metadata extracted from src/ytdlp.rs.
//! Staged module: no process spawning, network requests or JNI wiring.

pub struct Stream {
    pub url: String,
    pub size: u64,
    pub duration_ms: u64,
    pub user_agent: String,
    /// When the stream may be fetched (Unix time, s). The TV player's URLs come with
    /// the length of the ad before the song, and googlevideo refuses them (403) until
    /// it would have played.
    pub available_at: Option<f64>,
    /// Opus in WebM, not AAC in MP4.
    pub opus: bool,
    /// YouTube's format number (its `format_id`, "140-1" for a dub's).
    pub itag: Option<u32>,
    /// The bitrate yt-dlp gives (bps).
    pub bitrate: Option<u64>,
}

pub fn expires(url: &str) -> Option<u64> {
    let url = url::Url::parse(url).ok()?;
    url.query_pairs().find(|(k, _)| k == "expire")?.1.parse().ok()
}
