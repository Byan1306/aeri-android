// SPDX-License-Identifier: GPL-3.0-only
//! Extracted from src/ytm.rs (ytm-rs). Transport-independent search pagination.
//! Linked into the mobile Rust crate.
use serde_json::Value;

fn arr(v: &Value) -> &[Value] {
    v.as_array().map(Vec::as_slice).unwrap_or_default()
}

fn runs(v: &Value) -> impl Iterator<Item = &Value> {
    arr(&v["runs"]).iter()
}

fn text(v: &Value) -> Option<String> {
    let s: String = runs(v).filter_map(|r| r["text"].as_str()).collect();
    (!s.is_empty()).then_some(s)
}

fn continuation(sec: &Value) -> Option<String> {
    sec["continuations"][0]["nextContinuationData"]["continuation"]
        .as_str()
        .map(str::to_owned)
}

fn item_token(items: &[Value]) -> Option<String> {
    items.iter().find_map(|i| {
        let more = &i["continuationItemRenderer"]["continuationEndpoint"];
        let commands = arr(&more["commandExecutorCommand"]["commands"]);
        std::iter::once(more)
            .chain(commands)
            .find_map(|c| c["continuationCommand"]["token"].as_str())
            .map(str::to_owned)
    })
}

pub fn search_page_rows(v: &Value) -> (Vec<&Value>, Option<String>) {
    let mut rows = Vec::new();
    let mut token = None;
    let tabs = arr(&v["contents"]["tabbedSearchResultsRenderer"]["tabs"]);
    let tab = tabs
        .iter()
        .find(|t| t["tabRenderer"]["selected"] == true)
        .or(tabs.first())
        .unwrap_or(&Value::Null);
    let section = &tab["tabRenderer"]["content"]["sectionListRenderer"];
    let sections = arr(&section["contents"]);
    if !sections.is_empty() {
        for s in sections {
            let shelf = &s["musicShelfRenderer"];
            if shelf.is_null() {
                continue;
            }
            let items = arr(&shelf["contents"]);
            rows.extend(items.iter());
            token = token
                .or_else(|| continuation(shelf))
                .or_else(|| item_token(items));
        }
        return (rows, token.or_else(|| continuation(section)));
    }
    let appended = arr(&v["onResponseReceivedActions"])
        .iter()
        .map(|a| arr(&a["appendContinuationItemsAction"]["continuationItems"]))
        .find(|a| !a.is_empty())
        .unwrap_or_default();
    if !appended.is_empty() {
        rows.extend(appended.iter());
        return (rows, item_token(appended));
    }
    let shelf = &v["continuationContents"]["musicShelfContinuation"];
    if !shelf.is_null() {
        let items = arr(&shelf["contents"]);
        rows.extend(items.iter());
        return (rows, continuation(shelf).or_else(|| item_token(items)));
    }
    // A continuation of a whole section, as the library's searches come back.
    let sec = &v["continuationContents"]["sectionListContinuation"];
    for s in arr(&sec["contents"]) {
        let shelf = &s["musicShelfRenderer"];
        let items = arr(&shelf["contents"]);
        rows.extend(items.iter());
        token = token
            .or_else(|| continuation(shelf))
            .or_else(|| item_token(items));
    }
    (rows, token.or_else(|| continuation(sec)))
}

fn seconds(value: &str) -> Option<u32> {
    let mut fields = value.split(':');
    let first = fields.next()?.parse::<u32>().ok()?;
    let minutes = fields.next()?.parse::<u32>().ok()?;
    if minutes >= 60 {
        return None;
    }
    let value = first.checked_mul(60)?.checked_add(minutes)?;
    let result = if let Some(last) = fields.next() {
        let n = last.parse::<u32>().ok()?;
        if n >= 60 {
            return None;
        }
        value.checked_mul(60)?.checked_add(n)?
    } else {
        value
    };
    (fields.next().is_none() && result <= 86400).then_some(result)
}

/// Convert search rows into the mobile catalog schema.
pub fn search_tracks(response: &Value) -> Value {
    let (rows, next) = search_page_rows(response);
    let mut tracks = Vec::new();
    for row in rows {
        let r = &row["musicResponsiveListItemRenderer"];
        let cols = arr(&r["flexColumns"]);
        let Some(first) = cols.first() else { continue };
        let title_col = &first["musicResponsiveListItemFlexColumnRenderer"]["text"];
        let Some(title) = text(title_col) else {
            continue;
        };
        let Some(id) = r["playlistItemData"]["videoId"].as_str().or_else(|| {
            runs(title_col)
                .find_map(|run| run["navigationEndpoint"]["watchEndpoint"]["videoId"].as_str())
        }) else {
            continue;
        };
        if !crate::valid_video_id(id.as_bytes()) {
            continue;
        }
        if title.trim().is_empty()
            || title.chars().count() > 256
            || tracks.iter().any(|track: &Value| track["id"] == id)
        {
            continue;
        }
        let mut artists = Vec::new();
        let mut album = None;
        let mut duration = r["fixedColumns"][0]["musicResponsiveListItemFixedColumnRenderer"]
            ["text"]["runs"][0]["text"]
            .as_str()
            .and_then(seconds);
        for (index, col) in cols.iter().enumerate().skip(1) {
            let mut credits = index == 1;
            for run in runs(&col["musicResponsiveListItemFlexColumnRenderer"]["text"]) {
                let name = run["text"].as_str().unwrap_or_default().trim();
                if name == "•" {
                    credits &= artists.is_empty();
                    continue;
                }
                if name.is_empty() {
                    continue;
                }
                let kind = run["navigationEndpoint"]["browseEndpoint"]
                    ["browseEndpointContextSupportedConfigs"]["browseEndpointContextMusicConfig"]
                    ["pageType"]
                    .as_str();
                match kind {
                    Some("MUSIC_PAGE_TYPE_ALBUM") => album = Some(name),
                    Some("MUSIC_PAGE_TYPE_ARTIST" | "MUSIC_PAGE_TYPE_USER_CHANNEL") => {
                        if !artists.contains(&name) {
                            artists.push(name)
                        }
                    }
                    None if seconds(name).is_some() => {
                        duration = duration.or_else(|| seconds(name))
                    }
                    None if credits
                        && !matches!(
                            name,
                            "Song"
                                | "Video"
                                | "Episode"
                                | "Canción"
                                | "Episodio"
                                | "&"
                                | ","
                                | "y"
                                | "and"
                                | "feat."
                        )
                        && !artists.contains(&name) =>
                    {
                        artists.push(name)
                    }
                    _ => {}
                }
            }
        }
        tracks.push(serde_json::json!({"id":id,"title":title,"artist":artists.join(", "),"album":album,"duration":duration}));
        if tracks.len() == 200 {
            break;
        }
    }
    serde_json::json!({"tracks":tracks,"continuation":next})
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn parses_song_and_skips_non_song() {
        let response = serde_json::json!({"onResponseReceivedActions":[{"appendContinuationItemsAction":{"continuationItems":[
            {"musicResponsiveListItemRenderer":{"playlistItemData":{"videoId":"Abc123-_xyz"},"flexColumns":[{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Test song"}]}}},{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Artist"},{"text":" • "},{"text":"Album"}]}}}]}},
            {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"next"}}}}
        ]}}]});
        let result = search_tracks(&response);
        assert_eq!(result["tracks"].as_array().unwrap().len(), 1);
        assert_eq!(result["tracks"][0]["artist"], "Artist");
        assert_eq!(result["continuation"], "next");
    }
}

/// Anonymous search request body, adapted from the original WEB_REMIX transport.
/// The caller supplies the current web client version and visitor data.
pub fn search_request(query: &str, version: &str, visitor: &str, hl: &str, gl: &str) -> Value {
    serde_json::json!({
        "query": query,
        "params": "EgWKAQIIAWoQEAMQBBAJEAoQBRAREBAQFQ%3D%3D",
        "context": {
            "client": {"clientName":"WEB_REMIX","clientVersion":version,
                "platform":"DESKTOP","originalUrl":"https://music.youtube.com",
                "visitorData":visitor,"hl":hl,"gl":gl},
            "request":{"useSsl":true},
            "user":{"lockedSafetyMode":false}
        }
    })
}

#[test]
fn search_request_preserves_query() {
    let body = search_request("canción & música", "1.0", "", "es", "CR");
    assert_eq!(body["query"], "canción & música");
    assert_eq!(body["context"]["client"]["clientName"], "WEB_REMIX");
    assert_eq!(body["context"]["client"]["gl"], "CR");
}

#[test]
fn selected_tab_and_credits() {
    use serde_json::json;
    let row = json!({"musicResponsiveListItemRenderer":{"playlistItemData":{"videoId":"Abc123-_xyz"},"flexColumns":[
        {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Test"}]}}},
        {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Canción"},{"text":" • "},{"text":"Ana"},{"text":" & "},{"text":"Luz"},{"text":" • "},{"text":"Album","navigationEndpoint":{"browseEndpoint":{"browseEndpointContextSupportedConfigs":{"browseEndpointContextMusicConfig":{"pageType":"MUSIC_PAGE_TYPE_ALBUM"}}}}},{"text":"1:02:03"}]}}}
    ]}});
    let response = json!({"contents":{"tabbedSearchResultsRenderer":{"tabs":[{},{"tabRenderer":{"selected":true,"content":{"sectionListRenderer":{"contents":[{"musicShelfRenderer":{"contents":[row,row]}}],"continuations":[{"nextContinuationData":{"continuation":"more"}}]}}}}]}}});
    let result = search_tracks(&response);
    assert_eq!(result["tracks"].as_array().unwrap().len(), 1);
    assert_eq!(result["tracks"][0]["duration"], 3723);
    assert_eq!(result["tracks"][0]["album"], "Album");
    assert_eq!(result["tracks"][0]["artist"], "Ana, Luz");
    assert_eq!(result["continuation"], "more");
    assert_eq!(seconds("1:60"), None);
    assert_eq!(seconds("4294967295:01"), None);
}
