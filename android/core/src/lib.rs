// SPDX-License-Identifier: GPL-3.0-only
//! Small reusable subset of Aeri's original history.rs and jam.rs algorithms.
//! This is not the upstream streaming engine or account backend.

use std::ffi::c_void;

/// Original src/history.rs playback threshold.
pub fn counts(heard_ms: u64, length_ms: Option<u64>) -> bool {
    const MIN_LEN: u64 = 30_000;
    const ENOUGH: u64 = 240_000;
    match length_ms.filter(|&l| l > 0) {
        Some(len) => len >= MIN_LEN && heard_ms >= (len / 2).min(ENOUGH),
        None => heard_ms >= ENOUGH,
    }
}

/// Original Jam alphabet; packed ASCII avoids passing managed string pointers across JNI.
pub const ALPHABET: &[u8] = b"ABCDEFGHJKMNPQRSTUVWXYZ23456789";
pub fn valid_code(packed: u64) -> bool {
    packed >> 48 == 0 && (0..6).all(|i| ALPHABET.contains(&((packed >> (8 * i)) as u8)))
}

#[no_mangle]
pub extern "system" fn Java_dev_byan_aeri_NativeCore_nativeCounts(
    _env: *mut c_void, _class: *mut c_void, heard_ms: i64, length_ms: i64,
) -> u8 {
    counts(heard_ms.max(0) as u64, u64::try_from(length_ms).ok()) as u8
}

#[no_mangle]
pub extern "system" fn Java_dev_byan_aeri_NativeCore_nativeValidCode(
    _env: *mut c_void, _class: *mut c_void, packed: i64,
) -> u8 {
    valid_code(packed as u64) as u8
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
    fn jam_code_alphabet() {
        assert!(valid_code(pack(b"ABC234")));
        assert!(!valid_code(pack(b"ABC23O")));
        assert!(!valid_code(pack(b"ABC23")));
    }
}
