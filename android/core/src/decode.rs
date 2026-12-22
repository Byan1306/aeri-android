//! File adapter for Aeri's Opus decoder and the same Symphonia-backed Rodio decoder.
use std::{fs::File, io::BufReader, path::Path, time::Duration};
use rodio::Source;
pub struct Decoder { source: Box<dyn Source + Send> }
impl Decoder {
    pub fn open(path: &Path, duration_ms: u64) -> anyhow::Result<Self> {
        let len = File::open(path)?.metadata()?.len();
        let source: Box<dyn Source + Send> = match crate::opus::OpusSource::from_reader(File::open(path)?, len, duration_ms) {
            Ok(opus) => Box::new(opus),
            Err(_) => Box::new(rodio::Decoder::builder()
                .with_data(BufReader::new(File::open(path)?))
                .with_byte_len(len).with_seekable(true).build()?),
        };
        Ok(Self { source })
    }
    pub fn channel_count(&self) -> u16 { self.source.channels().get() }
    pub fn rate_hz(&self) -> u32 { self.source.sample_rate().get() }
    pub fn duration(&self) -> Option<Duration> { self.source.total_duration() }
    pub fn seek(&mut self, at: Duration) -> anyhow::Result<()> {
        self.source.try_seek(at).map_err(|e| anyhow::anyhow!("seek: {e:?}"))
    }
    pub fn read(&mut self, samples: usize) -> Vec<f32> {
        // Keep Java reads bounded; never load the entire track.
        let ch = usize::from(self.channel_count());
        let n = samples.min(65_536) / ch * ch;
        self.source.by_ref().take(n).collect()
    }
}

impl Iterator for Decoder {
    type Item = f32;
    fn next(&mut self) -> Option<f32> { self.source.next() }
}
impl Source for Decoder {
    fn current_span_len(&self) -> Option<usize> { self.source.current_span_len() }
    fn channels(&self) -> rodio::ChannelCount { self.source.channels() }
    fn sample_rate(&self) -> rodio::SampleRate { self.source.sample_rate() }
    fn total_duration(&self) -> Option<Duration> { self.source.total_duration() }
    fn try_seek(&mut self, at: Duration) -> Result<(), rodio::source::SeekError> { self.source.try_seek(at) }
}
