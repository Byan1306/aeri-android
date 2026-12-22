#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
set -euo pipefail
cd "$(dirname "$0")/.."
: "${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME to the installed Android NDK r27 path}"
bin="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"
test -d "$bin"
cargo test --manifest-path core/Cargo.toml --locked
for row in "aarch64-linux-android arm64-v8a aarch64-linux-android26-clang" "armv7-linux-androideabi armeabi-v7a armv7a-linux-androideabi26-clang" "x86_64-linux-android x86_64 x86_64-linux-android26-clang" "i686-linux-android x86 i686-linux-android26-clang"; do
    read -r target abi clang <<< "$row"
    rustup target add "$target"
    var="CARGO_TARGET_$(echo "$target" | tr '[:lower:]-' '[:upper:]_')_LINKER"
    env "$var=$bin/$clang" cargo build --manifest-path core/Cargo.toml --locked --release --target "$target"
    library="core/target/$target/release/libaeri_core.so"
    "$bin/llvm-readelf" -lW "$library" | awk '
        $1 == "LOAD" { seen=1; if ($NF != "0x4000" && $NF != "0x10000") bad=1 }
        END { exit (!seen || bad) }
    '
    "$bin/llvm-nm" -D "$library" > "core/target/$target/exports.txt"
    for method in nativePage nativePreset nativePcm nativePreview nativeEngineLoad nativeEngineControl nativeEngineSeek; do
        grep -F "Java_dev_byan_aeri_NativeCore_$method" "core/target/$target/exports.txt"
    done
    mkdir -p "app/src/main/jniLibs/$abi"
    cp "$library" "app/src/main/jniLibs/$abi/"
done
