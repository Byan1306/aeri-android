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
    let s = read("sources.rs");
    let transfer = read("transfer/mod.rs");
    let link = read("link.rs");
    let out = PathBuf::from(env::var_os("OUT_DIR").unwrap());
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
