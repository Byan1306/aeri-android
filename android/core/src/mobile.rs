// SPDX-License-Identifier: GPL-3.0-only
use crate::music_search;
use jni::{
    objects::{JByteArray, JClass},
    sys::jbyteArray,
    JNIEnv,
};
use serde_json::Value;

fn process(kind: i32, input: &[u8]) -> Option<Vec<u8>> {
    let root: Value = serde_json::from_slice(input).ok()?;
    if !root.is_object() || root.get("error").is_some() {
        return None;
    }
    let result = match kind {
        0 => music_search::process(&root)?,
        3 => crate::playback::song_link(root["link"].as_str()?)?,
        4 => crate::sources::process(&root)?,
        5 => crate::theme::catalog(root["locale"].as_str()?),
        _ => return None,
    };
    serde_json::to_vec(&result).ok()
}

// Standard UTF-8 byte arrays preserve supplementary characters and embedded NUL.
// No JVM references escape this call and panics never unwind through JNI.
#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_byan_aeri_NativeCore_nativePage(
    env: JNIEnv,
    _class: JClass,
    kind: i32,
    input: JByteArray,
) -> jbyteArray {
    std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        if !(1..=2097152).contains(&env.get_array_length(&input).ok()?) {
            return None;
        }
        let bytes = env.convert_byte_array(&input).ok()?;
        let out = process(kind, &bytes)?;
        Some(env.byte_array_from_slice(&out).ok()?.into_raw())
    }))
    .ok()
    .flatten()
    .unwrap_or(std::ptr::null_mut())
}

#[test]
fn search_boundary_refuses_legacy_catalog_formats_and_bad_input() {
    assert!(process(0, b"{}").is_none());
    assert!(process(0, b"invalid").is_none());
    assert!(process(1, b"{}").is_none());
    assert!(process(2, b"{}").is_none());
}
