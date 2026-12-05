"""Walk sharing JSON API. Run with python3 -m server.walk_sharing.api."""

import argparse
import json
import logging
import math
import re
import sqlite3
import time
import uuid
from contextlib import closing
from http import HTTPStatus
from pathlib import Path
from socketserver import ThreadingMixIn
from urllib.parse import parse_qs
from wsgiref.simple_server import WSGIServer, make_server

from .store import ApiError, Store, digest, is_friend, list_walks, profile, read_walk


MAX_POINTS = 8192
MAX_BODY = 1024 * 1024
ID = r"[A-Za-z0-9_-]{1,128}"


def body(environ):
    try:
        size = int(environ.get("CONTENT_LENGTH") or 0)
        if not 0 <= size <= MAX_BODY:
            raise ApiError(413, "공유할 기록이 너무 큽니다.")
        if not size:
            return {}
        if environ.get("CONTENT_TYPE", "").split(";")[0].strip() != "application/json":
            raise ApiError(415, "JSON 형식이 필요합니다.")
        data = json.loads(environ["wsgi.input"].read(size))
        if isinstance(data, dict):
            return data
    except (ValueError, UnicodeError, RecursionError):
        pass
    raise ApiError(400, "JSON 요청을 읽을 수 없습니다.")


def number(value, low, high, integer=False):
    if (type(value) not in (int, float) or (integer and type(value) is not int)
            or not low <= value <= high or not math.isfinite(value)):
        raise ApiError(400, "좌표 또는 수치 범위가 올바르지 않습니다.")
    return value


def save_walk(db, owner, friend, record_id, data):
    points = data.get("points")
    if not isinstance(points, list) or len(points) > MAX_POINTS:
        raise ApiError(400, "경로 좌표 개수가 올바르지 않습니다.")
    for point in points:
        if not isinstance(point, list) or len(point) != 2:
            raise ApiError(400, "경로에는 위도와 경도가 필요합니다.")
        number(point[0], -90, 90)
        number(point[1], -180, 180)
    timestamp = number(data.get("timestamp"), 0, 2**63 - 1, integer=True)
    meters = number(data.get("meters"), 0, 1e12)
    seconds = number(data.get("seconds"), 0, 2**63 - 1, integer=True)
    # Store only the fields disclosed in the Android share dialog, even for older history formats.
    db.execute("INSERT OR REPLACE INTO walks VALUES(?,?,?,?,?,?,?)",
               (owner, friend, record_id, timestamp, meters, seconds, json.dumps(points, separators=(",", ":"))))


class Application:
    def __init__(self, store):
        self.store = store

    def dispatch(self, db, method, path, data, token, query):
        if method == "POST" and path == "/v1/profiles":
            name = data.get("name")
            if not isinstance(name, str) or not 1 <= len(name.strip()) <= 32 or not name.isprintable():
                raise ApiError(400, "이름은 1~32자로 입력해 주세요.")
            return 200, profile(db, token, name.strip())
        user = profile(db, token)["id"]
        if path == "/v1/friends" and method == "GET":
            rows = db.execute("""SELECT id,name FROM profiles JOIN friends ON id=friend
                                 WHERE owner=? ORDER BY name,id""", (user,))
            return 200, {"friends": [dict(row) for row in rows]}
        if path == "/v1/invites" and method == "POST":
            return 201, self.store.invite(db, user)
        if path == "/v1/invites/accept" and method == "POST":
            code = data.get("code")
            if not isinstance(code, str) or not re.fullmatch(r"[0-9A-Fa-f]{16}", code.strip()):
                raise ApiError(400, "16자리 초대 코드를 입력해 주세요.")
            self.store.accept(db, user, code.strip().upper())
            return 204, None
        if path == "/v1/live" and method == "GET":
            return 200, self.store.locations(db, user, query.get("since", [None])[0])
        session = re.fullmatch(r"/v1/live/([0-9a-f]{32})", path)
        if session:
            if method == "PUT":
                self.store.publish(db, user, session[1], number(data.get("lat"), -90, 90),
                                   number(data.get("lng"), -180, 180),
                                   number(data.get("recordedAt"), 0, 2**63 - 1, integer=True))
                return 204, None
            if method == "DELETE":
                db.execute("DELETE FROM live WHERE owner=? AND session=?", (user, session[1]))
                return 204, None
        match = re.fullmatch(r"/v1/friends/([0-9a-f]{32})(/.*)?", path)
        if not match:
            raise ApiError(404, "친구 연결 또는 요청한 항목을 찾을 수 없습니다.")
        friend, action = match.groups()
        if action is None and method == "DELETE":
            # Both directional grants and their routes/live sessions disappear in one transaction.
            db.execute("DELETE FROM friends WHERE (owner=? AND friend=?) OR (owner=? AND friend=?)",
                       (user, friend, friend, user))
            return 204, None
        if not is_friend(db, user, friend):
            raise ApiError(404, "친구 연결을 찾을 수 없습니다.")
        if action == "/live" and method == "POST":
            session_id = uuid.uuid4().hex
            db.execute("INSERT OR REPLACE INTO live(owner,friend,session) VALUES(?,?,?)",
                       (user, friend, session_id))
            return 201, {"session": session_id}
        if action == "/walks" and method == "GET":
            return 200, list_walks(db, user, friend)
        walk = re.fullmatch(rf"/walks/(sent|received)/({ID})", action or "")
        if walk:
            sent = walk[1] == "sent"
            owner, recipient = (user, friend) if sent else (friend, user)
            if method == "GET":
                return 200, read_walk(db, owner, recipient, walk[2])
            if sent and method == "PUT":
                save_walk(db, owner, recipient, walk[2], data)
                return 204, None
            if sent and method == "DELETE":
                db.execute("DELETE FROM walks WHERE owner=? AND friend=? AND record_id=?",
                           (owner, recipient, walk[2]))
                return 204, None
        raise ApiError(404, "요청한 API를 찾을 수 없습니다.")

    def __call__(self, environ, start_response):
        try:
            auth = re.fullmatch(r"Bearer ([A-Za-z0-9_-]{43})", environ.get("HTTP_AUTHORIZATION", ""))
            if not auth:
                raise ApiError(401, "기기 인증이 필요합니다.")
            method, path = environ["REQUEST_METHOD"], environ["PATH_INFO"]
            query = parse_qs(environ.get("QUERY_STRING", ""))
            data = body(environ)
            with closing(self.store.connect()) as db, db:
                if method != "GET":
                    db.execute("BEGIN IMMEDIATE")
                status, result = self.dispatch(db, method, path, data, digest(auth[1]), query)
            if method != "GET" and ("/live" in path or method == "DELETE"):
                self.store.notify()  # Notify readers only after the mutation commits.
        except ApiError as error:
            status, result = error.status, {"message": str(error)}
        except sqlite3.OperationalError:
            logging.exception("Walk sharing storage unavailable")
            status, result = 503, {"message": "서버 저장소를 사용할 수 없습니다."}
        encoded = json.dumps(result, ensure_ascii=False).encode() if result is not None else b""
        start_response(f"{status} {HTTPStatus(status).phrase}", [
            ("Content-Type", "application/json; charset=utf-8"), ("Cache-Control", "no-store"),
            ("Content-Length", str(len(encoded))),
        ])
        return [encoded]


class ThreadedServer(ThreadingMixIn, WSGIServer):
    daemon_threads = True
    next_cleanup = 0

    def service_actions(self):
        if time.monotonic() >= self.next_cleanup:
            store = self.get_app().store
            try:
                with closing(store.connect()) as db:
                    db.execute("UPDATE live SET lat=NULL,lng=NULL,expires=NULL WHERE expires<=?", (store.now(),))
                    db.execute("DELETE FROM invites WHERE expires<=?", (store.now(),))
            except sqlite3.OperationalError:
                logging.exception("Could not prune expired sharing data")
            self.next_cleanup = time.monotonic() + 30


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description="친구 산책 공유 서버")
    parser.add_argument("--host", default="127.0.0.1")
    parser.add_argument("--port", type=int, default=8787)
    parser.add_argument("--db", type=Path, default=Path("server/data/walks.sqlite3"))
    args = parser.parse_args()
    args.db.parent.mkdir(parents=True, exist_ok=True)
    with make_server(args.host, args.port, Application(Store(args.db)), server_class=ThreadedServer) as server:
        print(f"Walk sharing server listening on {args.host}:{server.server_port}", flush=True)
        try:
            server.serve_forever()
        except KeyboardInterrupt:
            pass
