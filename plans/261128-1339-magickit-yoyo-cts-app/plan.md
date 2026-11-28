---
title: "MagicKit: Honor YOYO Toggle & Google Circle to Search App"
description: "Android Kotlin Jetpack Compose app with Material 3 Expressive UI (md3-design), embedded Shizuku-style Wireless ADB core, non-destructive YOYO toggle, and navigation-bar hold Google Circle to Search with YOYO-style glow animation."
status: completed  # pending | in-progress | completed | cancelled
priority: P1
effort: 10h
branch: main
tags: [android, kotlin, compose, md3-design, wireless-adb, honor, magicos]
blockedBy: []
blocks: []
created: 2026-11-28
---

# MagicKit Implementation Plan

## Overview

Build **MagicKit** (`labs.hongducdev.magickit`), a standalone Kotlin + Jetpack Compose Android app styled with the `md3-design` (`sameerasw/essentials` Material 3 Expressive) UI kit. It embeds a Shizuku-style Wireless ADB (TLS + mDNS + notification pairing) core so users on domestic Honor MagicOS devices (verified target: Honor Magic7 Pro `PTP-AN10`, MagicOS 11 / Android 17) can freeze/unfreeze YOYO (`com.hihonor.magicvoice`) without deleting it, switch the assistant to Google, and hold the bottom navigation bar with a YOYO-like glow animation to launch Google Circle to Search (with automatic Google Lens fallback).

## Accepted Contract

- **Outcome:** One self-contained app (`labs.hongducdev.magickit`) that pairs via on-device Wireless Debugging, toggles YOYO on/off non-destructively, configures Google Assistant + Screen Context, and triggers Circle to Search via a bottom-bar hold gesture with YOYO-style AGSL glow + haptics.
- **Constraints:** No root, no bootloader unlock, no external Shizuku/MiCTS/Edge Gestures apps; OpenJDK 17 + `android-35` SDK (no NDK required); UI strictly follows `md3-design`; verified on live `PTP-AN10`.
- **Non-goals:** Bulk debloater, full navigation replacement, Android < 11 support.
- **Acceptance criteria:** `./gradlew assembleDebug` succeeds; on-device wireless pairing + shell execution works; YOYO disables/enables cleanly without data loss; nav-bar hold plays glow + haptic and opens Circle to Search (or Lens fallback); screenshots match `md3-design`.

## Phases

| Phase | Name | Status | Effort |
|-------|------|--------|--------|
| 1 | [Project & MD3 Design Scaffold](./phase-01-project-and-md3-scaffold.md) | Pending | 1.5h |
| 2 | [Embedded Wireless ADB Core (Shizuku-style)](./phase-02-wireless-adb-core.md) | Pending | 2.5h |
| 3 | [YOYO Toggle & Google Circle to Search Controller](./phase-03-yoyo-toggle-and-google-cts.md) | Pending | 2h |
| 4 | [Nav-Bar Hold Gesture & YOYO Glow Overlay](./phase-04-navbar-gesture-yoyo-glow.md) | Pending | 2h |
| 5 | [MD3 Expressive UI Wiring & On-Device QA](./phase-05-md3-ui-wiring-and-device-qa.md) | Pending | 2h |

## Key Dependencies & Environment

- **Build:** OpenJDK 17, Android SDK `android-35`, `build-tools 35.0.0` (no NDK).
- **UI Kit:** `md3-design` (`install_essentials_ui.py`), Compose BOM, `material3 >= 1.4.0-alpha08`, Google Sans Flex.
- **Wireless ADB:** `com.github.MuntashirAkon:libadb-android:3.1.1` (JitPack) + `org.conscrypt:conscrypt-android:2.5.3` (prebuilt BoringSSL SPAKE2 + TLS 1.3).
- **Target Device:** Honor Magic7 Pro (`PTP-AN10`), MagicOS 11.0.0 (Android 17).
