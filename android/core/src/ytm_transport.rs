//! Android adapter for the original Aeri InnerTube request semantics.
//! Uses the same WEB_REMIX context, user agent, visitor ID and search endpoint.
//! This is a transport adapter only; parsing stays in the original `src/ytm.rs`.
use std::path::PathBuf;
use std::time::{Duration, SystemTime, UNIX_EPOCH};
use serde_json::{json, Value};

const ORIGIN: &str = "https://music.youtube.com";
const FALLBACK_VERSION: &str = "1.20261006.10.00";
const UA: &str = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Safari/537.36";
const CONSENT: &str = "SOCS=CAISAiAD";
const CACHE_AGE: u64 = 24 * 3600;

#[derive(Clone, serde::Serialize, serde::Deserialize)]
struct Web { version: String, visitor_data: String, at: u64 }

pub struct Api {
    file: PathBuf,
    web: tokio::sync::Mutex<Option<Web>>,
    locale: std::sync::RwLock<crate::locale::Locale>,
    restricted: std::sync::atomic::AtomicBool,
    http: reqwest::Client,
}

impl Api {
    pub fn new(data_dir: &std::path::Path) -> Self {
        let file = data_dir.join("ytmapi.json");
        let web = std::fs::read(&file).ok().and_then(|b| serde_json::from_slice(&b).ok());
        Self {
            file, web: tokio::sync::Mutex::new(web),
            locale: std::sync::RwLock::new(crate::locale::Locale::default()),
            restricted: std::sync::atomic::AtomicBool::new(false),
            http: reqwest::Client::new(),
        }
    }
    pub fn locale(&self) -> crate::locale::Locale { *self.locale.read().unwrap() }
    pub fn set_locale(&self, locale: crate::locale::Locale) {
        *self.locale.write().unwrap() = locale;
    }
    pub fn set_restricted(&self, on: bool) {
        self.restricted.store(on, std::sync::atomic::Ordering::Relaxed);
    }
    pub fn account(&self) -> Option<std::sync::Arc<crate::webmusic::Session>> { None }
    pub fn epoch(&self) -> u64 { 0 }
    pub async fn call(&self, endpoint: &str, mut body: Value, auth: bool) -> anyhow::Result<Value> {
        anyhow::ensure!(!auth, "signed-in Aeri requests require the original secure session adapter");
        anyhow::ensure!(!endpoint.contains('/') || endpoint == "music/get_search_suggestions", "invalid InnerTube endpoint");
        let web = self.web().await?;
        let locale = *self.locale.read().unwrap();
        let named = |name: &str| body["context"]["client"][name].as_str().map(str::to_owned);
        let hl = named("hl").unwrap_or_else(|| locale.hl.to_owned());
        let gl = named("gl").unwrap_or_else(|| locale.gl.to_owned());
        body["context"] = json!({
            "client": {
                "clientName":"WEB_REMIX", "clientVersion": web.version,
                "platform":"DESKTOP", "originalUrl":ORIGIN,
                "visitorData": web.visitor_data, "hl": hl, "gl": gl,
                "timeZone":"UTC", "utcOffsetMinutes":0
            },
            "request":{"useSsl":true},
            "user":{"lockedSafetyMode":false}
        });
        if self.restricted.load(std::sync::atomic::Ordering::Relaxed) {
            body["context"]["user"]["enableSafetyMode"] = json!(true);
        }
        let response = self.http.post(format!("{ORIGIN}/youtubei/v1/{endpoint}?prettyPrint=false"))
            .header("User-Agent",UA).header("Origin",ORIGIN)
            .header("X-Origin",ORIGIN).header("Referer",ORIGIN)
            .header("X-YouTube-Client-Name","67")
            .header("X-YouTube-Client-Version",&web.version)
            .header("Cookie",CONSENT).header("X-Goog-Visitor-Id",&web.visitor_data)
            .timeout(Duration::from_secs(15)).json(&body).send().await?;
        let status = response.status();
        if !status.is_success() {
            let raw = response.text().await.unwrap_or_default();
            let msg = serde_json::from_str::<Value>(&raw).ok()
                .and_then(|v| v["error"]["message"].as_str().map(str::to_owned))
                .unwrap_or_default();
            return Err(ApiError { status: status.as_u16(), msg }.into());
        }
        let value: Value = response.json().await?;
        if web.visitor_data.is_empty() {
            if let Some(visitor) = value["responseContext"]["visitorData"].as_str().filter(|s| !s.is_empty()) {
                self.keep_visitor(visitor).await;
            }
        }
        Ok(value)
    }
    pub async fn call_with(&self, endpoint: &str, body: Value, account: Option<&crate::webmusic::Session>) -> anyhow::Result<Value> {
        self.call(endpoint, body, account.is_some()).await
    }
    pub async fn call_as_google_account(&self, _endpoint: &str, _body: Value) -> anyhow::Result<Value> {
        anyhow::bail!("Google-account requests require the original signed-in session adapter")
    }
    pub async fn call_youtube_signed_in(&self, _endpoint: &str, _body: Value) -> anyhow::Result<Value> {
        anyhow::bail!("signed-in YouTube requests require the original secure session adapter")
    }
    pub async fn get_signed_in(&self, _url: &str, _query: &[(&str, &str)]) -> anyhow::Result<()> {
        anyhow::bail!("signed-in playback statistics require secure session support")
    }
    pub async fn call_signed_in(&self, _endpoint: &str, _body: Value) -> anyhow::Result<Value> {
        anyhow::bail!("signed-in Aeri operations require Android credential storage")
    }
    pub async fn call_in_english(&self, endpoint: &str, mut body: Value, auth: bool) -> anyhow::Result<Value> {
        body["context"] = json!({"client":{"hl":crate::locale::ENGLISH.hl}});
        self.call(endpoint, body, auth).await
    }
    async fn web(&self) -> anyhow::Result<Web> {
        let mut cache = self.web.lock().await;
        let now = unix_secs();
        if cache.as_ref().is_some_and(|v| now.saturating_sub(v.at) < CACHE_AGE && !v.version.is_empty()) {
            return Ok(cache.as_ref().unwrap().clone());
        }
        let page = self.http.get(ORIGIN).header("User-Agent",UA).header("Cookie",CONSENT)
            .header("Accept-Language","en").timeout(Duration::from_secs(20)).send().await?
            .error_for_status()?.text().await?;
        anyhow::ensure!(page.contains("INNERTUBE_CONTEXT_GL"), "YouTube Music did not return the expected app page");
        let version = first_config(&page, "INNERTUBE_CLIENT_VERSION").unwrap_or_else(|| FALLBACK_VERSION.into());
        let visitor_data = first_config(&page,"VISITOR_DATA").unwrap_or_default();
        let value = Web {version, visitor_data, at: now};
        let _ = std::fs::write(&self.file, serde_json::to_vec(&value)?);
        *cache = Some(value.clone());
        Ok(value)
    }
    async fn keep_visitor(&self, visitor: &str) {
        let mut slot = self.web.lock().await;
        if let Some(web) = slot.as_mut() {
            if web.visitor_data.is_empty() {
                web.visitor_data = visitor.to_owned();
                let _ = std::fs::write(&self.file, serde_json::to_vec(web).unwrap_or_default());
            }
        }
    }
}
fn first_config(html: &str, name: &str) -> Option<String> {
    let mark = format!("\"{name}\":\"");
    let start = html.find(&mark)? + mark.len();
    let value = html[start..].split('"').next()?.trim();
    (!value.is_empty()).then(|| value.to_owned())
}
fn unix_secs() -> u64 { SystemTime::now().duration_since(UNIX_EPOCH).unwrap_or_default().as_secs() }

/// Preserve original API error type for source-compatible callers.
#[derive(Debug)]
pub struct ApiError { pub status: u16, pub msg: String }
impl std::fmt::Display for ApiError {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        write!(f, "YouTube Music HTTP {}: {}", self.status, self.msg)
    }
}
impl std::error::Error for ApiError {}
pub fn session_refused(_e: &anyhow::Error) -> bool { false }
pub fn logged_out(value: &Value) -> bool {
    value["responseContext"]["serviceTrackingParams"].as_array().is_some_and(|groups| groups.iter().any(|g| {
        g["params"].as_array().is_some_and(|params| params.iter().any(|p| p["key"] == "logged_in" && p["value"] == "0"))
    }))
}
