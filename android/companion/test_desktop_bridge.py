import unittest
from desktop_bridge import validate_command
class Commands(unittest.TestCase):
    def test_controls(self):
        self.assertEqual(validate_command({"cmd": "toggle", "ignored": True}), {"cmd": "toggle"})
        self.assertEqual(validate_command({"cmd": "seek", "value": 12.5}), {"cmd": "seek", "value": 12.5})
    def test_reject(self):
        for obj in ([], {}, {"cmd":"enqueue","value":"x"}, {"cmd":"seek","value":-1}, {"cmd":"set_volume","value":True}, {"cmd":"set_volume","value":1.01}, {"cmd":"seek","value":float("nan")}):
            with self.subTest(obj=obj), self.assertRaises(ValueError):
                validate_command(obj)

class HttpBridge(unittest.TestCase):
    def test_tls_and_authentication(self):
        import http.client
        import http.server
        import json
        import pathlib
        import ssl
        import subprocess
        import tempfile
        import threading
        from desktop_bridge import handler_factory, LibraryStore

        class FakeDesktop:
            def state(self):
                return {"title": "Fixture"}
            def search(self, query):
                return [{"id":"abcdefghijk","title":query,"artist":"Fixture","duration":42}]
            def send(self, command):
                self.last = command
                return True

        with tempfile.TemporaryDirectory() as work:
            cert = str(pathlib.Path(work) / "cert.pem")
            key = str(pathlib.Path(work) / "key.pem")
            subprocess.run(["openssl", "req", "-x509", "-newkey", "rsa:2048", "-nodes",
                "-days", "1", "-subj", "/CN=localhost", "-addext", "subjectAltName=DNS:localhost",
                "-keyout", key, "-out", cert], check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
            desktop = FakeDesktop()
            server = http.server.ThreadingHTTPServer(("127.0.0.1", 0), handler_factory(desktop, "test-token", LibraryStore(pathlib.Path(work) / "library.json"), True))
            tls = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
            tls.load_cert_chain(cert, key)
            server.socket = tls.wrap_socket(server.socket, server_side=True)
            worker = threading.Thread(target=server.serve_forever, daemon=True)
            worker.start()
            client_tls = ssl.create_default_context(cafile=cert)
            def request(method, path, token="", payload=None):
                con = http.client.HTTPSConnection("localhost", server.server_port, context=client_tls, timeout=5)
                try:
                    con.request(method, path, body=payload, headers={"Authorization": "Bearer "+token})
                    response = con.getresponse()
                    return response.status, json.loads(response.read())
                finally:
                    con.close()
            try:
                self.assertEqual(request("GET","/state")[0],401)
                self.assertEqual(request("GET","/state","test-token"),(200,{"title":"Fixture"}))
                self.assertEqual(request("POST","/command","test-token",'{"cmd":"seek","value":2}')[0],200)
                self.assertEqual(desktop.last,{"cmd":"seek","value":2})
                self.assertEqual(request("POST","/command","test-token",'{"cmd":"enqueue"}')[0],400)
                self.assertEqual(request("GET","/unknown","test-token")[0],404)
                self.assertEqual(request("POST","/catalog","",'{"query":"music"}')[0],401)
                self.assertEqual(request("POST","/catalog","test-token",'{"query":""}')[0],400)
                self.assertEqual(request("POST","/catalog","test-token",'{"query":"music"}'),(200,{"tracks":[{"id":"abcdefghijk","title":"music","artist":"Fixture","duration":42}]}))
                self.assertEqual(request("GET","/library")[0],401)
                status, shared = request("GET","/library","test-token")
                self.assertEqual(status,200)
                shared["library"]["songs"].append({"uri":"https://example.org/music.mp3"})
                self.assertEqual(request("POST","/library","test-token",json.dumps(shared))[0],200)
                self.assertEqual(request("POST","/library","test-token",json.dumps(shared))[0],409)
            finally:
                server.shutdown()
                server.server_close()
                worker.join(timeout=5)

if __name__ == "__main__":
    unittest.main()
