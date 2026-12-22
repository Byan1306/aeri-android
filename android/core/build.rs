// SPDX-License-Identifier: GPL-3.0-only
// Compile the portable parts of the checked-out desktop engine verbatim. This
// keeps one source of truth without pulling in the desktop crate and Tokio.
// Delimit by declarations, never line numbers. A rename must fail the build.
use std::{env, fs, path::PathBuf};

fn section<'a>(src: &'a str, begin: &str, end: &str) -> &'a str {
    let from = src
        .find(begin)
        .unwrap_or_else(|| panic!("desktop section missing: {begin}"));
    let (code, _) = src[from..]
        .split_once(end)
        .unwrap_or_else(|| panic!("desktop boundary missing: {end}"));
    code
}

fn read(name: &str) -> String {
    let path = format!("../../src/{name}");
    println!("cargo:rerun-if-changed={path}");
    fs::read_to_string(&path)
        .unwrap_or_else(|_| panic!("build from the full repository, missing {path}"))
        .replace("\r\n", "\n")
}

fn main() {
    if env::var("CARGO_CFG_TARGET_OS").as_deref() == Ok("android") {
        // r27 defaults to 4 KiB pages. Align the shared library for both page sizes.
        println!("cargo:rustc-cdylib-link-arg=-Wl,-z,max-page-size=16384");
        println!("cargo:rustc-cdylib-link-arg=-Wl,-z,common-page-size=16384");
    }
    let s = read("sources.rs");
    let transfer = read("transfer/mod.rs");
    let link = read("link.rs");
    let out = PathBuf::from(env::var_os("OUT_DIR").unwrap());
    desktop_assets(&out);
    fs::write(
        out.join("opus_container.rs"),
        section(
            &read("stream.rs"),
            "pub fn opus_container(",
            "/// Where a podcast feed",
        ),
    )
    .unwrap();
    let stream = read("stream.rs");
    fs::write(
        out.join("mp4.rs"),
        section(
            &stream,
            "/// Gapless trim points",
            "/// A song's decoder: rodio's own",
        ),
    )
    .unwrap();
    fs::write(
        out.join("mp4_test.rs"),
        section(
            &stream,
            "    #[test]\n    fn mp4_elst_parses",
            "    /// A file of one of the user's sources, all of it here already.",
        ),
    )
    .unwrap();
    fs::write(
        out.join("boxes.rs"),
        section(
            &read("video.rs"),
            "pub(crate) fn be32(",
            "/// What the start of the file says",
        ),
    )
    .unwrap();
    let opus = read("opus.rs");
    fs::write(
        out.join("opus.rs"),
        section(
            &opus,
            "use std::io::{Read",
            "/// YouTube's WebM Opus as an Ogg",
        ),
    )
    .unwrap();
    fs::write(
        out.join("expires.rs"),
        section(
            &read("ytdlp.rs"),
            "pub fn expires(url:",
            "/// The videos in yt-dlp",
        ),
    )
    .unwrap();
    fs::write(
        out.join("counts.rs"),
        section(
            &read("history.rs"),
            "pub fn counts(heard_ms:",
            "/// A skip:",
        ),
    )
    .unwrap();
    let mut code = String::from(section(&transfer, "pub(crate) fn norm(", "fn score("));
    for (start, end) in [
        ("// ---- what may be fetched", "/// What a name's addresses"),
        ("fn permitted(", "/// `permitted`, of an address"),
        ("fn normalize(pasted:", "// ---- requests"),
        (
            "// ---- what a source says",
            "/// What a search of the source",
        ),
        ("/// The version words in a title", "// ---- asking"),
        ("fn along(", "/// The source's tracks that are the song"),
    ] {
        code.push_str(section(&s, start, end));
    }
    fs::write(out.join("desktop_sources.rs"), code).unwrap();
    let tests = [
        section(&s, "    fn accepts(want:", "    async fn blue_monday"),
        section(
            &s,
            "    #[test]\n    fn only_the_same_recording_matches",
            "    /// A song from a film, show or game",
        ),
    ]
    .concat();
    fs::write(out.join("desktop_tests.rs"), tests).unwrap();
    fs::write(
        out.join("link_seconds.rs"),
        section(&link, "fn seconds(t:", "fn song(id:"),
    )
    .unwrap();
}

fn desktop_assets(out: &std::path::Path) {
    let root = PathBuf::from(env!("CARGO_MANIFEST_DIR")).join("../..");
    for (dir, ext, dest, function) in [
        ("presets", "json", "theme_presets.rs", "include_str"),
        ("covers", "jpg", "theme_covers.rs", "include_bytes"),
    ] {
        let path = root.join("assets/themes").join(dir);
        println!("cargo:rerun-if-changed={}", path.display());
        let mut entries: Vec<_> = fs::read_dir(path)
            .unwrap()
            .map(|e| e.unwrap().path())
            .filter(|p| p.extension().is_some_and(|v| v == ext))
            .collect();
        entries.sort();
        let mut table = String::from("&[\n");
        for p in entries {
            let id = p.file_stem().unwrap().to_str().unwrap();
            table += &format!("({id:?}, {function}!({p:?})),\n");
        }
        table += "]";
        fs::write(out.join(dest), table).unwrap();
    }
    let theme = read("theme.rs");
    fs::write(
        out.join("colors.rs"),
        section(&theme, "const BG: Color32", "/// Light or dark,"),
    )
    .unwrap();
    fs::write(out.join("faces.rs"), [
        section(&theme, "pub mod icon {", "/// Inter (SIL"),
        section(&theme, "fn lyric_key(", "// ------------------------------------------------------------------ font setting"),
    ].concat()).unwrap();
    let lang = read("i18n.rs");
    fs::write(
        out.join("choose.rs"),
        [
            section(&lang, "pub struct Language {", "/// Dev hook:"),
            section(&lang, "fn choose(picked:", "/// A language's own name"),
        ]
        .concat(),
    )
    .unwrap();

    // Only single-line labels without Fluent arguments are in the interim shell.
    // Avoid embedding a full multi-megabyte catalog once per ABI for this subset.
    let dir = root.join("locales");
    println!("cargo:rerun-if-changed={}", dir.display());
    let mut labels = std::collections::BTreeMap::new();
    for folder in fs::read_dir(dir)
        .unwrap()
        .flatten()
        .filter(|f| f.path().is_dir())
    {
        let locale = folder.file_name().into_string().unwrap();
        let mut entries = std::collections::BTreeMap::new();
        for file in ["settings", "navigation", "interface", "window", "app"] {
            let path = folder.path().join(format!("{file}.ftl"));
            let Ok(data) = fs::read_to_string(path) else {
                continue;
            };
            for line in data.lines() {
                let Some((key, value)) = line.split_once(" = ") else {
                    continue;
                };
                if value.contains(['{', '}']) || value.trim().is_empty() {
                    continue;
                }
                if key.starts_with("settings-eq-")
                    || matches!(
                        key,
                        "language-name"
                            | "settings-home"
                            | "settings-title"
                            | "settings-search"
                            | "nav-library"
                            | "settings-themes"
                            | "settings-equalizer"
                            | "ui-off"
                            | "ui-close"
                            | "ui-now-playing"
                            | "ui-recently-played"
                            | "nav-songs"
                            | "ui-up-next"
                            | "settings-lyrics"
                            | "nav-playlists"
                            | "nav-history"
                            | "nav-liked-songs"
                            | "ui-next"
                            | "ui-previous"
                            | "ui-play"
                            | "ui-pause"
                    )
                {
                    entries.insert(key.to_owned(), value.trim().to_owned());
                }
            }
        }
        labels.insert(locale, entries);
    }
    fs::write(
        out.join("labels.json"),
        serde_json::to_vec(&labels).unwrap(),
    )
    .unwrap();
}
