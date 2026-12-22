// SPDX-License-Identifier: GPL-3.0-only
//! Decode a caller-supplied authorized excerpt without needing an audio device.
fn main() {
    let path = std::env::args_os().nth(1).expect("recording path");
    let pcm = aeri_core::preview::decode(std::fs::read(path).unwrap()).expect("decode");
    let peak = pcm.iter().copied().map(f32::abs).fold(0.0, f32::max);
    assert!(peak > 0.0001);
    println!("{} stereo frames, peak {peak}", pcm.len() / 2);
}
