# Phase 3: YOYO Toggle & Google Circle to Search Controller

## Context

- Verified live device values on Honor Magic7 Pro (`PTP-AN10`, MagicOS 11.0.0, Android 17):
  - YOYO package: `com.hihonor.magicvoice` (service: `com.hihonor.magicvoice/com.hihonor.magicvoice.voiceui.service.MagicVoiceInteractionService`).
  - Google App: `com.google.android.googlequicksearchbox` (service: `com.google.android.googlequicksearchbox/com.google.android.voiceinteraction.GsaVoiceInteractionService`, plus `omnient` entrypoints `ContextualSearchServiceEntrypoint`, `ExternalAppEntrypoint`, and Lens `SearchImageActivity`).
  - Key secure settings observed: `voice_interaction_service`, `assistant`, `assist_screenshot_enabled`, `assist_structure_enabled`, `hw_long_home_voice_assistant`.

## Requirements

- **Live State Reader (`HonorAssistantController.kt`):**
  - Query actual device state via `ShellExecutor`:
    - Is `com.hihonor.magicvoice` enabled or disabled (`pm list packages -d com.hihonor.magicvoice`)?
    - Current `voice_interaction_service` & `assistant` (Google vs YOYO vs Other).
    - Current `assist_screenshot_enabled`, `assist_structure_enabled`, `hw_long_home_voice_assistant`.
    - Is Google App installed (`com.google.android.googlequicksearchbox`)?
- **Non-Destructive YOYO Toggle:**
  - Disable YOYO: `pm disable-user --user 0 com.hihonor.magicvoice` (never `uninstall`, preserves all YOYO data & settings).
  - Enable YOYO: `pm enable com.hihonor.magicvoice`.
- **Google Assistant & Screen Context Switch:**
  - Enable Google mode:
    - `settings put secure voice_interaction_service com.google.android.googlequicksearchbox/com.google.android.voiceinteraction.GsaVoiceInteractionService`
    - `settings put secure assistant com.google.android.googlequicksearchbox/com.google.android.voiceinteraction.GsaVoiceInteractionService`
    - `settings put secure assist_screenshot_enabled 1`
    - `settings put secure assist_structure_enabled 1`
    - `settings put secure hw_long_home_voice_assistant 0` (stops MagicOS nav-bar from invoking YOYO).
  - Restore Honor defaults (1-tap recovery):
    - `pm enable com.hihonor.magicvoice`
    - Restore `voice_interaction_service` to `com.hihonor.magicvoice/com.hihonor.magicvoice.voiceui.service.MagicVoiceInteractionService`
    - `settings delete secure assistant`
    - `settings put secure hw_long_home_voice_assistant 1`
- **Circle to Search Trigger with Automatic Fallback (`CircleToSearchTrigger.kt`):**
  - Primary path (true Circle to Search): Attempt to trigger Google `Omnient` / `VoiceInteractionManagerService` (`ContextualSearch` / `MiCTS`-style invocation via shell or `VoiceInteraction` intent/binder).
  - Automatic fallback path (guaranteed working): If MagicOS 11 / Android 17 blocks `Omnient` (`Omnient is not available` or security exception), capture current screen (via `AccessibilityService.takeScreenshot` on API 30+ or shell `screencap`) and hand off directly to Google Lens (`com.google.android.googlequicksearchbox/com.google.android.apps.lens.SearchImageActivity` / `ACTION_SEND` image intent to `com.google.android.googlequicksearchbox`).
  - Persist user preference for trigger mode (`Auto (CTS → Lens)`, `Circle to Search only`, `Google Lens Screen`).

## Files to Create

- `app/src/main/java/labs/hongducdev/magickit/core/honor/HonorSystemState.kt`
- `app/src/main/java/labs/hongducdev/magickit/core/honor/HonorAssistantController.kt`
- `app/src/main/java/labs/hongducdev/magickit/core/honor/CircleToSearchTrigger.kt`
- `app/src/test/java/labs/hongducdev/magickit/core/honor/HonorAssistantControllerTest.kt`

## Todo Checklist

- [ ] Implement `HonorSystemState` data model and `HonorAssistantController` (read state, toggle YOYO, toggle Google mode, restore defaults).
- [ ] Implement `CircleToSearchTrigger` with primary `Omnient`/CTS invocation and automatic Google Lens screen-search fallback.
- [ ] Write unit tests for state parsing and exact ADB command generation using a fake `ShellExecutor`.
- [ ] Verify live on `PTP-AN10`: toggle YOYO off → confirm disabled; toggle back on → confirm restored; verify which CTS trigger path succeeds on MagicOS 11 / Android 17 and lock default strategy.

## Success Criteria

- Unit tests pass (`.\gradlew.bat testDebugUnitTest`).
- On `PTP-AN10`, YOYO disables and re-enables cleanly without losing data, Google Assistant & screen context flags update accurately, and invoking `CircleToSearchTrigger` opens Google Circle to Search (or seamlessly falls back to Google Lens with the current screen).

## Risks & Mitigations

- **Android 17 blocking `Omnient` invocation without privileged signature:** Test both `ContextualSearch` / `VoiceInteraction` trigger paths on `PTP-AN10` immediately in this phase; the `AccessibilityService.takeScreenshot` → Google Lens fallback guarantees the user always gets instant screen search even if Google restricts `Omnient` on CN ROM.
- **MagicOS resetting `voice_interaction_service` on reboot:** Display real-time state from the device on app open and provide a 1-tap re-apply button.
