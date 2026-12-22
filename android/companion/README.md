# Development desktop control bridge

This is a separate opt-in LAN bridge for the upstream Aeri remote-control WebSocket, not audio sharing or a cloud library sync. Aeri desktop must have its remote-control setting enabled (the original socket stays on loopback). Do not expose that original port or port-forward this bridge.

Install Python 3 and OpenSSL from trusted sources. In a private local directory create a certificate and key:
```sh
openssl req -x509 -newkey rsa:3072 -sha256 -days 365 -nodes -subj "/CN=Aeri local bridge" -keyout bridge-key.pem -out bridge-cert.pem
python -m pip install -r requirements.txt
python desktop_bridge.py --bind YOUR_PC_LAN_IP --cert bridge-cert.pem --key bridge-key.pem
```
Keep the private key and terminal private. Pair the Android client with the HTTPS address, certificate SHA-256 fingerprint, and one-time-per-process secret printed locally. Certificate pinning rejects another certificate; tokens are not logged or stored by the mobile client. The bridge limits commands and authenticates requests before use. Stop the bridge when not needed; the token rotates on restart.

This is a development integration, still requiring a real phone-to-PC test and security review. Local playback on the phone is independent. No audio leaves the PC.

## Local and remote on the same paired connection

For access outside your home network, use a private VPN between your PC and Android phone (for example, Tailscale, or your own WireGuard network). This is not a publicly exposed relay. Both devices must be connected to that private network. Install and sign in using your own account:
- Windows: https://tailscale.com/docs/install/windows
- Android: https://tailscale.com/docs/install/android

Use the private IPv4 addresses assigned to the PC. Start the bridge on both the local interface and the VPN interface:
```sh
python desktop_bridge.py --bind YOUR_PC_LAN_IP --also-bind YOUR_PC_VPN_IP --cert bridge-cert.pem --key bridge-key.pem
```
For VPN-only access, put the VPN IP in `--bind` and omit `--also-bind`. Restrict the PC firewall and VPN access controls to your own paired devices and TCP 28443; never forward this port on your router. Only explicit RFC1918 or 100.64.0.0/10 addresses are accepted; no public or wildcard binds. The Python service shares one TLS fingerprint, bearer token, upstream PC socket, and portable library between both listeners.

In Android Settings → Desktop connection, enter the printed LAN and/or VPN HTTPS address, certificate fingerprint and token. No repeated pairing is needed when switching networks during this session. Reads can fall back on the other address, and the local route is periodically preferred again; commands and writes are not automatically replayed after uncertain failures. Opt into automatic library merging once per minute while the app is open. The token is cleared on disconnect and changes whenever the bridge restarts.

The PC and bridge must be running and reachable for both modes; this does not supply a cloud account or store music in a third-party server when the PC is offline. Portable metadata merge preserves additions, does not synchronize deletions/unlikes, and only understands authorized HTTPS sources. Physical-device VPN and handoff tests are still required.

## Optional original Aeri catalog (matching development PC build)

This extension uses Aeri's existing Rust `ytm::search_songs` metadata parser on the PC rather than inventing a separate catalog in Android. It does **not** export the Google account, cookies, stream URLs, audio, or video. Queue requests go through Aeri's existing opt-in localhost remote commands. The phone opens the selected track using the official YouTube Music URL, or sends a queue request to the PC; it does not extract the audio or run the original PC stream resolver inside Android.

The original Aeri search protocol is unofficial and separate from the GPL code license. Only enable it if you have authorization to use that service integration; its availability can change. No endpoint is exposed publicly, and the default remains disabled.

1. Build the matching fork desktop executable (see the `Desktop catalog compatibility` GitHub Actions workflow). With Aeri closed, start that binary privately in PowerShell:
   ```powershell
   $env:AERI_ANDROID_CATALOG = "1"
   .\ytm-rs.exe
   ```
2. Turn on Aeri's existing remote-control setting. Start the Android bridge with its normal private LAN/VPN addresses and append `--catalog`. Both desktop and bridge catalog flags are required.
3. Pair in Android, then Search → Search Aeri PC catalog. Select Open on phone or Add to PC queue. The PC must remain awake and the catalog must be reachable. An older unmodified desktop build can still be controlled, but will not answer catalog searches.

This is a metadata/remote-control integration, not a full native port of the desktop audio engine. No production release is published by this branch.
