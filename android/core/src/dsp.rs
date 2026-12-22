// SPDX-License-Identifier: GPL-3.0-only
//! One equalizer per Media3 playback thread. A flush changes the generation,
//! so no delayed samples survive a seek, format switch or player recreation.
use crate::eq::{Eq, EqParams, Gains, MAX_DB, PRESETS};
use jni::objects::{JByteBuffer, JClass, JFloatArray};
use jni::JNIEnv;
use std::cell::RefCell;
use std::sync::Arc;

struct Processor {
    key: (i64, i32, i32),
    params: Arc<EqParams>,
    eq: Eq,
    gains: Gains,
}

impl Processor {
    fn new(key: (i64, i32, i32), gains: Gains) -> Self {
        let params = Arc::new(EqParams::default());
        params.set_over(true, &gains, true, 0);
        let eq = Eq::new(params.clone(), key.1 as u32, key.2 as u16);
        Self {
            key,
            params,
            eq,
            gains,
        }
    }

    fn render(&mut self, bytes: &mut [u8], gains: Gains) {
        if self.gains != gains {
            self.params.set_over(true, &gains, true, 0);
            self.gains = gains;
        }
        for frame in bytes.chunks_exact_mut(self.key.2 as usize * 2) {
            for (channel, pair) in frame.as_chunks_mut::<2>().0.iter_mut().enumerate() {
                let s = i16::from_le_bytes([pair[0], pair[1]]) as f32;
                // Rust's saturating cast also covers transients above full scale.
                let out = (self.eq.process(s / 32768.0, channel) * 32768.0).round() as i16;
                pair.copy_from_slice(&out.to_le_bytes());
            }
        }
    }
}

thread_local! {
    static FILTER: RefCell<Option<Processor>> = const { RefCell::new(None) };
}

fn valid(rate: i32, channels: i32, size: i32, gains: &Gains) -> bool {
    (8000..=384000).contains(&rate)
        && (1..=8).contains(&channels)
        && (1..=4194304).contains(&size)
        && size % (2 * channels) == 0
        && gains.iter().all(|g| (-MAX_DB..=MAX_DB).contains(g))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_byan_aeri_NativeCore_nativePreset(
    env: JNIEnv,
    _: JClass,
    index: i32,
    output: JFloatArray,
) -> u8 {
    let Some((_, gains)) = PRESETS.get(index as usize) else {
        return 0;
    };
    (env.get_array_length(&output).ok() == Some(10)
        && env.set_float_array_region(&output, 0, gains).is_ok()) as u8
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_byan_aeri_NativeCore_nativePcm(
    env: JNIEnv,
    _: JClass,
    buffer: JByteBuffer,
    size: i32,
    generation: i64,
    rate: i32,
    channels: i32,
    values: JFloatArray,
) -> u8 {
    let mut gains = [0.0; 10];
    if env.get_array_length(&values).ok() != Some(10)
        || env.get_float_array_region(&values, 0, &mut gains).is_err()
        || !valid(rate, channels, size, &gains)
        || env.get_direct_buffer_capacity(&buffer).unwrap_or(0) < size as usize
    {
        return 0;
    }
    let Ok(ptr) = env.get_direct_buffer_address(&buffer) else {
        return 0;
    };
    let key = (generation, rate, channels);
    FILTER.with_borrow_mut(|slot| {
        if slot.as_ref().map(|p| p.key) != Some(key) {
            *slot = Some(Processor::new(key, gains));
        }
        if let Some(processor) = slot {
            // SAFETY: Media3's processor owns this writable direct output exclusively
            // until return. Capacity checked above. No Java memory retained in TLS.
            let data = unsafe { std::slice::from_raw_parts_mut(ptr, size as usize) };
            processor.render(data, gains);
        }
    });
    1
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn rejects_incomplete_frames_and_bad_controls() {
        let mut gains = [0.; 10];
        assert!(valid(44100, 2, 4096, &gains));
        for (rate, channels, bytes) in [
            (0, 2, 4),
            (48000, 0, 8),
            (48000, 9, 18),
            (48000, 2, 6),
            (48000, 1, -2),
        ] {
            assert!(!valid(rate, channels, bytes, &gains));
        }
        for g in [f32::NAN, f32::INFINITY, -12.01, 12.01] {
            gains[0] = g;
            assert!(!valid(48000, 2, 4, &gains));
        }
    }
    #[test]
    fn flat_preserves_every_pcm16_value() {
        let mut pcm: Vec<_> = (i16::MIN..=i16::MAX).flat_map(i16::to_le_bytes).collect();
        let original = pcm.clone();
        Processor::new((1, 44100, 2), [0.; 10]).render(&mut pcm, [0.; 10]);
        assert_eq!(pcm, original);
    }
    #[test]
    fn every_curve_keeps_channels_isolated_and_block_continuity() {
        for (_, gains) in PRESETS.iter().skip(1) {
            let mut whole = [0u8; 8192];
            whole[..2].copy_from_slice(&30000i16.to_le_bytes());
            let mut split = whole;
            let key = (1, 48000, 2);
            Processor::new(key, *gains).render(&mut whole, *gains);
            let mut p = Processor::new(key, *gains);
            for chunk in split.chunks_mut(124) {
                p.render(chunk, *gains);
            }
            assert_eq!(whole, split);
            assert!(whole.as_chunks::<4>().0.iter().all(|x| x[2..] == [0, 0]));
            assert!(whole[4..].iter().any(|&x| x != 0));
        }
    }
}
