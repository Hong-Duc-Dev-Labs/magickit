# Phase 4: Nav-Bar Hold Gesture & YOYO-Style Glow Overlay

## Context

- User wants to hold the bottom navigation bar to trigger Google Circle to Search, with a smooth **YOYO-style edge glow animation** while holding.
- Target device (`PTP-AN10`) runs Android 17 (API 33+ supports **AGSL `RuntimeShader`** hardware-accelerated rendering at 120fps).

## Requirements

- **Navigation Bar Hold Accessibility Service (`NavBarHoldAccessibilityService.kt`):**
  - Uses `TYPE_ACCESSIBILITY_OVERLAY` (no extra `SYSTEM_ALERT_WINDOW` friction needed once Accessibility is enabled) to place a thin, invisible touch strip centered on the bottom navigation bar pill.
  - Configurable parameters (persisted via DataStore):
    - Enabled/disabled switch.
    - Hold duration threshold (default `350ms`, range `200ms–700ms`).
    - Trigger bar width (default `120dp`, range `60dp–220dp`) and height (default `22dp`).
    - Auto-hide when IME/keyboard is visible or in landscape fullscreen (to avoid interfering with typing/gaming).
  - Touch handling:
    - Does **not** break normal swipe-up (Home/Recents) or horizontal pill-swipe (app switching): if pointer moves beyond touch slop before hold threshold, immediately cancels hold and lets normal interaction proceed; keep touch strip thin and pass-through when idle where possible.
    - On hold progress: starts glow animation + subtle progressive haptic (`HapticUtil` from `md3-design`).
    - On reaching hold threshold: fires stronger confirmation haptic + completes glow burst → invokes `CircleToSearchTrigger`.
- **YOYO-Style Glow Overlay (`YoyoGlowOverlayView.kt`):**
  - Full-screen non-touchable (`FLAG_NOT_TOUCHABLE | FLAG_NOT_FOCUSABLE | FLAG_LAYOUT_IN_SCREEN`) overlay window shown only while holding/triggering.
  - Uses **AGSL `RuntimeShader`** (Android 13+ / API 33+, with Canvas radial-gradient fallback for API 30–32) to render a luminous multi-color gradient arc / edge aura (Google/Gemini-inspired blue → violet → cyan or YOYO-inspired aurora palette, selectable) rising smoothly from the bottom navigation pill along the screen edges as hold progresses, then expanding and fading out cleanly on trigger.
- **Quick Settings Tile (`CircleSearchTileService.kt`):**
  - Adds a "Circle to Search" tile to MagicOS Control Center for 1-tap access even if the user disables the nav-bar gesture.

## Files to Create

- `app/src/main/java/labs/hongducdev/magickit/service/NavBarHoldAccessibilityService.kt`
- `app/src/main/java/labs/hongducdev/magickit/service/YoyoGlowOverlayView.kt`
- `app/src/main/java/labs/hongducdev/magickit/service/CircleSearchTileService.kt`
- `app/src/main/java/labs/hongducdev/magickit/data/MagicKitPreferences.kt`
- `app/src/main/res/xml/accessibility_service_config.xml`

## Todo Checklist

- [ ] Create `MagicKitPreferences` (DataStore) for gesture width, height, hold duration, glow style, trigger mode, and haptics settings.
- [ ] Implement `YoyoGlowOverlayView` with AGSL `RuntimeShader` bottom-edge aurora glow animation + Canvas fallback.
- [ ] Implement `NavBarHoldAccessibilityService` with bottom-pill touch strip, touch-slop cancellation, haptic feedback, and `CircleToSearchTrigger` handoff.
- [ ] Implement `CircleSearchTileService` for Control Center quick trigger.
- [ ] Register AccessibilityService and TileService in `AndroidManifest.xml` + `accessibility_service_config.xml`.
- [ ] Test live on `PTP-AN10`: confirm normal swipe-up Home/Recents still works, holding nav bar shows smooth YOYO-style glow + haptic and triggers Google Circle to Search / Lens.

## Success Criteria

- Holding the bottom navigation pill for `350ms` plays a smooth, lag-free bottom-edge glow animation + haptic and opens Google Circle to Search (or Lens fallback).
- Normal swipe-up to Home, swipe-and-hold for Recents, and keyboard typing are not disrupted.
- Quick Settings Tile triggers Circle to Search cleanly after collapsing the shade.

## Risks & Mitigations

- **Touch strip interfering with MagicOS swipe-up gesture:** Because Android `TYPE_ACCESSIBILITY_OVERLAY` intercepts touches in its bounds, keep the strip strictly centered on the pill (e.g., `120dp × 20dp`), and if swipe-up is detected on the pill itself, immediately dispatch `performGlobalAction(GLOBAL_ACTION_HOME)` (or let the user adjust height/position or use a slightly offset/corner option) so Home gesture never feels broken.
- **MagicOS killing AccessibilityService in background:** Include a clear status indicator + 1-tap shortcut to MagicOS Battery → App Launch (Manual) settings in Phase 5.
