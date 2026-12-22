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
