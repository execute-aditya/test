from dataclasses import dataclass, field
from typing import Protocol


@dataclass(frozen=True)
class GeoCoord:
    lat: float
    lng: float


@dataclass(frozen=True)
class RouteStep:
    step_index: int
    instruction: str
    maneuver: str
    distance_m: int
    duration_s: int
    start_lat: float
    start_lng: float
    end_lat: float
    end_lng: float


@dataclass(frozen=True)
class TrafficSegment:
    start_lat: float
    start_lng: float
    end_lat: float
    end_lng: float
    level: str  # GREEN, AMBER, RED
    speed_kmh: float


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
    steps: list[RouteStep] = field(default_factory=list)
    traffic_segments: list[TrafficSegment] = field(default_factory=list)
    traffic_summary: str | None = None
    traffic_delay_s: int = 0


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
        waypoints: list[GeoCoord] | None = None,
        waypoint_labels: list[str] | None = None,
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


def decode_polyline(encoded: str) -> list[GeoCoord]:
    """Decode Google Encoded Polyline Algorithm Format into GeoCoords."""
    coords: list[GeoCoord] = []
    index = 0
    lat = 0
    lng = 0
    length = len(encoded)
    while index < length:
        for is_lng in (False, True):
            shift = 0
            result = 0
            while index < length:
                b = ord(encoded[index]) - 63
                index += 1
                result |= (b & 0x1F) << shift
                shift += 5
                if b < 0x20:
                    break
            delta = ~(result >> 1) if (result & 1) else (result >> 1)
            if is_lng:
                lng += delta
            else:
                lat += delta
        coords.append(GeoCoord(lat=lat / 1e5, lng=lng / 1e5))
    return coords
