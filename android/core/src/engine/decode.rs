// SPDX-License-Identifier: GPL-3.0-only
use rodio::{Decoder, Source, conversions::{ChannelCountConverter, SampleRateConverter}};
use std::{io::Cursor, num::NonZero, sync::{Arc, atomic::{AtomicBool, AtomicU64, Ordering}}, time::Duration};

pub const RATE: u32 = 48_000;
pub const CHANNELS: u16 = 2;

pub struct DecodedSource {
    source: Box<dyn Iterator<Item = f32> + Send>,
    data: Vec<u8>,
    position: Arc<AtomicU64>,
}

impl DecodedSource {
    pub fn new(data: Vec<u8>, position: Arc<AtomicU64>, stop: Arc<AtomicBool>) -> Option<Self> {
        if data.is_empty() || stop.load(Ordering::Acquire) {
            return None;
        }
        let len = data.len() as u64;
        let decoder = Decoder::builder()
            .with_data(Cursor::new(data.clone()))
            .with_byte_len(len)
            .build()
            .ok()?;
        let channels = decoder.channels();
        let rate = decoder.sample_rate();
        if channels.get() > 8 || !(8000..=384000).contains(&rate.get()) {
            return None;
        }
        let converted = SampleRateConverter::new(decoder, rate, NonZero::new(RATE)? , channels);
        let source = ChannelCountConverter::new(converted, channels, NonZero::new(CHANNELS)?);
        Some(Self { source: Box::new(source), data, position })
    }

    pub fn next_sample(&mut self) -> Option<f32> {
        let sample = self.source.next()?.clamp(-1.0, 1.0);
        self.position.fetch_add(1, Ordering::Relaxed);
        Some(sample)
    }

    pub fn seek(&mut self, milliseconds: u64) -> bool {
        let len = self.data.len() as u64;
        let mut decoder = match Decoder::builder()
            .with_data(Cursor::new(self.data.clone()))
            .with_byte_len(len)
            .build()
        {
            Ok(d) => d,
            Err(_) => return false,
        };
        if decoder.try_seek(Duration::from_millis(milliseconds)).is_err() {
            return false;
        }
        let channels = decoder.channels();
        let rate = decoder.sample_rate();
        if channels.get() > 8 || !(8000..=384000).contains(&rate.get()) {
            return false;
        }
        let converted = SampleRateConverter::new(decoder, rate, NonZero::new(RATE).unwrap(), channels);
        let source = ChannelCountConverter::new(converted, channels, NonZero::new(CHANNELS).unwrap());
        self.source = Box::new(source);
        true
    }

    pub fn channels(&self) -> u16 {
        CHANNELS
    }

    pub fn current_rate(&self) -> u32 {
        RATE
    }
}
