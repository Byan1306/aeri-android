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
    sec["continuations"][0]["nextContinuationData"]["continuation"].as_str().map(str::to_owned)
}

fn item_token(items: &[Value]) -> Option<String> {
    items.iter().find_map(|i| {
        let more = &i["continuationItemRenderer"]["continuationEndpoint"];
        let commands = arr(&more["commandExecutorCommand"]["commands"]);
        std::iter::once(more).chain(commands).find_map(|c| c["continuationCommand"]["token"].as_str()).map(str::to_owned)
    })
}

pub fn search_page_rows(v: &Value) -> (Vec<Value>, Option<String>) {
    let mut rows = Vec::new();
    let mut token = None;
    let sections = arr(&v["contents"]["tabbedSearchResultsRenderer"]["tabs"][0]["tabRenderer"]["content"]["sectionListRenderer"]["contents"]);
    if !sections.is_empty() {
        for s in sections {
            let shelf = &s["musicShelfRenderer"];
            if shelf.is_null() {
                continue;
            }
            let items = arr(&shelf["contents"]);
            rows.extend(items.iter().cloned());
            token = token.or_else(|| continuation(shelf)).or_else(|| item_token(items));
        }
        return (rows, token);
    }
    let appended = arr(&v["onResponseReceivedActions"][0]["appendContinuationItemsAction"]["continuationItems"]);
    if !appended.is_empty() {
        rows.extend(appended.iter().cloned());
        return (rows, item_token(appended));
    }
    let shelf = &v["continuationContents"]["musicShelfContinuation"];
    if !shelf.is_null() {
        let items = arr(&shelf["contents"]);
        rows.extend(items.iter().cloned());
        return (rows, continuation(shelf).or_else(|| item_token(items)));
    }
    // A continuation of a whole section, as the library's searches come back.
    let sec = &v["continuationContents"]["sectionListContinuation"];
    for s in arr(&sec["contents"]) {
        let shelf = &s["musicShelfRenderer"];
        let items = arr(&shelf["contents"]);
        rows.extend(items.iter().cloned());
        token = token.or_else(|| continuation(shelf)).or_else(|| item_token(items));
    }
    (rows, token.or_else(|| continuation(sec)))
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
        let Some(title) = text(title_col) else { continue };
        let Some(id) = r["playlistItemData"]["videoId"].as_str().or_else(|| runs(title_col).find_map(|run| run["navigationEndpoint"]["watchEndpoint"]["videoId"].as_str())) else { continue };
        if !crate::valid_video_id(id.as_bytes()) { continue; }
        let mut artists = Vec::new();
        if let Some(second) = cols.get(1) {
            for run in runs(&second["musicResponsiveListItemFlexColumnRenderer"]["text"]) {
                let name = run["text"].as_str().unwrap_or_default().trim();
                if name == "•" { if !artists.is_empty() { break; } else { continue; } }
                if !name.is_empty() && !matches!(name, "Song" | "Video" | "Episode") { artists.push(name); }
            }
        }
        tracks.push(serde_json::json!({"id":id,"title":title,"artist":artists.join(" ")}));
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
        assert_eq!(result["tracks"].as_array().unwrap().len(),1);
        assert_eq!(result["tracks"][0]["artist"],"Artist");
        assert_eq!(result["continuation"],"next");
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
