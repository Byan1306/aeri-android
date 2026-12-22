//! Save a playlist's track metadata in its original order.

use std::collections::HashSet;
use std::path::{Path, PathBuf};

use crate::backend::Collection;

#[derive(Clone, Copy, Debug)]
pub(crate) enum Format {
    Csv,
    Json,
}

impl Format {
    pub(crate) fn pick_path(self, title: &str) -> anyhow::Result<Option<PathBuf>> {
        let (label, extension) = match self {
            Self::Csv => ("CSV", "csv"),
            Self::Json => ("JSON", "json"),
        };
        let name = crate::downloads::safe_name(title, 100);
        let name = if name.is_empty() { crate::tr!("transfer-playlist") } else { &name };
        let path = crate::ui::picking(|| rfd::FileDialog::new()
            .set_title(crate::tr!("dialog-export-playlist"))
            .add_filter(label, &[extension])
            .set_file_name(format!("{name}.{extension}"))
            .save_file());
        if let Some(path) = &path {
            // Validate the name from the picker so its overwrite confirmation stays valid.
            anyhow::ensure!(
                path.extension().and_then(|ext| ext.to_str()).is_some_and(|ext| ext.eq_ignore_ascii_case(extension)),
                crate::tr!("dialog-export-extension", extension = extension)
            );
        }
        Ok(path)
    }

    pub(crate) fn save(self, path: &Path, playlist: &Collection) -> anyhow::Result<()> {
        let format = match self {
            Self::Csv => crate::playlist_file::Format::Csv,
            Self::Json => crate::playlist_file::Format::Json,
        };
        crate::playlist_file::save(format, path, &playlist.title, &playlist.id, playlist.description.as_deref(), &playlist.tracks)
    }
}

/// The whole playlist, page by page, or as much of a mix as it plays. Unlike
/// [`crate::ytm::playlist`], a page with no songs on it (only unavailable ones) doesn't end
/// it while it points to another; a page that comes back a second time does, with an
/// error, so it can't go on forever. Signed in as someone else since `epoch`, the account
/// the export was asked for on, it stops: the caller drops what it has. Every page goes
/// as that account, taken with the check, never as one signed in after it.
pub(crate) async fn fetch(api: &crate::ytmapi::Api, id: &str, auth: bool, epoch: u64) -> anyhow::Result<Collection> {
    let account = api.account_at(epoch)?;
    let (mut playlist, mut token, limit) = crate::ytm::playlist_start_as(api, id, account.as_deref(), auth, None).await?;
    let mut seen = HashSet::new();
    while playlist.tracks.len() < limit
        && api.epoch() == epoch
        && let Some(t) = token.take()
    {
        anyhow::ensure!(seen.insert(t.clone()), crate::tr!("status-export-repeated-page"));
        let (more, ids, next) = crate::ytm::playlist_more_as(api, &t, account.as_deref().filter(|_| auth)).await?;
        playlist.tracks.extend(more);
        playlist.set_ids.extend(ids);
        token = next;
    }
    playlist.tracks.truncate(limit);
    playlist.set_ids.truncate(limit);
    Ok(playlist)
}
