---
title: Trợ lý Google shortcut review fixes
date: 2026-11-29
summary: "Stop the exported shortcut from rewriting the system assistant, make the power binding reversible, drop Ok Google channels"
---

# Trợ lý Google shortcut review fixes

## What happened
Review of the "Trợ lý Google" shortcut (replacement for the removed offline Ok Google listener) found three issues:
1. The exported launcher alias ran `ensureGoogleVoiceInteraction()` in `AssistTriggerActivity.onCreate`, so any launch (including from another app, or double-press power after "Khôi phục mặc định Honor") silently rewrote `secure voice_interaction_service` to Google. Reproduced on device: VIS set to YOYO, launching the alias flipped it to Gsa.
2. One-tap power binding overwrote the user's previous double-press choice with no saved copy, and restoring Honor defaults left the binding in place.
3. The removed service's notification channel `magickit_ok_google_v3` stayed in app notification settings.

## Decision
- The shortcut never changes the system assistant. If Google is bound it uses `showAssist()`; otherwise it opens the Google app via `ACTION_ASSIST` (the only Google intent that shows UI when Google is not the assistant on MagicOS; `VOICE_COMMAND` resolves but shows nothing) and toasts how to enable Google mode.
- Previous `persist.sys.shortcut.power_double_click` mode and target are saved to DataStore before assigning. Tapping again, or restoring Honor defaults, writes them back.
- `MagicKitApplication` deletes the old Ok Google channels on start.

Verified on device (PTP-AN10): VIS stays YOYO after launching the alias; Google listens when it is bound; assign then unassign returns mode 4 / empty target; old channels are `mDeleted=true`. Unit tests 31/31.

## Next steps
- Unbinding cannot run on uninstall; the README tells users to unassign first.
- AI button binding is still unverified (no device with the key).

> Historical work record — not durable authority. Prefer docs/specs/ADRs for current decisions.
