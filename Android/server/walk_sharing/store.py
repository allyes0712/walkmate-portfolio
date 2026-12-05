"""Persistent friend relationships and explicitly shared walks."""

import hashlib
import json
import secrets
import sqlite3
import threading
import time
import uuid
from contextlib import closing


LIVE_TTL_MS = 45_000
INVITE_TTL_MS = 10 * 60_000
LONG_POLL_SECONDS = 20


class ApiError(Exception):
    def __init__(self, status, message):
        super().__init__(message)
        self.status = status


def digest(value):
    return hashlib.sha256(value.encode()).hexdigest()


SCHEMA = """
CREATE TABLE IF NOT EXISTS profiles(
    id TEXT PRIMARY KEY, name TEXT NOT NULL, token_hash TEXT NOT NULL UNIQUE
);
CREATE TABLE IF NOT EXISTS invites(
    owner TEXT PRIMARY KEY REFERENCES profiles(id), code_hash TEXT NOT NULL UNIQUE,
    expires INTEGER NOT NULL, accepted_by TEXT REFERENCES profiles(id)
);
CREATE TABLE IF NOT EXISTS friends(
    owner TEXT REFERENCES profiles(id), friend TEXT REFERENCES profiles(id),
    PRIMARY KEY(owner, friend), CHECK(owner <> friend)
);
CREATE TABLE IF NOT EXISTS walks(
    owner TEXT, friend TEXT, record_id TEXT, timestamp INTEGER NOT NULL,
    meters REAL NOT NULL, seconds INTEGER NOT NULL, points TEXT NOT NULL,
    PRIMARY KEY(owner, friend, record_id),
    FOREIGN KEY(owner, friend) REFERENCES friends(owner, friend) ON DELETE CASCADE
);
CREATE TABLE IF NOT EXISTS live(
    owner TEXT PRIMARY KEY, friend TEXT NOT NULL, session TEXT NOT NULL UNIQUE,
    lat REAL, lng REAL, observed INTEGER, expires INTEGER,
    FOREIGN KEY(owner, friend) REFERENCES friends(owner, friend) ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS live_recipient ON live(friend, expires);
"""


class Store:
    def __init__(self, path, now_ms=None):
        self.path = path
        self.now = now_ms or (lambda: time.time_ns() // 1_000_000)
        self.changed = threading.Condition()
        self.version = 0
        with closing(self.connect()) as db:
            db.execute("PRAGMA journal_mode=WAL")
            db.executescript(SCHEMA)

    def connect(self):
        db = sqlite3.connect(self.path, timeout=5, isolation_level=None)
        db.row_factory = sqlite3.Row
        db.execute("PRAGMA foreign_keys=ON")
        return db

    def invite(self, db, owner):
        code = secrets.token_hex(8).upper()
        expires = self.now() + INVITE_TTL_MS
        db.execute("INSERT OR REPLACE INTO invites VALUES(?,?,?,NULL)",
                   (owner, digest(code), expires))
        return {"code": code, "expiresAt": expires}

    def accept(self, db, user, code):
        invite = db.execute("SELECT * FROM invites WHERE code_hash=?", (digest(code),)).fetchone()
        if not invite or invite["expires"] <= self.now():
            raise ApiError(410, "초대 코드가 만료되었거나 유효하지 않습니다.")
        owner = invite["owner"]
        if owner == user:
            raise ApiError(400, "내 초대 코드는 직접 사용할 수 없습니다.")
        if invite["accepted_by"] is not None:
            if invite["accepted_by"] == user and is_friend(db, owner, user):
                return  # The same device can retry a successful accept after losing the response.
            raise ApiError(410, "이미 사용한 초대 코드입니다.")
        db.executemany("INSERT OR IGNORE INTO friends VALUES(?,?)", [(owner, user), (user, owner)])
        db.execute("UPDATE invites SET accepted_by=? WHERE owner=?", (user, owner))

    def publish(self, db, owner, session, lat, lng, observed):
        now = self.now()
        if not now - LIVE_TTL_MS < observed <= now + 10_000:
            raise ApiError(422, "최근에 수신한 GPS 위치가 필요합니다. 기기의 시간을 확인해 주세요.")
        row = db.execute("SELECT observed FROM live WHERE owner=? AND session=?",
                         (owner, session)).fetchone()
        if not row:
            raise ApiError(404, "종료된 위치 공유입니다.")
        # A delayed fix must never rewind a marker or extend the lifetime of the same sample.
        if row["observed"] is None or observed > row["observed"]:
            db.execute("UPDATE live SET lat=?,lng=?,observed=?,expires=? WHERE owner=? AND session=?",
                       (lat, lng, observed, min(observed, now) + LIVE_TTL_MS, owner, session))

    def notify(self):
        with self.changed:
            self.version += 1
            self.changed.notify_all()

    def locations(self, db, viewer, since):
        deadline = time.monotonic() + LONG_POLL_SECONDS
        while True:
            # Snapshot the wakeup counter BEFORE reading, so a commit between read and wait is seen.
            with self.changed:
                version = self.version
            now = self.now()
            rows = [dict(row) for row in db.execute("""
                SELECT live.owner AS friendId, profiles.name, lat, lng,
                       observed AS recordedAt, expires AS expiresAt
                FROM live JOIN profiles ON profiles.id=live.owner
                WHERE live.friend=? AND live.expires>? ORDER BY live.owner
            """, (viewer, now))]
            cursor = digest(json.dumps(rows, separators=(",", ":")))
            remaining = deadline - time.monotonic()
            if cursor != since or remaining <= 0:
                return {"cursor": cursor, "serverTime": now, "locations": rows}
            # Also wake on sample expiration and on commits from another WSGI process.
            until_expiry = min(((r["expiresAt"] - now) / 1000 for r in rows), default=remaining)
            with self.changed:
                self.changed.wait_for(lambda: version != self.version,
                                      timeout=min(remaining, until_expiry, 2.0))


def profile(db, token_hash, name=None):
    if name is not None:
        db.execute("INSERT INTO profiles VALUES(?,?,?) ON CONFLICT(token_hash) DO NOTHING",
                   (uuid.uuid4().hex, name, token_hash))
    row = db.execute("SELECT id,name FROM profiles WHERE token_hash=?", (token_hash,)).fetchone()
    if not row:
        raise ApiError(401, "등록된 공유 프로필이 필요합니다.")
    return dict(row)


def is_friend(db, owner, friend):
    return db.execute("SELECT 1 FROM friends WHERE owner=? AND friend=?", (owner, friend)).fetchone()


def list_walks(db, user, friend):
    return {"walks": [dict(row) for row in db.execute("""
        SELECT record_id AS id, owner AS ownerId, timestamp, meters, seconds FROM walks
        WHERE (owner=? AND friend=?) OR (owner=? AND friend=?)
        ORDER BY timestamp DESC, owner, record_id
    """, (user, friend, friend, user))]}


def read_walk(db, owner, friend, record_id):
    row = db.execute("""SELECT record_id AS id, owner AS ownerId, timestamp, meters, seconds, points
                        FROM walks WHERE owner=? AND friend=? AND record_id=?""",
                     (owner, friend, record_id)).fetchone()
    if not row:
        raise ApiError(404, "공유가 해제되었거나 기록을 찾을 수 없습니다.")
    return {**dict(row), "points": json.loads(row["points"])}
