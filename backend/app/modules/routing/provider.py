from dataclasses import dataclass
from typing import Protocol


@dataclass(frozen=True)
class GeoCoord:
    lat: float
    lng: float


@dataclass(frozen=True)
class RouteCandidate:
    id: str
    name: str
    mode: str
    provider: str
    polyline: str
    distance_m: int
    duration_s: int
    has_tolls: bool = False
    note: str | None = None


@dataclass(frozen=True)
class EtaResult:
    distance_m: int
    duration_s: int
    provider: str
    note: str | None = None


class RoutingProvider(Protocol):
    async def get_routes(
        self,
        origin: GeoCoord,
        destination: GeoCoord,
        mode: str,
        avoid_tolls: bool = False,
    ) -> list[RouteCandidate]: ...

    async def get_eta(
        self,
        origin: GeoCoord,
        destination: GeoCoord,
        mode: str,
    ) -> EtaResult: ...


def encode_polyline(points: list[GeoCoord]) -> str:
    """Google Encoded Polyline Algorithm Format."""
    result: list[str] = []
    prev_lat = 0
    prev_lng = 0
    for pt in points:
        lat_e5 = round(pt.lat * 1e5)
        lng_e5 = round(pt.lng * 1e5)
        for delta in (lat_e5 - prev_lat, lng_e5 - prev_lng):
            val = ~(delta << 1) if delta < 0 else (delta << 1)
            while val >= 0x20:
                result.append(chr((0x20 | (val & 0x1F)) + 63))
                val >>= 5
            result.append(chr(val + 63))
        prev_lat = lat_e5
        prev_lng = lng_e5
    return "".join(result)
