# SPDX-License-Identifier: GPL-3.0-only
import tempfile
import unittest
from pathlib import Path
from server import Store, handler
import http.server
import http.client
import threading

class CloudTests(unittest.TestCase):
    def test_auth_cas_delete_quota(self):
        with tempfile.TemporaryDirectory() as d:
            store=Store(Path(d)/"db",1)
            group,token,wrong="a"*64,"b"*64,"c"*64
            blob=b"AER1"+b"x"*28
            self.assertEqual(store.get(group,token)[0],404)
            result=store.put(group,token,None,"*",blob)
            self.assertEqual(result[0],201)
            rev='"'+result[1]+'"'
            self.assertEqual(store.get(group,wrong)[0],401)
            self.assertEqual(store.put(group,wrong,rev,None,blob)[0],401)
            self.assertEqual(store.put(group,token,None,"*",blob)[0],412)
            self.assertEqual(store.put("d"*64,token,None,"*",blob)[0],507)
            result2=store.put(group,token,rev,None,blob)
            self.assertEqual(result2[0],200)
            self.assertNotEqual(result[1],result2[1])
            self.assertEqual(store.delete(group,token,rev),412)
            self.assertEqual(store.delete(group,token,'"'+result2[1]+'"'),204)
            self.assertEqual(store.get(group,token)[0],404)

    def test_http_clients_share_storage(self):
        with tempfile.TemporaryDirectory() as d:
            server=http.server.ThreadingHTTPServer(("127.0.0.1",0),handler(Store(Path(d)/"db")))
            thread=threading.Thread(target=server.serve_forever,daemon=True);thread.start()
            path="/v1/library/"+"a"*64
            auth={"Authorization":"Bearer "+"b"*64}
            def req(method,headers=None,body=None):
                conn=http.client.HTTPConnection("127.0.0.1",server.server_port,timeout=5)
                try:
                    conn.request(method,path,body=body,headers=headers or {})
                    r=conn.getresponse()
                    return r.status,r.getheader("ETag"),r.read()
                finally:conn.close()
            try:
                self.assertEqual(req("GET")[0],401)
                blob=b"AER1"+b"z"*28
                status,rev,_=req("PUT",dict(auth,**{"If-None-Match":"*","Content-Type":"application/octet-stream"}),blob)
                self.assertEqual(status,201)
                self.assertEqual(req("GET",auth),(200,rev,blob))
            finally:
                server.shutdown();server.server_close();thread.join()
