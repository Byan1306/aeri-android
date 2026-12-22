#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Opt-in Linux smoke test using public metadata and the start of a CC0/PD file.
set -euo pipefail
cd "$(dirname "$0")/.."
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
cargo build --manifest-path core/Cargo.toml --locked --release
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
python3 - "$work" "${CARGO_TARGET_DIR:-core/target}/release/libaeri_core.so" <<'PY'
import json, pathlib, subprocess, sys, time, urllib.parse
directory, library = sys.argv[1:]
ua = "AeriAndroid/0.1 (https://github.com/Byan1306/aeri-android)"
def fetch(url, *extra):
    return subprocess.check_output(["curl", "-fsS", "--max-time", "20",
        "-A", ua, "--proto", "=https", *extra, url])
params = dict(action="query", format="json", formatversion=2, generator="search",
              gsrsearch="Beethoven filetype:audio", gsrnamespace=6, gsrlimit=12,
              prop="imageinfo", iiprop="url|mime|extmetadata",
              iiextmetadatafilter="LicenseShortName|Artist|Copyrighted")
tracks = {}
for page in range(2):
    url = "https://commons.wikimedia.org/w/api.php?" + urllib.parse.urlencode(params, quote_via=urllib.parse.quote)
    for attempt in range(2):
        data = fetch(url, "--max-filesize", "2097152")
        result = json.loads(subprocess.check_output(["java", "-Xcheck:jni",
            str(pathlib.Path(directory)/"NativeCore.java"), library], input=data))
        if not result.get("busy"):
            break
        if not attempt:
            time.sleep(3)
    if result.get("busy"):
        if not tracks:
            raise RuntimeError("Commons busy on the initial page")
        print("Commons busy, pagination inconclusive")
        break
    for item in result["tracks"]:
        parsed = urllib.parse.urlsplit(item["uri"])
        if parsed.scheme != "https" or parsed.netloc != "upload.wikimedia.org":
            raise ValueError("Unexpected media origin")
        tracks[item["id"]] = item["uri"]
    print("Page", page+1, "eligible recordings", len(result["tracks"]), flush=True)
    if not result["offset"]:
        break
    params.update(gsroffset=result["offset"], **{"continue":"gsroffset||"})
if not tracks:
    raise RuntimeError("No eligible results in this live sample")
sample = fetch(next(iter(tracks.values())), "--range", "0-131071", "--max-filesize", "131072")
probe = json.loads(subprocess.check_output(["ffprobe","-v","error","-show_entries",
    "stream=codec_type,codec_name,sample_rate","-of","json","pipe:0"], input=sample))
if not any(stream["codec_type"]=="audio" for stream in probe["streams"]):
    raise RuntimeError("No audio stream")
print("Unique eligible recordings",len(tracks),probe["streams"])
PY
