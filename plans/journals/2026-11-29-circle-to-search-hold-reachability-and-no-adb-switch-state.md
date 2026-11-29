---
title: Circle to Search hold reachability and no-ADB switch state
date: 2026-11-29
summary: "Removed cooldown, fullscreen-only yielding, switches read state without ADB"
---

# Circle to Search hold reachability and no-ADB switch state

## What happened
- Hold-to-search became hard after the 1s post-touch cooldown. Native handle Circle to Search is gated by SystemUI `sIsCtsSupported`, which is false when `ro.product.locale.region=CN` (read-only), so the CN ROM always routes the handle hold to YOYO. EasyTap (reference) uses a bottom-edge bar, but on this device `NavigationBar0`/`GestureNavBottom` take every touch in y 2722-2800 (verified with TouchStates).
- YOYO / Google-mode switches showed OFF without Wireless ADB: `FeatureCard` forced `checked=false` when the toggle was disabled, and state was only read over ADB.

## Decision
- Removed the outside-touch cooldown; strip becomes non-touchable only while the nav bar is hidden (fullscreen apps), detected via window insets on the overlay.
- State is read in-app (`PackageManager.getApplicationEnabledSetting`, `Settings.Secure`); ADB `readState` is only a fallback. Google mode ON works without ADB when WRITE_SECURE_SETTINGS is granted and YOYO is already disabled. YOYO toggle, Google mode OFF and Honor restore still need ADB; restore no longer clears MagicKit prefs when ADB fails.

## Verification
Unit tests pass. On device without ADB both switches show ON matching system state; tapping the YOYO switch opens pairing without changing state. Fullscreen game makes the strip NOT_TOUCHABLE; home screen re-arms it; hold opens Lens.

> Historical work record — not durable authority. Prefer docs/specs/ADRs for current decisions.
