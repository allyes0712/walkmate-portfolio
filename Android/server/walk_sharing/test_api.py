import io
import json
import secrets
import tempfile
import unittest
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from wsgiref.util import setup_testing_defaults

from .api import Application
from .store import INVITE_TTL_MS, LIVE_TTL_MS, Store


class SharingApiTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.path = Path(directory.name) / "walks.db"
        self.now = 1_800_000_000_000
        self.app = Application(Store(self.path, lambda: self.now))
        self.alice, self.bob, self.other = (secrets.token_urlsafe(32) for _ in range(3))
        self.a, self.b, self.c = [
            self.call(token, "POST", "/profiles", {"name": name})["id"]
            for token, name in [(self.alice, "은하"), (self.bob, "별"), (self.other, "달")]
        ]

    def exchange(self, token, method, path, data=None):
        payload = json.dumps(data).encode() if data is not None else b""
        environ = {}
        setup_testing_defaults(environ)
        path, _, query = path.partition("?")
        environ.update(REQUEST_METHOD=method, PATH_INFO="/v1" + path, QUERY_STRING=query,
                       HTTP_AUTHORIZATION="Bearer " + token, CONTENT_LENGTH=str(len(payload)),
                       CONTENT_TYPE="application/json")
        environ["wsgi.input"] = io.BytesIO(payload)
        response = []
        contents = b"".join(self.app(environ, lambda line, headers: response.append(line)))
        return int(response[0].split()[0]), json.loads(contents) if contents else None

    def call(self, token, method, path, data=None, status=200):
        actual, result = self.exchange(token, method, path, data)
        self.assertEqual(status, actual, result)
        return result

    def connect(self):
        code = self.call(self.alice, "POST", "/invites", status=201)["code"]
        self.call(self.bob, "POST", "/invites/accept", {"code": code.lower()}, status=204)
        return {"code": code}

    def test_invitation_consent_expiration_and_single_use(self):
        self.call("", "GET", "/friends", status=401)
        self.call(secrets.token_urlsafe(32), "GET", "/live", status=401)
        self.assertEqual(self.a, self.call(self.alice, "POST", "/profiles", {"name": "은하"})["id"])
        expired = self.call(self.alice, "POST", "/invites", status=201)
        self.call(self.alice, "POST", "/invites/accept", expired, status=400)
        self.now += INVITE_TTL_MS
        self.call(self.bob, "POST", "/invites/accept", expired, status=410)
        invite = self.connect()
        self.call(self.bob, "POST", "/invites/accept", invite, status=204)
        self.call(self.other, "POST", "/invites/accept", invite, status=410)
        self.assertEqual([{"id": self.a, "name": "은하"}], self.call(self.bob, "GET", "/friends")["friends"])
        self.call(self.bob, "DELETE", "/friends/" + self.a, status=204)
        self.call(self.bob, "DELETE", "/friends/" + self.a, status=204)
        self.call(self.bob, "POST", "/invites/accept", invite, status=410)

    def test_concurrent_invite_acceptance_has_one_recipient(self):
        invite = self.call(self.alice, "POST", "/invites", status=201)
        def accept(token):
            return self.exchange(token, "POST", "/invites/accept", invite)[0]
        with ThreadPoolExecutor(max_workers=2) as threads:
            self.assertEqual([204, 410], sorted(threads.map(accept, [self.bob, self.other])))
        self.assertEqual(1, len(self.call(self.alice, "GET", "/friends")["friends"]))

    def test_walk_snapshot_access_retry_revoke_and_restart(self):
        self.connect()
        sent = f"/friends/{self.b}/walks/sent/old_record"
        received = f"/friends/{self.a}/walks/received/old_record"
        data = {"points": [[37.1, 127.1], [37.2, 127.2]], "timestamp": self.now,
                "meters": 120.5, "seconds": 93, "note": "private"}
        for _ in range(2):
            self.call(self.alice, "PUT", sent, data, 204)
        self.call(self.alice, "PUT", sent, {**data, "points": [[91, 0]]}, 400)
        self.app = Application(Store(self.path, lambda: self.now))
        result = self.call(self.bob, "GET", received)
        self.assertEqual(data["points"], result["points"])
        self.assertNotIn("note", result)
        self.assertEqual(1, len(self.call(self.bob, "GET", f"/friends/{self.a}/walks")["walks"]))
        self.call(self.bob, "DELETE", received, status=404)
        self.call(self.other, "GET", received, status=404)
        second_invite = self.call(self.alice, "POST", "/invites", status=201)
        self.call(self.other, "POST", "/invites/accept", second_invite, 204)
        self.call(self.other, "GET", received, status=404)  # Also private from another accepted friend.
        self.call(self.alice, "DELETE", sent, status=204)
        self.call(self.bob, "GET", received, status=404)
        self.call(self.alice, "PUT", sent, data, 204)
        self.call(self.bob, "DELETE", f"/friends/{self.a}", status=204)
        self.connect()
        self.call(self.bob, "GET", received, status=404)

    def test_live_updates_expiry_and_revocation(self):
        self.call(self.alice, "POST", f"/friends/{self.b}/live", status=404)
        self.connect()
        def begin():
            return "/live/" + self.call(self.alice, "POST", f"/friends/{self.b}/live", status=201)["session"]
        session = begin()
        fix = {"lat": 37.5, "lng": 127.1, "recordedAt": self.now}
        empty = self.call(self.bob, "GET", "/live")
        with ThreadPoolExecutor(max_workers=1) as threads:
            pending = threads.submit(self.call, self.bob, "GET", "/live?since=" + empty["cursor"])
            self.call(self.alice, "PUT", session, fix, 204)
            visible = pending.result(timeout=3)
        self.assertEqual(self.a, visible["locations"][0]["friendId"])
        self.call(self.alice, "PUT", session, {**fix, "lat": 38, "recordedAt": self.now - 1}, 204)
        self.assertEqual(visible, self.call(self.bob, "GET", "/live"))
        self.call(self.other, "PUT", session, fix, 404)
        self.assertFalse(self.call(self.other, "GET", "/live")["locations"])
        self.now += LIVE_TTL_MS
        self.assertFalse(self.call(self.bob, "GET", "/live?since=" + visible["cursor"])["locations"])
        self.call(self.alice, "PUT", session, fix, 422)
        fix["recordedAt"] = self.now
        newer = begin()
        self.call(self.alice, "DELETE", session, status=204)
        self.call(self.alice, "PUT", session, fix, 404)
        self.call(self.alice, "PUT", newer, fix, 204)
        self.call(self.alice, "DELETE", newer, status=204)
        self.assertFalse(self.call(self.bob, "GET", "/live")["locations"])
        last = begin()
        self.call(self.alice, "PUT", last, fix, 204)
        self.call(self.bob, "DELETE", f"/friends/{self.a}", status=204)
        self.call(self.alice, "PUT", last, fix, 404)
        self.assertFalse(self.call(self.bob, "GET", "/live")["locations"])


if __name__ == "__main__":
    unittest.main()
