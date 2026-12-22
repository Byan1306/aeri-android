// SPDX-License-Identifier: GPL-3.0-only
//! Portable playback, source, search, history and Jam logic for Android.
//! This is not the upstream streaming engine or account backend.

pub mod music_search;
pub mod music_audio;
pub mod engine;
mod mobile;
mod playback;
mod sources;
#[path = "../../../src/audio/eq.rs"]
pub mod eq;
mod dsp;
pub mod preview;
mod video {
    include!(concat!(env!("OUT_DIR"), "/boxes.rs"));
}
mod stream {
    include!(concat!(env!("OUT_DIR"), "/opus_container.rs"));
    pub type StreamReader = std::io::Cursor<Vec<u8>>;
}
mod opus {
    // Local previews are already bounded and resident, unlike a PC network reader.
    trait Header {
        fn block_at(&mut self, pos: usize) -> std::io::Result<&[u8]>;
    }
    impl Header for crate::stream::StreamReader {
        fn block_at(&mut self, pos: usize) -> std::io::Result<&[u8]> {
            self.get_ref()
                .get(pos..)
                .ok_or_else(|| std::io::Error::from(std::io::ErrorKind::UnexpectedEof))
        }
    }
    include!(concat!(env!("OUT_DIR"), "/opus.rs"));
}
#[path = "../../../src/preset.rs"]
pub mod preset;
pub mod theme;

use std::ffi::c_void;

include!(concat!(env!("OUT_DIR"), "/counts.rs"));

/// Original Jam alphabet; packed ASCII avoids passing managed string pointers across JNI.
pub const ALPHABET: &[u8] = b"ABCDEFGHJKMNPQRSTUVWXYZ23456789";
pub fn valid_code(packed: u64) -> bool {
    packed >> 48 == 0 && (0..6).all(|i| ALPHABET.contains(&((packed >> (8 * i)) as u8)))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_byan_aeri_NativeCore_nativeCounts(
    _env: *mut c_void, _class: *mut c_void, heard_ms: i64, length_ms: i64,
) -> u8 {
    counts(heard_ms.max(0) as u64, u64::try_from(length_ms).ok()) as u8
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_byan_aeri_NativeCore_nativeValidCode(
    _env: *mut c_void, _class: *mut c_void, packed: i64,
) -> u8 {
    valid_code(packed as u64) as u8
}

/// Original jam.rs video identifier validation, packed to avoid JNI string ownership.
pub fn valid_video_id(id: &[u8]) -> bool {
    id.len() == 11 && id.iter().all(|b| b.is_ascii_alphanumeric() || *b == b'-' || *b == b'_')
}
/// Extracted Jam tick position calculation, with the mobile client's bounded elapsed time.
pub fn tick_position(pos: u64, playing: bool, elapsed: u64) -> u64 {
    pos.saturating_add(if playing { elapsed.min(60_000) } else { 0 }).min(86_400_000)
}
#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_byan_aeri_NativeCore_nativeValidVideoId(
    _env: *mut c_void, _class: *mut c_void, lo: i64, hi: i32,
) -> u8 {
    let mut bytes = [0u8; 11];
    bytes[..8].copy_from_slice(&lo.to_le_bytes());
    bytes[8..].copy_from_slice(&hi.to_le_bytes()[..3]);
    valid_video_id(&bytes) as u8
}
#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_byan_aeri_NativeCore_nativeTickPosition(
    _env: *mut c_void, _class: *mut c_void, pos: i64, playing: u8, elapsed: i64,
) -> i64 {
    tick_position(pos.max(0) as u64, playing != 0, elapsed.max(0) as u64) as i64
}
#[cfg(test)]
mod tests {
    use super::*;
    fn pack(s: &[u8]) -> u64 {
        s.iter().enumerate().fold(0, |acc, (i, &c)| acc | ((c as u64) << (i * 8)))
    }
    #[test]
    fn history_thresholds() {
        assert!(!counts(14_999,Some(30_000)));
        assert!(counts(15_000,Some(30_000)));
        assert!(!counts(240_000,Some(29_999)));
        assert!(counts(240_000,None));
    }
    #[test]
    fn jam_video_and_timing() {
        assert!(valid_video_id(b"Abc123-_xyz"));
        assert!(!valid_video_id(b"../invalid!"));
        assert_eq!(tick_position(1000,true,500),1500);
        assert_eq!(tick_position(1000,false,500),1000);
        assert_eq!(tick_position(86_399_999,true,500),86_400_000);
    }
    #[test]
    fn jam_code_alphabet() {
        assert!(valid_code(pack(b"ABC234")));
        assert!(!valid_code(pack(b"ABC23O")));
        assert!(!valid_code(pack(b"ABC23")));
    }
}
