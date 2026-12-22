// SPDX-License-Identifier: GPL-3.0-only
//! Transport-independent audio metadata extracted from src/ytdlp.rs.
//! Media URLs are resolved only from provider metadata, never from player pages.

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
    url.query_pairs()
        .find(|(k, _)| k == "expire")?
        .1
        .parse()
        .ok()
}

use serde_json::{json, Value};

/// Commons file search. Resolve only recordings explicitly marked CC0 or public domain.
/// Keep the attribution page and use a stable media URL for portable library identity.
fn recording(page: &Value) -> Option<Value> {
    let info = &page["imageinfo"][0];
    let meta = &info["extmetadata"];
    let license = match meta["LicenseShortName"]["value"].as_str()? {
        "CC0" => "https://creativecommons.org/publicdomain/zero/1.0/",
        "Public domain" if meta["Copyrighted"]["value"] == "False" => {
            "https://creativecommons.org/publicdomain/mark/1.0/"
        }
        _ => return None,
    };
    if !matches!(
        info["mime"].as_str()?,
        "audio/mpeg" | "audio/ogg" | "application/ogg" | "audio/flac" | "audio/wav" | "audio/x-wav"
    ) {
        return None;
    }
    let mut url = url::Url::parse(info["url"].as_str()?).ok()?;
    if url.origin().ascii_serialization() != "https://upload.wikimedia.org"
        || !url.username().is_empty()
        || url.password().is_some()
        || !url.path().starts_with("/wikipedia/commons/")
        || url.fragment().is_some()
    {
        return None;
    }
    url.set_query(None);
    let id = page["pageid"].as_u64()?;
    let title = page["title"].as_str()?.strip_prefix("File:")?;
    let title = title
        .rsplit_once('.')
        .map_or(title, |(name, _)| name)
        .trim();
    if title.is_empty() || title.len() > 1024 {
        return None;
    }
    Some(json!({"id":format!("commons-{id}"),"title":title,
        "artist":meta["Artist"]["value"].as_str().filter(|s|s.len()<=4096).unwrap_or(""),
        "uri":url.as_str(),"license":license,
        "source":format!("https://commons.wikimedia.org/wiki/Special:Redirect/page/{id}")}))
}

pub fn commons(response: &Value) -> Option<Value> {
    if response.get("error").is_some() {
        return None;
    }
    let mut pages: Vec<_> = match response["query"]["pages"].as_array() {
        Some(p) if p.len() <= 50 => p.iter().collect(),
        None if response.get("batchcomplete").is_some() => vec![],
        _ => return None,
    };
    pages.sort_by_key(|p| p["index"].as_u64());
    let tracks: Vec<_> = pages.into_iter().filter_map(recording).collect();
    Some(json!({"tracks":tracks,"offset":response["continue"]["gsroffset"].as_u64()}))
}

#[test]
fn only_open_recordings_on_the_expected_origin() {
    let mut page = json!({"pageid":42,"title":"File:Moon.ogg","imageinfo":[{"url":"https://upload.wikimedia.org/wikipedia/commons/1/12/Moon.ogg?utm_source=test","mime":"application/ogg","extmetadata":{"LicenseShortName":{"value":"CC0"}}}]});
    assert_eq!(
        recording(&page).unwrap()["uri"],
        "https://upload.wikimedia.org/wikipedia/commons/1/12/Moon.ogg"
    );
    page["imageinfo"][0]["extmetadata"]["LicenseShortName"]["value"] = json!("unknown");
    assert!(recording(&page).is_none());
    page["imageinfo"][0]["extmetadata"]["LicenseShortName"]["value"] = json!("CC0");
    page["imageinfo"][0]["url"] =
        json!("https://upload.wikimedia.org.example/wikipedia/commons/file.ogg");
    assert!(recording(&page).is_none());
}
