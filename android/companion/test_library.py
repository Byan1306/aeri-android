# SPDX-License-Identifier: GPL-3.0-only
import tempfile
import unittest
from pathlib import Path
from desktop_bridge import LibraryStore

class LibraryTests(unittest.TestCase):
    def test_persistence_and_conflict(self):
        with tempfile.TemporaryDirectory() as d:
            path = Path(d) / "library.json"
            store = LibraryStore(path)
            initial = store.get()
            self.assertEqual(initial["revision"], 0)
            initial["library"]["songs"].append({"uri":"https://example.org/song.mp3", "favorite":True})
            self.assertEqual(store.put(initial)["revision"], 1)
            self.assertIsNone(store.put(initial))
            self.assertEqual(LibraryStore(path).get()["library"], initial["library"])
    def test_private_path_rejected(self):
        with tempfile.TemporaryDirectory() as d:
            store = LibraryStore(Path(d) / "data")
            for uri in ("file:///private/audio", "content://private", "http://example.org/audio"):
                obj = store.get()
                obj["library"]["songs"].append({"uri":uri})
                with self.assertRaises(ValueError):
                    store.put(obj)
            self.assertEqual(store.get()["revision"],0)
