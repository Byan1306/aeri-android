#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
set -euo pipefail
cd "$(dirname "$0")/.."
: "${AERI_KEYSTORE:?Provide publisher-owned keystore path}"
: "${AERI_STORE_PASSWORD:?Set private store password}"
: "${AERI_KEY_ALIAS:?Set publisher alias}"
: "${AERI_KEY_PASSWORD:?Set private key password}"
: "${ANDROID_HOME:?Set Android SDK root}"
test -f "$AERI_KEYSTORE"
bash scripts/build-native.sh
gradle --no-daemon :app:testDebugUnitTest :app:lintRelease :app:assembleRelease :app:bundleRelease
"$ANDROID_HOME/build-tools/35.0.0/apksigner" verify --verbose app/build/outputs/apk/release/app-release.apk
printf 'Signed release candidate is local only. Do not publish until physical and service parity checks pass.\n'
