#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
"""Opt-in TLS bridge for the upstream desktop localhost remote protocol.
Never exposes the original unprotected WebSocket directly.
Requires websocket-client, a local TLS certificate and private key.
"""
import argparse
import hashlib
import ipaddress
import hmac
import http.server
import json
import secrets
import ssl
import threading
import time
import os
import re
import tempfile
from pathlib import Path
import websocket

MAX_BODY = 4096
ALLOWED = frozenset(("toggle", "next", "prev", "seek", "set_volume", "shuffle", "repeat", "like", "enqueue", "jump", "remove", "move"))

def validate_command(obj):
    if not isinstance(obj, dict) or obj.get("cmd") not in ALLOWED:
        raise ValueError("unsupported command")
    cmd = obj["cmd"]
    if cmd == "enqueue":
        value = obj.get("value")
        if not isinstance(value, str) or re.fullmatch(r"[A-Za-z0-9_-]{11}", value) is None:
            raise ValueError("invalid video ID")
        next_up = obj.get("next", False)
        if type(next_up) is not bool:
            raise ValueError("invalid queue mode")
        return {"cmd": cmd, "value": value, "next": next_up}
    if cmd in ("jump", "remove", "move"):
        index, video = obj.get("value"), obj.get("id")
        if type(index) is not int or not 0 <= index <= 100000 or not isinstance(video, str) or re.fullmatch(r"[A-Za-z0-9_-]{11}", video) is None:
            raise ValueError("invalid queue item")
        out = {"cmd": cmd, "value": index, "id": video}
        if cmd == "move":
            target = obj.get("to")
            if type(target) is not int or not 0 <= target <= 100000:
                raise ValueError("invalid queue target")
            out["to"] = target
        return out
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
        self.catalog_lock = threading.Lock()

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

    def search(self, query):
        """Metadata-only query to the opt-in fork desktop endpoint; never sends credentials."""
        if not self.catalog_lock.acquire(blocking=False):
            raise RuntimeError("catalog busy")
        sock = None
        try:
            sock = websocket.create_connection("ws://127.0.0.1:26540", suppress_origin=True, timeout=3)
            sock.send(json.dumps({"cmd": "catalog_search", "query": query}))
            deadline = time.monotonic() + 15
            while time.monotonic() < deadline:
                sock.settimeout(max(0.1, deadline - time.monotonic()))
                frame = sock.recv()
                if not isinstance(frame, str) or len(frame) > 256 * 1024:
                    continue
                obj = json.loads(frame)
                if not isinstance(obj, dict) or obj.get("type") != "catalog_search":
                    continue
                if "error" in obj:
                    raise RuntimeError(str(obj["error"])[:120])
                return sanitize_catalog(obj.get("tracks"))
            raise RuntimeError("desktop catalog unavailable")
        except (OSError, ValueError, websocket.WebSocketException):
            raise RuntimeError("desktop catalog unavailable; check your matching PC build") from None
        finally:
            if sock:
                try:
                    sock.close(timeout=1)
                except (OSError, websocket.WebSocketException):
                    pass
            self.catalog_lock.release()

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

MAX_LIBRARY = 2 * 1024 * 1024

class LibraryStore:
    """A paired-device portable library, separate from upstream account data."""
    def __init__(self, path):
        self.path = Path(path)
        self.lock = threading.Lock()

    def _read(self):
        if not self.path.exists():
            return {"revision": 0, "library": {"version": 1, "songs": [], "playlists": []}}
        with self.path.open("rb") as f:
            raw = f.read(MAX_LIBRARY + 1)
        if len(raw) > MAX_LIBRARY:
            raise ValueError("library too large")
        return json.loads(raw)

    def get(self):
        with self.lock:
            return self._read()

    def put(self, obj):
        if not isinstance(obj, dict) or type(obj.get("revision")) is not int:
            raise ValueError("invalid revision")
        lib = obj.get("library")
        if not isinstance(lib, dict) or lib.get("version") != 1:
            raise ValueError("invalid library")
        if not isinstance(lib.get("songs"), list) or not isinstance(lib.get("playlists"), list):
            raise ValueError("invalid arrays")
        if len(lib["songs"]) > 5000 or len(lib["playlists"]) > 1000:
            raise ValueError("too many items")
        from urllib.parse import urlsplit
        for song in lib["songs"]:
            if not isinstance(song, dict) or not isinstance(song.get("uri"), str) or song.get("offlineUri"):
                raise ValueError("invalid track")
            url = urlsplit(song["uri"])
            if url.scheme != "https" or not url.hostname or url.username or url.password:
                raise ValueError("nonportable URL")
        with self.lock:
            current = self._read()
            if obj["revision"] != current["revision"]:
                return None
            data = {"revision": current["revision"] + 1, "library": lib}
            encoded = json.dumps(data, ensure_ascii=False, allow_nan=False).encode()
            if len(encoded) > MAX_LIBRARY:
                raise ValueError("library too large")
            self.path.parent.mkdir(parents=True, exist_ok=True)
            fd, temp = tempfile.mkstemp(dir=self.path.parent)
            try:
                with os.fdopen(fd, "wb") as f:
                    f.write(encoded)
                    f.flush()
                    os.fsync(f.fileno())
                os.replace(temp, self.path)
            finally:
                if os.path.exists(temp):
                    os.unlink(temp)
            return data

def sanitize_catalog(tracks):
    if not isinstance(tracks, list) or len(tracks) > 30:
        raise ValueError("invalid catalog response")
    results = []
    for item in tracks:
        if not isinstance(item, dict):
            continue
        video = item.get("id")
        if not isinstance(video, str) or not re.fullmatch(r"[A-Za-z0-9_-]{11}", video):
            continue
        title, artist = item.get("title"), item.get("artist")
        if not isinstance(title, str) or not title.strip() or not isinstance(artist, str):
            continue
        duration = item.get("duration")
        results.append({"id":video,"title":title[:256],"artist":artist[:256],
                        "duration":duration if type(duration) is int and 0 <= duration <= 86400 else None})
    return results

def handler_factory(desktop, token, library=None, catalog_enabled=False):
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
            if self.path == "/library" and library is not None:
                try:
                    return self.respond(200, library.get())
                except (OSError, ValueError):
                    return self.respond(500, {"error": "library unavailable"})
            if self.path != "/state":
                return self.respond(404, {"error": "not found"})
            state = desktop.state()
            self.respond(200 if state is not None else 503, state if state is not None else {"error": "desktop disconnected"})

        def do_POST(self):
            if not self.authorized():
                return
            if self.path == "/catalog":
                if not catalog_enabled:
                    return self.respond(403, {"error": "desktop catalog disabled"})
                try:
                    length = int(self.headers.get("Content-Length", "0"))
                    if not 0 < length <= MAX_BODY:
                        raise ValueError()
                    obj = json.loads(self.rfile.read(length))
                    query = obj.get("query") if isinstance(obj, dict) else None
                    if not isinstance(query, str) or not 1 <= len(query.strip()) <= 200 or any(ord(ch) < 32 or ord(ch) == 127 for ch in query):
                        raise ValueError()
                except (TypeError, ValueError, UnicodeError):
                    return self.respond(400, {"error": "invalid query"})
                try:
                    rows = desktop.search(query.strip())
                    return self.respond(200, {"tracks": sanitize_catalog(rows)})
                except (RuntimeError, ValueError):
                    return self.respond(503, {"error": "desktop catalog unavailable or not enabled"})
            if self.path == "/library" and library is not None:
                try:
                    length = int(self.headers.get("Content-Length", "0"))
                    if not 0 < length <= MAX_LIBRARY:
                        raise ValueError()
                    result = library.put(json.loads(self.rfile.read(length)))
                    return self.respond(200 if result else 409, result or {"error": "revision conflict"})
                except (TypeError, ValueError, UnicodeError):
                    return self.respond(400, {"error": "invalid library"})
                except OSError:
                    return self.respond(500, {"error": "library unavailable"})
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

PRIVATE_NETWORKS = tuple(ipaddress.IPv4Network(x) for x in (
    "10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16", "100.64.0.0/10"
))

def private_bind(value):
    try:
        address = ipaddress.IPv4Address(value)
    except ipaddress.AddressValueError:
        raise ValueError("Use an explicit private IPv4 address") from None
    if not any(address in net for net in PRIVATE_NETWORKS):
        raise ValueError("Public, wildcard and loopback binds are not permitted")
    return str(address)

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--bind", required=True, help="Private LAN or VPN IPv4 address of this PC")
    parser.add_argument("--also-bind", action="append", default=[], help="Additional private VPN or LAN IPv4 interface")
    parser.add_argument("--port", type=int, default=28443)
    parser.add_argument("--cert", required=True, help="PEM certificate")
    parser.add_argument("--key", required=True, help="PEM private key")
    parser.add_argument("--cloud-url", help="Optional HTTPS cloud library server; prompts for the private key")
    parser.add_argument("--catalog", action="store_true", help="Enable authorized metadata-only catalog queries to matching PC build")
    parser.add_argument("--library", default=str(Path.home() / ".aeri-android" / "library.json"), help="Private portable-library storage file")
    args = parser.parse_args()
    try:
        addresses = list(dict.fromkeys(private_bind(x) for x in [args.bind] + args.also_bind))
        if len(addresses) > 2 or not 1 <= args.port <= 65535:
            raise ValueError("Use at most two private addresses and a valid port")
    except ValueError as e:
        parser.error(str(e))
    token = secrets.token_urlsafe(32)
    desktop = Desktop()
    library = LibraryStore(args.library)
    if args.cloud_url:
        import getpass
        from cloud_sync import Client
        cloud = Client(args.cloud_url, getpass.getpass("Private cloud sync key: "))
        def cloud_loop():
            while desktop.running:
                try:
                    cloud.sync(library)
                    print("Cloud library synced",flush=True)
                except Exception:
                    # Never log credentials, group identifiers, URLs, or plaintext.
                    print("Cloud sync failed; will retry",flush=True)
                for _ in range(120):
                    if not desktop.running:
                        return
                    time.sleep(1)
        threading.Thread(target=cloud_loop,daemon=True).start()
    worker = threading.Thread(target=desktop.loop, daemon=True)
    servers = []
    workers = []
    tls = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    tls.minimum_version = ssl.TLSVersion.TLSv1_2
    tls.load_cert_chain(args.cert, args.key)
    with open(args.cert, encoding="ascii") as f:
        fingerprint = hashlib.sha256(ssl.PEM_cert_to_DER_cert(f.read())).hexdigest()
    try:
        for address in addresses:
            server = http.server.ThreadingHTTPServer((address, args.port), handler_factory(desktop, token, library, args.catalog))
            servers.append(server)
            server.daemon_threads = True
            server.socket = tls.wrap_socket(server.socket, server_side=True)
        worker.start()
        for server in servers:
            thread = threading.Thread(target=server.serve_forever, daemon=True)
            thread.start()
            workers.append(thread)
        for address in addresses:
            print(f"Address: https://{address}:{args.port}", flush=True)
        print(f"Fingerprint: {fingerprint}\nPairing token: {token}\nKeep this terminal private.", flush=True)
        while True:
            time.sleep(1)
    except KeyboardInterrupt:
        pass
    finally:
        desktop.running = False
        for server in servers[:len(workers)]:
            server.shutdown()
        for server in servers:
            server.server_close()

if __name__ == "__main__":
    main()
