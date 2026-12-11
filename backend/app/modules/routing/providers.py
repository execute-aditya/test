import math
from uuid import uuid4
import httpx
from app.core.config import Settings
from app.modules.routing.provider import (
    EtaResult,
    GeoCoord,
    RouteCandidate,
    RoutingProvider,
    encode_polyline,
)


def geodesic_meters(a: GeoCoord, b: GeoCoord) -> float:
    r = 6_371_000.0
    d_lat = math.radians(b.lat - a.lat)
    d_lng = math.radians(b.lng - a.lng)
    h = (
        math.sin(d_lat / 2) ** 2
        + math.cos(math.radians(a.lat)) * math.cos(math.radians(b.lat)) * math.sin(d_lng / 2) ** 2
    )
    return 2 * r * math.atan2(math.sqrt(h), math.sqrt(1 - h))


def _haversine_meters(a: GeoCoord, b: GeoCoord) -> int:
    return max(500, int(geodesic_meters(a, b)))


def _speed_mps(mode: str) -> float:
    return {
        "MOTORCYCLE": 13.5,
        "CAR": 14.5,
        "BICYCLE": 5.2,
        "WALKING": 1.4,
    }.get(mode.upper(), 12.0)


class FallbackRoutingProvider(RoutingProvider):
    """Deterministic multi-route generator calibrated per travel mode."""

    async def get_routes(
        self,
        origin: GeoCoord,
        destination: GeoCoord,
        mode: str,
        avoid_tolls: bool = False,
    ) -> list[RouteCandidate]:
        m = mode.upper()
        straight_m = _haversine_meters(origin, destination)
        speed = _speed_mps(m)
        mid_lat = (origin.lat + destination.lat) / 2.0
        mid_lng = (origin.lng + destination.lng) / 2.0

        direct_dist = int(straight_m * 1.18)
        direct_dur = max(300, int(direct_dist / speed))
        direct_poly = encode_polyline(
            [origin, GeoCoord(mid_lat, mid_lng), destination]
        )

        scenic_dist = int(straight_m * 1.32)
        scenic_dur = max(360, int(scenic_dist / (speed * 0.94)))
        scenic_poly = encode_polyline(
            [origin, GeoCoord(mid_lat + 0.025, mid_lng + 0.02), destination]
        )

        candidates = [
            RouteCandidate(
                id=f"rt-{uuid4().hex[:8]}",
                name="Via Old Mumbai-Pune Highway",
                mode=m,
                provider="fallback",
                polyline=direct_poly,
                distance_m=direct_dist,
                duration_s=direct_dur,
                has_tolls=False,
            )
        ]

        if m == "CAR" and not avoid_tolls:
            toll_dist = int(straight_m * 1.24)
            toll_dur = max(280, int(toll_dist / (speed * 1.12)))
            toll_poly = encode_polyline(
                [origin, GeoCoord(mid_lat - 0.018, mid_lng - 0.015), destination]
            )
            candidates.append(
                RouteCandidate(
                    id=f"rt-{uuid4().hex[:8]}",
                    name="Via Expressway",
                    mode=m,
                    provider="fallback",
                    polyline=toll_poly,
                    distance_m=toll_dist,
                    duration_s=toll_dur,
                    has_tolls=True,
                )
            )

        candidates.append(
            RouteCandidate(
                id=f"rt-{uuid4().hex[:8]}",
                name="Via Khopoli bypass" if m != "WALKING" else "Scenic trail",
                mode=m,
                provider="fallback",
                polyline=scenic_poly,
                distance_m=scenic_dist,
                duration_s=scenic_dur,
                has_tolls=False,
            )
        )
        return candidates

    async def get_eta(self, origin: GeoCoord, destination: GeoCoord, mode: str) -> EtaResult:
        routes = await self.get_routes(origin, destination, mode, avoid_tolls=False)
        fastest = min(routes, key=lambda r: r.duration_s)
        return EtaResult(distance_m=fastest.distance_m, duration_s=fastest.duration_s, provider="fallback")


class GoogleRoutesProvider(RoutingProvider):
    """Google Routes API (computeRoutes) provider with transparent TWO_WHEELER -> DRIVE fallback."""

    def __init__(self, api_key: str, fallback: FallbackRoutingProvider) -> None:
        self._api_key = api_key
        self._fallback = fallback

    async def get_routes(
        self,
        origin: GeoCoord,
        destination: GeoCoord,
        mode: str,
        avoid_tolls: bool = False,
    ) -> list[RouteCandidate]:
        if not self._api_key:
            return await self._fallback.get_routes(origin, destination, mode, avoid_tolls)

        m = mode.upper()
        google_mode = {
            "MOTORCYCLE": "TWO_WHEELER",
            "CAR": "DRIVE",
            "BICYCLE": "BICYCLE",
            "WALKING": "WALK",
        }.get(m, "DRIVE")

        try:
            return await self._call_compute_routes(origin, destination, m, google_mode, avoid_tolls, note=None)
        except Exception:
            if google_mode == "TWO_WHEELER":
                try:
                    return await self._call_compute_routes(
                        origin,
                        destination,
                        m,
                        "DRIVE",
                        avoid_tolls,
                        note="Motorcycle uses the car profile in this region.",
                    )
                except Exception:
                    pass
            return await self._fallback.get_routes(origin, destination, mode, avoid_tolls)

    async def _call_compute_routes(
        self,
        origin: GeoCoord,
        destination: GeoCoord,
        mode: str,
        google_mode: str,
        avoid_tolls: bool,
        note: str | None,
    ) -> list[RouteCandidate]:
        body = {
            "origin": {"location": {"latLng": {"latitude": origin.lat, "longitude": origin.lng}}},
            "destination": {"location": {"latLng": {"latitude": destination.lat, "longitude": destination.lng}}},
            "travelMode": google_mode,
            "computeAlternativeRoutes": True,
            "routeModifiers": {"avoidTolls": avoid_tolls},
        }
        headers = {
            "X-Goog-Api-Key": self._api_key,
            "X-Goog-FieldMask": "routes.duration,routes.distanceMeters,routes.polyline.encodedPolyline,routes.description",
        }
        async with httpx.AsyncClient(timeout=8.0) as client:
            resp = await client.post(
                "https://routes.googleapis.com/directions/v2:computeRoutes",
                json=body,
                headers=headers,
            )
            resp.raise_for_status()
            data = resp.json()

        routes = data.get("routes", [])
        if not routes:
            raise ValueError("No routes returned")
        out: list[RouteCandidate] = []
        for idx, item in enumerate(routes):
            dur_str = str(item.get("duration", "0s")).rstrip("s")
            out.append(
                RouteCandidate(
                    id=f"google-{uuid4().hex[:8]}",
                    name=item.get("description") or f"Route {idx + 1}",
                    mode=mode,
                    provider="google",
                    polyline=item.get("polyline", {}).get("encodedPolyline", ""),
                    distance_m=int(item.get("distanceMeters", 0)),
                    duration_s=int(float(dur_str)),
                    has_tolls=not avoid_tolls and idx == 1,
                    note=note,
                )
            )
        return out

    async def get_eta(self, origin: GeoCoord, destination: GeoCoord, mode: str) -> EtaResult:
        routes = await self.get_routes(origin, destination, mode)
        fastest = min(routes, key=lambda r: r.duration_s)
        return EtaResult(
            distance_m=fastest.distance_m,
            duration_s=fastest.duration_s,
            provider=fastest.provider,
            note=fastest.note,
        )


class OpenRouteServiceProvider(RoutingProvider):
    """OpenRouteService directions provider."""

    def __init__(self, api_key: str, fallback: FallbackRoutingProvider) -> None:
        self._api_key = api_key
        self._fallback = fallback

    async def get_routes(
        self,
        origin: GeoCoord,
        destination: GeoCoord,
        mode: str,
        avoid_tolls: bool = False,
    ) -> list[RouteCandidate]:
        if not self._api_key:
            return await self._fallback.get_routes(origin, destination, mode, avoid_tolls)

        m = mode.upper()
        profile = {
            "MOTORCYCLE": "driving-car",
            "CAR": "driving-car",
            "BICYCLE": "cycling-regular",
            "WALKING": "foot-walking",
        }.get(m, "driving-car")
        note = "Motorcycle uses the car profile in OpenRouteService." if m == "MOTORCYCLE" else None

        body: dict = {
            "coordinates": [[origin.lng, origin.lat], [destination.lng, destination.lat]],
            "alternative_routes": {"target_count": 2},
        }
        if avoid_tolls and profile == "driving-car":
            body["options"] = {"avoid_features": ["tollways"]}

        try:
            async with httpx.AsyncClient(timeout=8.0) as client:
                resp = await client.post(
                    f"https://api.openrouteservice.org/v2/directions/{profile}/json",
                    json=body,
                    headers={"Authorization": self._api_key},
                )
                resp.raise_for_status()
                data = resp.json()
            out: list[RouteCandidate] = []
            for idx, rt in enumerate(data.get("routes", [])):
                summary = rt.get("summary", {})
                out.append(
                    RouteCandidate(
                        id=f"ors-{uuid4().hex[:8]}",
                        name=f"Route {idx + 1}",
                        mode=m,
                        provider="ors",
                        polyline=rt.get("geometry", ""),
                        distance_m=int(summary.get("distance", 0)),
                        duration_s=int(summary.get("duration", 0)),
                        has_tolls=False,
                        note=note,
                    )
                )
            if out:
                return out
        except Exception:
            pass
        return await self._fallback.get_routes(origin, destination, mode, avoid_tolls)

    async def get_eta(self, origin: GeoCoord, destination: GeoCoord, mode: str) -> EtaResult:
        routes = await self.get_routes(origin, destination, mode)
        fastest = min(routes, key=lambda r: r.duration_s)
        return EtaResult(
            distance_m=fastest.distance_m,
            duration_s=fastest.duration_s,
            provider=fastest.provider,
            note=fastest.note,
        )


def build_routing_provider(settings: Settings) -> RoutingProvider:
    fallback = FallbackRoutingProvider()
    choice = settings.routing_provider.lower().strip()
    if choice == "google" and settings.google_routes_api_key:
        return GoogleRoutesProvider(settings.google_routes_api_key, fallback)
    if choice == "ors" and settings.ors_api_key:
        return OpenRouteServiceProvider(settings.ors_api_key, fallback)
    return fallback
