# WaySync – Project Blueprint

WaySync keeps a group in sync on the way to a shared destination, even when everyone travels differently. One live map shows where everyone is, and each person gets a route and ETA that fits their own mode of travel (motorcycle, car, bicycle, on foot).

## 1. Product in one page

The problem: groups heading to the same place get separated, keep calling each other to ask where they are, and no map app gives a motorcyclist, a car driver and a walker one shared picture.

The answer: a group has a trip, a trip has a destination, and every member of the trip has their own travel mode and route. Everyone sees everyone on one map, and everyone sees how far behind or ahead they are relative to a meeting point.

What WaySync is not: a replacement for Google Maps navigation in v1. It plans, shares and coordinates. Turn-by-turn guidance is handed off to the user's navigation app while WaySync keeps sharing location in the background.

## 2. Core concepts

Three layers, kept deliberately separate.

- **Group** is who. A set of people with an owner, optional admins and an optional `expires_at`. A temporary group is just a group that expires. No separate type.
- **Trip** is where and when. One outing inside a group, with a destination, an activity label (ride, hike, family outing, and so on), a status, and optional sync points.
- **Member plan** is how. For each person on a trip: travel mode, chosen route, role (lead, sweep, regular), and their live state.

Activity label only sets defaults (suggested modes, separation distance, update rate). It never changes the structure of the app.

Location sharing is trip-scoped. It is on only while a trip is active and the user has joined it, and it stops by itself when the trip ends or the group expires.

## 3. Signature feature: Sync Points

A sync point is a meeting spot chosen by the lead or an admin: a fuel stop, a trailhead, a parking lot, a chai stop. Every member sees their own ETA to it, computed for their own mode, and the group sees a simple status per person: on time, running late, arrived.

Why it matters: it gives the multi-mode routing a purpose, makes separation alerts meaningful (you are not lost, you are 12 minutes behind the sync point), and gives the lead a way to regroup without a phone call.

Behaviour:

1. Lead adds a sync point on the map or by search.
2. Backend asks the routing provider for each member's ETA from their latest location, using their own mode.
3. ETAs refresh on a slow cycle (every 30 to 60 seconds, or when a member moves a meaningful distance), not on every location ping.
4. When someone arrives (within a radius, say 75 m), their status flips and the group is notified.
5. When all have arrived, the sync point closes and the next one, or the final destination, becomes active.

## 4. MVP scope

In:

- Sign-in (phone OTP or Google) and basic profile
- Create and join groups by code and QR
- Create a trip with destination, activity label and per-member travel mode
- Live shared map with online, offline and stale indicators
- Route options per mode with distance and ETA, route preview and selection
- Sync points with per-member ETA and arrival status
- Separation alerts (distance based)
- Basic SOS to group members and emergency contacts
- Hand-off to Google Maps for turn-by-turn
- Trip summary

Out for v1 (planned later): native turn-by-turn and rerouting, offline maps, voice chat, public groups, analytics, public transport, location history export.

## 5. Screens and flows

Bottom navigation with four tabs: Home, Map, Groups, Profile.

About twelve screens:

1. Splash and onboarding (with the permission explanations)
2. Sign-in and profile setup
3. Home: active trip card, upcoming trips, quick actions
4. Groups list
5. Create group / join group (code or QR scan)
6. Group details: members, roles, invite link and QR, trip list
7. Create trip: destination search or pick on map, activity label, your travel mode, optional expiry
8. Route options: alternatives for your mode, distance, ETA, preview
9. Live map: members, routes, sync points, destination, separation status
10. Member sheet (bottom sheet on the map): name, mode, speed, last update, ETA, call, set as sync point target
11. SOS flow: confirm, countdown, sent state with delivery status
12. Trip summary and history
13. Settings and privacy: sharing controls, battery mode, emergency contacts, notifications

Main flow: Home, create or join group, create trip, choose mode and route, start trip, live map. Everything else hangs off that.

## 6. Android architecture

Single-activity app, Jetpack Compose, MVVM with a clean-architecture split.

Modules (start as packages, split into Gradle modules only if build times demand it):

- `app` – navigation, DI setup, theme
- `core` – network, database, location, common utilities, design system
- `feature-auth`, `feature-groups`, `feature-trips`, `feature-map`, `feature-safety`, `feature-settings`

Each feature has `ui` (screens, ViewModels), `domain` (use cases, models, repository interfaces) and `data` (repository implementations, API, Room).

Libraries: Kotlin, Compose, Hilt, Room, DataStore, Retrofit with OkHttp (REST and the WebSocket client), kotlinx.serialization, Fused Location Provider, WorkManager for deferred work, Firebase Cloud Messaging, ML Kit or ZXing for QR scanning, Android Keystore for tokens. Use the Gradle version catalog and pin versions so they stay mutually compatible.

Map SDK: decide after the routing check in section 9. Google Maps SDK is the simplest path if you use Google routing. MapLibre fits if you go with Valhalla or OpenRouteService.

State: a single `TripSession` object owned by a foreground service, exposed as a Flow to the UI. The UI never talks to the location client directly.

## 7. Location tracking design

This is the hardest part of the app, so design it first.

- A **foreground service** (type `location`) runs only during an active trip, with a persistent notification showing who you are sharing with and a Stop button.
- **Adaptive sampling.** Choose interval and priority from speed, battery and mode. Rough starting points: driving or riding 3 to 5 s, cycling 5 s, walking 10 to 15 s, stationary 30 to 60 s. Drop to balanced-power priority when battery is under about 20 percent. Tune from real testing.
- **Send filtering.** Only send a point when it moved more than a few metres or a heartbeat interval has passed. Include accuracy, speed, bearing and a device timestamp.
- **Offline buffering.** If the socket is down, keep the last point in memory and a small bounded queue; on reconnect send the latest and let the server decide what to keep. Do not replay a long backlog to the live map.
- **Staleness.** Clients compute stale state from the server timestamp: live under 15 s old, stale up to a couple of minutes, offline after that. Show last known location with time.
- **Permissions.** Ask for foreground location first, then background only if needed and with a clear explanation. Handle Android 12+ approximate location, Android 13+ notification permission, and battery optimisation prompts for aggressive OEM skins.

## 8. Backend architecture

FastAPI modular monolith. Modules: `auth`, `groups`, `trips`, `locations`, `routing`, `alerts`, `notifications`.

- **PostgreSQL** for durable data. Add PostGIS later when you need trail storage or geofence queries.
- **Redis** for live state: latest location per member, WebSocket pub/sub across workers, short-lived ETA cache, rate limits.
- **WebSockets**: one connection per active client, authenticated by token, subscribed to the rooms for their active trip.
- **Background workers** (ARQ or Celery with Redis): ETA refresh for sync points, trip and group expiry, summary generation, push dispatch.
- **SQLAlchemy 2.0 and Alembic** for models and migrations.
- **FCM** for push: invites, trip started, SOS, separation, sync point arrival.

Deployment to begin with: one small VM or a container host, Postgres and Redis managed or in Docker Compose, HTTPS and WSS behind a reverse proxy. Do not start with Kubernetes.

## 9. Routing provider layer

Back the whole feature with one interface so the provider is replaceable:

```
interface RoutingProvider {
  getRoutes(origin, destination, mode, preferences): List<Route>
  getEta(origin, destination, mode): Eta
}
```

Route holds geometry (encoded polyline), distance, duration, mode, provider name and optional steps. The app and the backend only know this model.

Candidates to evaluate: Google Routes API, Mapbox, GraphHopper, Valhalla, OpenRouteService.

What to verify before committing, with a few real routes in your own city:

- Is two-wheeler or motorcycle routing available in India, and is it any different from the car route?
- Walking and cycling quality on local paths
- Alternatives per request
- Pricing at your expected request volume, and terms about storing or caching results
- Whether the provider's terms require its own map SDK

If two-wheeler routing is not good enough anywhere, say so in the UI (motorcycle uses the car profile with a note) rather than pretending.

Cost control: compute ETAs on the backend, cache by rounded origin and mode, and refresh slowly.

## 10. Data model

| Table | Key columns |
| --- | --- |
| `users` | id, name, phone or email, avatar\_url, fcm\_token, created\_at |
| `groups` | id, name, description, owner\_id, expires\_at (nullable), created\_at |
| `group_members` | group\_id, user\_id, role (owner, admin, member), joined\_at |
| `invites` | id, group\_id, code, expires\_at, max\_uses, uses |
| `trips` | id, group\_id, name, activity\_label, dest\_lat, dest\_lng, dest\_name, status (planned, active, paused, completed), started\_at, ended\_at |
| `trip_members` | trip\_id, user\_id, travel\_mode, trip\_role (lead, sweep, regular), selected\_route\_id, sharing\_state, joined\_at |
| `routes` | id, trip\_id, user\_id, mode, provider, polyline, distance\_m, duration\_s, created\_at |
| `sync_points` | id, trip\_id, name, lat, lng, order\_index, status, radius\_m |
| `sync_point_arrivals` | sync\_point\_id, user\_id, arrived\_at |
| `trip_events` | id, trip\_id, user\_id, type (joined, left, separated, rejoined, sos, arrived), payload, created\_at |
| `emergency_contacts` | id, user\_id, name, phone |
| `emergency_events` | id, trip\_id, user\_id, lat, lng, status, created\_at, resolved\_at |
| `location_samples` | trip\_id, user\_id, lat, lng, speed, ts (downsampled, for summaries only) |

Rules: group lifetime is independent of trip lifetime. Live positions are not stored in Postgres, they live in Redis with a short TTL. Only downsampled samples (one every 15 to 30 s) go to `location_samples`.

## 11. API outline

REST (all under `/v1`):

- `POST /auth/otp/request`, `POST /auth/otp/verify`, `POST /auth/refresh`
- `GET/PATCH /me`, `POST /me/fcm-token`
- `POST /groups`, `GET /groups`, `GET /groups/{id}`, `PATCH /groups/{id}`, `DELETE /groups/{id}`
- `POST /groups/{id}/invites`, `POST /invites/{code}/join`
- `PATCH /groups/{id}/members/{userId}` (role), `DELETE /groups/{id}/members/{userId}`
- `POST /groups/{id}/trips`, `GET /trips/{id}`, `POST /trips/{id}/start|pause|end`
- `POST /trips/{id}/join`, `PATCH /trips/{id}/me` (mode, role)
- `GET /trips/{id}/route-options?mode=...`, `PUT /trips/{id}/me/route`
- `POST /trips/{id}/sync-points`, `PATCH`/`DELETE /sync-points/{id}`
- `POST /trips/{id}/sos`, `POST /sos/{id}/resolve`
- `GET /trips/{id}/summary`, `GET /me/trips`

WebSocket `/v1/ws?trip_id=...`:

- Client to server: `location` (lat, lng, accuracy, speed, bearing, ts), `ping`
- Server to client: `snapshot` (all current members on connect), `member_location`, `member_state` (online, offline, left), `eta_update`, `sync_point_update`, `alert` (separation, SOS), `trip_state`

Keep message schemas versioned with a `v` field from day one.

## 12. Safety and privacy

- Sharing is explicit and visible: persistent notification, clear in-app indicator, one-tap pause, automatic stop at trip end.
- Members only see people in trips they have joined. Leaving a trip stops sharing immediately.
- Location data retention: live positions expire in minutes; downsampled trip samples are deletable by the user and auto-deleted after a set period.
- Tokens in Keystore, TLS everywhere, short-lived access tokens with refresh, rate limits on auth, invite and location endpoints.
- Invite codes expire and can be revoked. Admins can remove members.
- SOS is best-effort. Say so in the UI. Show delivery status (sent, delivered to N members) and never imply guaranteed emergency response.
- Comply with Play Store background location policy: a prominent in-app disclosure before the permission request and a declared core feature use case.
- Separation alerts distinguish two cases: far apart but online, and offline or no signal. They need different wording and different actions.

## 13. Build plan

Build in vertical slices, each one demoable on two real phones.

**Milestone 1 – Foundation (about 2 weeks).** Android project with Hilt, navigation and theme. FastAPI project with auth, users, Alembic. Sign-in works end to end. Groups: create, join by code and QR.

**Milestone 2 – Live trip map (about 3 weeks).** Trips, foreground location service, WebSocket channel, Redis live state, shared map with online and stale indicators. Demo: two phones, one destination, each sees the other move.

**Milestone 3 – Routes and sync points (about 3 weeks).** Routing provider interface and first provider, per-mode route options, route selection, ETAs, sync points with arrival detection, separation alerts, FCM.

**Milestone 4 – Safety and polish (about 2 weeks).** SOS, emergency contacts, Google Maps hand-off, trip summary and history, trip and group expiry, battery modes.

**Milestone 5 – Hardening (about 2 weeks).** Mixed-mode field tests, tunnel and airplane-mode tests, reconnect storms, battery profiling on at least two OEMs, security review, Play Store prep.

Timings assume one person building part-time alongside college, so stretch them as needed. The order matters more than the dates.

## 14. Testing plan

- Unit: use cases, ETA status logic, separation logic, adaptive sampling policy.
- Backend: pytest for each module, WebSocket tests with multiple fake clients, load test with a few hundred simulated members.
- Android: ViewModel tests, Room tests, Compose UI tests for the main flows.
- Field: a car and a bike and a walker on the same trip, loss of signal, phone locked for 30 minutes, battery saver on, low battery, app killed by the OS.
- Privacy: confirm sharing stops on leave, on trip end, on logout and on permission revoke.

## 15. Risks and what to do about them

- **Background location killed by OEM battery managers.** Use a foreground service, guide users to exempt the app, test on Xiaomi, Oppo or Vivo if you can get devices.
- **Motorcycle routing quality in India.** Verify early; be honest in the UI if it falls back to the car profile.
- **Routing API cost.** Cache and throttle ETA refreshes, keep the provider swappable.
- **Play Store background location review.** Prepare the disclosure and a short demo video early.
- **Scope creep.** Native navigation is the biggest temptation. Hold it for v2.

## 16. After v1

Native turn-by-turn with a navigation SDK, offline maps, push-to-talk voice, smart regrouping suggestions, trip analytics, public groups, public transport, history export.

## 17. First week checklist

1. Create the Android project, set up the version catalog, Hilt, Compose navigation and a basic theme.
2. Create the FastAPI project with Docker Compose for Postgres and Redis.
3. Test three routing providers on ten real routes in your area and write down which handles two-wheelers and walking best.
4. Build sign-in and the groups API.
5. Spike the foreground location service sending points to a WebSocket echo server, and watch what happens when you lock the phone for 20 minutes.
