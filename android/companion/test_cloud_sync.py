# SPDX-License-Identifier: GPL-3.0-only
import unittest
from cloud_sync import encrypt,decrypt,derive,merge
from cryptography.exceptions import InvalidTag

class CloudCodec(unittest.TestCase):
    def test_crypto(self):
        key=bytes(range(32))
        a=encrypt(key,b"portable metadata")
        b=encrypt(key,b"portable metadata")
        self.assertNotEqual(a,b)
        self.assertEqual(decrypt(key,a),b"portable metadata")
        self.assertNotEqual(derive(key,"aeri-cloud-id-v1"),derive(key,"aeri-cloud-auth-v1"))
        with self.assertRaises(InvalidTag):
            decrypt(bytes(32),a)
        with self.assertRaises(InvalidTag):
            decrypt(key,a[:-1]+bytes([a[-1]^1]))
    def test_merge(self):
        a={"version":1,"songs":[{"id":"one","uri":"https://example.org/a.mp3","favorite":True,"plays":2}],"playlists":[]}
        b={"version":1,"songs":[{"id":"two","uri":"https://example.org/a.mp3","plays":3}],"playlists":[{"id":"p","name":"List","tracks":["two"]}]}
        c=merge(a,b)
        self.assertEqual(c["songs"][0]["plays"],3)
        self.assertTrue(c["songs"][0]["favorite"])
        self.assertEqual(c["playlists"][0]["tracks"],["one"])

    def test_three_way_deletion_and_order(self):
        from cloud_sync import reconcile
        def song(id, favorite=False):
            return {"id":id,"uri":"https://example.org/"+id,"favorite":favorite}
        def lib(songs,tracks):
            return {"version":1,"songs":songs,"playlists":[{"id":"p","name":"List","tracks":tracks}]}
        base=lib([song("a",True),song("b"),song("c")],["a","b","c"])
        local=lib([song("a"),song("c"),song("d")],["c","a","d"])
        remote=lib([song("a",True),song("b"),song("c"),song("e")],["a","b","c","e"])
        result=reconcile(base,local,remote)
        self.assertEqual([x["id"] for x in result["songs"]],["a","c","d","e"])
        self.assertFalse(result["songs"][0]["favorite"])
        self.assertEqual(result["playlists"][0]["tracks"],["c","a","d","e"])
        self.assertEqual(reconcile(base,dict(local,playlists=[]),remote)["playlists"],[])

    def test_two_devices_restart_conflict_and_removal(self):
        from cloud_sync import Client
        import tempfile
        from pathlib import Path
        import base64
        import copy
        key=base64.urlsafe_b64encode(bytes(range(32))).decode().rstrip("=")
        class MemoryStore:
            def __init__(self,path,lib):
                self.path=path;self.value={"revision":0,"library":lib}
            def get(self):return copy.deepcopy(self.value)
            def put(self,obj):
                if obj["revision"]!=self.value["revision"]:return None
                self.value={"revision":obj["revision"]+1,"library":copy.deepcopy(obj["library"])}
                return self.value
        server={"data":None,"rev":None}
        class FakeClient(Client):
            def request(self,method,data=None,revision=None):
                if method=="GET":
                    return (404,None,b"") if server["data"] is None else (200,server["rev"],server["data"])
                if revision!=server["rev"]:return 412,None,b""
                server.update(data=data,rev='"'+"a"*32+'"')
                return 201,server["rev"],b""
        song={"id":"a","uri":"https://example.org/a","favorite":True}
        empty={"version":1,"songs":[],"playlists":[]}
        with tempfile.TemporaryDirectory() as directory:
            a=MemoryStore(Path(directory)/"a.json",dict(empty,songs=[song]))
            b=MemoryStore(Path(directory)/"b.json",empty)
            for store in (a,b):FakeClient("https://example.org",key).sync(store)
            self.assertTrue(b.get()["library"]["songs"][0]["favorite"])
            a.value["library"]["songs"][0]["favorite"]=False
            FakeClient("https://example.org",key).sync(a)
            FakeClient("https://example.org",key).sync(b)
            self.assertFalse(b.get()["library"]["songs"][0]["favorite"])
            b.value["library"]["songs"].clear()
            FakeClient("https://example.org",key).sync(b)
            FakeClient("https://example.org",key).sync(a)
            self.assertEqual(a.get()["library"]["songs"],[])
