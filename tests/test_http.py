import json
import os
import socket
import subprocess
import sys
import tempfile
import time
import unittest
import urllib.error
import urllib.request
from pathlib import Path
from botroom import Room

APP=Path(__file__).resolve().parents[1]/"botroom.py"

class BrowserEndpointTest(unittest.TestCase):
    def test_loopback_access_and_owner_only(self):
        with tempfile.TemporaryDirectory() as tmp:
            db=Path(tmp)/"room.db"
            room=Room(db)
            owner=room.add("owner")
            agent=room.add("codex")
            with socket.socket() as s:
                s.bind(("127.0.0.1",0))
                port=s.getsockname()[1]
            base=f"http://127.0.0.1:{port}"
            p=subprocess.Popen([sys.executable,str(APP),"--db",str(db),"serve","--port",str(port)],
                               stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
            try:
                for i in range(60):
                    try:
                        with urllib.request.urlopen(base,timeout=.15) as r:
                            self.assertIn(b"Botroom",r.read())
                            self.assertIn("frame-ancestors 'none'",r.headers["Content-Security-Policy"])
                        break
                    except (OSError,urllib.error.URLError):
                        time.sleep(.03)
                else:
                    self.fail("UI did not start")
                def post(token, origin, op, args=None):
                    req=urllib.request.Request(base+"/room",data=json.dumps({"op":op,"args":args or {}}).encode(),
                        headers={"Content-Type":"application/json","Origin":origin,"Authorization":"Bearer "+token})
                    with urllib.request.urlopen(req,timeout=2) as r:
                        return json.load(r)
                for token,origin in ((agent,base),(owner,"http://example.invalid"),("no-token",base)):
                    with self.assertRaises(urllib.error.HTTPError) as e:
                        post(token,origin,"snapshot")
                    self.assertEqual(e.exception.code,403)
                    e.exception.close()
                job=post(owner,base,"assign",{"to":"codex","text":"Test only"})
                room.authorized(agent,"claim",job)
                room.authorized(agent,"finish",{"id":job["id"],"text":"done"})
                self.assertEqual(post(owner,base,"snapshot")["messages"][-1]["sender"],"codex")
            finally:
                p.terminate()
                p.wait(timeout=5)
