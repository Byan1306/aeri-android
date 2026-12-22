# SPDX-License-Identifier: GPL-3.0-only
import unittest
from desktop_bridge import private_bind

class NetworkPolicy(unittest.TestCase):
    def test_private_ranges(self):
        for address in ("10.0.0.5", "172.16.1.1", "172.31.4.5", "192.168.1.8", "100.64.0.1", "100.127.255.254"):
            self.assertEqual(private_bind(address), address)
    def test_public_and_invalid_rejected(self):
        for address in ("0.0.0.0", "::", "127.0.0.1", "8.8.8.8", "172.32.0.1", "100.128.0.1", "localhost", "192.168.01.5"):
            with self.subTest(address=address), self.assertRaises(ValueError):
                private_bind(address)

class SharedListeners(unittest.TestCase):
    def test_shared_library_across_tls_listeners(self):
        import http.client
        import http.server
        import json
        from pathlib import Path
        import ssl
        import subprocess
        import tempfile
        import threading
        from desktop_bridge import LibraryStore, handler_factory

        class FakeDesktop:
            def state(self):
                return {"title": "Shared PC"}
            def send(self, _):
                return True

        with tempfile.TemporaryDirectory() as d:
            cert, key = Path(d)/"cert.pem", Path(d)/"key.pem"
            subprocess.run(["openssl","req","-x509","-newkey","rsa:2048","-nodes","-days","1","-subj","/CN=localhost",
                            "-addext","subjectAltName=DNS:localhost","-keyout",str(key),"-out",str(cert)],
                           check=True,stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
            tls=ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
            tls.load_cert_chain(cert,key)
            store=LibraryStore(Path(d)/"library.json")
            desktop=FakeDesktop()
            servers=[]
            threads=[]
            try:
                for _ in range(2):
                    server=http.server.ThreadingHTTPServer(("127.0.0.1",0),handler_factory(desktop,"test-token",store))
                    server.socket=tls.wrap_socket(server.socket,server_side=True)
                    servers.append(server)
                    thread=threading.Thread(target=server.serve_forever,daemon=True)
                    thread.start()
                    threads.append(thread)
                client_tls=ssl.create_default_context(cafile=str(cert))
                def request(index,method,path,payload=None):
                    conn=http.client.HTTPSConnection("localhost",servers[index].server_port,context=client_tls,timeout=5)
                    try:
                        conn.request(method,path,body=payload,headers={"Authorization":"Bearer test-token"})
                        response=conn.getresponse()
                        return response.status,json.loads(response.read())
                    finally:
                        conn.close()
                self.assertEqual(request(0,"GET","/state"),request(1,"GET","/state"))
                _,initial=request(0,"GET","/library")
                initial["library"]["songs"].append({"uri":"https://example.org/song.mp3"})
                status,updated=request(0,"POST","/library",json.dumps(initial))
                self.assertEqual(status,200)
                self.assertEqual(request(1,"GET","/library"),(200,updated))
                self.assertEqual(request(1,"POST","/library",json.dumps(initial))[0],409)
            finally:
                for server in servers:
                    server.shutdown()
                    server.server_close()
                for thread in threads:
                    thread.join(timeout=2)
