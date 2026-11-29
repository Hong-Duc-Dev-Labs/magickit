---
title: OK Google wake word two-stage verification
date: 2026-11-29
summary: Fix missed and false OK Google triggers with anywhere-in-utterance matching plus free-form Vosk verification
---

# OK Google wake word two-stage verification

## What happened
OK Google hands-free wake word rarely fired, and sometimes opened the assistant on speech that never said "google".

Root causes (Vosk small en-us 0.15, grammar mode; vocabulary verified to contain ok/okay/hey/google):
- Misses: the grammar stage required the WHOLE utterance to equal "okay google". A leading "[unk]"/filler from breath or room noise, or a command spoken right after, made the match fail on both partial and final results.
- False triggers: a constrained grammar forces any speech (especially Vietnamese) onto its few phrases, and grammar-mode word confidences sit near 1.0. The partial-result path had no confidence check at all, only 240ms of stability.

## Decision
Two-stage detection:
- Stage 1 (`VoskWakeVerifier`): wake pair "ok/okay/hey google" can appear anywhere in the utterance; final results check confidence of the pair words only.
- Stage 2 (`WakeTranscriptVerifier` + `RecentAudio`): on a candidate, the last 3s of raw audio is replayed through a free-form (no grammar) Vosk recognizer; trigger only if its transcript contains a "google" form. On rejection the grammar recognizer is reset.

Files: `core/honor/WakeAudioPipeline.kt`, `service/OkGoogleVoiceService.kt`, `OkGoogleWakeWordMatcherTest.kt` (10 tests pass, assembleDebug OK, APK installed on device).

## Next steps
- Field-test on device; watch `adb logcat -s MagicKitOkGoogle` for "Wake candidate verify" lines.
- If accented "Ok Google" gets rejected by stage 2, widen the accepted google forms based on logged transcripts.
- Stage 2 adds roughly a few hundred ms of decode latency per candidate.

> Historical work record — not durable authority. Prefer docs/specs/ADRs for current decisions.
