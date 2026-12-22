// SPDX-License-Identifier: GPL-3.0-only
//! Stateless Android adapter to the original Aeri PC search parser and model.
//! build.rs compiles the declarations from src/ytm.rs and src/model.rs, not
//! a second catalog implementation. No network access or stream resolution here.
use serde_json::{Value, json};

#[allow(dead_code)]
mod model {
    include!(concat!(env!("OUT_DIR"), "/search_model.rs"));
}
use model::{Card, Link, Target, Thumb, Track};

// These are desktop account-cache side effects, not search metadata. Android
// does not have a signed-in desktop account or write its library-toggle cache.
fn note_library_toggle(_: &str, _: &Value) {}
fn note_album_playlist(_: &str, _: &Value) {}
fn podcasts() -> bool { true }

#[allow(dead_code)]
mod original {
    use super::*;
    include!(concat!(env!("OUT_DIR"), "/ytm_search.rs"));

    pub(super) fn filter(category: &str) -> Option<Option<Filter>> {
        Some(match category {
            "top" => None,
            "songs" => Some(Filter::Songs),
            "videos" => Some(Filter::Videos),
            "albums" => Some(Filter::Albums),
            "artists" => Some(Filter::Artists),
            "playlists" => Some(Filter::Playlists),
            "community" => Some(Filter::Community),
            "podcasts" => Some(Filter::Podcasts),
            "episodes" => Some(Filter::Episodes),
            _ => return None,
        })
    }

    pub(super) fn plan(category: &str, query: &str, continuation: Option<&str>) -> Option<Value> {
        let filter = filter(category)?;
        if let Some(token) = continuation {
            if filter.is_none() || token.is_empty() || token.len() > 4096 { return None; }
            return Some(json!({"continuation":token}));
        }
        if query.trim().is_empty() || query.chars().count() > 200 { return None; }
        let mut body = json!({"query":query});
        if let Some(filter) = filter {
            body["params"] = json!(filter.params());
        }
        Some(body)
    }

    pub(super) fn parse(category: &str, response: &Value) -> Option<Value> {
        let filter = filter(category)?;
        // Reject errors and unexpected payloads, rather than presenting an
        // access failure or different provider response as zero songs.
        if !response.is_object() || response.get("error").is_some() ||
            !(response["contents"]["tabbedSearchResultsRenderer"]["tabs"].is_array()
                || response["continuationContents"]["musicShelfContinuation"].is_object()
                || response["continuationContents"]["sectionListContinuation"].is_object()
                || response["onResponseReceivedActions"].is_array()) { return None; }
        let mut tracks = Vec::new();
        let mut cards = Vec::new();
        let mut spelling = None;
        let mut top = None;
        let mut continuation = None;
        match filter {
            None => {
                let lead = parse_lead(response);
                top = lead.top;
                spelling = lead.spelling.map(|s| match s {
                    Spelling::ShowingFor(q) => json!({"kind":"showingFor","query":q}),
                    Spelling::DidYouMean(q) => json!({"kind":"didYouMean","query":q}),
                });
                cards.extend(lead.artists);
                cards.extend(lead.albums);
                cards.extend(lead.playlists);
            }
            Some(Filter::Songs | Filter::Videos) => {
                let page = track_page(response);
                tracks = page.tracks;
                continuation = page.continuation;
            }
            Some(filter) => {
                let (rows, next) = search_page_rows(response);
                continuation = next;
                for item in &rows {
                    let row = &item["musicResponsiveListItemRenderer"];
                    if matches!(filter, Filter::Episodes) {
                        tracks.extend(episode_row(row));
                    } else if let Some(card) = list_card(row) {
                        let matches = match filter {
                            Filter::Albums => matches!(card.target, Target::Album(_)),
                            Filter::Artists => matches!(card.target, Target::Artist(_)),
                            Filter::Playlists | Filter::Community | Filter::Podcasts => matches!(card.target, Target::Playlist(_)),
                            _ => false,
                        };
                        if matches { cards.push(card); }
                    }
                }
            }
        }
        tracks.retain(|track| crate::valid_video_id(track.id.as_bytes()) && !track.title.trim().is_empty());
        // Do not reinterpret the model as a playable URL. All IDs, artist links,
        // album links, all thumbnail sizes and original flags cross JNI intact.
        Some(json!({"category": category, "tracks":tracks, "cards":cards, "top":top,
                    "spelling":spelling, "continuation":continuation}))
    }
}

pub fn process(request: &Value) -> Option<Value> {
    let category = request["category"].as_str()?;
    match request["op"].as_str()? {
        "plan" => original::plan(category, request["query"].as_str()?, request["continuation"].as_str()),
        "parse" => original::parse(category, request.get("response")?),
        _ => None,
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    // Reuse the actual trimmed response fixture checked into Aeri PC.
    include!(concat!(env!("OUT_DIR"), "/search_fixture.rs"));

    #[test]
    fn original_track_schema_and_pagination() {
        let row: Value = serde_json::from_str(SEARCH_ROW).unwrap();
        let response = json!({"continuationContents":{"musicShelfContinuation":{
            "contents":[row],"continuations":[{"nextContinuationData":{"continuation":"P3"}}]
        }}});
        let result = process(&json!({"op":"parse","category":"songs","response":response})).unwrap();
        let track = &result["tracks"][0];
        assert_eq!(track["id"], "_l3v7ZyJZUI");
        assert_eq!(track["title"], "Blinding Lights");
        assert_eq!(track["artists"][0]["name"], "Emily Dawn");
        assert_eq!(track["artists"][0]["id"], "UCpTBon3nXs5Y4OuFVr2q6Ug");
        assert_eq!(track["artists"].as_array().unwrap().len(), 3);
        assert_eq!(track["album"]["id"], "MPREb_91LK9pVGLhy");
        assert_eq!(track["album"]["name"], "Blinding Lights");
        assert_eq!(track["thumbs"][0]["url"], "https://yt3.googleusercontent.com/JzRduI");
        assert_eq!(track["duration"], 172);
        assert_eq!(track["plays"], 2800);
        assert_eq!(result["continuation"], "P3");
        assert!(track.get("uri").is_none());
        let bad_row = SEARCH_ROW.replace("2:52", "4294967295:01");
        let malformed = json!({"continuationContents":{"musicShelfContinuation":{
            "contents":[serde_json::from_str::<Value>(&bad_row).unwrap()]
        }}});
        let result = process(&json!({"op":"parse","category":"songs","response":malformed})).unwrap();
        assert!(result["tracks"][0]["duration"].is_null());
    }

    #[test]
    fn original_filter_plans_and_access_failure() {
        let songs = process(&json!({"op":"plan","category":"songs","query":"Música 🎵"})).unwrap();
        let videos = process(&json!({"op":"plan","category":"videos","query":"Música 🎵"})).unwrap();
        assert_eq!(songs["query"], "Música 🎵");
        assert_ne!(songs["params"], videos["params"]);
        assert_eq!(process(&json!({"op":"plan","category":"songs","query":"","continuation":"P3"})).unwrap(), json!({"continuation":"P3"}));
        assert!(process(&json!({"op":"plan","category":"unknown","query":"music"})).is_none());
        assert!(process(&json!({"op":"parse","category":"songs","response":{"error":{"code":403}}})).is_none());
        assert!(process(&json!({"op":"parse","category":"songs","response":{"items":[]}})).is_none());
        assert!(process(&json!({"op":"parse","category":"songs","response":{"contents":{}}})).is_none());
    }

    #[test]
    fn every_original_music_category_and_top_result_are_preserved() {
        let categories = ["songs", "videos", "albums", "artists", "playlists", "community", "podcasts", "episodes"];
        let params: std::collections::HashSet<_> = categories.iter().map(|category| {
            process(&json!({"op":"plan","category":category,"query":"Pink Floyd"})).unwrap()["params"]
                .as_str().unwrap().to_owned()
        }).collect();
        assert_eq!(params.len(), categories.len());
        let top = process(&json!({"op":"plan","category":"top","query":"Pink Floyd"})).unwrap();
        assert_eq!(top, json!({"query":"Pink Floyd"}));

        // Original top-card wire shape, as in src/ytm.rs's lead-parser test.
        let response = json!({"contents":{"tabbedSearchResultsRenderer":{"tabs":[{"tabRenderer":{"selected":true,
            "content":{"sectionListRenderer":{"contents":[{
                "musicCardShelfRenderer":{
                    "title":{"runs":[{"text":"Money","navigationEndpoint":{"watchEndpoint":{"videoId":"Abc123-_xyz"}}}]},
                    "subtitle":{"runs":[{"text":"Song"},{"text":" • "},{"text":"Pink Floyd","navigationEndpoint":{
                        "browseEndpoint":{"browseId":"UCfloyd","browseEndpointContextSupportedConfigs":{"browseEndpointContextMusicConfig":{"pageType":"MUSIC_PAGE_TYPE_ARTIST"}}}
                    }},{"text":" • "},{"text":"6:23"}]}
                }
            }]}}
        }}]}}});
        let result = process(&json!({"op":"parse","category":"top","response":response})).unwrap();
        assert_eq!(result["top"]["target"]["Song"]["id"], "Abc123-_xyz");
        assert_eq!(result["top"]["target"]["Song"]["artists"][0]["id"], "UCfloyd");
        assert_eq!(result["top"]["target"]["Song"]["duration"], 383);
        assert!(result["tracks"].as_array().unwrap().is_empty());
    }

    #[test]
    fn original_artist_card_keeps_target() {
        let row = json!({"musicResponsiveListItemRenderer":{
            "flexColumns":[{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Artist name"}]}}}],
            "navigationEndpoint":{"browseEndpoint":{"browseId":"UCtest","browseEndpointContextSupportedConfigs":{"browseEndpointContextMusicConfig":{"pageType":"MUSIC_PAGE_TYPE_ARTIST"}}}}
        }});
        let response=json!({"onResponseReceivedActions":[{"appendContinuationItemsAction":{"continuationItems":[row]}}]});
        let result=process(&json!({"op":"parse","category":"artists","response":response})).unwrap();
        assert_eq!(result["cards"][0]["target"]["Artist"], "UCtest");
        assert_eq!(result["cards"][0]["title"], "Artist name");
        assert!(result["tracks"].as_array().unwrap().is_empty());
    }
}
