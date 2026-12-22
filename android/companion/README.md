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
