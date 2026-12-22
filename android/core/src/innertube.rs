//! Android adapter for the original album queue lookup used by src/ytm.rs.
//! This only requests metadata. It does not resolve or bypass protected audio.
use serde_json::{json,Value};
pub async fn album_queue(http: &reqwest::Client, playlist_id: &str) -> anyhow::Result<Value> {
    const VERSION: &str = "1.73.21";
    let body = json!({
        "context":{"client":{
            "clientName":"ANDROID_VR","clientVersion":VERSION,
            "deviceMake":"Pico","deviceModel":"A8110","osName":"Android",
            "osVersion":"10","androidSdkVersion":29,
            "hl":crate::locale::ENGLISH.hl,"gl":crate::locale::ENGLISH.gl
        }},
        "playlistId":playlist_id,"contentCheckOk":true,"racyCheckOk":true
    });
    Ok(http.post("https://youtubei.googleapis.com/youtubei/v1/next?prettyPrint=false")
        .header("User-Agent",format!("com.google.android.apps.youtube.vr.pico/{VERSION} (Linux; U; Android 10; A8110 Build/QKQ1) gzip"))
        .header("X-YouTube-Client-Name","28").header("X-YouTube-Client-Version",VERSION)
        .timeout(std::time::Duration::from_secs(8)).json(&body)
        .send().await?.error_for_status()?.json().await?)
}
