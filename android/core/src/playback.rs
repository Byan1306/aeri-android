// SPDX-License-Identifier: GPL-3.0-only
//! Song links adapted from ytm-rs src/link.rs. Never forward a pasted URL to a player.
use serde_json::{json, Value};
use url::Url;

fn seconds(t: &str) -> Option<u32> {
    let (mut rest, mut total) = (t, 0u32);
    for (unit, scale) in [('h', 3600), ('m', 60), ('s', 1)] {
        if let Some((n, after)) = rest.split_once(unit) {
            total = total.checked_add(n.parse::<u32>().ok()?.checked_mul(scale)?)?;
            rest = after;
        }
    }
    if !rest.is_empty() {
        total = total.checked_add(rest.parse().ok()?)?;
    }
    (total > 0).then_some(total)
}

pub fn song_link(raw: &str) -> Option<Value> {
    if raw.len() > 4096 {
        return None;
    }
    let raw = raw.trim().trim_matches(['<', '>']);
    if crate::valid_video_id(raw.as_bytes()) {
        return Some(json!({"id":raw,"start":0}));
    }
    if raw.contains(char::is_whitespace) || raw.contains('\\') {
        return None;
    }
    let url = if raw.contains("://") {
        Url::parse(raw)
    } else {
        Url::parse(&format!("https://{raw}"))
    }
    .ok()?;
    if !matches!(url.scheme(), "http" | "https")
        || !url.username().is_empty()
        || url.password().is_some()
        || url.port().is_some()
    {
        return None;
    }
    let mut path = url.path_segments()?;
    let first = path.next()?;
    let param = |key: &str| {
        url.query_pairs()
            .find(|(k, _)| k == key)
            .map(|(_, v)| v.into_owned())
    };
    let id = match (url.host_str()?, first) {
        ("youtu.be" | "www.youtu.be", id) => id.to_owned(),
        ("youtube.com" | "www.youtube.com" | "music.youtube.com" | "m.youtube.com", "watch") => {
            param("v")?
        }
        (
            "youtube.com" | "www.youtube.com" | "music.youtube.com" | "m.youtube.com",
            "shorts" | "live" | "embed",
        ) => path.next()?.to_owned(),
        _ => return None,
    };
    if !crate::valid_video_id(id.as_bytes()) {
        return None;
    }
    let start = param("t")
        .or_else(|| param("start"))
        .as_deref()
        .and_then(seconds)
        .filter(|&t| t <= 86400)
        .unwrap_or(0);
    Some(json!({"id":id,"start":start}))
}

#[test]
fn handles_song_links_without_forwarding_query_data() {
    for link in [
        "youtu.be/Abc123-_xyz?t=1m30s",
        "https://music.youtube.com/watch?si=discard&v=Abc123-_xyz&t=90",
        "https://www.youtube.com/embed/Abc123-_xyz?start=90",
    ] {
        assert_eq!(
            song_link(link),
            Some(json!({"id":"Abc123-_xyz","start":90}))
        );
    }
    for link in [
        "https://youtube.com.example/watch?v=Abc123-_xyz",
        "https://x@youtu.be/Abc123-_xyz",
        "https://youtu.be/../bad",
        "javascript:alert(1)",
        "file:///Abc123-_xyz",
    ] {
        assert!(song_link(link).is_none());
    }
}
