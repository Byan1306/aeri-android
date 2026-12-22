# Encrypted cloud library — development deployment

This stores only encrypted portable metadata (not audio), independently of the user's PC. Each library group uses a random 256-bit key generated on the first device. Keep this key private and backed up; it is not a password and the service cannot recover it. Share Jam room codes with friends, never the private library key. The AES-GCM format and separate derived bearer credential are identical in Android and the PC bridge. Updates require the current ETag; conflicting writes fail without blind overwrite. Deleting the cloud copy does not delete the local libraries.

## Suggested beta deployment: Cloudflare Workers
The worker has a SQLite-backed Durable Object and the same protocol as the Python server. The publisher's beta instance at https://aeri-library-sync.oso36676.workers.dev is deployed and passed live ciphertext create/read/delete and two-client sync tests. In your own Cloudflare account, create a Workers project and deploy from this directory using Wrangler after login:
```sh
npx wrangler login
npx wrangler deploy
```
Do not paste account tokens into chat or a public repository. Set the resulting HTTPS URL as `AERI_CLOUD_URL` when building Android to preconfigure it for all users; development builds also allow an HTTPS URL in Settings. Configure edge rate limits, monitoring, quotas and a privacy/deletion policy before opening to public users. The current adapter is a bounded beta (1000 library groups, 700 KiB plaintext per group); free-tier limits and costs depend on hosting and use. A real deployed interoperability and security test is required.

## Alternative: self-hosted server

Run `python server.py --db /private/aeri-cloud.sqlite3` on a persistent host. It binds loopback only; configure a trusted HTTPS reverse proxy on that host with TLS, request/body/rate limits and persistent disk backup. The Python API and Worker share the same wire format. Do not expose plain HTTP.

## Tests and PC pairing

Run `python -m unittest -v` and `node --test worker.test.mjs`. Tests exercise authentication, size/quota, concurrent revision checks and deletion with local/fake storage. They do not verify a live deployed Worker.

Start the paired PC bridge with `--cloud-url https://YOUR-SERVER` and enter the same private key when prompted. It synchronizes the portable PC library every two minutes; it is not a direct edit to the original YouTube Music account. On Android, enter the same address and key in Settings → Cloud library. The Android client stores its pairing encrypted with Android Keystore (device-only); Disconnect cloud removes the saved pairing. Turn on optional foreground auto-sync or tap Sync now. You can sync when the PC is offline, provided the server is reachable.

The current clients persist an encrypted last-confirmed baseline and use a three-way merge: song and playlist deletions, unlikes, renames and reorderings propagate after the first successful pairing. Independent additions survive; concurrent deletion wins and conflicting edits prefer the local device. Local-only audio files stay on their device. Use updated clients on every device; older builds use union-only merge and may resurrect removals. A deleted cloud backup can be recreated by any still-paired device; disconnect all devices first. Play totals use maximum, not event-level deduplication. Actual account login, music streaming and Jam use separate mechanisms.

A manually triggered GitHub Actions deployment is also prepared: `Deploy encrypted cloud storage (manual)`. In your own GitHub repository, configure the environment `aeri-cloud` with scoped secrets `CLOUDFLARE_API_TOKEN` and `CLOUDFLARE_ACCOUNT_ID`; review Cloudflare limits and restrict the token to the necessary deployment permissions. Trigger the workflow only after authorizing hosting. Once deployed, configure the GitHub Actions repository variable `AERI_CLOUD_URL` with the service HTTPS URL and rebuild Android. The manual GitHub Actions workflow does not deploy on push; Cloudflare Workers Builds can be connected separately as follows.

## Cloudflare Git integration

In Workers & Pages, connect the `Byan1306/aeri-android` repository. Set the Worker name to `aeri-library-sync`, production branch to `android-port`, root directory to `android/cloud`, leave the build command blank, and use `npx wrangler deploy` as the deploy command. Disable preview builds for this beta. Use Cloudflare's scoped build token; do not publish token values. A push to the selected branch triggers the connected build. After a successful deploy, open the Worker HTTPS URL followed by `/health`; it should return `ok`. This checks reachability only, not authenticated sync. Confirm the live endpoint before packaging it as the default Android server.
