# Phase 5: MD3 Expressive UI Wiring & On-Device QA

## Context

- UI must strictly follow `C:\Users\hongducdev\.agents\skills\md3-design\references\design-contract.md` and `kit-contents.md`:
  - Pitch-black dark theme (`#000000` surface), Google Sans Flex font (`ROND` axis), 24dp outer / 4dp inner grouped cards (`RoundedCardContainer`), `PullTitleHeader`, `EssentialsFloatingToolbar`, 150dp bottom padding so floating toolbar never covers content, and `HapticUtil` on every toggle/button.

## Requirements

- **ViewModel (`MagicKitViewModel.kt`):**
  - Combines `LocalAdbManager.state`, `HonorSystemState`, `AccessibilityService` running status, and `MagicKitPreferences` into a single reactive `UiState`.
  - Handles user intents: start pairing notification, manual pair dialog, reconnect ADB, toggle YOYO, toggle Google mode, test Circle to Search, restore Honor defaults, open Accessibility / Wireless Debugging / Battery settings.
- **2-Tab `EssentialsAppShell` Layout:**
  - **Tab 1 — `MagicKit` (Main Controls):**
    - **Status Hero / Grouped Card:** Wireless ADB status pill (Connected / Disconnected) with 1-tap **Ghép nối không dây** (launches pairing notification + opens Wireless Debugging settings) & **Kết nối lại**; live badges for YOYO (Đang bật / Đã tắt) and Assistant (Google / YOYO).
    - **Control Group (`RoundedCardContainer`):**
      - Switch: **Tắt YOYO AI Agent** (freeze/unfreeze `com.hihonor.magicvoice` without deleting).
      - Switch: **Chế độ Google & Screen Context** (switches `voice_interaction_service` + screen flags).
      - Switch: **Giữ thanh điều hướng → Circle to Search** (shows Accessibility status & opens settings if not enabled).
    - **Quick Actions Group:**
      - Button: **Thử Circle to Search ngay** (triggers preview glow + CTS/Lens).
      - Button: **Khôi phục mặc định Honor** (confirmation dialog → re-enables YOYO & resets settings).
  - **Tab 2 — `Cài đặt` (Tuning & Preferences):**
    - **Cử chỉ & Hiệu ứng:** `ExpressiveSlider` for hold duration (`200–700ms`) and bar width (`60–220dp`), `SegmentedPicker` for Glow palette (Google Aurora / YOYO Cyan / Monochrome) and Trigger mode (`Tự động`, `Circle to Search`, `Google Lens`).
    - **Hệ thống & Rung:** Haptics toggle + mode (`Normal` / `Stronger`), shortcut to MagicOS App Launch (chống giết nền), and about/license card (Google Sans Flex OFL + Shizuku/libadb-android attribution).
- **On-Device Verification (`md3-design` Done-when gate):**
  - Run `.\gradlew.bat testDebugUnitTest assembleDebug`.
  - Install on `PTP-AN10`, test full end-to-end flow (pair → disable YOYO → enable Google → hold nav bar with glow → re-enable YOYO).
  - Capture screenshots (`adb exec-out screencap -p`) of Tab 1, Tab 2, and pairing dialog in dark mode (and light mode) and verify layout, spacing, 24dp/4dp card corners, Google Sans Flex font, and no floating-toolbar overlap.

## Files to Create / Modify

- `app/src/main/java/labs/hongducdev/magickit/ui/MagicKitViewModel.kt`
- `app/src/main/java/labs/hongducdev/magickit/ui/screens/HomeScreen.kt`
- `app/src/main/java/labs/hongducdev/magickit/ui/screens/SettingsScreen.kt`
- `app/src/main/java/labs/hongducdev/magickit/ui/components/WirelessPairingDialog.kt`
- `app/src/main/java/labs/hongducdev/magickit/MainActivity.kt` (wire real tabs & ViewModel)

## Todo Checklist

- [ ] Read `md3-design/references/design-contract.md` before writing UI screens to verify exact dp/shape/haptic tokens.
- [ ] Implement `MagicKitViewModel` connecting `LocalAdbManager`, `HonorAssistantController`, and `MagicKitPreferences`.
- [ ] Build `HomeScreen`, `SettingsScreen`, and `WirelessPairingDialog` using kit `RoundedCardContainer`, `SettingsItem`/`IconToggleItem`, `ExpressiveSlider`, `SegmentedPicker`, and `HapticUtil`.
- [ ] Wire `MainActivity` with 2-tab `EssentialsAppShell` and persist haptics preference on startup.
- [ ] Run `.\gradlew.bat testDebugUnitTest assembleDebug` and install onto `PTP-AN10`.
- [ ] Run full on-device E2E verification and capture `screencap` screenshots to confirm `md3-design` fidelity.

## Success Criteria

- All unit tests and debug APK build pass cleanly.
- On `PTP-AN10`, every switch reflects real device state, toggles YOYO cleanly without deleting it, and nav-bar hold plays YOYO-style glow + launches Google Circle to Search / Lens.
- Captured screenshots confirm pitch-black theme, 24dp/4dp grouped cards, Google Sans Flex font, and 150dp bottom clearance above the floating pill toolbar.

## Risks & Mitigations

- **UI drift from `sameerasw/essentials`:** Strictly reuse installed kit components (`RoundedCardContainer`, `ExpressiveSlider`, `SegmentedPicker`, `EssentialsAppShell`) and check `design-contract.md` before styling any custom card.
