---
title: Nav bar hold overlay blocked bottom app controls
date: 2026-11-29
summary: Strip steps aside after app touches and passes non-hold taps through
---

# Nav bar hold overlay blocked bottom app controls

## What happened
Holding the nav bar to open Circle to Search blocked bottom controls in other apps (e.g. the X button in a game): taps never reached the app and longer presses fired the search.

Root cause (measured with `dumpsys input`): `NavigationBar0` is a TRUSTED_OVERLAY that takes all touches in y 2722-2800, so the `TYPE_APPLICATION_OVERLAY` strip in `NavBarOverlayService` must sit above it (frame [423,2645][857,2729]), over app content, and it consumed every touch there.

## Decision
- Strip gets `FLAG_WATCH_OUTSIDE_TOUCH`; any touch on the app makes it `FLAG_NOT_TOUCHABLE` until 1s of idle, so follow-up taps on bottom controls go to the app natively.
- A non-hold tap/swipe on the strip switches to pass-through and, when Wireless ADB is connected, is replayed via `input tap` / `input swipe` (about 25ms startup on device). Without ADB the first tap after idle is still eaten; the next one works.
- Holds still trigger Circle to Search.

## Verification
On PTP-AN10: inputConfig toggles NOT_TOUCHABLE after an outside tap and re-arms after idle; TouchStates routes a touch at the strip to the app (Calculator) after an app touch; a 1.3s hold still opened Google Lens.

## Next steps
- Test with the reporting game in real play.
- Replay depends on Wireless ADB being connected (it was not connected on the device during the test).

> Historical work record — not durable authority. Prefer docs/specs/ADRs for current decisions.
