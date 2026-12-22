# Aeri Android compatibility layer

This branch is based on the original desktop source, not the previous mobile UI.
The `core` crate compiles the original model, translations, preset parser, Opus decoder,
EQ, stereo, reverb, limiter, tempo and spectrum modules directly using path attributes.
The original playlist exporter delegates to the shared file serializer. Android
provides the data directory and app-readable files; original fonts, icons and theme
assets are packaged by the compatibility library. The Tokio runtime is initialized once.

Build native ARM64: `bash android/scripts/build-original.sh` with Android NDK configured.
Build the Android library: `gradle -p android :compat:assembleDebug` with JDK 17 and SDK 35.
The Java JNI API is in `compat/src/main/java/dev/byan/aeri/compat/NativeCore.java`.

This is a compatibility library, not an installable app. It does not yet connect to
the desktop backend, full library/history service, desktop egui UI, or Android MediaSession, audio focus and route recovery. Rodio/CPAL now has a native
file playback adapter with the original mixer-side DSP, seek, pause, volume and EQ. Decoder input is a seekable, app-readable file; Android SAF
descriptor adaptation and network input remain pending. The source and DSP are
reused, not replaced. No builds or device tests were run during this implementation pass.
