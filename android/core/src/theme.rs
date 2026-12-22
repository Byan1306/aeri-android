// SPDX-License-Identifier: GPL-3.0-only
//! Desktop preset resolution for the current dark Android player.
use egui::Color32;
use serde_json::{json, Value};
use std::sync::OnceLock;
#[allow(dead_code)]
mod tokens {
    use egui::Color32;
    include!(concat!(env!("OUT_DIR"), "/colors.rs"));
    pub const BASE: Color32 = BG;
    pub const DIM: Color32 = TEXT_DIM;
}
include!(concat!(env!("OUT_DIR"), "/choose.rs"));
include!(concat!(env!("OUT_DIR"), "/faces.rs"));

pub fn system_accent() -> Option<Color32> {
    None
}
pub fn bg() -> Color32 {
    tokens::BASE
}
pub fn light() -> bool {
    false
}
fn rgb(c: Color32) -> u32 {
    u32::from_be_bytes([255, c.r(), c.g(), c.b()])
}

pub fn catalog(locale: &str) -> Value {
    static LABELS: OnceLock<Value> = OnceLock::new();
    let labels = LABELS.get_or_init(|| {
        serde_json::from_str(include_str!(concat!(env!("OUT_DIR"), "/labels.json"))).unwrap()
    });
    let selected = choose(None, &[locale.to_owned()]);
    let mut strings = labels["en-US"].clone();
    if let (Some(base), Some(extra)) = (strings.as_object_mut(), labels[selected].as_object()) {
        base.extend(extra.clone());
    }
    let themes: Vec<_> = crate::preset::all()
        .iter()
        .map(|p| {
            let accent = p.accent(tokens::RED);
            let menu =
                crate::preset::colour(&p.app.menu_color).unwrap_or(Color32::from_rgb(38, 34, 42));
            let dim = crate::preset::colour(&p.app.text_dim).unwrap_or(tokens::DIM);
            json!({"id":p.id,"name":p.name,"accent":rgb(accent),"base":rgb(p.solid()),
            "menu":rgb(menu),"text":rgb(tokens::TEXT),"dim":rgb(dim),"radius":p.app.card_radius,
            "bar":p.chrome.bar_radius,"font":lyric_key(&p.app.font).unwrap_or("inter")})
        })
        .collect();
    json!({"themes":themes,"locale":selected,"labels":strings,"icons":[icon::HOUSE,icon::SEARCH,icon::LIBRARY,icon::SETTINGS]})
}

#[test]
fn desktop_themes_and_labels_reach_mobile() {
    assert_eq!(LANGUAGES.len(), 23);
    for lang in LANGUAGES {
        let result = catalog(lang.locale);
        assert_eq!(result["locale"], lang.locale);
        assert_eq!(result["themes"].as_array().unwrap().len(), 30);
        assert!(result["labels"]["settings-equalizer"].is_string());
    }
    assert_eq!(catalog("es-CR")["labels"]["nav-library"], "Biblioteca");
    assert_eq!(catalog("zh-Hant-HK")["locale"], "zh-TW");
    assert_eq!(catalog("und")["locale"], "en-US");
}
