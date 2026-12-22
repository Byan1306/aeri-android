# Publisher release signing (not public release approval)

The publisher must control the long-lived Android signing key. Never put a keystore, its base64 text, or passwords into a commit or chat. Keep an offline backup. Losing the signing key may prevent updates for existing installations.

On a machine with Java 17, generate a dedicated key once (run locally and use strong passwords at the interactive prompts):

```powershell
keytool -genkeypair -v -keystore aeri-release.jks -alias aeri -keyalg RSA -keysize 3072 -validity 10000
```

The Linux build script accepts the keystore path and passwords via private environment variables; see `build-release.sh`. For GitHub Actions, create a restricted environment named `aeri-release-signing` and configure `AERI_KEYSTORE_BASE64`, `AERI_STORE_PASSWORD`, `AERI_KEY_ALIAS`, and `AERI_KEY_PASSWORD` as **environment secrets**, not repository files. Restrict deploy branches and review the workflow before authorizing it. GitHub manual workflows must exist in the default branch before they can be dispatched; do not merge or change the default branch without reviewing the source. The manual workflow builds and validates a signed candidate only; it does not publish a GitHub Release. Artifacts in a public repository may be accessible to other GitHub users.

The physical device procedure: install the development APK on a test phone, ensure playback continues with the screen off, exercise headphones/Bluetooth, storage permission, queue, paired desktop, cloud sync across two devices, screen rotation, foreground/background transitions and Jam. For a signed candidate, run the same checks again. Do not install an APK signed by a different key over an existing install without backing up app data. Run `device-test.sh` with the physical device serial from adb. Emulated tests do not replace these checks. The source branch remains a beta until release parity is explicitly validated.
