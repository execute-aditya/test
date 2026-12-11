---
name: "WaySync Design System"
description: "Material 3 inspired native Android mobile UI system for WaySync, a multi-modal group travel and live location sync app."
---

## Overview

WaySync is a native Android group travel companion built for riders, drivers, cyclists, and walkers heading to the same destination. The interface prioritizes glanceability, calm legibility outdoors, and unambiguous spatial hierarchy. It follows a clean, light-mode Material 3 aesthetic with crisp 1px card borders, restrained elevation reserved strictly for floating map overlays, and a deep teal anchor paired with distinct semantic and travel-mode colors.

## Colors

The palette is anchored by Deep Teal (`#0E7C86`) on a cool off-white canvas (`#F6F8FA`) with pure white cards (`#FFFFFF`) and crisp hairline borders (`#E3E8EE`). Semantic and travel-mode hues are strictly reserved for their assigned roles.

- **Primary (`#0E7C86`):** Used for primary buttons, active bottom navigation indicators, and interactive links. Paired with `#FFFFFF` text.
- **Primary Tint (`#E3F3F4`):** Soft teal wash for active navigation pills, subtle highlights, and selected states.
- **Sync Amber (`#F59E0B`):** Reserved exclusively for sync and meeting points (such as Khopoli Chai Stop).
- **Alert Red (`#E5484D`):** Reserved exclusively for SOS and urgent alerts.
- **Arrived Green (`#2FA36B`):** Used for "on time" and "arrived" status indicators.
- **Travel Mode Colors:** Used consistently across map markers, route lines, and mode chips: Motorcycle (`#F97316`), Car (`#3B82F6`), Bicycle (`#22C55E`), Walking (`#8B5CF6`).
- **Map Palette:** Clean, flat stylized cartography using land (`#EEF1F4`), water (`#CFE6F5`), parks (`#DCEFD9`), and white roads with light grey casing.

```yaml
colors:
  primary: "#0E7C86"
  on-primary: "#FFFFFF"
  primary-tint: "#E3F3F4"
  on-primary-tint: "#0E7983"
  background: "#F6F8FA"
  on-background: "#0F172A"
  surface: "#FFFFFF"
  on-surface: "#0F172A"
  on-surface-variant: "#5B6776"
  disabled-text: "#A3ADBA"
  border: "#E3E8EE"
  sync-amber: "#F59E0B"
  alert-red: "#E5484D"
  alert-red-text: "#C93237"
  alert-red-tint: "#FDECEC"
  arrived-green: "#2FA36B"
  mode-motorcycle: "#F97316"
  mode-car: "#3B82F6"
  mode-bicycle: "#22C55E"
  mode-walking: "#8B5CF6"
  map-land: "#EEF1F4"
  map-water: "#CFE6F5"
  map-park: "#DCEFD9"
```

## Typography

**Plus Jakarta Sans** is used across every level for its geometric clarity, open counters, and legibility at small mobile sizes. No text may be smaller than 12px.

Icons: Material Symbols Rounded

```yaml
typography:
  display-sm:
    fontFamily: "Plus Jakarta Sans"
    fontSize: 32px
    fontWeight: 700
    lineHeight: 40px
    letterSpacing: -0.5px
  headline-sm:
    fontFamily: "Plus Jakarta Sans"
    fontSize: 24px
    fontWeight: 600
    lineHeight: 32px
    letterSpacing: -0.25px
  title-lg:
    fontFamily: "Plus Jakarta Sans"
    fontSize: 22px
    fontWeight: 600
    lineHeight: 28px
    letterSpacing: -0.2px
  title-md:
    fontFamily: "Plus Jakarta Sans"
    fontSize: 16px
    fontWeight: 600
    lineHeight: 24px
    letterSpacing: 0px
  label-lg:
    fontFamily: "Plus Jakarta Sans"
    fontSize: 16px
    fontWeight: 600
    lineHeight: 24px
    letterSpacing: 0px
  body-md:
    fontFamily: "Plus Jakarta Sans"
    fontSize: 14px
    fontWeight: 400
    lineHeight: 20px
    letterSpacing: 0px
  label-md:
    fontFamily: "Plus Jakarta Sans"
    fontSize: 12px
    fontWeight: 500
    lineHeight: 16px
    letterSpacing: 0.1px
```

## Layout & Spacing

Designed natively for a `390 x 844` portrait Android viewport on an 8pt grid with `20px` horizontal screen padding. Content stays clear of the Android status bar at the top and the gesture navigation bar at the bottom. Interactive touch targets are at least `48px` tall or wide. Bottom navigation (`72px` tall white bar with 4 tabs: Home, Map, Groups, Profile) appears only on designated top-level screens.

```yaml
spacing:
  xs: 4px
  sm: 8px
  md: 12px
  lg: 16px
  page-margin: 20px
  xl: 24px
  2xl: 32px
  3xl: 48px
```

## Elevation & Depth

Surfaces rely on contrast and `1px` borders (`#E3E8EE`) rather than drop shadows. Heavy shadows are forbidden. Only floating elements (such as map overlays, floating action buttons, and bottom sheets) use a single soft shadow: `0 2px 8px rgba(15, 23, 42, 0.06)`.

## Shapes

Rounded corners follow Material 3 proportions: cards use `16px`, buttons use `14px`, chips are fully rounded (`9999px`), and bottom sheets use `24px` on their top corners.

```yaml
rounded:
  sm: 8px
  md: 12px
  button: 14px
  DEFAULT: 14px
  card: 16px
  sheet: 24px
  full: 9999px
```

## Motion & Micro-interaction

Transitions are crisp and purposeful, using `transform` and `opacity` only. Interactive press states respond in `100ms`, while bottom sheets and overlays enter over `250ms` with a decelerating Material curve.

```yaml
motion:
  state-change:
    duration: 100ms
    delay: 0ms
    timingFunction: ease-out
  surface-enter:
    duration: 250ms
    delay: 0ms
    timingFunction: cubic-bezier(0.2, 0, 0, 1)
  surface-exit:
    duration: 150ms
    delay: 0ms
    timingFunction: cubic-bezier(0.3, 0, 1, 1)
```

## Voice & Content Strategy

Copy is direct, concise, and action-oriented. Use sentence case for headings and labels, `km` for distances, and `11:42 AM` style 12-hour timestamps. Never use emojis, buzzwords, or placeholder text. Primary screens feature at most one primary full-width button (`52px` tall, deep teal fill).

## Components

Component implementations live as individual HTML sticker sheet files in
`components/`. Each file contains the canonical, styled HTML components with
`<!-- COMPONENT: name -->` comment markers. Read each file before use.

- **Button** → `@components/button.html` — `button-primary`, `button-icon`, `button-with-icon`
- **Card** → `@components/card.html` — `card-elevated`, `card-action`, `card-interactive`, `card-interactive-2`
- **Chip** → `@components/chip.html` — `chip-action`, `chip-input`, `chip-with-icon`
- **Typography** → `@components/typography.html` — `typography-display`, `typography-body`, `typography-label`

## Do's and Don'ts

- **Do** use Material Symbols Rounded at `24px` with a single consistent stroke weight.
- **Do** render member avatars as colored circles with white initials—never stock photos or grey placeholder boxes.
- **Don't** use purple or gradient backgrounds, glassmorphism (`backdrop-blur`), neon glows, or decorative blobs.
- **Don't** render any text smaller than `12px`, truncate key labels, or add unrequested buttons, navbars, or sidebars.
