//! Android's JNI-facing search bridge. The search transport and parsing below are
//! Aeri's original `src/ytm.rs` and the Android transport adapter, not a replacement catalog.
//! Metadata lookup is independent of playable media resolution.
use std::sync::{Arc, OnceLock};

use crate::{locale::Locale, ytm, ytmapi::Api};

static API: OnceLock<Arc<Api>> = OnceLock::new();

fn api() -> anyhow::Result<&'static Arc<Api>> {
    let dir = crate::platform::data_dir()?;
    Ok(API.get_or_init(|| Arc::new(Api::new(dir))))
}

/// Keep the provider's exact track IDs, linked artists, albums and image variants.
/// The caller owns the continuation token and may page with `more`.
pub fn songs(query: &str, signed_in: bool) -> anyhow::Result<String> {
    let query = query.trim();
    anyhow::ensure!(!query.is_empty(), "search query is empty");
    let api = api()?.clone();
    let query = query.to_owned();
    let page = crate::platform::runtime()?.block_on(async move {
        ytm::search_songs_page(&api, &query, signed_in).await
    })?;
    Ok(serde_json::json!({"tracks": page.tracks, "continuation": page.continuation}).to_string())
}

pub fn more(token: &str, signed_in: bool) -> anyhow::Result<String> {
    anyhow::ensure!(!token.is_empty(), "continuation token is empty");
    let api = api()?.clone();
    let token = token.to_owned();
    let page = crate::platform::runtime()?.block_on(async move {
        ytm::search_more(&api, &token, signed_in).await
    })?;
    Ok(serde_json::json!({"tracks": page.tracks, "continuation": page.continuation}).to_string())
}

/// Original Aeri result categories, including music videos, albums, artists and playlists.
pub fn search(query: &str, kind: &str, signed_in: bool) -> anyhow::Result<String> {
    let query = query.trim();
    anyhow::ensure!(!query.is_empty(), "search query is empty");
    let filter = match kind {
        "songs" => return songs(query, signed_in),
        "videos" => ytm::Filter::Videos,
        "albums" => ytm::Filter::Albums,
        "artists" => ytm::Filter::Artists,
        "playlists" => ytm::Filter::Playlists,
        "community" => ytm::Filter::Community,
        "podcasts" => ytm::Filter::Podcasts,
        "episodes" => ytm::Filter::Episodes,
        _ => anyhow::bail!("unknown original Aeri search category"),
    };
    let api = api()?.clone();
    let query = query.to_owned();
    let result = crate::platform::runtime()?.block_on(async move {
        if matches!(filter, ytm::Filter::Videos) {
            let page = ytm::search_videos_page(&api, &query, signed_in).await?;
            Ok::<_, anyhow::Error>(serde_json::json!({"tracks": page.tracks, "continuation": page.continuation}))
        } else if matches!(filter, ytm::Filter::Episodes) {
            let tracks = ytm::search_episodes(&api, &query, signed_in).await?;
            Ok(serde_json::json!({"tracks": tracks, "continuation": null}))
        } else {
            let cards = ytm::search_cards(&api, &query, filter, signed_in).await?;
            Ok(serde_json::json!({"cards": cards, "continuation": null}))
        }
    })?;
    Ok(result.to_string())
}

pub fn lead(query: &str, signed_in: bool) -> anyhow::Result<String> {
    let query = query.trim();
    anyhow::ensure!(!query.is_empty(), "search query is empty");
    let api = api()?.clone();
    let query = query.to_owned();
    let lead = crate::platform::runtime()?.block_on(async move {
        ytm::search_lead(&api, &query, signed_in).await
    })?;
    let spelling = match lead.spelling {
        Some(ytm::Spelling::ShowingFor(value)) => serde_json::json!({"showingFor": value}),
        Some(ytm::Spelling::DidYouMean(value)) => serde_json::json!({"didYouMean": value}),
        None => serde_json::Value::Null,
    };
    Ok(serde_json::json!({
        "top": lead.top, "spelling": spelling,
        "artists": lead.artists, "albums": lead.albums, "playlists": lead.playlists
    }).to_string())
}

pub fn locale(language: &str, country: &str) -> anyhow::Result<()> {
    api()?.set_locale(Locale::from_codes(Some(language), Some(country)));
    Ok(())
}

pub fn restricted(on: bool) -> anyhow::Result<()> {
    api()?.set_restricted(on);
    Ok(())
}

/// Sign-in state is explicit; anonymous results must not pretend to be an account's library.
pub fn signed_in() -> anyhow::Result<bool> {
    Ok(api()?.account().is_some())
}

fn collection_json(c: crate::backend::Collection) -> serde_json::Value {
    serde_json::json!({
        "id": c.id, "isAlbum": c.is_album, "title": c.title, "subtitle": c.subtitle,
        "artists": c.artists, "description": c.description, "thumbs": c.thumbs,
        "tracks": c.tracks, "setIds": c.set_ids, "count": c.count, "owned": c.owned
    })
}

/// Detail pages use the same album, artist and playlist parsers as PC.
pub fn detail(kind: &str, id: &str, signed_in: bool) -> anyhow::Result<String> {
    anyhow::ensure!(!id.trim().is_empty(), "missing browse ID");
    let api = api()?.clone();
    anyhow::ensure!(!signed_in || api.account().is_some(), "signed-in detail requires an authorized session");
    let result = crate::platform::runtime()?.block_on(async {
        let result = match kind {
            "album" => collection_json(ytm::album(&api, id).await?),
            "playlist" => {
                let (c, continuation, limit) = ytm::playlist_start(&api, id, signed_in, Some(1000)).await?;
                let mut value = collection_json(c);
                value["continuation"] = serde_json::json!(continuation);
                value["limit"] = serde_json::json!(limit);
                value
            }
            "artist" => {
                let a = ytm::artist(&api, id, signed_in).await?;
                let releases: Vec<_> = a.releases.iter().map(|r| serde_json::json!({"title": r.title, "cards": r.cards})).collect();
                serde_json::json!({"id": a.id, "name": a.name, "banner": a.banner, "description": a.description,
                    "top": a.top, "topPlaylist": a.top_playlist, "releases": releases, "videos": a.videos, "playlists": a.playlists, "similar": a.similar})
            }
            _ => anyhow::bail!("unknown detail category"),
        };
        Ok::<_, anyhow::Error>(result)
    })?;
    Ok(result.to_string())
}
pub fn playlist_more(token: &str, signed_in: bool) -> anyhow::Result<String> {
    anyhow::ensure!(!token.is_empty(), "missing continuation");
    let api = api()?.clone();
    let (tracks, set_ids, continuation) = crate::platform::runtime()?.block_on(ytm::playlist_more(&api, token, signed_in))?;
    Ok(serde_json::json!({"tracks": tracks, "setIds": set_ids, "continuation": continuation}).to_string())
}
