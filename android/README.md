# Android port — development branch only

This native Kotlin/Compose and Media3 companion is under development. It is not a release and is not yet feature-equivalent to the desktop app. It is derived from Aeri's project and distributed under the root GPL-3.0 license; keep original notices and the corresponding source. New mobile files are marked GPL-3.0-only.

Build with JDK 17, Android SDK 35 and Gradle 8.13:
```sh
gradle :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

The app is intentionally provider-agnostic for the first implementation: import audio that you are permitted to play or use an authorized HTTPS audio URL. Local documents use Android's Storage Access Framework. Aeri's private service adapters, desktop integrations and phone-to-PC pairing require separate work; do not expose the original unauthenticated localhost remote port to the network. No service credentials are shipped.

Not a production build. A release requires device and accessibility testing, media source authorization, security review, upstream license review, and end-to-end feature parity verification.

Experimental PC control is available via the separately started [TLS bridge](companion/README.md). It uses the original desktop's remote commands, pairs with a certificate fingerprint and a per-process random token, and does not stream audio or transfer the music library.
