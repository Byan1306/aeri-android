# SPDX-License-Identifier: GPL-3.0-only
import unittest
from desktop_bridge import validate_command, sanitize_catalog

class CatalogTests(unittest.TestCase):
    def test_queue_command_allowlist(self):
        self.assertEqual(validate_command({"cmd":"enqueue","value":"abcdefghijk","next":True}),
                         {"cmd":"enqueue","value":"abcdefghijk","next":True})
        self.assertEqual(validate_command({"cmd":"jump","value":7,"id":"abcdefghijk"}),
                         {"cmd":"jump","value":7,"id":"abcdefghijk"})
        for cmd in ({"cmd":"enqueue","value":"https://example.org"}, {"cmd":"enqueue","value":"abcdefghijk","next":1},
                    {"cmd":"jump","value":-1,"id":"abcdefghijk"},{"cmd":"move","value":1,"to":True,"id":"abcdefghijk"}):
            with self.assertRaises(ValueError):
                validate_command(cmd)
    def test_metadata_only(self):
        rows=sanitize_catalog([{"id":"abcdefghijk","title":"Fixture","artist":"Artist","duration":123,
                               "url":"https://example.org/private","cookie":"not metadata"},
                               {"id":"not an id","title":"bad","artist":"bad"}])
        self.assertEqual(rows,[{"id":"abcdefghijk","title":"Fixture","artist":"Artist","duration":123}])
    def test_limit(self):
        with self.assertRaises(ValueError):
            sanitize_catalog([{}]*31)
