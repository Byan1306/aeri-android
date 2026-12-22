#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Opt-in Linux smoke test: discover real recordings, recheck license via Rust JNI,
# and fetch/decode two complete files. This is not an Android playback test.
set -euo pipefail
cd "$(dirname "$0")/.."
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
cargo build --manifest-path core/Cargo.toml --locked
cat > "$work/NativeCore.java" <<'JAVA'
package dev.byan.aeri;
import java.nio.file.*;
class NativeCore {
    static native byte[] nativePage(int kind,byte[] input);
    public static void main(String[] args) throws Exception {
        System.load(Paths.get(args[0]).toAbsolutePath().toString());
        if (nativePage(1,new byte[2097153])!=null || nativePage(2,new byte[]{-1})!=null)
            throw new AssertionError("Invalid input accepted");
        var output=nativePage(1,System.in.readNBytes(2097153));
        if (output==null) throw new AssertionError("Response rejected");
        System.out.write(output);
        System.out.flush();
    }
}
JAVA
python3 - "$work" "${CARGO_TARGET_DIR:-core/target}/debug/libaeri_core.so" <<'PY'
import json, pathlib, subprocess, sys, urllib.parse
directory, library = sys.argv[1:]
ua = "AeriAndroid/0.1 (https://github.com/Byan1306/aeri-android)"
def fetch(url, *extra):
    return subprocess.check_output(["curl", "-fsS", "--max-time", "20",
        "-A", ua, "--proto", "=https", *extra, url])
query = "piano"
params = dict(q=query, source="wikimedia_audio", license="cc0,pdm", page_size=12, page=1)
url = "https://api.openverse.org/v1/audio/?" + urllib.parse.urlencode(params)
page = json.loads(fetch(url, "--max-filesize", "2097152"))
ids = []
for item in page["results"]:
    landing = urllib.parse.urlsplit(item["foreign_landing_url"] or "")
    page_id = urllib.parse.parse_qs(landing.query).get("curid", [""])[0]
    if (item["source"] == "wikimedia_audio" and item["license"] in ("cc0", "pdm")
        and item["filetype"] in ("mp3", "ogg", "oga", "flac", "wav")
        and landing.scheme == "https" and landing.netloc == "commons.wikimedia.org"
        and landing.path == "/w/index.php" and page_id.isdigit() and page_id not in ids):
        ids.append(page_id)
if not ids:
    raise RuntimeError("No candidates found by the actual index")
params = dict(action="query", format="json", formatversion=2, pageids="|".join(ids),
              prop="imageinfo", iiprop="url|mime|extmetadata",
              iiextmetadatafilter="LicenseShortName|Artist|Copyrighted")
data = fetch("https://commons.wikimedia.org/w/api.php?" + urllib.parse.urlencode(params),
             "--max-filesize", "2097152")
verified = json.loads(subprocess.check_output(["java", "-Xcheck:jni",
    str(pathlib.Path(directory)/"NativeCore.java"), library], input=data))
tracks = {item["id"]: item for item in verified["tracks"]}
selected = [tracks["commons-" + page_id] for page_id in ids if "commons-" + page_id in tracks][:2]
if len(selected) < 2:
    raise RuntimeError("Fewer than two currently authorized recordings")
for index, item in enumerate(selected):
    parsed = urllib.parse.urlsplit(item["uri"])
    if parsed.scheme != "https" or parsed.netloc != "upload.wikimedia.org":
        raise ValueError("Unexpected media origin")
    file = pathlib.Path(directory) / f"recording-{index}.audio"
    # No redirects, no audio extraction from video, no partial files.
    subprocess.check_call(["curl", "-fsS", "--max-time", "120", "--max-filesize", "52428800",
        "--proto", "=https", "-A", ua, "-o", str(file), item["uri"]])
    probe = json.loads(subprocess.check_output(["ffprobe", "-v", "error", "-show_entries",
        "format=duration:stream=codec_type,codec_name,sample_rate", "-of", "json", str(file)]))
    duration = float(probe["format"]["duration"])
    if duration <= 5 or not any(s["codec_type"] == "audio" for s in probe["streams"]):
        raise RuntimeError("No complete playable recording")
    subprocess.check_call(["ffmpeg", "-v", "error", "-xerror", "-i", str(file), "-map", "0:a:0", "-f", "null", "-"])
    print(item["title"], item["id"], item["license"], round(duration, 3), "s", file.stat().st_size,
          "bytes; full stream decoded", probe["streams"], flush=True)
PY
