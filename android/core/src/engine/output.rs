// SPDX-License-Identifier: GPL-3.0-only
use std::sync::{
    atomic::{AtomicBool, AtomicU64, AtomicUsize, Ordering},
};
use std::cell::UnsafeCell;

pub const RING_FRAMES: usize = 48_000;
pub const RING_SAMPLES: usize = RING_FRAMES * 2;

pub struct RingBuffer {
    data: Vec<UnsafeCell<f32>>,
    read: AtomicUsize,
    written: AtomicUsize,
}

// Single-producer/single-consumer. Samples are published by `written` and
// claimed by `read`, both of which are atomic sequence counters.
unsafe impl Send for RingBuffer {}
unsafe impl Sync for RingBuffer {}

impl RingBuffer {
    pub fn new() -> Self {
        Self {
            data: (0..RING_SAMPLES).map(|_| UnsafeCell::new(0.0)).collect(),
            read: AtomicUsize::new(0),
            written: AtomicUsize::new(0),
        }
    }

    pub fn push(&self, samples: &[f32]) -> usize {
        let mut pushed = 0;
        for &sample in samples {
            let write = self.written.load(Ordering::Acquire);
            let read = self.read.load(Ordering::Acquire);
            let used = write.wrapping_sub(read);
            if used >= RING_SAMPLES {
                break;
            }
            unsafe {
                *self.data[write % RING_SAMPLES].get() = sample;
            }
            self.written.store(write.wrapping_add(1), Ordering::Release);
            pushed += 1;
        }
        pushed
    }

    pub fn pop(&self, output: &mut [f32]) -> usize {
        let mut popped = 0;
        for slot in output {
            let read = self.read.load(Ordering::Acquire);
            let written = self.written.load(Ordering::Acquire);
            if read == written {
                *slot = 0.0;
                continue;
            }
            unsafe {
                *slot = *self.data[read % RING_SAMPLES].get();
            }
            self.read.store(read.wrapping_add(1), Ordering::Release);
            popped += 1;
        }
        popped
    }

    pub fn clear(&self) {
        self.read.store(0, Ordering::Release);
        self.written.store(0, Ordering::Release);
    }
}

impl Default for RingBuffer {
    fn default() -> Self {
        Self::new()
    }
}

#[derive(Default)]
pub struct OutputState {
    pub stopped: AtomicBool,
    pub paused: AtomicBool,
    pub position_samples: AtomicU64,
    pub error: AtomicBool,
}

impl OutputState {
    pub fn position_ms(&self) -> u64 {
        self.position_samples.load(Ordering::Acquire) * 1000 / (48_000 * 2) as u64
    }
}

#[cfg(target_os = "android")]
pub mod android {
    use super::*;
    use cpal::traits::{DeviceTrait, HostTrait, StreamTrait};
    use std::sync::Arc;

    pub struct NativeOutput {
        _stream: cpal::Stream,
    }

    impl NativeOutput {
        pub fn start(ring: Arc<RingBuffer>, state: Arc<OutputState>) -> Option<Self> {
            let device = cpal::default_host().default_output_device()?;
            let config = cpal::StreamConfig {
                channels: 2,
                sample_rate: 48_000,
                buffer_size: cpal::BufferSize::Default,
            };
            let stream = device.build_output_stream(
                &config,
                move |output: &mut [f32], _| {
                    if state.paused.load(Ordering::Acquire) || state.stopped.load(Ordering::Acquire) {
                        output.fill(0.0);
                        return;
                    }
                    ring.pop(output);
                    state.position_samples.fetch_add(output.len() as u64, Ordering::Relaxed);
                },
                move |_| state.error.store(true, Ordering::Release),
                None,
            ).ok()?;
            stream.play().ok()?;
            Some(Self { _stream: stream })
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn ring_is_fixed_sized_and_drains_in_order() {
        let ring = RingBuffer::new();
        let input = [0.1, 0.2, 0.3, 0.4];
        assert_eq!(ring.push(&input), 4);
        let mut output = [0.0; 4];
        assert_eq!(ring.pop(&mut output), 4);
        assert_eq!(output, input);
    }

    #[test]
    fn pause_state_and_position_are_bounded() {
        let state = OutputState::default();
        state.paused.store(true, Ordering::Release);
        assert!(state.paused.load(Ordering::Acquire));
        state.position_samples.store(48_000 * 2, Ordering::Release);
        assert_eq!(state.position_ms(), 1000);
    }
}
