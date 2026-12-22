// SPDX-License-Identifier: GPL-3.0-only
//! JNI boundary for the native engine. This module owns no JVM objects.
use jni::{
    JNIEnv,
    objects::{JByteArray, JClass, JString},
    sys::{jint, jlong},
};
use std::sync::{Arc, OnceLock, atomic::{AtomicBool, AtomicU64, Ordering}};
use std::sync::mpsc::{self, Sender};
use std::thread;
use std::time::Duration;

use super::decode::DecodedSource;
use super::output::{RingBuffer, OutputState};

enum Command {
    Pause,
    Resume,
    Seek(u64),
    Stop,
}

pub struct NativeEngine {
    ring: Arc<RingBuffer>,
    state: Arc<OutputState>,
    decode_stop: Arc<AtomicBool>,
    position: Arc<AtomicU64>,
    tx: Option<Sender<Command>>,
    #[cfg(target_os = "android")]
    output: Option<super::output::android::NativeOutput>,
}

impl NativeEngine {
    pub fn new() -> Self {
        Self {
            ring: Arc::new(RingBuffer::new()),
            state: Arc::new(OutputState::default()),
            decode_stop: Arc::new(AtomicBool::new(false)),
            position: Arc::new(AtomicU64::new(0)),
            tx: None,
            #[cfg(target_os = "android")]
            output: None,
        }
    }

    pub fn load(&mut self, data: Vec<u8>) -> bool {
        self.stop();
        self.decode_stop = Arc::new(AtomicBool::new(false));
        self.position = Arc::new(AtomicU64::new(0));
        self.state.position_samples.store(0, Ordering::Release);
        self.state.stopped.store(false, Ordering::Release);
        self.state.paused.store(false, Ordering::Release);
        self.state.error.store(false, Ordering::Release);
        self.ring.clear();
        let Some(mut decoder) = DecodedSource::new(data, self.position.clone(), self.decode_stop.clone()) else {
            return false;
        };
        let (tx, rx) = mpsc::channel();
        self.tx = Some(tx);
        let ring = self.ring.clone();
        let state = self.state.clone();
        let stop = self.decode_stop.clone();
        thread::spawn(move || {
            let mut paused = false;
            loop {
                while let Ok(command) = rx.try_recv() {
                    match command {
                        Command::Pause => paused = true,
                        Command::Resume => paused = false,
                        Command::Seek(ms) => {
                            ring.clear();
                            let _ = decoder.seek(ms);
                        }
                        Command::Stop => return,
                    }
                }
                if stop.load(Ordering::Acquire) {
                    return;
                }
                if !paused && !state.stopped.load(Ordering::Acquire) {
                    let mut samples = [0.0f32; 4096];
                    let mut count = 0;
                    while count < samples.len() {
                        let Some(sample) = decoder.next_sample() else { break };
                        samples[count] = sample;
                        count += 1;
                    }
                    ring.push(&samples[..count]);
                }
                thread::sleep(Duration::from_millis(5));
            }
        });
        #[cfg(target_os = "android")]
        {
            self.output = super::output::android::NativeOutput::start(
                self.ring.clone(),
                self.state.clone(),
            );
            if self.output.is_none() {
                self.state.error.store(true, Ordering::Release);
                return false;
            }
        }
        true
    }

    pub fn load_path(&mut self, path: &std::path::Path) -> bool {
        self.stop();
        self.decode_stop = Arc::new(AtomicBool::new(false));
        self.position = Arc::new(AtomicU64::new(0));
        self.state.position_samples.store(0, Ordering::Release);
        self.state.stopped.store(false, Ordering::Release);
        self.state.paused.store(false, Ordering::Release);
        self.state.error.store(false, Ordering::Release);
        self.ring.clear();
        let Some(mut decoder) = DecodedSource::open_path(
            path,
            self.position.clone(),
            self.decode_stop.clone(),
        ) else {
            return false;
        };
        let (tx, rx) = mpsc::channel();
        self.tx = Some(tx);
        let ring = self.ring.clone();
        let state = self.state.clone();
        let stop = self.decode_stop.clone();
        thread::spawn(move || {
            let mut paused = false;
            loop {
                while let Ok(command) = rx.try_recv() {
                    match command {
                        Command::Pause => paused = true,
                        Command::Resume => paused = false,
                        Command::Seek(ms) => {
                            ring.clear();
                            let _ = decoder.seek(ms);
                        }
                        Command::Stop => return,
                    }
                }
                if stop.load(Ordering::Acquire) {
                    return;
                }
                if !paused && !state.stopped.load(Ordering::Acquire) {
                    let mut samples = [0.0f32; 4096];
                    let mut count = 0;
                    while count < samples.len() {
                        let Some(sample) = decoder.next_sample() else { break };
                        samples[count] = sample;
                        count += 1;
                    }
                    ring.push(&samples[..count]);
                    if count == 0 {
                        state.error.store(true, Ordering::Release);
                    }
                }
                thread::sleep(Duration::from_millis(5));
            }
        });
        #[cfg(target_os = "android")]
        {
            self.output = super::output::android::NativeOutput::start(
                self.ring.clone(),
                self.state.clone(),
            );
            if self.output.is_none() {
                self.state.error.store(true, Ordering::Release);
                return false;
            }
        }
        true
    }

    pub fn pause(&mut self) {
        self.state.paused.store(true, Ordering::Release);
        if let Some(tx) = &self.tx { let _ = tx.send(Command::Pause); }
    }
    pub fn resume(&mut self) {
        self.state.paused.store(false, Ordering::Release);
        if let Some(tx) = &self.tx { let _ = tx.send(Command::Resume); }
    }
    pub fn stop(&mut self) {
        self.decode_stop.store(true, Ordering::Release);
        self.state.stopped.store(true, Ordering::Release);
        if let Some(tx) = &self.tx { let _ = tx.send(Command::Stop); }
        self.ring.clear();
        self.tx = None;
        #[cfg(target_os = "android")]
        { self.output = None; }
    }
    pub fn seek(&mut self, milliseconds: u64) -> bool {
        if let Some(tx) = &self.tx {
            let sent = tx.send(Command::Seek(milliseconds)).is_ok();
            self.ring.clear();
            self.state.position_samples.store(milliseconds * 48_000 * 2 / 1000, Ordering::Release);
            sent
        } else {
            false
        }
    }
    pub fn position_ms(&self) -> i64 { self.state.position_ms().min(i64::MAX as u64) as i64 }
    pub fn error(&self) -> bool { self.state.error.load(Ordering::Acquire) }

}

impl Default for NativeEngine {
    fn default() -> Self {
        Self::new()
    }
}

static ENGINE: OnceLock<std::sync::Mutex<NativeEngine>> = OnceLock::new();
fn engine() -> &'static std::sync::Mutex<NativeEngine> {
    ENGINE.get_or_init(|| std::sync::Mutex::new(NativeEngine::new()))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_byan_aeri_NativeCore_nativeEngineLoad(
    env: JNIEnv,
    _class: JClass,
    data: JByteArray,
) -> jint {
    let Ok(bytes) = env.convert_byte_array(&data) else { return 0 };
    engine().lock().ok().is_some_and(|mut e| e.load(bytes)) as jint
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_byan_aeri_NativeCore_nativeEngineLoadPath(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
) -> jint {
    let Ok(path) = env.get_string(&path) else { return 0 };
    let Ok(path) = path.to_str() else { return 0 };
    engine().lock().ok().is_some_and(|mut e| e.load_path(std::path::Path::new(path))) as jint
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_byan_aeri_NativeCore_nativeEngineControl(
    _env: JNIEnv,
    _class: JClass,
    command: jint,
) -> jlong {
    let mut engine = match engine().lock() { Ok(e) => e, Err(_) => return -1 };
    match command {
        0 => { engine.pause(); engine.position_ms() }
        1 => { engine.resume(); engine.position_ms() }
        2 => { engine.stop(); 0 }
        3 => engine.position_ms(),
        4 => engine.error() as i64,
        _ => -1,
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_byan_aeri_NativeCore_nativeEngineSeek(
    _env: JNIEnv,
    _class: JClass,
    milliseconds: jlong,
) -> jint {
    let Ok(mut engine) = engine().lock() else { return 0 };
    engine.seek(milliseconds.max(0) as u64) as jint
}
