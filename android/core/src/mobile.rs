// SPDX-License-Identifier: GPL-3.0-only
use crate::{music_audio, music_search, valid_video_id};
use jni::{
    objects::{JByteArray, JClass},
    sys::jbyteArray,
    JNIEnv,
};
use serde_json::{json, Value};

fn process(kind: i32, input: &[u8]) -> Option<Vec<u8>> {
    let root: Value = serde_json::from_slice(input).ok()?;
    if kind == 1 && root["error"]["code"] == "cirrussearch-too-busy-error" {
        return serde_json::to_vec(&json!({"busy":true})).ok();
    }
    if !root.is_object() || root.get("error").is_some() {
        return None;
    }
    let result = match kind {
        0 => music_search::search_tracks(&root),
        1 => music_audio::commons(&root)?,
        2 => {
            let mut tracks = Vec::new();
            for item in root["items"].as_array()?.iter().take(30) {
                let Some(id) = item["id"]["videoId"]
                    .as_str()
                    .filter(|s| valid_video_id(s.as_bytes()))
                else {
                    continue;
                };
                let s = &item["snippet"];
                let Some(title) = s["title"]
                    .as_str()
                    .filter(|t| !t.trim().is_empty() && t.chars().count() <= 256)
                else {
                    continue;
                };
                let artwork = ["high", "medium", "default"].iter().find_map(|size| {
                    let url = url::Url::parse(s["thumbnails"][*size]["url"].as_str()?).ok()?;
                    (url.scheme() == "https" && url.host_str() == Some("i.ytimg.com")
                        && url.username().is_empty() && url.password().is_none()
                        && url.port().is_none()).then(|| url.to_string())
                });
                let channel: String = s["channelTitle"].as_str().unwrap_or("").chars().take(256).collect();
                tracks.push(json!({"id":id,"title":title,"artist":channel,"artwork":artwork}));
            }
            json!({"tracks":tracks,"continuation":root["nextPageToken"].as_str()})
        }
        3 => crate::playback::song_link(root["link"].as_str()?)?,
        4 => crate::sources::process(&root)?,
        5 => crate::theme::catalog(root["locale"].as_str()?),
        _ => return None,
    };
    serde_json::to_vec(&result).ok()
}

// Standard UTF-8 byte arrays preserve supplementary characters and embedded NUL.
// No JVM references escape this call and panics never unwind through JNI.
#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_byan_aeri_NativeCore_nativePage(
    env: JNIEnv,
    _class: JClass,
    kind: i32,
    input: JByteArray,
) -> jbyteArray {
    std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        if !(1..=2097152).contains(&env.get_array_length(&input).ok()?) {
            return None;
        }
        let bytes = env.convert_byte_array(&input).ok()?;
        let out = process(kind, &bytes)?;
        Some(env.byte_array_from_slice(&out).ok()?.into_raw())
    }))
    .ok()
    .flatten()
    .unwrap_or(std::ptr::null_mut())
}

#[test]
fn data_api_and_bad_input() {
    let response = json!({"nextPageToken":"two","items":[{"id":{"videoId":"Abc123-_xyz"},"snippet":{"title":"Música 🎵","thumbnails":{"medium":{"url":"https://i.ytimg.com/vi/Abc123-_xyz/mqdefault.jpg"}}}},{"id":{"videoId":"bad"}}]});
    let out: Value =
        serde_json::from_slice(&process(2, &serde_json::to_vec(&response).unwrap()).unwrap())
            .unwrap();
    assert_eq!(out["tracks"].as_array().unwrap().len(), 1);
    assert_eq!(out["tracks"][0]["title"], "Música 🎵");
    assert_eq!(out["tracks"][0]["artwork"], "https://i.ytimg.com/vi/Abc123-_xyz/mqdefault.jpg");
    assert_eq!(out["continuation"], "two");
    assert!(process(2, b"{}").is_none());
    assert!(process(1, b"invalid").is_none());
}

#[test]
fn commons_busy_is_distinct_from_empty_and_unknown_error() {
    let busy = br#"{"error":{"code":"cirrussearch-too-busy-error"}}"#;
    assert_eq!(process(1, busy).unwrap(), br#"{"busy":true}"#);
    assert!(process(2, busy).is_none());
    assert!(process(1, br#"{"error":{"code":"other"}}"#).is_none());
}
