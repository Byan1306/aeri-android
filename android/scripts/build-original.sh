#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
: "${ANDROID_NDK_HOME:?Set Android NDK path}"
BIN="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$BIN/aarch64-linux-android26-clang"
export CC_aarch64_linux_android="$BIN/aarch64-linux-android26-clang"
export CXX_aarch64_linux_android="$BIN/aarch64-linux-android26-clang++"
export AR_aarch64_linux_android="$BIN/llvm-ar"
export CARGO_TARGET_AARCH64_LINUX_ANDROID_RUSTFLAGS="-C link-arg=-Wl,-z,max-page-size=16384"
export CARGO_TARGET_DIR="$PWD/android/core/target"
rustup target add aarch64-linux-android
cargo build --manifest-path android/core/Cargo.toml --target aarch64-linux-android --release
mkdir -p android/compat/src/main/jniLibs/arm64-v8a
cp android/core/target/aarch64-linux-android/release/libaeri_android.so android/compat/src/main/jniLibs/arm64-v8a/
