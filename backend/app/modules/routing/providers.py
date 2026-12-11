import math
from uuid import uuid4
import httpx
from app.core.config import Settings
from app.modules.routing.provider import (
    EtaResult,
    GeoCoord,
    RouteCandidate,
    RouteStep,
    RoutingProvider,
    decode_polyline,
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


def _build_synthetic_steps(
    waypoints: list[GeoCoord],
    total_distance_m: int,
    total_duration_s: int,
    route_name: str,
    mode: str,
) -> list[RouteStep]:
    if len(waypoints) < 2:
        return []
    segment_count = len(waypoints) - 1
    maneuvers = ["DEPART", "TURN_RIGHT", "KEEP_LEFT", "ROUNDABOUT", "TURN_LEFT", "ARRIVE"]
    road_names = [
        route_name.removeprefix("Via ").strip() or "Main Corridor",
        "Station Link Rd",
        "Bypass Junction",
        "Khopoli Exit",
        "Ghat Approach Rd",
        "Destination",
    ]
    steps: list[RouteStep] = []
    for i in range(segment_count):
        start = waypoints[i]
        end = waypoints[i + 1]
        is_first = i == 0
        is_last = i == segment_count - 1
        maneuver = "DEPART" if is_first else ("ARRIVE" if is_last else maneuvers[i % (len(maneuvers) - 1) or 1])
        road = road_names[i % len(road_names)]
        if is_first:
            verb = "Walk" if mode.upper() == "WALKING" else ("Ride" if mode.upper() in {"MOTORCYCLE", "BICYCLE"} else "Drive")
            instruction = f"{verb} southeast toward {road}"
        elif is_last:
            instruction = "Arrive at your destination"
        elif maneuver == "TURN_LEFT":
            instruction = f"Turn left onto {road}"
        elif maneuver == "TURN_RIGHT":
            instruction = f"Turn right onto {road}"
        elif maneuver == "KEEP_LEFT":
            instruction = f"Keep left to stay on {road}"
        elif maneuver == "ROUNDABOUT":
            instruction = f"At the roundabout, take the 2nd exit onto {road}"
        else:
            instruction = f"Continue onto {road}"

        dist = max(50, total_distance_m // segment_count)
        dur = max(15, total_duration_s // segment_count)
        steps.append(
            RouteStep(
                step_index=i,
                instruction=instruction,
                maneuver=maneuver,
                distance_m=dist,
                duration_s=dur,
                start_lat=start.lat,
                start_lng=start.lng,
                end_lat=end.lat,
                end_lng=end.lng,
            )
        )
    return steps


def _interpolate_waypoints(origin: GeoCoord, mid: GeoCoord, destination: GeoCoord) -> list[GeoCoord]:
    q1 = GeoCoord((origin.lat + mid.lat) / 2.0, (origin.lng + mid.lng) / 2.0)
    q3 = GeoCoord((mid.lat + destination.lat) / 2.0, (mid.lng + destination.lng) / 2.0)
    return [origin, q1, mid, q3, destination]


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
        direct_pts = _interpolate_waypoints(origin, GeoCoord(mid_lat, mid_lng), destination)
        direct_poly = encode_polyline(direct_pts)

        scenic_dist = int(straight_m * 1.32)
        scenic_dur = max(360, int(scenic_dist / (speed * 0.94)))
        scenic_pts = _interpolate_waypoints(origin, GeoCoord(mid_lat + 0.025, mid_lng + 0.02), destination)
        scenic_poly = encode_polyline(scenic_pts)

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
                steps=_build_synthetic_steps(direct_pts, direct_dist, direct_dur, "Via Old Mumbai-Pune Highway", m),
            )
        ]

        if m == "CAR" and not avoid_tolls:
            toll_dist = int(straight_m * 1.24)
            toll_dur = max(280, int(toll_dist / (speed * 1.12)))
            toll_pts = _interpolate_waypoints(origin, GeoCoord(mid_lat - 0.018, mid_lng - 0.015), destination)
            toll_poly = encode_polyline(toll_pts)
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
                    steps=_build_synthetic_steps(toll_pts, toll_dist, toll_dur, "Via Expressway", m),
                )
            )

        scenic_name = "Via Khopoli bypass" if m != "WALKING" else "Scenic trail"
        candidates.append(
            RouteCandidate(
                id=f"rt-{uuid4().hex[:8]}",
                name=scenic_name,
                mode=m,
                provider="fallback",
                polyline=scenic_poly,
                distance_m=scenic_dist,
                duration_s=scenic_dur,
                has_tolls=False,
                steps=_build_synthetic_steps(scenic_pts, scenic_dist, scenic_dur, scenic_name, m),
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
            "X-Goog-FieldMask": (
                "routes.duration,routes.distanceMeters,routes.polyline.encodedPolyline,routes.description,"
                "routes.legs.steps.navigationInstruction,routes.legs.steps.distanceMeters,"
                "routes.legs.steps.staticDuration,routes.legs.steps.startLocation,routes.legs.steps.endLocation"
            ),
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
            steps: list[RouteStep] = []
            step_idx = 0
            for leg in item.get("legs", []):
                for st in leg.get("steps", []):
                    nav = st.get("navigationInstruction", {})
                    s_loc = st.get("startLocation", {}).get("latLng", {})
                    e_loc = st.get("endLocation", {}).get("latLng", {})
                    s_dur = str(st.get("staticDuration", "0s")).rstrip("s") or "0"
                    steps.append(
                        RouteStep(
                            step_index=step_idx,
                            instruction=nav.get("instructions") or "Continue",
                            maneuver=nav.get("maneuver") or ("DEPART" if step_idx == 0 else "STRAIGHT"),
                            distance_m=int(st.get("distanceMeters", 0)),
                            duration_s=int(float(s_dur)),
                            start_lat=float(s_loc.get("latitude", origin.lat)),
                            start_lng=float(s_loc.get("longitude", origin.lng)),
                            end_lat=float(e_loc.get("latitude", destination.lat)),
                            end_lng=float(e_loc.get("longitude", destination.lng)),
                        )
                    )
                    step_idx += 1

            poly = item.get("polyline", {}).get("encodedPolyline", "")
            dist_m = int(item.get("distanceMeters", 0))
            dur_s = int(float(dur_str))
            if not steps and poly:
                pts = decode_polyline(poly)
                steps = _build_synthetic_steps(pts, dist_m, dur_s, item.get("description") or "Route", mode)

            out.append(
                RouteCandidate(
                    id=f"google-{uuid4().hex[:8]}",
                    name=item.get("description") or f"Route {idx + 1}",
                    mode=mode,
                    provider="google",
                    polyline=poly,
                    distance_m=dist_m,
                    duration_s=dur_s,
                    has_tolls=not avoid_tolls and idx == 1,
                    note=note,
                    steps=steps,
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
            ors_maneuver_map = {
                0: "TURN_LEFT",
                1: "TURN_RIGHT",
                2: "TURN_SHARP_LEFT",
                3: "TURN_SHARP_RIGHT",
                4: "KEEP_LEFT",
                5: "KEEP_RIGHT",
                6: "STRAIGHT",
                7: "ROUNDABOUT",
                8: "ROUNDABOUT",
                10: "ARRIVE",
                11: "DEPART",
            }
            out: list[RouteCandidate] = []
            for idx, rt in enumerate(data.get("routes", [])):
                summary = rt.get("summary", {})
                poly = rt.get("geometry", "")
                pts = decode_polyline(poly) if poly else [origin, destination]
                steps: list[RouteStep] = []
                for seg in rt.get("segments", []):
                    for step_idx, st in enumerate(seg.get("steps", [])):
                        wp = st.get("way_points", [0, len(pts) - 1])
                        start_pt = pts[min(wp[0], len(pts) - 1)]
                        end_pt = pts[min(wp[-1], len(pts) - 1)]
                        steps.append(
                            RouteStep(
                                step_index=len(steps),
                                instruction=st.get("instruction") or "Continue",
                                maneuver=ors_maneuver_map.get(st.get("type", 6), "STRAIGHT"),
                                distance_m=int(st.get("distance", 0)),
                                duration_s=int(st.get("duration", 0)),
                                start_lat=start_pt.lat,
                                start_lng=start_pt.lng,
                                end_lat=end_pt.lat,
                                end_lng=end_pt.lng,
                            )
                        )
                dist_m = int(summary.get("distance", 0))
                dur_s = int(summary.get("duration", 0))
                if not steps:
                    steps = _build_synthetic_steps(pts, dist_m, dur_s, f"Route {idx + 1}", m)
                out.append(
                    RouteCandidate(
                        id=f"ors-{uuid4().hex[:8]}",
                        name=f"Route {idx + 1}",
                        mode=m,
                        provider="ors",
                        polyline=poly,
                        distance_m=dist_m,
                        duration_s=dur_s,
                        has_tolls=False,
                        note=note,
                        steps=steps,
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
