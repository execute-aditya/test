# AGENTS.md — WaySync Android Frontend Rules

## 1. Current Scope: PHASE 1 (FRONTEND & MOCK FLOWS ONLY)
- Build ONLY the native Android application UI and interactive client-side state flows using **Kotlin** and **Jetpack Compose (Material 3)**.
- **DO NOT** build or integrate the Python/FastAPI backend, PostgreSQL, Redis, WebSockets, real OTP/Google Auth SDKs, real Google Maps/MapLibre SDKs, Android Foreground Location Service, or real SMS/FCM SOS services yet.
- Instead, define clean **Domain repository interfaces** and **Fake/Mock implementations** pre-populated with realistic sample data so every screen, navigation path, bottom sheet, toggle, and state transition works interactively end-to-end on an emulator or device.
- Keep all data models and repository interfaces aligned with `WaySync – Project Blueprint.md` so Phase 2 (backend + real SDKs) can swap implementations cleanly without touching Composable UI code.

## 2. Source of Truth for UI: Stitch Designs
- Before coding any screen, inspect the corresponding generated screen from **Stitch MCP** (or `./stitch_exports/` HTML + PNG screenshots).
- Match the Stitch designs **strictly**: layout hierarchy, spacing, typography, corner radii, colors, icons, copy, and component placement. Do NOT invent extra buttons, stock photos, gradients, or web-style layouts.

## 3. Exact Design System Tokens (Lock Across All Screens)
- **Theme:** Light theme only.
- **Colors:**
  - Background: `#F6F8FA`
  - Surface / Cards: `#FFFFFF` with `1.dp` border `#E3E8EE` (no heavy drop shadows; floating overlays/sheets may use subtle elevation/shadow)
  - Primary Teal: `#0E7C86` (primary buttons, active nav icon/label, links)
  - Primary Tint: `#E3F3F4` (active trip card background, active nav pill, subtle highlights)
  - Amber (Sync/Meeting Points ONLY): `#F59E0B`
  - Red (SOS & Separation Alerts ONLY): `#E5484D` (alert banner/SOS background tint: `#FDECEC`)
  - Green (On Time / Arrived / Live status): `#2FA36B`
  - Text Primary: `#0F172A` | Text Secondary: `#5B6776` | Disabled: `#A3ADBA`
- **Travel Mode Colors & Icons (Consistent Everywhere):**
  - Motorcycle: `#F97316` (`Icons.Rounded.TwoWheeler`)
  - Car: `#3B82F6` (`Icons.Rounded.DirectionsCar`)
  - Bicycle: `#22C55E` (`Icons.Rounded.PedalBike`)
  - Walking: `#8B5CF6` (`Icons.Rounded.DirectionsWalk`)
- **Typography:** Plus Jakarta Sans (load via downloadable Google Fonts or bundled font resource).
  - Screen Title: `22.sp` / line-height `28.sp`, SemiBold
  - Section Heading: `16.sp` / line-height `24.sp`, SemiBold
  - Body: `14.sp` / line-height `20.sp`, Regular
  - Caption: `12.sp` / line-height `16.sp`, Medium
- **Shapes & Layout:**
  - 8pt spacing grid, `20.dp` horizontal screen padding, minimum `48.dp` touch targets.
  - Radii: Cards `16.dp`, Buttons `14.dp`, Chips `CircleShape` (pill), Bottom sheets `24.dp` top-start & top-end corners.
  - Primary Button: `52.dp` height, full width, `#0E7C86` fill, white `16.sp` SemiBold text. Maximum ONE primary button per screen.
  - Secondary Button: `52.dp` height, white fill, `1.5.dp` `#0E7C86` border, `#0E7C86` text.
  - Icons: Material Symbols Rounded / Material Icons Rounded (`24.dp`).
  - Avatars: Colored circles with white initials (never stock photos or grey boxes).
  - Stylized Maps (Phase 1): Render a clean custom Compose `Canvas` stylized vector map (`#EEF1F4` land, white roads with light grey casing, `#CFE6F5` water, `#DCEFD9` parks, `5.dp` mode-colored route lines with `2.dp` white casing, `40.dp` avatar markers with `3.dp` mode-colored ring + mode badge, `#0F172A` destination pin with flag, `#F59E0B` sync point circle with flag). Wrap it in a reusable `WaySyncStylizedMap` composable so Phase 2 can replace the map engine cleanly.

## 4. Architecture & Package Structure
Single-activity Android app using Jetpack Compose, Navigation Compose, Hilt, and MVVM + Clean Architecture packages:
- `com.waysync.app.core.designsystem` (Theme, Color, Type, Shape, reusable components, `WaySyncStylizedMap`)
- `com.waysync.app.core.model` (Domain models: `User`, `Group`, `Trip`, `TripMember`, `TravelMode`, `RouteOption`, `SyncPoint`, `SosEvent`, `AppNotification`)
- `com.waysync.app.core.data` (Repository interfaces + `FakeWaySyncRepository` with StateFlows)
- `com.waysync.app.core.navigation` (Typed routes, `WaySyncBottomNav` bar)
- `com.waysync.app.feature.auth` (Splash, Onboarding, Sign-in, OTP, Profile Setup)
- `com.waysync.app.feature.home` (Home Dashboard, Notifications)
- `com.waysync.app.feature.groups` (Groups List, Create/Join Group, Group Details, Invite Sheet)
- `com.waysync.app.feature.trips` (Create Trip, Route Options, Trip Summary, Trip History)
- `com.waysync.app.feature.map` (Live Map, Member Bottom Sheet, Add Sync Point, Sync Point Status)
- `com.waysync.app.feature.safety` (Send SOS, SOS Sent, Received SOS)
- `com.waysync.app.feature.profile` (Profile, Privacy & Location Settings)

## 5. Sample Data (Use Everywhere—Never Lorem Ipsum)
- Current User: **Aditya** (`+91 98765 43210`, Motorcycle, Owner)
- Group Members: **Rohan** (Motorcycle, Admin), **Sneha** (Car), **Imran** (Car), **Priya** (Walking)
- Primary Group: **Sunday Riders Panvel** ("Weekend rides out of Panvel")
- Other Groups: **Kalavantin Trek Crew** (Permanent), **Goa Road Trip** (Expires in 2 days), **Family Weekend** (Permanent)
- Active Trip: **Lonavala Sunday Run** (Panvel to Tiger Point, Lonavala)
- Sync Point: **Khopoli Chai Stop**