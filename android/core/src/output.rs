//! Android device adapter: the same Rodio mixer, CPAL device sink and Aeri DSP.
use crate::{decode::Decoder, dsp::{Dsp, Parameters}};
use rodio::{DeviceSinkBuilder, Player, Source, cpal::traits::HostTrait, mixer::MixerSource};
use std::{path::PathBuf, sync::{Arc, Mutex, OnceLock, atomic::{AtomicBool, Ordering}, mpsc}, time::Duration};

struct OutputSource {
    source: MixerSource, dsp: Dsp, frame: Vec<f32>, at: usize,
}
impl Iterator for OutputSource {
    type Item = f32;
    fn next(&mut self) -> Option<f32> {
        if self.at == 0 {
            for sample in &mut self.frame { *sample = self.source.next().unwrap_or(0.0); }
            let _ = self.dsp.process(&mut self.frame);
        }
        let sample = self.frame[self.at];
        self.at = (self.at + 1) % self.frame.len();
        Some(sample)
    }
}
impl Source for OutputSource {
    fn current_span_len(&self) -> Option<usize> { None }
    fn channels(&self) -> rodio::ChannelCount { self.source.channels() }
    fn sample_rate(&self) -> rodio::SampleRate { self.source.sample_rate() }
    fn total_duration(&self) -> Option<Duration> { None }
}
enum Command {
    Play(PathBuf, u64, Option<crate::remote_media::StagedMedia>), Pause, Resume, Seek(Duration), Volume(f32), Stop,
    Eq(bool, [f32; 10], bool), Status,
}
struct Request { command: Command, reply: mpsc::SyncSender<anyhow::Result<i64>> }
struct Output { tx: mpsc::Sender<Request>, thread: std::thread::JoinHandle<()> }
static OUTPUT: OnceLock<Mutex<Option<Output>>> = OnceLock::new();

fn worker(rx: mpsc::Receiver<Request>, ready: mpsc::SyncSender<anyhow::Result<()>>) {
    let setup = (|| -> anyhow::Result<_> {
        let device = rodio::cpal::default_host().default_output_device()
            .ok_or_else(|| anyhow::anyhow!("no Android output device"))?;
        let failed = Arc::new(AtomicBool::new(false));
        let flag = failed.clone();
        let sink = DeviceSinkBuilder::from_device(device)?
            .with_error_callback(move |err| { log::error!("Android audio: {err}"); flag.store(true, Ordering::Release); })
            .open_sink_or_fallback()?;
        let channels = sink.config().channel_count();
        let rate = sink.config().sample_rate();
        let (mixer, source) = rodio::mixer::mixer(channels, rate);
        let params = Parameters::default();
        let dsp = Dsp::new(&params, rate.get(), channels.get())?;
        sink.mixer().add(OutputSource { source, dsp, frame: vec![0.0; channels.get() as usize], at: 0 });
        Ok((sink, mixer, params, failed))
    })();
    let (_sink, mixer, params, failed) = match setup {
        Ok(value) => { let _ = ready.send(Ok(())); value }
        Err(err) => { let _ = ready.send(Err(err)); return; }
    };
    let mut current: Option<Player> = None;
    let mut staged: Option<crate::remote_media::StagedMedia> = None;
    let mut volume = 1.0;
    while let Ok(req) = rx.recv() {
        let result = (|| -> anyhow::Result<i64> {
            if failed.load(Ordering::Acquire) { anyhow::bail!("Android audio device failed; release and reopen output"); }
            match req.command {
                Command::Play(path, duration, media) => {
                    let decoder = Decoder::open(&path, duration)?;
                    if let Some(p) = current.take() { p.stop(); }
                    staged = media;
                    let p = Player::connect_new(&mixer);
                    p.pause();
                    p.set_volume(volume);
                    p.append(decoder);
                    p.play();
                    current = Some(p);
                }
                Command::Pause => if let Some(p) = &current { p.pause(); },
                Command::Resume => if let Some(p) = &current { p.play(); },
                Command::Seek(at) => {
                    let p = current.as_ref().ok_or_else(|| anyhow::anyhow!("no active track"))?;
                    p.try_seek(at).map_err(|err| anyhow::anyhow!("seek: {err:?}"))?;
                }
                Command::Volume(v) => {
                    anyhow::ensure!(v.is_finite(), "invalid volume");
                    volume = v.clamp(0.0, 1.0);
                    if let Some(p) = &current { p.set_volume(volume); }
                }
                Command::Stop => { if let Some(p) = current.take() { p.stop(); } staged.take(); },
                Command::Eq(on, gains, no_clip) => {
                    anyhow::ensure!(gains.iter().all(|v| v.is_finite()), "invalid EQ gains");
                    params.eq.set_over(on, &gains, no_clip, 0);
                }
                Command::Status => return Ok(match &current {
                    Some(p) if !p.empty() && p.is_paused() => 2,
                    Some(p) if !p.empty() => 1,
                    _ => 0,
                }),
            }
            Ok(0)
        })();
        let _ = req.reply.send(result);
    }
}
fn send(command: Command) -> anyhow::Result<i64> {
    // Serialize commands with release, so a replacement cannot race a closing sink.
    let mut state = OUTPUT.get_or_init(Default::default).lock().map_err(|_| anyhow::anyhow!("output lock poisoned"))?;
    if state.is_none() {
        let (tx, rx) = mpsc::channel();
        let (ready_tx, ready_rx) = mpsc::sync_channel(1);
        let thread = std::thread::Builder::new().name("aeri-android-output".into()).spawn(move || worker(rx, ready_tx))?;
        ready_rx.recv()??;
        *state = Some(Output { tx, thread });
    }
    let (reply, result) = mpsc::sync_channel(1);
    state.as_ref().unwrap().tx.send(Request { command, reply }).map_err(|_| anyhow::anyhow!("output closed"))?;
    result.recv()?
}
pub fn play_file(path: PathBuf, duration_ms: u64) -> anyhow::Result<()> { send(Command::Play(path, duration_ms, None)).map(drop) }
pub fn pause() -> anyhow::Result<()> { send(Command::Pause).map(drop) }
pub fn resume() -> anyhow::Result<()> { send(Command::Resume).map(drop) }
pub fn seek(at: Duration) -> anyhow::Result<()> { send(Command::Seek(at)).map(drop) }
pub fn volume(v: f32) -> anyhow::Result<()> { send(Command::Volume(v)).map(drop) }
pub fn stop() -> anyhow::Result<()> { send(Command::Stop).map(drop) }
pub fn eq(on: bool, gains: [f32; 10], no_clip: bool) -> anyhow::Result<()> { send(Command::Eq(on, gains, no_clip)).map(drop) }
pub fn status() -> anyhow::Result<i64> { send(Command::Status) }
/// Dropping the sender closes the worker and its device stream.
pub fn release() {
    if let Some(state) = OUTPUT.get() {
        if let Ok(mut state) = state.lock() {
            if let Some(Output { tx, thread }) = state.take() { drop(tx); let _ = thread.join(); }
        }
    }
}

/// Staging downloads are bounded and disk-backed; playback begins after the file is complete.
pub fn play_https(url: &str, duration_ms: u64) -> anyhow::Result<()> {
    let dir = crate::platform::data_dir()?.join("remote-media");
    let media = crate::platform::runtime()?.block_on(crate::remote_media::stage(url, &dir))?;
    send(Command::Play(media.path().to_owned(), duration_ms, Some(media))).map(drop)
}
