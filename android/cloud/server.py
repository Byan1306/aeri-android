#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
"""Encrypted portable-library storage. Run behind a trusted HTTPS reverse proxy.
This service never receives the client's AES key or plaintext music metadata."""
import argparse
import hashlib
import hmac
import http.server
import os
import re
import secrets
import sqlite3
import threading
import time

MAX_BODY = 700 * 1024 + 32
GROUP = re.compile(r"/v1/library/([a-f0-9]{64})\Z")
TOKEN = re.compile(r"Bearer ([a-f0-9]{64})\Z")

def token_digest(token):
    return hashlib.sha256(token.encode("ascii")).digest()

class Store:
    def __init__(self, path, max_groups=1000):
        self.path = path
        self.max_groups = max_groups
        with self.db() as conn:
            conn.execute("CREATE TABLE IF NOT EXISTS library (id TEXT PRIMARY KEY, auth BLOB NOT NULL, revision TEXT NOT NULL, data BLOB NOT NULL)")

    def db(self):
        return sqlite3.connect(self.path, timeout=5)

    def get(self, group, token):
        with self.db() as conn:
            row = conn.execute("SELECT auth,revision,data FROM library WHERE id=?", (group,)).fetchone()
        if row is None:
            return 404, None, b""
        if not hmac.compare_digest(row[0], token_digest(token)):
            return 401, None, b""
        return 200, row[1], row[2]

    def put(self, group, token, match, create, data):
        if not 32 <= len(data) <= MAX_BODY or data[:4] != b"AER1":
            return 400, None
        with self.db() as conn:
            conn.execute("BEGIN IMMEDIATE")
            row = conn.execute("SELECT auth, revision FROM library WHERE id=?", (group,)).fetchone()
            if row is None:
                if create != "*" or match is not None:
                    return 412, None
                if conn.execute("SELECT count(*) FROM library").fetchone()[0] >= self.max_groups:
                    return 507, None
                revision = secrets.token_hex(16)
                conn.execute("INSERT INTO library VALUES(?,?,?,?)", (group, token_digest(token), revision, data))
                return 201, revision
            if not hmac.compare_digest(row[0], token_digest(token)):
                return 401, None
            if create is not None or match != '"' + row[1] + '"':
                return 412, None
            revision = secrets.token_hex(16)
            conn.execute("UPDATE library SET revision=?,data=? WHERE id=?", (revision,data,group))
            return 200, revision

    def delete(self, group, token, match):
        with self.db() as conn:
            conn.execute("BEGIN IMMEDIATE")
            row = conn.execute("SELECT auth, revision FROM library WHERE id=?", (group,)).fetchone()
            if row is None:
                return 404
            if not hmac.compare_digest(row[0], token_digest(token)):
                return 401
            if match != '"' + row[1] + '"':
                return 412
            conn.execute("DELETE FROM library WHERE id=?", (group,))
            return 204

class Limit:
    """Bounded global and per-group request quotas; edge IP limits are also required in production."""
    def __init__(self):
        self.lock = threading.Lock()
        self.minute = -1
        self.total = 0
        self.groups = {}
    def allow(self, group):
        with self.lock:
            minute = int(time.monotonic() // 60)
            if minute != self.minute:
                self.minute, self.total, self.groups = minute, 0, {}
            if self.total >= 600 or self.groups.get(group, 0) >= 30:
                return False
            self.total += 1
            self.groups[group] = self.groups.get(group, 0) + 1
            return True

def handler(store):
    limits = Limit()
    class Api(http.server.BaseHTTPRequestHandler):
        def setup(self):
            super().setup()
            self.connection.settimeout(10)
        def log_message(self, *_):
            # Do not log room identifiers or secrets.
            pass
        def answer(self, status, revision=None, data=b""):
            self.send_response(status)
            self.send_header("Cache-Control", "no-store")
            self.send_header("Content-Type", "application/octet-stream")
            if revision is not None:
                self.send_header("ETag", '"' + revision + '"')
            self.send_header("Content-Length", str(len(data)))
            self.end_headers()
            if data:
                self.wfile.write(data)
        def identity(self):
            match = GROUP.fullmatch(self.path)
            token = TOKEN.fullmatch(self.headers.get("Authorization", ""))
            if not match:
                self.answer(404)
            elif not token:
                self.answer(401)
            elif not limits.allow(match[1]):
                self.answer(429)
            else:
                return match[1], token[1]
            return None
        def do_GET(self):
            identity = self.identity()
            if identity:
                self.answer(*store.get(*identity))
        def do_PUT(self):
            identity = self.identity()
            if not identity:
                return
            try:
                length = int(self.headers.get("Content-Length", ""))
                if not 32 <= length <= MAX_BODY or self.headers.get_content_type() != "application/octet-stream":
                    raise ValueError()
                data = self.rfile.read(length)
                if len(data) != length:
                    raise ValueError()
            except (ValueError, OSError):
                return self.answer(400)
            self.answer(*store.put(*identity,self.headers.get("If-Match"),self.headers.get("If-None-Match"),data))
        def do_DELETE(self):
            identity = self.identity()
            if identity:
                self.answer(store.delete(*identity,self.headers.get("If-Match")))
    return Api

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--db", default="aeri-cloud.sqlite3")
    parser.add_argument("--port", type=int, default=8080)
    parser.add_argument("--max-groups", type=int, default=1000)
    args = parser.parse_args()
    if not 1 <= args.max_groups <= 100000:
        parser.error("invalid group quota")
    # Bind loopback only. Place a trusted HTTPS proxy on the same host.
    os.umask(0o077)
    server = http.server.ThreadingHTTPServer(("127.0.0.1", args.port), handler(Store(args.db,args.max_groups)))
    server.daemon_threads = True
    print("Cloud storage listening on loopback, configure HTTPS reverse proxy",flush=True)
    server.serve_forever()

if __name__ == "__main__":
    main()
