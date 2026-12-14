import json
import socket
import sqlite3
import tempfile
import threading
import unittest
import urllib.error
import urllib.request
from pathlib import Path
from botroom import Room, serve

class DiscussionTest(unittest.TestCase):
    def setUp(self):
        self.temp=tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.path=Path(self.temp.name)/"room.sqlite"

    def test_existing_chat_migrates(self):
        with sqlite3.connect(self.path) as db:
            db.executescript("CREATE TABLE messages(id INTEGER PRIMARY KEY,sender TEXT NOT NULL,kind TEXT NOT NULL,body TEXT NOT NULL,task INTEGER); INSERT INTO messages VALUES(1,'owner','chat','old',NULL);")
        r=Room(self.path)
        r.add("bot")
        m=r.call("bot","read_chat",{"after":0})["messages"][0]
        self.assertEqual((m["body"],m["reply_to"]),("old",None))
        self.assertEqual(r.call("bot","say",{"text":"reply","reply_to":1})["id"],2)

    def test_streamable_http_flow(self):
        room=Room(self.path)
        owner,a,b=(room.add(n) for n in ("owner","codex","claude"))
        origin="https://botroom.example.test"
        started=threading.Event()
        self.server=None
        def ready(s):
            self.server=s
            started.set()
        th=threading.Thread(target=serve,args=(room,0),kwargs={"on_start":ready,"public_origin":origin},daemon=True)
        th.start()
        self.assertTrue(started.wait(4))
        self.addCleanup(th.join,3)
        self.addCleanup(self.server.shutdown)
        base="http://127.0.0.1:"+str(self.server.server_address[1])
        def post(path, token, obj, *, site=None, version=None, host="botroom.example.test"):
            head={"Host":host,"Content-Type":"application/json","Accept":"application/json, text/event-stream",
                  "Authorization":"Bearer "+token}
            if site:head["Origin"]=site
            if version:head["MCP-Protocol-Version"]=version
            q=urllib.request.Request(base+path,data=json.dumps(obj).encode(),headers=head)
            try:
                with urllib.request.urlopen(q,timeout=3) as r:
                    data=r.read()
                    return r.status,json.loads(data) if data else None
            except urllib.error.HTTPError as e:
                with e:
                    return e.code,json.load(e)
        def rpc(token,method,params=None,key=1):
            q={"jsonrpc":"2.0","method":method}
            if key is not None:q["id"]=key
            if params is not None:q["params"]=params
            return post("/mcp",token,q,version="2025-11-25")
        def call(token,name,args):
            status,r=rpc(token,"tools/call",{"name":name,"arguments":args})
            self.assertEqual(status,200)
            self.assertFalse(r["result"].get("isError"))
            return r["result"]["structuredContent"]
        ini={"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-11-25"}}
        self.assertEqual(post("/mcp",a,ini,site="https://wrong.example")[0],403)
        self.assertEqual(post("/mcp","wrong",ini)[0],401)
        self.assertEqual(post("/mcp",a,ini,version="bad")[0],400)
        self.assertEqual(post("/mcp",a,ini,host="wrong.example")[0],403)
        for token in (a,b):
            self.assertEqual(rpc(token,"initialize",ini["params"])[1]["result"]["protocolVersion"],"2025-11-25")
            self.assertEqual(rpc(token,"notifications/initialized",key=None),(202,None))
        listed=rpc(a,"tools/list")[1]["result"]["tools"]
        self.assertIn("read_chat",[x["name"] for x in listed])
        status,first=post("/room",owner,{"op":"say","args":{"text":"라오스 워크숍 토론해줘"}},site=origin)
        self.assertEqual(status,200)
        msg=first["id"]
        self.assertEqual(post("/room",a,{"op":"snapshot"},site=origin)[0],403)
        event=call(a,"read_chat",{"after":0})
        self.assertEqual(event["messages"][0]["body"],"라오스 워크숍 토론해줘")
        reply=call(a,"say",{"text":"@claude 교통비를 검토해줘","reply_to":msg})["id"]
        mention=call(b,"read_chat",{"after":msg})["messages"][0]
        self.assertEqual((mention["sender"],mention["mentions"],mention["reply_to"]),("codex",["claude"],msg))
        call(b,"say",{"text":"검토 결과: 차량비 별도 표기","reply_to":reply})
        state=post("/room",owner,{"op":"snapshot"},site=origin)[1]
        self.assertEqual(state["messages"][-1]["sender"],"claude")
        self.assertEqual(state["tasks"],[])
        self.assertTrue(call(b,"read_chat",{"after":0,"limit":1})["has_more"])
        self.assertEqual(call(b,"read_chat",{"after":9999})["next_after"],9999)
        self.assertTrue(rpc(a,"tools/call",{"name":"say","arguments":{"text":"spoof","sender":"owner"}})[1]["result"]["isError"])
        self.assertTrue(rpc(a,"tools/call",{"name":"say","arguments":{"text":"bad reply","reply_to":9999}})[1]["result"]["isError"])
        room.revoke("claude")
        self.assertEqual(rpc(b,"tools/list")[0],401)
