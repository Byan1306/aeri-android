// SPDX-License-Identifier: GPL-3.0-only
use rodio::{Decoder, Source, conversions::{ChannelCountConverter, SampleRateConverter}};
use std::{fs::File, io::{Cursor, Read, Seek}, num::NonZero, path::Path, sync::{Arc, atomic::{AtomicBool, AtomicU64, Ordering}}, time::Duration};

pub const RATE: u32 = 48_000;
pub const CHANNELS: u16 = 2;

pub struct DecodedSource {
    source: Box<dyn Iterator<Item = f32> + Send>,
    path: Option<std::path::PathBuf>,
    memory: Option<Vec<u8>>,
    position: Arc<AtomicU64>,
}

impl DecodedSource {
    pub fn new(data: Vec<u8>, position: Arc<AtomicU64>, stop: Arc<AtomicBool>) -> Option<Self> {
        if data.is_empty() || stop.load(Ordering::Acquire) {
            return None;
        }
        let source = Self::build_cursor(Cursor::new(data.clone()))?;
        Some(Self {
            source,
            path: None,
            memory: Some(data),
            position,
        })
    }

    pub fn open_path(path: &Path, position: Arc<AtomicU64>, stop: Arc<AtomicBool>) -> Option<Self> {
        if stop.load(Ordering::Acquire) {
            return None;
        }
        let file = File::open(path).ok()?;
        let source = Self::build_reader(file)?;
        Some(Self {
            source,
            path: Some(path.to_owned()),
            memory: None,
            position,
        })
    }

    fn build_reader<T>(reader: T) -> Option<Box<dyn Iterator<Item = f32> + Send>>
    where
        T: Read + Seek + Send + Sync + 'static,
    {
        let decoder = Decoder::builder().with_data(reader).build().ok()?;
        let channels = decoder.channels();
        let rate = decoder.sample_rate();
        if channels.get() > 8 || !(8000..=384000).contains(&rate.get()) {
            return None;
        }
        let converted = SampleRateConverter::new(decoder, rate, NonZero::new(RATE)? , channels);
        let source = ChannelCountConverter::new(converted, channels, NonZero::new(CHANNELS)?);
        Some(Box::new(source))
    }

    fn build_cursor(cursor: Cursor<Vec<u8>>) -> Option<Box<dyn Iterator<Item = f32> + Send>> {
        let len = cursor.get_ref().len() as u64;
        let decoder = Decoder::builder()
            .with_data(cursor)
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
        Some(Box::new(source))
    }

    pub fn next_sample(&mut self) -> Option<f32> {
        let sample = self.source.next()?.clamp(-1.0, 1.0);
        self.position.fetch_add(1, Ordering::Relaxed);
        Some(sample)
    }

    pub fn seek(&mut self, milliseconds: u64) -> bool {
        if let Some(data) = &self.memory {
            let len = data.len() as u64;
            let mut decoder = match Decoder::builder()
                .with_data(Cursor::new(data.clone()))
                .with_byte_len(len)
                .build()
            {
                Ok(decoder) => decoder,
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
            self.source = Box::new(ChannelCountConverter::new(converted, channels, NonZero::new(CHANNELS).unwrap()));
            true
        } else if let Some(path) = &self.path {
            let Ok(file) = File::open(path) else { return false };
            let Ok(metadata) = file.metadata() else { return false };
            let mut decoder = match Decoder::builder()
                .with_data(file)
                .with_byte_len(metadata.len())
                .build()
            {
                Ok(decoder) => decoder,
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
            self.source = Box::new(ChannelCountConverter::new(converted, channels, NonZero::new(CHANNELS).unwrap()));
            true
        } else {
            false
        }
    }

    pub fn channels(&self) -> u16 {
        CHANNELS
    }

    pub fn current_rate(&self) -> u32 {
        RATE
    }
}
