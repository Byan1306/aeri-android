//! The same desktop EQ, reverb, crossfeed and limiter, in desktop order.
use std::sync::{Arc, atomic::{AtomicBool, Ordering}};
use crate::{eq, limiter, reverb, stereo};
#[derive(Default)]
pub struct Parameters {
    pub eq: Arc<eq::EqParams>,
    pub reverb: Arc<reverb::ReverbParams>,
    pub stereo: Arc<stereo::StereoParams>,
    pub limiter: Arc<AtomicBool>,
}
pub struct Dsp {
    eq: eq::Eq, reverb: reverb::Reverb, stereo: Option<stereo::Stereo>,
    limiter: limiter::Limiter, channels: usize,
}
impl Dsp {
    pub fn new(params: &Parameters, rate: u32, channels: u16) -> anyhow::Result<Self> {
        anyhow::ensure!(rate > 0 && channels > 0, "invalid PCM format");
        Ok(Self {
            eq: eq::Eq::new(params.eq.clone(), rate, channels),
            reverb: reverb::Reverb::new(params.reverb.clone(), rate),
            stereo: (channels >= 2).then(|| stereo::Stereo::new(params.stereo.clone(), rate)),
            limiter: limiter::Limiter::new(params.limiter.clone(), rate, channels),
            channels: channels.into(),
        })
    }
    pub fn process(&mut self, pcm: &mut [f32]) -> anyhow::Result<()> {
        anyhow::ensure!(pcm.len() % self.channels == 0, "incomplete PCM frame");
        for frame in pcm.chunks_exact_mut(self.channels) {
            for (c, s) in frame.iter_mut().enumerate() { *s = self.eq.process(*s, c); }
            if self.reverb.process(frame) { self.limiter.boost(); }
            if let Some(st) = &mut self.stereo {
                st.process(frame);
                if st.boosts() { self.limiter.boost(); }
            }
            for (c, s) in frame.iter_mut().enumerate() { *s = self.limiter.process(*s, c); }
        }
        Ok(())
    }
}
impl Parameters {
    pub fn set_limiter(&self, on: bool) { self.limiter.store(on, Ordering::Relaxed); }
}
