//! Direct, explicitly supplied HTTPS audio. This does not resolve protected catalogue IDs.
use std::{path::{Path, PathBuf}, time::Duration};
use tokio::io::AsyncWriteExt;

const MAX_BYTES: u64 = 128 * 1024 * 1024;
pub struct StagedMedia { path: PathBuf }
impl StagedMedia { pub fn path(&self) -> &Path { &self.path } }
impl Drop for StagedMedia { fn drop(&mut self) { let _ = std::fs::remove_file(&self.path); } }

fn valid_url(url: &reqwest::Url) -> bool {
    url.scheme() == "https" && url.host_str().is_some() && url.username().is_empty()
        && url.password().is_none()
}
pub async fn stage(url: &str, dir: &Path) -> anyhow::Result<StagedMedia> {
    let url = reqwest::Url::parse(url)?;
    anyhow::ensure!(valid_url(&url), "audio source must be an HTTPS URL without credentials");
    let client = reqwest::Client::builder()
        .connect_timeout(Duration::from_secs(15)).timeout(Duration::from_secs(180))
        .redirect(reqwest::redirect::Policy::custom(|attempt| {
            if attempt.previous().len() >= 5 || !valid_url(attempt.url()) { attempt.error("unsafe redirect") }
            else { attempt.follow() }
        })).build()?;
    let mut response = client.get(url).send().await?.error_for_status()?;
    if let Some(len) = response.content_length() { anyhow::ensure!(len <= MAX_BYTES, "audio exceeds staging limit"); }
    let mime = response.headers().get(reqwest::header::CONTENT_TYPE).and_then(|v| v.to_str().ok()).unwrap_or("");
    anyhow::ensure!(mime.starts_with("audio/") || mime.starts_with("video/webm") || mime.starts_with("video/mp4") || mime.starts_with("application/octet-stream"), "URL did not return direct audio");
    tokio::fs::create_dir_all(dir).await?;
    let media = StagedMedia { path: dir.join(format!("{}.media", uuid::Uuid::new_v4())) };
    let mut file = tokio::fs::OpenOptions::new().write(true).create_new(true).open(&media.path).await?;
    let mut written = 0u64;
    while let Some(chunk) = response.chunk().await? {
        written = written.checked_add(chunk.len() as u64).ok_or_else(|| anyhow::anyhow!("audio length overflow"))?;
        anyhow::ensure!(written <= MAX_BYTES, "audio exceeds staging limit");
        file.write_all(&chunk).await?;
    }
    anyhow::ensure!(written > 0, "empty audio response");
    file.flush().await?;
    drop(file);
    Ok(media)
}
#[cfg(test)]
mod tests {
    #[test]
    fn url_policy() {
        for bad in ["http://example.com/a.mp3", "https://user:pass@example.com/a.mp3", "file:///tmp/a.mp3"] {
            assert!(!super::valid_url(&reqwest::Url::parse(bad).unwrap()));
        }
        assert!(super::valid_url(&reqwest::Url::parse("https://example.com/a.mp3").unwrap()));
    }
}
