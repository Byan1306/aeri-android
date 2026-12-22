// SPDX-License-Identifier: GPL-3.0-only
//! Android boundary for Aeri's original source resolver. Network I/O and audio
//! remain on Android. Generated files come only from versioned Rust sources.
use serde_json::{json, Value};
use std::{
    collections::HashSet,
    net::IpAddr,
    time::{Duration, SystemTime},
};
use url::Url;

#[derive(Debug)]
enum AddError {
    NotAddOn,
    NoSearch,
    BadAddress,
    Insecure,
}
#[derive(Debug)]
enum Fail {
    Refused,
}

include!(concat!(env!("OUT_DIR"), "/desktop_sources.rs"));

fn public(u: &Url) -> bool {
    let host = u.host_str().unwrap_or_default().trim_end_matches('.');
    permitted(u, false).is_ok()
        && u.username().is_empty()
        && u.password().is_none()
        && u.fragment().is_none()
        && u.as_str().len() <= 4096
        && ![
            "youtube.com",
            "youtu.be",
            "youtube-nocookie.com",
            "googlevideo.com",
        ]
        .iter()
        .any(|name| host == *name || host.ends_with(&format!(".{name}")))
}

fn media(v: &Value) -> Option<Value> {
    let parsed = parse_stream(v, false)?;
    let url = Url::parse(&parsed.url).ok()?;
    if !public(&url) {
        return None;
    }
    let expiry = parsed
        .expires
        .map(|t| {
            t.duration_since(SystemTime::UNIX_EPOCH)
                .unwrap_or_default()
                .as_secs()
        })
        .or_else(|| crate::music_audio::expires(&parsed.url));
    if expiry.is_some_and(|t| {
        t <= SystemTime::now()
            .duration_since(SystemTime::UNIX_EPOCH)
            .unwrap_or_default()
            .as_secs()
            + 5
    }) {
        return None;
    }
    Some(
        json!({"url":parsed.url,"dash":parsed.dash,"expires":expiry,"codec":parsed.codec,
        "bitrate":parsed.bitrate,"sampleRate":parsed.sample_rate,"bitDepth":parsed.bit_depth}),
    )
}

fn row_id(v: &Value) -> Option<String> {
    text(v, "id").filter(|s| {
        s.len() <= 256 && !matches!(s.as_str(), "." | "..") && !s.chars().any(char::is_control)
    })
}

pub(super) fn process(input: &Value) -> Option<Value> {
    let op = input["op"].as_str()?;
    if op == "address" {
        let ip = input["ip"].as_str()?.parse::<IpAddr>().ok()?;
        return Some(json!({"allowed":class_of_ip(ip)==Class::Public}));
    }
    if op == "request" {
        let url = Url::parse(input["url"].as_str()?).ok()?;
        return Some(json!({"allowed":public(&url)}));
    }
    if op == "media" {
        return media(&input["response"]);
    }
    let base = normalize(input["base"].as_str()?).ok()?;
    if !public(&base) {
        return None;
    }
    if op == "manifest" {
        return Some(json!({"url":endpoint(&base,&["manifest.json"],&[]).ok()?.as_str()}));
    }
    let manifest = parse_manifest(&input["manifest"]).ok()?;
    let title = shown(input["title"].as_str()?, 256);
    if title.is_empty() {
        return None;
    }
    let artist = shown(input["artist"].as_str().unwrap_or_default(), 256);
    let artists = vec![artist.clone()];
    let want = Want {
        title: &title,
        artists: &artists,
        duration: seconds(input, "duration"),
    };
    if op == "search" {
        let q = if artist.is_empty() {
            title.clone()
        } else {
            searched(&title)
        };
        let both = if artist.is_empty() {
            q.clone()
        } else {
            format!("{q} {artist}")
        };
        let url = search_url(&base, &manifest, &both).ok()?;
        let fallback = search_url(&base, &manifest, &q).ok()?;
        return Some(json!({"name":manifest.name,"url":url.as_str(),"fallback":fallback.as_str()}));
    }
    if op != "tracks" {
        return None;
    }
    let response = &input["response"];
    let rows = response["tracks"].as_array()?;
    let mut known = HashSet::new();
    let filtered: Vec<&Value> = rows
        .iter()
        .take(50)
        .filter(|r| {
            row_id(r).is_some_and(|id| known.insert(id))
                && text(r, "title").is_some_and(|title| title.len() <= 1024)
                && artist_line(r).len() <= 1024
        })
        .collect();
    let order: Vec<String> = if artist.is_empty() {
        filtered.iter().filter_map(|r| row_id(r)).collect()
    } else {
        parse_search(&json!({"tracks":filtered}), &want, &mut Tally::default())
            .into_iter()
            .take(3)
            .map(|hit| hit.id)
            .collect()
    };
    let tracks: Vec<Value> = order
        .iter()
        .filter_map(|id| {
            let row = *filtered.iter().find(|r| row_id(r).as_ref() == Some(id))?;
            let mut track = json!({"id":id,"title":shown(&text(row,"title")?,256),
            "artist":shown(&artist_line(row),256),"duration":seconds(row,"duration"),
            "album":text(row,"album").map(|s|shown(&s,256)).unwrap_or_default()});
            // Optional public artwork, never forward signed/private artwork URLs.
            if let Some(art) = text(row,"artworkUrl").or_else(|| text(row,"image"))
                .and_then(|s| Url::parse(&s).ok())
                .filter(|u| public(u) && u.query().is_none()) {
                track["artwork"] = json!(art.as_str());
            }
            if let Some(inline) = text(row, "streamURL") {
                let mut data = row.clone();
                data["url"] = Value::String(inline);
                track["media"] = media(&data)?;
            } else if manifest.stream {
                let url = endpoint(&base, &["stream", id], &along(&manifest)).ok()?;
                if url.as_str().len() > 8192 {
                    return None;
                }
                track["endpoint"] = Value::String(url.into());
            } else {
                return None;
            }
            Some(track)
        })
        .collect();
    Some(json!({"tracks":tracks}))
}

#[cfg(test)]
mod upstream_tests {
    use super::*;
    include!(concat!(env!("OUT_DIR"), "/desktop_tests.rs"));
}

#[test]
fn matches_original_source_protocol() {
    let mut input = json!({"op":"search","base":"https://example.org/v1/manifest.json",
        "manifest":{"id":"music","resources":["search","stream"]},
        "title":"Blue Monday (Official Audio)","artist":"New Order","duration":447});
    let plan = process(&input).unwrap();
    assert_eq!(
        plan["url"],
        "https://example.org/v1/search?q=Blue+Monday+New+Order&quality=LOSSLESS"
    );
    assert_eq!(
        plan["fallback"],
        "https://example.org/v1/search?q=Blue+Monday&quality=LOSSLESS"
    );
    input["op"] = json!("tracks");
    input["response"] = json!({"tracks":[
        {"id":"a","title":"Blue Monday (Live)","artist":"New Order","duration":447},
        {"id":"b/c?d","title":"Blue Monday","artists":[{"name":"New Order"}],"duration":"7:28"},
        {"id":"c","title":"Blue Monday","artist":"New Order","duration":30}
    ]});
    let results = process(&input).unwrap();
    assert_eq!(results["tracks"].as_array().unwrap().len(), 1);
    assert_eq!(
        results["tracks"][0]["endpoint"],
        "https://example.org/v1/stream/b%2Fc%3Fd?quality=LOSSLESS"
    );
}

#[test]
fn rejects_ineligible_sources() {
    for data in [
        json!({"url":"https://example.org/a","encrypted":true}),
        json!({"url":"https://example.org/a","expiresAt":123}),
        json!({"url":"https://example.org/a?expire=123"}),
        json!({"url":"https://example.org/a","error":"denied"}),
        json!({"url":"https://localhost/a"}),
        json!({"url":"https://169.254.1.1/a"}),
        json!({"url":"https://music.youtube.com/watch?v=Abc123-_xyz"}),
        json!({"url":"https://user@example.org/a"}),
        json!({"url":"https://x.googlevideo.com/a"}),
        json!({"url":"http://example.org/a"}),
    ] {
        assert!(media(&data).is_none())
    }
    assert_eq!(
        media(&json!({"url":"https://example.org/manifest","manifest":"dash"})).unwrap()["dash"],
        true
    );
}

#[test]
fn rechecks_source_dns_and_nested_media_requests() {
    for ip in [
        "127.0.0.1",
        "::ffff:192.168.1.1",
        "100.65.2.1",
        "fd00::a",
        "fe80::1",
    ] {
        assert_eq!(
            process(&json!({"op":"address","ip":ip})).unwrap()["allowed"],
            false
        );
    }
    for url in [
        "file:///data/a",
        "https://x.local/a",
        "https://googlevideo.com/a",
    ] {
        assert_eq!(
            process(&json!({"op":"request","url":url})).unwrap()["allowed"],
            false
        );
    }
    assert_eq!(
        process(&json!({"op":"address","ip":"8.8.8.8"})).unwrap()["allowed"],
        true
    );
}
