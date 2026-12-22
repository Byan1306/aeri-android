#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
"""Opt-in TLS bridge for the upstream desktop localhost remote protocol.
Never exposes the original unprotected WebSocket directly.
Requires websocket-client, a local TLS certificate and private key.
"""
import argparse
import hashlib
import hmac
import http.server
import json
import secrets
import ssl
import threading
import time
import websocket

MAX_BODY = 4096
ALLOWED = frozenset(("toggle", "next", "prev", "seek", "set_volume", "shuffle", "repeat", "like"))

def validate_command(obj):
    if not isinstance(obj, dict) or obj.get("cmd") not in ALLOWED:
        raise ValueError("unsupported command")
    cmd = obj["cmd"]
    if cmd in ("seek", "set_volume"):
        value = obj.get("value")
        limit = 86400 if cmd == "seek" else 1
        if isinstance(value, bool) or not isinstance(value, (float, int)) or not 0 <= value <= limit:
            raise ValueError("invalid value")
        return {"cmd": cmd, "value": value}
    return {"cmd": cmd}

class Desktop:
    def __init__(self):
        self.lock = threading.Lock()
        self.socket = None
        self.snapshot = None
        self.updated = 0
        self.running = True

    def loop(self):
        while self.running:
            sock = None
            try:
                sock = websocket.create_connection("ws://127.0.0.1:26540", suppress_origin=True, timeout=5)
                sock.settimeout(1)
                with self.lock:
                    self.socket = sock
                while self.running:
                    try:
                        frame = sock.recv()
                    except websocket.WebSocketTimeoutException:
                        continue
                    if not frame:
                        break
                    if not isinstance(frame, str) or len(frame) > 256 * 1024:
                        continue
                    obj = json.loads(frame)
                    if not isinstance(obj, dict):
                        continue
                    with self.lock:
                        self.snapshot = obj
                        self.updated = time.monotonic()
            except (OSError, ValueError, websocket.WebSocketException):
                pass
            finally:
                with self.lock:
                    self.socket = self.snapshot = None
                if sock:
                    sock.close()
            if self.running:
                time.sleep(1)

    def state(self):
        with self.lock:
            if self.socket is None or self.snapshot is None:
                return None
            return self.snapshot.copy()

    def send(self, command):
        with self.lock:
            if self.socket is None:
                return False
            try:
                self.socket.send(json.dumps(command, separators=(",", ":")))
                return True
            except (OSError, websocket.WebSocketException):
                return False

def handler_factory(desktop, token):
    class Handler(http.server.BaseHTTPRequestHandler):
        def setup(self):
            super().setup()
            self.connection.settimeout(6)

        def log_message(self, *_):
            pass

        def respond(self, status, data):
            body = json.dumps(data, separators=(",", ":")).encode()
            self.send_response(status)
            self.send_header("Content-Type", "application/json")
            self.send_header("Cache-Control", "no-store")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)

        def authorized(self):
            raw = self.headers.get("Authorization", "")
            if not hmac.compare_digest(raw.encode(), ("Bearer " + token).encode()):
                self.respond(401, {"error": "unauthorized"})
                return False
            return True

        def do_GET(self):
            if not self.authorized():
                return
            if self.path != "/state":
                return self.respond(404, {"error": "not found"})
            state = desktop.state()
            self.respond(200 if state is not None else 503, state if state is not None else {"error": "desktop disconnected"})

        def do_POST(self):
            if not self.authorized():
                return
            if self.path != "/command":
                return self.respond(404, {"error": "not found"})
            try:
                length = int(self.headers.get("Content-Length", "0"))
                if not 0 < length <= MAX_BODY:
                    raise ValueError()
                command = validate_command(json.loads(self.rfile.read(length)))
            except (TypeError, ValueError, UnicodeError):
                return self.respond(400, {"error": "invalid command"})
            ok = desktop.send(command)
            self.respond(200 if ok else 503, {"accepted": ok})
    return Handler

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--bind", required=True, help="LAN IP address of this PC")
    parser.add_argument("--port", type=int, default=28443)
    parser.add_argument("--cert", required=True, help="PEM certificate")
    parser.add_argument("--key", required=True, help="PEM private key")
    args = parser.parse_args()
    if args.bind in ("0.0.0.0", "::"):
        parser.error("bind to a specific LAN address")
    token = secrets.token_urlsafe(32)
    desktop = Desktop()
    worker = threading.Thread(target=desktop.loop, daemon=True)
    server = http.server.ThreadingHTTPServer((args.bind, args.port), handler_factory(desktop, token))
    server.daemon_threads = True
    tls = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    tls.minimum_version = ssl.TLSVersion.TLSv1_2
    tls.load_cert_chain(args.cert, args.key)
    server.socket = tls.wrap_socket(server.socket, server_side=True)
    with open(args.cert, encoding="ascii") as f:
        fingerprint = hashlib.sha256(ssl.PEM_cert_to_DER_cert(f.read())).hexdigest()
    worker.start()
    print(f"Address: https://{args.bind}:{args.port}\nFingerprint: {fingerprint}\nPairing token: {token}\nKeep this terminal private.", flush=True)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        desktop.running = False
        server.server_close()

if __name__ == "__main__":
    main()
