import asyncio
import json
import logging
import time
from collections import defaultdict
from typing import Any
from fastapi import WebSocket
from app.core.config import Settings

logger = logging.getLogger("waysync.locations")
LOCATION_TTL_SECONDS = 300
DOWNSAMPLE_SECONDS = 15.0


class LiveLocationStore:
    """Stores live trip member locations in Redis (5-min TTL) with an in-memory fallback."""

    def __init__(self) -> None:
        self._rooms: dict[str, set[WebSocket]] = defaultdict(set)
        self._memory_members: dict[str, dict[str, tuple[float, dict[str, Any]]]] = defaultdict(dict)
        self._last_persisted_at: dict[tuple[str, str], float] = {}
        self._last_eta_at: dict[tuple[str, str], float] = {}
        self._last_separation_at: dict[tuple[str, str], float] = {}
        self._redis = None
        self._redis_checked = False

    async def _get_redis(self, settings: Settings):
        if self._redis_checked:
            return self._redis
        self._redis_checked = True
        try:
            import redis.asyncio as aioredis

            client = aioredis.from_url(settings.redis_url, socket_connect_timeout=0.3)
            await client.ping()
            self._redis = client
        except Exception:
            self._redis = None
        return self._redis

    def register(self, trip_id: str, ws: WebSocket) -> None:
        self._rooms[trip_id].add(ws)

    def unregister(self, trip_id: str, ws: WebSocket) -> None:
        self._rooms[trip_id].discard(ws)

    async def set_member_location(
        self,
        trip_id: str,
        user_id: str,
        payload: dict[str, Any],
        settings: Settings,
    ) -> None:
        key = f"trip:{trip_id}:member:{user_id}"
        expires_at = time.monotonic() + LOCATION_TTL_SECONDS
        self._memory_members[trip_id][user_id] = (expires_at, payload)

        client = await self._get_redis(settings)
        if client is not None:
            try:
                await client.setex(key, LOCATION_TTL_SECONDS, json.dumps(payload))
            except Exception:
                logger.debug("Redis setex failed; using in-memory state")

    async def get_snapshot(self, trip_id: str, settings: Settings) -> list[dict[str, Any]]:
        now = time.monotonic()
        members = self._memory_members.get(trip_id, {})
        expired = [uid for uid, (exp, _) in members.items() if exp <= now]
        for uid in expired:
            members.pop(uid, None)

        client = await self._get_redis(settings)
        if client is not None:
            try:
                keys = await client.keys(f"trip:{trip_id}:member:*")
                if keys:
                    raw_values = await client.mget(keys)
                    out = []
                    for raw in raw_values:
                        if raw is not None:
                            out.append(json.loads(raw))
                    return out
            except Exception:
                pass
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
        settings: Settings,
        exclude: WebSocket | None = None,
    ) -> None:
        client = await self._get_redis(settings)
        if client is not None:
            try:
                await client.publish(f"trip:{trip_id}:events", json.dumps(event))
            except Exception:
                pass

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
