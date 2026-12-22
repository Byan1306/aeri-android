//! Only the OS-dependent hooks required by the original preset engine.
use egui::Color32;
use std::sync::atomic::{AtomicBool, AtomicU32, Ordering};
static LIGHT: AtomicBool = AtomicBool::new(false);
// Zero means the Android host has not supplied a system accent.
static ACCENT: AtomicU32 = AtomicU32::new(0);
pub fn light() -> bool { LIGHT.load(Ordering::Relaxed) }
pub fn bg() -> Color32 {
    if light() { Color32::from_rgb(246, 244, 248) } else { Color32::from_rgb(12, 10, 14) }
}
pub fn system_accent() -> Option<Color32> {
    let c = ACCENT.load(Ordering::Relaxed);
    (c != 0).then(|| Color32::from_rgb((c >> 16) as u8, (c >> 8) as u8, c as u8))
}
pub fn set_system_appearance(light: bool, accent_argb: u32) {
    LIGHT.store(light, Ordering::Relaxed);
    ACCENT.store(accent_argb, Ordering::Relaxed);
}
pub fn preset_json(id: &str) -> Option<&'static str> {
    const FILES: &[(&str, &str)] = include!(concat!(env!("OUT_DIR"), "/theme_presets.rs"));
    FILES.iter().find(|(key, _)| *key == id).map(|(_, json)| *json)
}
