import json
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path
from botroom import Room

APP = Path(__file__).resolve().parents[1] / "botroom.py"

class RoomTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.db = Path(self.tmp.name) / "room.db"
        self.room = Room(self.db)
        self.tokens = {name:self.room.add(name) for name in ("owner", "alpha", "beta")}

    def test_handoff_and_result(self):
        r = self.room
        a = r.call("owner", "assign", {"to":"alpha","text":"계획 작성"})["id"]
        with self.assertRaises(ValueError):
            r.call("beta","claim",{"id":a})
        r.call("alpha","claim",{"id":a})
        with self.assertRaises(ValueError):
            r.call("alpha","claim",{"id":a})
        b = r.call("alpha","assign",{"to":"beta","text":"자료 검토","parent":a})["id"]
        r.call("beta","claim",{"id":b})
        r.call("beta","finish",{"id":b,"text":"검토 결과"})
        r.call("alpha","finish",{"id":a,"text":"최종안"})
        self.assertEqual([t["status"] for t in r.call("owner","snapshot",{})["tasks"]],["done","done"])
        messages = r.call("owner","snapshot",{})["messages"]
        self.assertEqual([(m["sender"],m["body"]) for m in messages[-2:]],[("beta","검토 결과"),("alpha","최종안")])

    def test_owner_cancel_and_token(self):
        r = self.room
        a = r.call("owner","assign",{"to":"alpha","text":"test"})["id"]
        r.call("alpha","claim",{"id":a})
        r.call("owner","cancel",{"id":a})
        with self.assertRaises(ValueError):
            r.call("alpha","finish",{"id":a,"text":"late"})
        self.assertEqual(r.authenticate(self.tokens["alpha"]),"alpha")
        r.revoke("alpha")
        self.assertIsNone(r.authenticate(self.tokens["alpha"]))

    def test_stdio_two_clients(self):
        def rpc(name, calls):
            events = [{"jsonrpc":"2.0","id":0,"method":"initialize","params":{"protocolVersion":"2025-11-25"}},
                {"jsonrpc":"2.0","method":"notifications/initialized"}]
            events += [{"jsonrpc":"2.0","id":i,"method":"tools/call","params":{"name":tool,"arguments":args}}
                for i,(tool,args) in enumerate(calls,1)]
            import os
            p = subprocess.run([sys.executable,str(APP),"--db",str(self.db),"mcp"],
                env=dict(os.environ,BOTROOM_TOKEN=self.tokens[name]), input="\n".join(map(json.dumps,events))+"\n",
                text=True,encoding="utf-8",capture_output=True,check=True,timeout=8)
            rows = [json.loads(line) for line in p.stdout.splitlines()]
            self.assertEqual(rows[0]["result"]["protocolVersion"],"2025-11-25")
            self.assertFalse(any(x.get("error") or x.get("result",{}).get("isError") for x in rows))
            return rows[-1]["result"]["structuredContent"]
        root = rpc("owner",[("assign",{"to":"alpha","text":"plan"})])["id"]
        a = rpc("alpha",[("claim",{"id":root}),("assign",{"to":"beta","text":"handoff","parent":root})])["id"]
        rpc("beta",[("claim",{"id":a}),("finish",{"id":a,"text":"verified"})])
        state = rpc("alpha",[("snapshot",{})])
        self.assertEqual(state["messages"][-1]["sender"],"beta")
        self.assertEqual(state["messages"][-1]["body"],"verified")

if __name__ == "__main__":
    unittest.main()
