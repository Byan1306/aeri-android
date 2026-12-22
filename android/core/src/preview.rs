// SPDX-License-Identifier: GPL-3.0-only
//! Bounded native playback for validation before switching the default engine.
//! Decode off the AAudio callback. No network or provider-specific logic here.
use rodio::{
    Decoder, Source,
    conversions::{ChannelCountConverter, SampleRateConverter},
};
use std::{io::Cursor, num::NonZero, time::Duration};

include!(concat!(env!("OUT_DIR"), "/mp4.rs"));

pub const RATE: u32 = 48_000;
const CHANNELS: u16 = 2;
const MAX_BYTES: usize = 2 * 1024 * 1024;
const MAX_SAMPLES: usize = 10 * RATE as usize * CHANNELS as usize;

pub fn decode(data: Vec<u8>) -> Option<Vec<f32>> {
    if data.is_empty() || data.len() > MAX_BYTES {
        return None;
    }
    let len = data.len() as u64;
    if crate::stream::opus_container(&data) {
        return render(crate::opus::OpusSource::new(Cursor::new(data), len, 0).ok()?);
    }
    // Announce the length so ISO MP4 can seek to metadata after the media data.
    let edit = if data.get(4..8) == Some(b"ftyp") {
        parse_mp4_elst(&data)
    } else {
        None
    };
    let vorbis_end = vorbis_frames(&data);
    let decoder = Decoder::builder()
        .with_data(Cursor::new(data))
        .with_byte_len(len)
        .build()
        .ok()?;
    let mut pcm = render(Mp4Trim::new(decoder, edit))?;
    if let Some(frames) = vorbis_end {
        pcm.truncate(frames * CHANNELS as usize);
    }
    (!pcm.is_empty()).then_some(pcm)
}

// Single-stream Ogg Vorbis can finish inside a transform block. Honor the
// final page's granule position only when it belongs to the initial stream.
fn vorbis_frames(bytes: &[u8]) -> Option<usize> {
    if !bytes.starts_with(b"OggS") {
        return None;
    }
    let packet = bytes.get(27 + *bytes.get(26)? as usize..)?;
    if !packet.starts_with(b"\x01vorbis") {
        return None;
    }
    let rate = u32::from_le_bytes(packet.get(12..16)?.try_into().ok()?);
    if !(8000..=384000).contains(&rate) {
        return None;
    }
    let serial = bytes.get(14..18)?;
    let mut page = bytes;
    loop {
        if !page.starts_with(b"OggS\x00") || page.get(14..18)? != serial {
            return None;
        }
        let end = 27 + *page.get(26)? as usize;
        let payload: usize = page.get(27..end)?.iter().map(|&n| n as usize).sum();
        let rest = page.get(end + payload..)?;
        if page[5] & 4 != 0 {
            let position = u64::from_le_bytes(page[6..14].try_into().ok()?);
            if !rest.is_empty() || position == 0 || position > 10 * rate as u64 {
                return None;
            }
            return Some((position * RATE as u64 / rate as u64) as usize);
        }
        page = rest;
    }
}

fn render(mut decoder: impl Source) -> Option<Vec<f32>> {
    // A Vorbis header can produce a zero-length initial span. Pull directly
    // through Rodio's converters so it is not mistaken for end of stream.
    let first = decoder.next()?;
    let channels = decoder.channels();
    let rate = decoder.sample_rate();
    if channels.get() > 8 || !(8000..=384000).contains(&rate.get()) {
        return None;
    }
    let samples = std::iter::once(first).chain(decoder);
    let converted = SampleRateConverter::new(samples, rate, NonZero::new(RATE)?, channels);
    let source = ChannelCountConverter::new(converted, channels, NonZero::new(CHANNELS)?);
    let mut pcm = Vec::new();
    for sample in source.take(MAX_SAMPLES) {
        if !sample.is_finite() {
            return None;
        }
        pcm.push(sample.clamp(-1.0, 1.0));
    }
    pcm.truncate(pcm.len() / 2 * 2);
    (!pcm.is_empty()).then_some(pcm)
}

#[cfg(target_os = "android")]
mod android {
    use super::*;
    use cpal::traits::{DeviceTrait, HostTrait, StreamTrait};
    use jni::JNIEnv;
    use jni::objects::{GlobalRef, JByteArray, JClass, JObject};
    use std::sync::{
        Arc, OnceLock,
        atomic::{AtomicBool, AtomicUsize, Ordering},
    };
    use std::time::{Duration, Instant};

    // CPAL queries AudioManager for mixer burst size. Use only the application
    // context, never retain an Activity or a thread-local JNI reference.
    static APP: OnceLock<GlobalRef> = OnceLock::new();

    fn play(pcm: Vec<f32>) -> Option<i32> {
        let device = cpal::default_host().default_output_device()?;
        let config = cpal::StreamConfig {
            channels: CHANNELS,
            sample_rate: RATE,
            buffer_size: cpal::BufferSize::Default,
        };
        let count = pcm.len();
        let sent = Arc::new(AtomicUsize::new(0));
        let failed = Arc::new(AtomicBool::new(false));
        let error = failed.clone();
        let progress = sent.clone();
        let mut cursor = 0;
        let stream = device
            .build_output_stream(
                config,
                move |output: &mut [f32], _| {
                    let n = output.len().min(count - cursor);
                    output[..n].copy_from_slice(&pcm[cursor..cursor + n]);
                    output[n..].fill(0.);
                    cursor += n;
                    progress.store(cursor, Ordering::Release);
                },
                move |_| error.store(true, Ordering::Release),
                None,
            )
            .ok()?;
        stream.play().ok()?;
        let start = Instant::now();
        while sent.load(Ordering::Acquire) < count {
            if failed.load(Ordering::Acquire) || start.elapsed() > Duration::from_secs(15) {
                return None;
            }
            std::thread::sleep(Duration::from_millis(20));
        }
        std::thread::sleep(Duration::from_millis(200));
        (!failed.load(Ordering::Acquire)).then_some((count / 2) as i32)
    }

    #[unsafe(no_mangle)]
    pub extern "system" fn Java_dev_byan_aeri_NativeCore_nativePreview(
        env: JNIEnv,
        _: JClass,
        app: JObject,
        data: JByteArray,
    ) -> i32 {
        std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
            if app.is_null() || env.get_array_length(&data).ok()? as usize > MAX_BYTES {
                return None;
            }
            let vm = env.get_java_vm().ok()?;
            let context = env.new_global_ref(app).ok()?;
            APP.get_or_init(|| {
                // SAFETY: sole initializer in this JNI library. Both pointers
                // remain valid for the process lifetime through APP and the JVM.
                unsafe {
                    ndk_context::initialize_android_context(
                        vm.get_java_vm_pointer().cast(),
                        context.as_obj().as_raw().cast(),
                    );
                }
                context
            });
            let pcm = decode(env.convert_byte_array(data).ok()?)?;
            if !pcm.iter().any(|x| x.abs() > 0.0001) {
                return None;
            }
            play(pcm)
        }))
        .ok()
        .flatten()
        .unwrap_or(-1)
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    include!(concat!(env!("OUT_DIR"), "/mp4_test.rs"));
    #[test]
    fn desktop_opus_and_alac_frame_counts() {
        let opus = include_bytes!("../../../src/testdata/opus.webm");
        let alac = include_bytes!("../../../src/testdata/ramp-24-48.m4a");
        // The WebM fixture has both pre-skip and trailing discard padding.
        assert_eq!(decode(opus.to_vec()).unwrap().len(), 48_480 * 2);
        assert_eq!(decode(alac.to_vec()).unwrap().len(), 24_000 * 2);
    }

    #[test]
    fn ogg_vorbis_header_is_not_the_end_of_the_track() {
        let file = include_bytes!("../../../src/testdata/vorbis.ogg");
        assert!(!crate::stream::opus_container(file));
        let samples = decode(file.to_vec()).unwrap();
        assert!(samples.len() > 16_000 && samples.iter().any(|x| x.abs() > 0.001));
    }

    #[test]
    fn rejects_unsupported_or_oversize_input() {
        assert!(decode(vec![1; 128]).is_none());
        assert!(decode(vec![0; MAX_BYTES + 1]).is_none());
    }
}
