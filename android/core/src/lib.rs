//! Android compatibility crate. Original Aeri modules are compiled in place.
#[path = "../../../src/i18n.rs"] pub mod i18n;
#[path = "../../../src/locale.rs"] pub mod locale;
#[path = "../../../src/model.rs"] pub mod model;
#[path = "../../../src/preset.rs"] pub mod preset;
#[path = "../../../src/playlist_file.rs"] pub mod playlist_file;
#[path = "../../../src/opus.rs"] pub mod opus;
#[path = "../../../src/audio/eq.rs"] pub mod eq;
#[path = "../../../src/audio/stereo.rs"] pub mod stereo;
#[path = "../../../src/audio/reverb.rs"] pub mod reverb;
#[path = "../../../src/audio/limiter.rs"] pub mod limiter;
#[path = "../../../src/audio/tempo.rs"] pub mod tempo;
#[path = "../../../src/audio/spectrum.rs"] pub mod spectrum;

pub mod platform;
pub mod theme;
pub mod decode;
pub mod dsp;
#[path = "../../../src/ytm.rs"] pub mod ytm;
#[path = "ytm_transport.rs"] pub mod ytmapi;
pub mod backend;
pub mod innertube;
pub mod link;
pub mod webmusic;
pub mod proxy;
pub mod catalog;
#[cfg(target_os = "android")] mod jni_bridge;

#[cfg(target_os = "android")] pub mod output;
