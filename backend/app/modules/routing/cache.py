import json
import time
from dataclasses import asdict
from app.core.config import Settings
from app.modules.routing.provider import GeoCoord, RouteCandidate


class RouteCache:
    """Caches route-options responses in Redis (10-min TTL) with an in-memory fallback."""

    TTL_SECONDS = 600

    def __init__(self) -> None:
        self._memory: dict[str, tuple[float, list[dict]]] = {}
        self._redis = None
        self._redis_checked = False

    def make_key(
        self,
        origin: GeoCoord,
        destination: GeoCoord,
        mode: str,
        avoid_tolls: bool,
    ) -> str:
        return (
            f"route:{round(origin.lat, 3)},{round(origin.lng, 3)}:"
            f"{round(destination.lat, 3)},{round(destination.lng, 3)}:"
            f"{mode.upper()}:tolls={int(avoid_tolls)}"
        )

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

    async def get(self, key: str, settings: Settings) -> list[RouteCandidate] | None:
        client = await self._get_redis(settings)
        if client is not None:
            try:
                raw = await client.get(key)
                if raw is not None:
                    items = json.loads(raw)
                    return [RouteCandidate(**item) for item in items]
            except Exception:
                pass

        entry = self._memory.get(key)
        if entry is None:
            return None
        exp, items = entry
        if exp <= time.monotonic():
            self._memory.pop(key, None)
            return None
        return [RouteCandidate(**item) for item in items]

    async def set(self, key: str, routes: list[RouteCandidate], settings: Settings) -> None:
        serialized = [asdict(r) for r in routes]
        self._memory[key] = (time.monotonic() + self.TTL_SECONDS, serialized)

        client = await self._get_redis(settings)
        if client is not None:
            try:
                await client.setex(key, self.TTL_SECONDS, json.dumps(serialized))
            except Exception:
                pass


route_cache = RouteCache()
