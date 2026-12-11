import asyncio
import time
from datetime import datetime
from collections import defaultdict
from typing import Any
from fastapi import WebSocket
from app.core.config import Settings

LOCATION_TTL_SECONDS = 300
DOWNSAMPLE_SECONDS = 15.0


class LiveLocationStore:
    """Asyncio-safe in-memory TTL store and WebSocket room pub/sub for live trip locations."""

    def __init__(self) -> None:
        self._lock = asyncio.Lock()
        self._rooms: dict[str, set[WebSocket]] = defaultdict(set)
        self._memory_members: dict[str, dict[str, tuple[float, dict[str, Any]]]] = defaultdict(dict)
        self._last_persisted_at: dict[tuple[str, str], float] = {}
        self._last_eta_at: dict[tuple[str, str], float] = {}
        self._last_separation_at: dict[tuple[str, str], float] = {}

    def register(self, trip_id: str, ws: WebSocket) -> None:
        self._rooms[trip_id].add(ws)

    def unregister(self, trip_id: str, ws: WebSocket) -> None:
        self._rooms[trip_id].discard(ws)

    async def set_member_location(
        self,
        trip_id: str,
        user_id: str,
        payload: dict[str, Any],
        settings: Settings | None = None,
    ) -> bool:
        expires_at = time.monotonic() + LOCATION_TTL_SECONDS
        async with self._lock:
            previous = self._memory_members[trip_id].get(user_id)
            if previous and previous[0] > time.monotonic():
                if datetime.fromisoformat(previous[1]["ts"]) >= datetime.fromisoformat(payload["ts"]):
                    return False
            self._memory_members[trip_id][user_id] = (expires_at, payload)
            return True

    async def get_snapshot(
        self,
        trip_id: str,
        settings: Settings | None = None,
    ) -> list[dict[str, Any]]:
        now = time.monotonic()
        async with self._lock:
            members = self._memory_members.get(trip_id, {})
            expired = [uid for uid, (exp, _) in members.items() if exp <= now]
            for uid in expired:
                members.pop(uid, None)
            return [data for (_, data) in members.values()]

    def should_persist_sample(self, trip_id: str, user_id: str) -> bool:
        now = time.monotonic()
        key = (trip_id, user_id)
        last = self._last_persisted_at.get(key)
        if last is None or (now - last) >= DOWNSAMPLE_SECONDS:
            self._last_persisted_at[key] = now
            return True
        return False

    def should_refresh_eta(self, trip_id: str, user_id: str) -> bool:
        now = time.monotonic()
        key = (trip_id, user_id)
        last = self._last_eta_at.get(key)
        if last is None or (now - last) >= 30.0:
            self._last_eta_at[key] = now
            return True
        return False

    def should_emit_separation(self, trip_id: str, user_id: str) -> bool:
        now = time.monotonic()
        key = (trip_id, user_id)
        last = self._last_separation_at.get(key)
        if last is None or (now - last) >= 30.0:
            self._last_separation_at[key] = now
            return True
        return False

    async def broadcast(
        self,
        trip_id: str,
        event: dict[str, Any],
        settings: Settings | None = None,
        exclude: WebSocket | None = None,
    ) -> None:
        sockets = list(self._rooms.get(trip_id, set()))
        dead: list[WebSocket] = []
        for ws in sockets:
            if ws is exclude:
                continue
            try:
                await asyncio.wait_for(ws.send_json(event), timeout=2.0)
            except Exception:
                dead.append(ws)
        for ws in dead:
            self.unregister(trip_id, ws)


location_store = LiveLocationStore()
