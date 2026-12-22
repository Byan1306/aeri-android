use std::{path::{Path, PathBuf}, sync::OnceLock};

static DATA: OnceLock<PathBuf> = OnceLock::new();
static RUNTIME: OnceLock<tokio::runtime::Runtime> = OnceLock::new();

/// Android passes Context.getFilesDir(); keep all original Aeri filenames beneath it.
pub fn initialize(dir: &Path, language: Option<&str>) -> anyhow::Result<()> {
    anyhow::ensure!(dir.is_absolute(), "data directory must be absolute");
    std::fs::create_dir_all(dir)?;
    let dir = dir.canonicalize()?;
    let active = DATA.get_or_init(|| dir.clone());
    anyhow::ensure!(active == &dir, "Aeri already initialized in another profile");
    if RUNTIME.get().is_none() {
        let rt = tokio::runtime::Builder::new_multi_thread().worker_threads(2).enable_all().build()?;
        let _ = RUNTIME.set(rt);
    }
    crate::i18n::init(language);
    Ok(())
}
pub fn data_dir() -> anyhow::Result<&'static Path> {
    DATA.get().map(PathBuf::as_path).ok_or_else(|| anyhow::anyhow!("Aeri not initialized"))
}
pub fn runtime() -> anyhow::Result<&'static tokio::runtime::Runtime> {
    RUNTIME.get().ok_or_else(|| anyhow::anyhow!("Aeri not initialized"))
}
pub fn export_playlist(file: &Path, title: &str, id: &str, description: Option<&str>, tracks: &[crate::model::Track]) -> anyhow::Result<()> {
    let format = match file.extension().and_then(std::ffi::OsStr::to_str) {
        Some("json") => crate::playlist_file::Format::Json,
        Some("csv") => crate::playlist_file::Format::Csv,
        _ => anyhow::bail!("expected JSON or CSV"),
    };
    crate::playlist_file::save(format, file, title, id, description, tracks)
}
