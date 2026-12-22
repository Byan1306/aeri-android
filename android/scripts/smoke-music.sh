#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Offline host JNI contract test using a trimmed response from Aeri PC.
# Never requests a live catalog or claims playback or provider authorization.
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
        if (nativePage(0,new byte[2097153])!=null || nativePage(0,new byte[]{-1})!=null)
            throw new AssertionError("Invalid input accepted");
        if (nativePage(1,new byte[]{123,125})!=null || nativePage(2,new byte[]{123,125})!=null)
            throw new AssertionError("Retired alternate catalogs accepted");
        var output=nativePage(0,System.in.readNBytes(2097153));
        if (output==null) throw new AssertionError("Original response rejected");
        System.out.write(output);
        System.out.flush();
    }
}
JAVA
python3 - "$work" "${CARGO_TARGET_DIR:-core/target}/release/libaeri_core.so" <<'PY'
import json, pathlib, subprocess, sys
directory, library = sys.argv[1:]
def native(request):
    return json.loads(subprocess.check_output(
        ["java", "-Xcheck:jni", str(pathlib.Path(directory)/"NativeCore.java"), library],
        input=json.dumps(request, ensure_ascii=False).encode()))
plan = native(dict(op="plan", category="songs", query="Música 🎵"))
assert plan["query"] == "Música 🎵" and plan["params"]
fixture = pathlib.Path("app/src/androidTest/assets/ytm/search-row.json")
page = native(dict(op="parse", category="songs", response=json.loads(fixture.read_text())))
track, = page["tracks"]
assert track["id"] == "_l3v7ZyJZUI"
assert track["title"] == "Blinding Lights"
assert [a["name"] for a in track["artists"]] == ["Emily Dawn", "Vive", "Sandy Beach"]
assert track["artists"][0]["id"] == "UCpTBon3nXs5Y4OuFVr2q6Ug"
assert track["album"] == {"id": "MPREb_91LK9pVGLhy", "name": "Blinding Lights"}
assert track["thumbs"][0]["url"] == "https://yt3.googleusercontent.com/JzRduI"
assert track["duration"] == 172 and track["plays"] == 2800 and page["continuation"] == "P3"
assert "uri" not in track and "audioUrl" not in track
print("PASS: original Aeri Rust filter, UTF-8 JNI, typed catalog metadata, continuation and retired formats (offline fixture)")
PY
