package com.waysync.app.core.data

import com.waysync.app.core.model.*
import java.time.Duration
import java.time.Instant

internal class SampleData(private val now: Instant) {
    val aditya = User("aditya", "Aditya", "+91 98765 43210", TravelMode.MOTORCYCLE)
    private val rohan = User("rohan", "Rohan", "+91 98765 43211", TravelMode.MOTORCYCLE, "RN", AvatarTone.NAVY)
    private val sneha = User("sneha", "Sneha", "+91 98765 43212", TravelMode.CAR, "SN", AvatarTone.SLATE)
    private val imran = User("imran", "Imran", "+91 98765 43213", TravelMode.CAR)
    private val priya = User("priya", "Priya", "+91 98765 43214", TravelMode.WALKING, avatarTone = AvatarTone.NAVY)
    private val riders = listOf(aditya, rohan, sneha, imran, priya)
    private val panvel = Place("Panvel", GeoPoint(18.990, 73.110))
    private val tigerPoint = Place("Tiger Point, Lonavala", GeoPoint(18.694, 73.376))
    private val chaiStop = Place("Khopoli Chai Stop", GeoPoint(18.794, 73.314))
    private val matheran = Place("Matheran", GeoPoint(18.984, 73.271))
    private val alibaug = Place("Alibaug Beach", GeoPoint(18.641, 72.872))

    private fun group(
        id: String, name: String, description: String, code: String,
        owner: User, expires: Instant? = null,
    ): Group {
        val created = now.minus(Duration.ofDays(60))
        val members = riders.map {
            val role = when (it) {
                owner -> GroupRole.OWNER
                rohan -> GroupRole.ADMIN
                else -> GroupRole.MEMBER
            }
            GroupMember(it, role, created)
        }
        return Group(id, name, description, members, code, created, expires)
    }

    val groups = listOf(
        group("sunday", "Sunday Riders Panvel", "Weekend rides out of Panvel", "WAY-7K3Q2P", aditya),
        group("trek", "Kalavantin Trek Crew", "Day hikes in the Sahyadris", "WAY-TR3K24", rohan),
        group("goa", "Goa Road Trip", "Konkan coast road trip", "WAY-GOA202", imran, now.plus(Duration.ofDays(2))),
        group("family", "Family Weekend", "Weekend outings with family", "WAY-FAM123", sneha),
    )

    // A valid invitation for exercising the join flow without adding a fifth initial group.
    val invitation = group("pedal", "Matheran Pedal Club", "Cycling from Panvel", "WAY-PEDAL1", rohan)
        .let { group -> group.copy(members = group.members.filterNot { it.user.id == aditya.id }) }

    private val start = now.minusSeconds(4200)
    private fun member(
        user: User, location: GeoPoint, age: Long, speed: Int, battery: Int,
    ) = TripMember(
        user, user.defaultMode, if (user == aditya) TripRole.LEAD else TripRole.REGULAR,
        start, "lonavala-${user.id}-0",
        if (user == priya) SharingState.PAUSED else SharingState.SHARING,
        location, now.minusSeconds(age), speed, battery,
    )

    private val adityaPosition = GeoPoint(18.880, 73.237)
    private val rohanPosition = GeoPoint(18.834, 73.280)
    private val snehaPosition = GeoPoint(18.738, 73.298)
    private val imranPosition = GeoPoint(18.771, 73.224)
    private val priyaPosition = GeoPoint(18.944, 73.154)
    private val members = listOf(
        member(aditya, adityaPosition, 2, 58, 83),
        member(rohan, rohanPosition, 4, 62, 78),
        member(sneha, snehaPosition, 6, 52, 64),
        member(imran, imranPosition, 35, 48, 70),
        member(priya, priyaPosition, 7200, 4, 51),
    )
    private val sync = SyncPoint(
        "khopoli", "lonavala", chaiStop, now.plusSeconds(4 * 60), 0, SyncStatus.ACTIVE,
        mapOf(
            aditya.id to SyncArrival(now.plusSeconds(12 * 60)),
            rohan.id to SyncArrival(now.minusSeconds(60), now.minusSeconds(60)),
            sneha.id to SyncArrival(now.plusSeconds(3 * 60)),
            imran.id to SyncArrival(now.plusSeconds(4 * 60)),
            priya.id to SyncArrival(now.plusSeconds(39 * 60)),
        ),
    )

    private val active = Trip(
        "lonavala", "sunday", "Lonavala Sunday Run", "Motorcycle ride", panvel, tigerPoint,
        TripStatus.ACTIVE, members, start, startedAt = start, syncPoints = listOf(sync),
        routes = members.flatMap { member ->
            val path = when (member.mode) {
                TravelMode.MOTORCYCLE -> listOf(
                    adityaPosition, rohanPosition, chaiStop.location,
                    GeoPoint(18.746, 73.344), tigerPoint.location,
                )
                TravelMode.CAR -> listOf(
                    imranPosition, GeoPoint(18.766, 73.269), snehaPosition,
                    GeoPoint(18.722, 73.341), tigerPoint.location,
                )
                TravelMode.WALKING -> listOf(
                    priyaPosition, GeoPoint(18.909, 73.191), adityaPosition,
                )
                TravelMode.BICYCLE -> listOf(panvel.location, chaiStop.location, tigerPoint.location)
            }
            routeOptions("lonavala", member, panvel, tigerPoint, path)
        },
    )

    private fun outing(
        id: String, groupId: String, name: String, activity: String, place: Place,
        mode: TravelMode, days: Long, km: Int, minutes: Long,
    ): Trip {
        val date = now.plus(Duration.ofDays(days))
        val past = date < now
        val member = TripMember(aditya, mode, TripRole.LEAD, if (past) date else now)
        return Trip(
            id, groupId, name, activity, panvel, place,
            if (past) TripStatus.COMPLETED else TripStatus.PLANNED,
            listOf(member), date, startedAt = date.takeIf { past },
            endedAt = date.plusSeconds(minutes * 60).takeIf { past },
            distanceMeters = km * 1000, routes = routeOptions(id, member, panvel, place),
        )
    }

    val trips = listOf(
        active,
        outing("loop", "sunday", "Matheran Loop Ride", "Cycling", matheran, TravelMode.BICYCLE, 3, 48, 145),
        outing("beach", "sunday", "Alibaug Beach Ride", "Motorcycle ride", alibaug, TravelMode.MOTORCYCLE, 11, 96, 165),
        outing("trek-day", "trek", "Kalavantin Durg Trek", "Hiking",
            Place("Kalavantin Durg", GeoPoint(18.983, 73.220)), TravelMode.WALKING, -10, 14, 260),
        outing("coast", "sunday", "Alibaug Beach Ride", "Motorcycle ride", alibaug, TravelMode.MOTORCYCLE, -17, 96, 165),
        outing("family-day", "family", "Matheran Family Day", "Family trip", matheran, TravelMode.CAR, -25, 58, 110),
        outing("cycle", "sunday", "Panvel Cycling Loop", "Cycling", panvel, TravelMode.BICYCLE, -38, 32, 95),
    )

    val notifications = listOf(
        AppNotification("invite", NotificationType.INVITE, "Rohan invited you to Lonavala Sunday Run",
            now.minusSeconds(480), "sunday", active.id),
        AppNotification("behind", NotificationType.SEPARATION, "Priya is 6 km behind the group",
            now.minusSeconds(1440), "sunday", active.id),
        AppNotification("arrival", NotificationType.ARRIVAL, "Rohan arrived at Khopoli Chai Stop",
            now.minusSeconds(3600), "sunday", active.id, isRead = true),
        AppNotification("joined", NotificationType.MEMBER_JOINED, "Sneha joined Sunday Riders Panvel",
            now.minus(Duration.ofDays(1)), "sunday", isRead = true),
    )
    val incomingSos = SosEvent("sneha-help", active.id, sneha.id, snehaPosition, now.minusSeconds(6))
}

internal fun routeOptions(
    tripId: String, member: TripMember, origin: Place, destination: Place,
    primary: List<GeoPoint> = listOf(origin.location, destination.location),
): List<RouteOption> {
    val corridor = tripId == "lonavala"
    val minutes = when (member.mode) {
        TravelMode.MOTORCYCLE -> 112
        TravelMode.CAR -> 105
        TravelMode.BICYCLE -> 248
        TravelMode.WALKING -> 900
    }
    fun option(index: Int, name: String, km: Int, duration: Int, path: List<GeoPoint>, toll: Boolean = false): RouteOption {
        val distM = km * 1000
        val durS = duration * 60
        val steps = buildSampleSteps(path, distM, durS, name)
        return RouteOption(
            id = "$tripId-${member.user.id}-$index",
            tripId = tripId,
            userId = member.user.id,
            mode = member.mode,
            name = name,
            distanceMeters = distM,
            durationSeconds = durS,
            polyline = path,
            hasTolls = toll,
            steps = steps,
        )
    }
    if (!corridor) {
        val middle = GeoPoint((origin.location.latitude + destination.location.latitude) / 2 + 0.025,
            (origin.location.longitude + destination.location.longitude) / 2 + 0.02)
        return listOf(
            option(0, "Direct route", 32, minutes / 2, primary),
            option(1, "Scenic route", 39, minutes * 3 / 5, listOf(origin.location, middle, destination.location)),
        )
    }
    return buildList {
        add(option(0, "Via Old Mumbai-Pune Highway", 74, minutes, primary))
        if (member.mode == TravelMode.CAR) {
            add(option(1, "Via Expressway", 82, 105,
                listOf(origin.location, GeoPoint(18.782, 73.245), destination.location), true))
        }
        add(option(2, "Via Khopoli bypass", 79, minutes + 11,
            listOf(origin.location, GeoPoint(18.860, 73.305), destination.location)))
    }
}

internal fun buildSampleSteps(
    path: List<GeoPoint>,
    totalDistanceMeters: Int,
    totalDurationSeconds: Int,
    routeName: String,
): List<RouteStep> {
    if (path.size < 2) return emptyList()
    val expanded = if (path.size == 2) {
        val mid = GeoPoint(
            (path[0].latitude + path[1].latitude) / 2.0,
            (path[0].longitude + path[1].longitude) / 2.0,
        )
        listOf(path[0], mid, path[1])
    } else {
        path
    }
    val segs = expanded.size - 1
    val maneuvers = listOf("DEPART", "TURN_RIGHT", "KEEP_LEFT", "ROUNDABOUT", "TURN_LEFT", "ARRIVE")
    val road = routeName.removePrefix("Via ").trim().ifBlank { "Main Corridor" }
    return (0 until segs).map { i ->
        val isFirst = i == 0
        val isLast = i == segs - 1
        val maneuver = when {
            isFirst -> "DEPART"
            isLast -> "ARRIVE"
            else -> maneuvers[i % (maneuvers.size - 1).coerceAtLeast(1)]
        }
        val instruction = when {
            isFirst -> "Head southeast toward $road"
            isLast -> "Arrive at destination"
            maneuver == "TURN_LEFT" -> "Turn left onto $road"
            maneuver == "TURN_RIGHT" -> "Turn right onto Khopoli Link Rd"
            maneuver == "KEEP_LEFT" -> "Keep left to stay on $road"
            else -> "At the roundabout, take the 2nd exit onto $road"
        }
        RouteStep(
            stepIndex = i,
            instruction = instruction,
            maneuver = maneuver,
            distanceMeters = (totalDistanceMeters / segs).coerceAtLeast(50),
            durationSeconds = (totalDurationSeconds / segs).coerceAtLeast(15),
            startLocation = expanded[i],
            endLocation = expanded[i + 1],
        )
    }
}
