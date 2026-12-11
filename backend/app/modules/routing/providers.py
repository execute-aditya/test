import asyncio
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
    TrafficSegment,
    decode_polyline,
    encode_polyline,
)


ROUTING_TIMEOUT_SECONDS = 2.5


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
        "Highway Exit",
        "Mountain Approach Rd",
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

    async def _build_candidate(
        self,
        name: str,
        mode: str,
        pts: list[GeoCoord],
        dist_m: int,
        dur_s: int,
        has_tolls: bool,
    ) -> RouteCandidate:
        return RouteCandidate(
            id=f"rt-{uuid4().hex[:8]}",
            name=name,
            mode=mode,
            provider="fallback",
            polyline=encode_polyline(pts),
            distance_m=dist_m,
            duration_s=dur_s,
            has_tolls=has_tolls,
            steps=_build_synthetic_steps(pts, dist_m, dur_s, name, mode),
        )

    async def get_routes(
        self,
        origin: GeoCoord,
        destination: GeoCoord,
        mode: str,
        avoid_tolls: bool = False,
        waypoints: list[GeoCoord] | None = None,
        waypoint_labels: list[str] | None = None,
    ) -> list[RouteCandidate]:
        m = mode.upper()
        pts_chain = [origin, *(waypoints or []), destination]
        straight_m = sum(
            _haversine_meters(pts_chain[i], pts_chain[i + 1])
            for i in range(len(pts_chain) - 1)
        )
        speed = _speed_mps(m)
        mid_lat = (origin.lat + destination.lat) / 2.0
        mid_lng = (origin.lng + destination.lng) / 2.0

        direct_dist = int(straight_m * 1.18)
        direct_dur = max(300, int(direct_dist / speed))
        if waypoints:
            direct_pts = pts_chain
        else:
            direct_pts = _interpolate_waypoints(origin, GeoCoord(mid_lat, mid_lng), destination)

        scenic_dist = int(straight_m * 1.32)
        scenic_dur = max(360, int(scenic_dist / (speed * 0.94)))
        scenic_pts = (
            [origin, *(waypoints or []), destination]
            if waypoints
            else _interpolate_waypoints(origin, GeoCoord(mid_lat + 0.025, mid_lng + 0.02), destination)
        )
        scenic_name = "Shortest / Alternate" if m != "WALKING" else "Scenic trail"

        tasks = [
            self._build_candidate("Fastest route", m, direct_pts, direct_dist, direct_dur, False),
        ]
        if m == "CAR" and not avoid_tolls and not waypoints:
            toll_dist = int(straight_m * 1.24)
            toll_dur = max(280, int(toll_dist / (speed * 1.12)))
            toll_pts = _interpolate_waypoints(origin, GeoCoord(mid_lat - 0.018, mid_lng - 0.015), destination)
            tasks.append(
                self._build_candidate("No Toll / Secondary", m, toll_pts, toll_dist, toll_dur, True),
            )
        tasks.append(
            self._build_candidate(scenic_name, m, scenic_pts, scenic_dist, scenic_dur, False),
        )
        return list(await asyncio.gather(*tasks))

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
        waypoints: list[GeoCoord] | None = None,
        waypoint_labels: list[str] | None = None,
    ) -> list[RouteCandidate]:
        if not self._api_key:
            return await self._fallback.get_routes(origin, destination, mode, avoid_tolls, waypoints, waypoint_labels)

        m = mode.upper()
        google_mode = {
            "MOTORCYCLE": "TWO_WHEELER",
            "CAR": "DRIVE",
            "BICYCLE": "BICYCLE",
            "WALKING": "WALK",
        }.get(m, "DRIVE")

        try:
            # HTTPX timeouts apply per phase. Bound the entire request including any profile retry.
            async with asyncio.timeout(ROUTING_TIMEOUT_SECONDS):
                try:
                    return await self._call_compute_routes(origin, destination, m, google_mode, avoid_tolls, note=None)
                except (httpx.HTTPStatusError, ValueError) as exc:
                    if google_mode != "TWO_WHEELER":
                        raise
                    if isinstance(exc, httpx.HTTPStatusError) and exc.response.status_code != 400:
                        raise
                    return await self._call_compute_routes(
                        origin,
                        destination,
                        m,
                        "DRIVE",
                        avoid_tolls,
                        note="Motorcycle uses the car profile in this region.",
                    )
        except Exception:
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
        async with httpx.AsyncClient(timeout=ROUTING_TIMEOUT_SECONDS) as client:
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
        waypoints: list[GeoCoord] | None = None,
        waypoint_labels: list[str] | None = None,
    ) -> list[RouteCandidate]:
        if not self._api_key:
            return await self._fallback.get_routes(origin, destination, mode, avoid_tolls, waypoints, waypoint_labels)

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
            async with (
                asyncio.timeout(ROUTING_TIMEOUT_SECONDS),
                httpx.AsyncClient(timeout=ROUTING_TIMEOUT_SECONDS) as client,
            ):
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


OSRM_TIMEOUT_SECONDS = 4.0


class OSRMProvider(RoutingProvider):
    """Free, keyless road-snapped routing via public OSRM."""

    def __init__(self, fallback: FallbackRoutingProvider) -> None:
        self._fallback = fallback

    @staticmethod
    def _map_maneuver(m_type: str, modifier: str) -> str:
        t = (m_type or "").lower()
        mod = (modifier or "").lower()
        if t == "depart":
            return "DEPART"
        if t == "arrive":
            return "ARRIVE"
        if t in {"roundabout", "rotary", "roundabout turn"}:
            return "ROUNDABOUT"
        if "left" in mod:
            return "KEEP_LEFT" if "slight" in mod else "TURN_LEFT"
        if "right" in mod:
            return "KEEP_RIGHT" if "slight" in mod else "TURN_RIGHT"
        return "STRAIGHT"

    @staticmethod
    def _format_road_name(name: str | None, ref: str | None) -> str:
        clean_name = (name or "").strip()
        clean_ref = (ref or "").strip()
        if clean_name.lower() in {"unnamed road", "unnamed"}:
            clean_name = ""
        if clean_name and clean_ref and clean_ref not in clean_name:
            return f"{clean_name} ({clean_ref})"
        return clean_name or clean_ref

    @staticmethod
    def _ordinal(n: int) -> str:
        if 10 <= (n % 100) <= 20:
            suffix = "th"
        else:
            suffix = {1: "st", 2: "nd", 3: "rd"}.get(n % 10, "th")
        return f"{n}{suffix}"

    @staticmethod
    def _format_instruction(maneuver: str, road: str, exit_num: int | None = None) -> str:
        street = road.strip() or "the road"
        if maneuver == "DEPART":
            return f"Head onto {street}"
        if maneuver == "ARRIVE":
            return "Arrive at your destination"
        if maneuver == "TURN_LEFT":
            return f"Turn left onto {street}"
        if maneuver == "TURN_RIGHT":
            return f"Turn right onto {street}"
        if maneuver == "KEEP_LEFT":
            return f"Keep left onto {street}"
        if maneuver == "KEEP_RIGHT":
            return f"Keep right onto {street}"
        if maneuver == "ROUNDABOUT":
            if exit_num and exit_num > 0:
                return f"Take the {OSRMProvider._ordinal(exit_num)} exit at the roundabout onto {street}"
            return f"At the roundabout, take exit onto {street}"
        return f"Continue onto {street}"

    async def get_routes(
        self,
        origin: GeoCoord,
        destination: GeoCoord,
        mode: str,
        avoid_tolls: bool = False,
        waypoints: list[GeoCoord] | None = None,
        waypoint_labels: list[str] | None = None,
    ) -> list[RouteCandidate]:
        m = mode.upper()
        profile = {
            "BICYCLE": "cycling",
            "WALKING": "foot",
        }.get(m, "driving")
        all_points = [origin, *(waypoints or []), destination]
        coords_str = ";".join(f"{pt.lng},{pt.lat}" for pt in all_points)
        url = (
            f"https://router.project-osrm.org/route/v1/{profile}/"
            f"{coords_str}"
            "?overview=full&geometries=polyline&steps=true&alternatives=true&annotations=speed,duration,distance"
        )
        try:
            async with httpx.AsyncClient(timeout=OSRM_TIMEOUT_SECONDS) as client:
                resp = await client.get(url)
                resp.raise_for_status()
                data = resp.json()

            routes = data.get("routes", [])
            if not routes:
                raise ValueError("No OSRM routes returned")

            rank_labels = ["Fastest", "Shortest / Alternate", "No Toll / Secondary"]
            candidates: list[RouteCandidate] = []
            for rt in routes:
                poly = rt.get("geometry", "")
                dist_m = int(rt.get("distance", 0))
                dur_s = int(rt.get("duration", 0))
                if m == "WALKING" and dur_s > 0:
                    dur_s = max(dur_s, int(dist_m / 1.4))
                elif m == "BICYCLE" and dur_s > 0:
                    dur_s = max(dur_s, int(dist_m / 5.2))

                if any(
                    abs(prev.distance_m - dist_m) < 50 and abs(prev.duration_s - dur_s) < 15
                    for prev in candidates
                ):
                    continue

                legs = rt.get("legs", [])
                flat_steps: list[tuple[int, dict]] = []
                for leg_idx, leg in enumerate(legs):
                    for st in leg.get("steps", []):
                        flat_steps.append((leg_idx, st))

                steps: list[RouteStep] = []
                corridor_roads: list[str] = []
                for s_idx, (leg_idx, st) in enumerate(flat_steps):
                    maneuver_obj = st.get("maneuver", {})
                    m_type = maneuver_obj.get("type", "")
                    m_mod = maneuver_obj.get("modifier", "")
                    m_exit = maneuver_obj.get("exit")
                    loc = maneuver_obj.get("location", [origin.lng, origin.lat])
                    next_loc = (
                        flat_steps[s_idx + 1][1].get("maneuver", {}).get("location", [destination.lng, destination.lat])
                        if s_idx + 1 < len(flat_steps)
                        else [destination.lng, destination.lat]
                    )
                    road_label = self._format_road_name(st.get("name"), st.get("ref"))
                    if road_label and road_label not in corridor_roads:
                        corridor_roads.append(road_label)

                    if m_type.lower() == "arrive" and leg_idx < len(legs) - 1:
                        wp_label = (
                            waypoint_labels[leg_idx]
                            if waypoint_labels and leg_idx < len(waypoint_labels)
                            else "Sync Point"
                        )
                        maneuver = "SYNC_POINT"
                        instruction = f"Arriving at Sync Point: {wp_label}"
                    else:
                        maneuver = self._map_maneuver(m_type, m_mod)
                        instruction = self._format_instruction(maneuver, road_label, m_exit)

                    steps.append(
                        RouteStep(
                            step_index=s_idx,
                            instruction=instruction,
                            maneuver=maneuver,
                            distance_m=int(st.get("distance", 0)),
                            duration_s=int(st.get("duration", 0)),
                            start_lat=float(loc[1]),
                            start_lng=float(loc[0]),
                            end_lat=float(next_loc[1]),
                            end_lng=float(next_loc[0]),
                        )
                    )

                if not steps and poly:
                    steps = _build_synthetic_steps(decode_polyline(poly), dist_m, dur_s, "Fastest route", m)

                leg_summaries = [
                    s.strip()
                    for leg in legs
                    for s in [leg.get("summary", "")]
                    if s.strip() and s.strip().lower() not in {"unnamed road", "unnamed"}
                ]
                corridor = ", ".join(dict.fromkeys(leg_summaries)) or ", ".join(corridor_roads[:2])
                traffic_segments, traffic_delay_s, traffic_summary = self._extract_traffic(rt, poly, m)
                candidates.append(
                    RouteCandidate(
                        id=f"osrm-{uuid4().hex[:8]}",
                        name=corridor,
                        mode=m,
                        provider="osrm",
                        polyline=poly,
                        distance_m=dist_m,
                        duration_s=dur_s,
                        has_tolls=False,
                        steps=steps,
                        traffic_segments=traffic_segments,
                        traffic_summary=traffic_summary,
                        traffic_delay_s=traffic_delay_s,
                    )
                )
                if len(candidates) >= 3:
                    break

            candidates.sort(key=lambda c: c.duration_s)
            out: list[RouteCandidate] = []
            for idx, c in enumerate(candidates):
                label = rank_labels[idx] if idx < len(rank_labels) else f"Option {idx + 1}"
                title = f"{label} · Via {c.name}" if c.name else f"{label} route"
                out.append(
                    RouteCandidate(
                        id=c.id,
                        name=title,
                        mode=c.mode,
                        provider=c.provider,
                        polyline=c.polyline,
                        distance_m=c.distance_m,
                        duration_s=c.duration_s,
                        has_tolls=c.has_tolls,
                        note=c.note,
                        steps=c.steps,
                        traffic_segments=c.traffic_segments,
                        traffic_summary=c.traffic_summary,
                        traffic_delay_s=c.traffic_delay_s,
                    )
                )
            if out:
                return out
        except Exception:
            pass
        return await self._fallback.get_routes(origin, destination, mode, avoid_tolls, waypoints, waypoint_labels)

    @staticmethod
    def _extract_traffic(rt: dict, poly: str, mode: str) -> tuple[list[TrafficSegment], int, str]:
        if not poly or mode in {"WALKING", "BICYCLE"}:
            return [], 0, "Clear traffic"
        pts = decode_polyline(poly)
        if len(pts) < 2:
            return [], 0, "Clear traffic"
        speeds_mps: list[float] = []
        durations_s: list[float] = []
        for leg in rt.get("legs", []):
            ann = leg.get("annotation") or {}
            speeds_mps.extend(ann.get("speed") or [])
            durations_s.extend(ann.get("duration") or [])
        if not speeds_mps:
            return [], 0, "Clear traffic"

        segments: list[TrafficSegment] = []
        delay_s = 0.0
        n_segs = min(len(pts) - 1, len(speeds_mps))
        for i in range(n_segs):
            spd_kmh = float(speeds_mps[i]) * 3.6
            level = "GREEN" if spd_kmh >= 38.0 else ("AMBER" if spd_kmh >= 18.0 else "RED")
            if level == "RED":
                delay_s += (durations_s[i] * 0.45) if i < len(durations_s) else 5.0
            elif level == "AMBER":
                delay_s += (durations_s[i] * 0.2) if i < len(durations_s) else 2.0
            if segments and segments[-1].level == level:
                prev = segments[-1]
                segments[-1] = TrafficSegment(
                    start_lat=prev.start_lat,
                    start_lng=prev.start_lng,
                    end_lat=pts[i + 1].lat,
                    end_lng=pts[i + 1].lng,
                    level=level,
                    speed_kmh=round((prev.speed_kmh + spd_kmh) / 2.0, 1),
                )
            else:
                segments.append(
                    TrafficSegment(
                        start_lat=pts[i].lat,
                        start_lng=pts[i].lng,
                        end_lat=pts[i + 1].lat,
                        end_lng=pts[i + 1].lng,
                        level=level,
                        speed_kmh=round(spd_kmh, 1),
                    )
                )
        delay_int = int(delay_s)
        delay_mins = delay_int // 60
        summary = f"+{delay_mins} min slowdown ahead" if delay_mins >= 1 else "Clear traffic"
        return segments, delay_int, summary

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
    if choice == "osrm":
        return OSRMProvider(fallback)
    return fallback
