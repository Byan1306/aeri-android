//! Android-compatible browse-ID classification from Aeri's src/link.rs.
use crate::model::Target;
pub fn page(id: &str) -> Option<Target> {
    if id.is_empty() { return None; }
    let owned = id.to_owned();
    match id {
        _ if id.starts_with("MPRE") => Some(Target::Album(owned)),
        _ if id.starts_with("UC") => Some(Target::Artist(owned)),
        _ if id.starts_with("MPSP") => Some(Target::Playlist(owned)),
        _ => id.strip_prefix("VL").map(|list| Target::Playlist(list.to_owned()))
    }
}
