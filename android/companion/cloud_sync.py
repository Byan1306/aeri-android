# SPDX-License-Identifier: GPL-3.0-only
"""PC companion sync for the same encrypted cloud library used by Android."""
import base64
import hashlib
import hmac
import json
import re
import secrets
import urllib.error
import urllib.parse
import urllib.request
import uuid
from cryptography.hazmat.primitives.ciphers.aead import AESGCM

MAX = 700 * 1024
AAD = b"aeri-portable-library-v1"

def parse_key(value):
    value = value.strip()
    if not re.fullmatch(r"[A-Za-z0-9_-]{43}", value):
        raise ValueError("Invalid private sync key")
    key = base64.urlsafe_b64decode(value + "=")
    if len(key) != 32:
        raise ValueError("Invalid private sync key")
    return key

def derive(key,label):
    return hmac.new(key,label.encode(),hashlib.sha256).hexdigest()

def encrypt(key, plain):
    if len(plain)>MAX:
        raise ValueError("Portable library exceeds cloud quota")
    nonce=secrets.token_bytes(12)
    return b"AER1"+nonce+AESGCM(key).encrypt(nonce,plain,AAD)

def decrypt(key, blob):
    if not 32 <= len(blob) <= MAX+32 or blob[:4]!=b"AER1":
        raise ValueError("Invalid encrypted library")
    return AESGCM(key).decrypt(blob[4:16],blob[16:],AAD)

def validate(lib):
    if not isinstance(lib,dict) or lib.get("version")!=1:
        raise ValueError("Unsupported library")
    if not isinstance(lib.get("songs"),list) or len(lib["songs"])>5000 or not isinstance(lib.get("playlists"),list) or len(lib["playlists"])>1000:
        raise ValueError("Invalid library size")
    ids=set()
    for s in lib["songs"]:
        if not isinstance(s,dict) or not isinstance(s.get("id"),str) or not s["id"] or s["id"] in ids or not isinstance(s.get("uri"),str):
            raise ValueError("Invalid song")
        u=urllib.parse.urlsplit(s["uri"])
        if u.scheme!="https" or not u.hostname or u.username or u.password or s.get("offlineUri"):
            raise ValueError("Nonportable audio")
        ids.add(s["id"])
    seen=set()
    for p in lib["playlists"]:
        if not isinstance(p,dict) or not isinstance(p.get("id"),str) or p["id"] in seen or not isinstance(p.get("tracks"),list):
            raise ValueError("Invalid playlist")
        seen.add(p["id"])
    return lib

def merge(local,remote):
    validate(local);validate(remote)
    songs={x["uri"]:dict(x) for x in local["songs"]}
    ids={x["id"] for x in songs.values()}
    remap={}
    for r in remote["songs"]:
        l=songs.get(r["uri"])
        if l is None:
            l=dict(r)
            if l["id"] in ids:l["id"]=str(uuid.uuid4())
            ids.add(l["id"])
        else:
            l=dict(l)
            l["favorite"]=bool(l.get("favorite") or r.get("favorite"))
            l["plays"]=max(int(l.get("plays",0)),int(r.get("plays",0)))
            l["recent"]=max(int(l.get("recent",0)),int(r.get("recent",0)))
            l["lyrics"]=l.get("lyrics") or r.get("lyrics","")
        l["offlineUri"]=""
        songs[r["uri"]]=l; remap[r["id"]]=l["id"]
    playlists={p["id"]:dict(p) for p in local["playlists"]}
    for r in remote["playlists"]:
        tracks=[remap[t] for t in r["tracks"] if isinstance(t,str) and t in remap]
        p=playlists.get(r["id"])
        playlists[r["id"]]=dict(p or r,tracks=list(dict.fromkeys((p["tracks"] if p else [])+tracks)))
    return {"version":1,"songs":list(songs.values()),"playlists":list(playlists.values())}

def canonical(lib):
    return {"version":1,"songs":sorted(lib["songs"],key=lambda x:x["id"]),
            "playlists":sorted([dict(p,tracks=sorted(set(p["tracks"]))) for p in lib["playlists"]],key=lambda x:x["id"])}

class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self,*_args,**_kwargs):
        return None

class Client:
    def __init__(self,server,key_text):
        u=urllib.parse.urlsplit(server.strip().rstrip("/"))
        if u.scheme!="https" or not u.hostname or u.username or u.password or u.path or u.query or u.fragment:
            raise ValueError("Use the HTTPS sync server address")
        self.key=parse_key(key_text)
        self.url=server.strip().rstrip("/")+"/v1/library/"+derive(self.key,"aeri-cloud-id-v1")
        self.token=derive(self.key,"aeri-cloud-auth-v1")
        self.opener=urllib.request.build_opener(NoRedirect())

    def request(self, method, data=None, revision=None):
        headers={"Authorization":"Bearer "+self.token}
        if data is not None:
            headers["Content-Type"]="application/octet-stream"
            headers["If-Match" if revision is not None else "If-None-Match"]=revision or "*"
        req=urllib.request.Request(self.url,data=data,headers=headers,method=method)
        try:
            with self.opener.open(req,timeout=15) as response:
                return response.status,response.headers.get("ETag"),response.read(MAX+33)
        except urllib.error.HTTPError as e:
            return e.code,None,b""

    def sync(self,store):
        status,revision,blob=self.request("GET")
        if status==404:remote={"version":1,"songs":[],"playlists":[]};revision=None
        elif status==200 and revision and re.fullmatch(r'"[0-9a-f]{32}"',revision):
            remote=validate(json.loads(decrypt(self.key,blob)))
        else:raise RuntimeError("Cloud read rejected")
        local=store.get()
        merged=merge(local["library"],remote)
        if status==404 or canonical(merged)!=canonical(remote):
            status,_,_=self.request("PUT",encrypt(self.key,json.dumps(merged,ensure_ascii=False,separators=(",",":")).encode()),revision)
            if status not in (200,201):
                raise RuntimeError("Cloud write rejected; retry later")
        if merged!=local["library"] and store.put({"revision":local["revision"],"library":merged}) is None:
            raise RuntimeError("PC library changed during sync; retry later")
