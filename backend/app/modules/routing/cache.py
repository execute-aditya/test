import asyncio
import time
from dataclasses import asdict
from app.core.config import Settings
from app.modules.routing.provider import GeoCoord, RouteCandidate, RouteStep


class RouteCache:
    """Asyncio-safe in-memory TTL cache for route-options responses."""

    TTL_SECONDS = 600

    def __init__(self) -> None:
        self._lock = asyncio.Lock()
        self._memory: dict[str, tuple[float, list[dict]]] = {}

    def make_key(
        self,
        origin: GeoCoord,
        destination: GeoCoord,
        mode: str,
        avoid_tolls: bool,
        waypoints: list[GeoCoord] | None = None,
    ) -> str:
        wp_part = ";".join(f"{round(w.lat, 3)},{round(w.lng, 3)}" for w in (waypoints or []))
        return (
            f"route:{round(origin.lat, 3)},{round(origin.lng, 3)}:"
            f"{wp_part}:"
            f"{round(destination.lat, 3)},{round(destination.lng, 3)}:"
            f"{mode.upper()}:tolls={int(avoid_tolls)}"
        )

    async def get(self, key: str, settings: Settings | None = None) -> list[RouteCandidate] | None:
        async with self._lock:
            entry = self._memory.get(key)
            if entry is None:
                return None
            exp, items = entry
            if exp <= time.monotonic():
                self._memory.pop(key, None)
                return None
            return [
                RouteCandidate(
                    **{k: v for k, v in item.items() if k != "steps"},
                    steps=[RouteStep(**s) for s in item.get("steps", [])],
                )
                for item in items
            ]

    async def set(
        self,
        key: str,
        routes: list[RouteCandidate],
        settings: Settings | None = None,
    ) -> None:
        serialized = [asdict(r) for r in routes]
        async with self._lock:
            self._memory[key] = (time.monotonic() + self.TTL_SECONDS, serialized)


route_cache = RouteCache()
