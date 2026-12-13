import hashlib
import http.client
import json
import socket
import ssl
import tempfile
import threading
import unittest
from pathlib import Path
from botroom import Room, serve
from mobile import mobile_address, tls_identity

class MobileTest(unittest.TestCase):
    def test_private_addresses_only(self):
        self.assertEqual(mobile_address("192.168.20.9"), "192.168.20.9")
        for item in ("0.0.0.0", "8.8.8.8", "169.254.2.3", "127.0.0.1", "localhost"):
            with self.assertRaises(ValueError):
                mobile_address(item)

    def test_tls_mobile_posts_to_same_room(self):
        with tempfile.TemporaryDirectory() as tmp:
            room=Room(Path(tmp)/"room.db")
            token=room.add("owner")
            room.add("agent")
            server_context,pin,pem=tls_identity("127.0.0.1",Path(tmp))
            context=ssl.create_default_context(cadata=pem)
            ready=threading.Event()
            def started(server):
                self.server=server
                ready.set()
            t=threading.Thread(target=serve,args=(room,0),kwargs={"tls":server_context,"on_start":started},daemon=True)
            t.start()
            self.assertTrue(ready.wait(3))
            try:
                port=self.server.server_address[1]
                def post(ctx, tok, op, args, origin=None):
                    con=http.client.HTTPSConnection("127.0.0.1",port,context=ctx,timeout=3)
                    try:
                        con.connect()
                        self.assertEqual(hashlib.sha256(con.sock.getpeercert(True)).hexdigest(),pin)
                        headers={"Content-Type":"application/json","Authorization":"Bearer "+tok}
                        if origin:
                            headers["Origin"]=origin
                        con.request("POST","/room",json.dumps({"op":op,"args":args}),headers)
                        resp=con.getresponse()
                        return resp.status,json.load(resp)
                    finally:
                        con.close()
                self.assertEqual(post(context,"wrong-token","snapshot",{})[0],403)
                self.assertEqual(post(context,token,"snapshot",{},"http://other.local")[0],403)
                self.assertEqual(post(context,token,"assign",{"to":"agent","text":"폰 테스트"})[0],200)
                self.assertEqual(room.call("agent","snapshot",{})["tasks"][0]["brief"],"폰 테스트")
                with self.assertRaises(ssl.SSLCertVerificationError):
                    post(ssl.create_default_context(),token,"snapshot",{})
            finally:
                self.server.shutdown()
                t.join(timeout=3)
