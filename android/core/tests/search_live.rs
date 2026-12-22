//! Opt-in real anonymous search checks. No accounts, cookies or audio extraction.
use aeri_android::{model::Target, ytm, ytmapi::Api};

#[tokio::test]
#[ignore = "network integration test; public metadata only"]
async fn original_catalog_search_categories() {
    let dir = std::env::temp_dir().join(format!("aeri-search-{}", std::process::id()));
    std::fs::create_dir_all(&dir).unwrap();
    let api = Api::new(&dir);
    let mut errors = Vec::new();
    match ytm::search_songs_page(&api, "Daft Punk", false).await {
        Ok(page) if page.tracks.iter().any(|t| !t.id.is_empty() && !t.title.trim().is_empty()) => println!("songs: {} results", page.tracks.len()),
        Ok(_) => errors.push("songs: no valid results".to_owned()),
        Err(e) => errors.push(format!("songs: {e}")),
    }
    for (name, filter) in [("artists", ytm::Filter::Artists), ("albums", ytm::Filter::Albums), ("playlists", ytm::Filter::Playlists)] {
        match ytm::search_cards(&api, "Daft Punk", filter, false).await {
            Ok(cards) => {
                let matching = cards.iter().filter(|c| !c.title.trim().is_empty() && match (&c.target, name) {
                    (Target::Artist(id), "artists") | (Target::Album(id), "albums") | (Target::Playlist(id), "playlists") => !id.is_empty(),
                    _ => false,
                }).count();
                println!("{name}: {matching} valid results");
                if matching == 0 { errors.push(format!("{name}: no valid typed results")); }
            }
            Err(e) => errors.push(format!("{name}: {e}")),
        }
    }
    let _ = std::fs::remove_dir_all(dir);
    assert!(errors.is_empty(), "{}", errors.join("\n"));
}
