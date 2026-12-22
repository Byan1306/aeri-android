// SPDX-License-Identifier: GPL-3.0-only
//! Bounded native playback for validation before switching the default engine.
//! Decode off the AAudio callback. No network or provider-specific logic here.
use rodio::{
    conversions::{ChannelCountConverter, SampleRateConverter},
    Decoder, Source,
};
use std::{io::Cursor, num::NonZero};

pub const RATE: u32 = 48_000;
const CHANNELS: u16 = 2;
const MAX_BYTES: usize = 2 * 1024 * 1024;
const MAX_SAMPLES: usize = 10 * RATE as usize * CHANNELS as usize;

pub fn decode(data: Vec<u8>) -> Option<Vec<f32>> {
    if data.is_empty() || data.len() > MAX_BYTES {
        return None;
    }
    // A Vorbis header can produce a zero-length initial span. Pull directly
    // through Rodio's converters so it is not mistaken for end of stream.
    let mut decoder = Decoder::try_from(Cursor::new(data)).ok()?;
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
    use jni::objects::{GlobalRef, JByteArray, JClass, JObject};
    use jni::JNIEnv;
    use std::sync::{
        atomic::{AtomicBool, AtomicUsize, Ordering},
        Arc, OnceLock,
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

    #[no_mangle]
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
    #[test]
    fn rejects_unsupported_or_oversize_input() {
        assert!(decode(vec![1; 128]).is_none());
        assert!(decode(vec![0; MAX_BYTES + 1]).is_none());
    }
}
