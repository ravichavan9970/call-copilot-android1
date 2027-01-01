# Call Copilot (Android)

A real-time Android live-call & meeting assistant built with **Kotlin + Jetpack Compose** that streams fast answers from **Gemini Flash** grounded in your uploaded **resume or reference documents (`PDF`, `DOCX`, `TXT`, `MD`)**.

## What's New in v1.3.0 (2nd Device / Laptop Mode & Clean Mic-Blocked UI)

- **`2nd Device / Laptop Mode` Toggle (`Live`):** One-tap mode right next to **HR Live Call Mode** for interviewing next to a laptop or second phone. Bypasses `TelephonyCallback` call-state pausing/consent prompts, keeps continuous mic + VAD streaming active, and keeps the screen awake (`FLAG_KEEP_SCREEN_ON`) mid-interview.
- **No More Overlapping Mic-Blocked UI:** When Android mutes the mic during a SIM call, the Floating HUD automatically collapses into a tiny draggable **`Mic blocked`** pill on the top-right edge (tap to jump back to the app), the notification stays single-line, and the Live screen shows one concise banner with a one-tap **Switch Mode** button instead of repeating cards everywhere.
- **Tighter Resume & Role/Context Grounding:** Increased document context budget to `18,000` chars so full resumes (`PDF`/`DOCX`/`TXT`/`MD`) stay intact, and injected your **Optional role/context** field into both retrieval ranking and Gemini system/user prompts so answers match your target stack instead of generic AI text.
- **Includes all `v1.2.0` features:** Armed HR Live Call Mode foreground service, 4-permission Setup Checklist, independent `NoiseSuppressor` (default ON), optional `AcousticEchoCanceler` (default OFF for speakerphone), `1.5s` mic retry loop, speakerphone reminder banner, and collapsed VoIP/WebRTC info dialog.

## Required Permissions

| Permission | Purpose |
| --- | --- |
| `INTERNET` | Direct HTTPS SSE streaming to Google's Gemini API |
| `RECORD_AUDIO` | Continuous microphone capture during speakerphone or 2nd-device calls |
| `MODIFY_AUDIO_SETTINGS` | Check audio routing / speakerphone state |
| `FOREGROUND_SERVICE` & `FOREGROUND_SERVICE_MICROPHONE` | Keep listening active when switching to Phone/Dialer |
| `POST_NOTIFICATIONS` | Show visible ongoing listening status & blocked-call prompt (Android 13+) |
| `READ_PHONE_STATE` | Detect incoming/active/ended SIM calls via `TelephonyCallback` |
| `SYSTEM_ALERT_WINDOW` | Show draggable Floating HUD overlay / collapsed mic-blocked pill |

## Install on Android

1. Open **[Releases](../../releases)** and download the latest `CallCopilot-v1.3.0.apk`.
2. Open the downloaded file and tap **Install** (allow *Install unknown apps* if prompted).
3. In **Settings**: complete the 4-permission **Setup Checklist**, paste your free [Gemini API key](https://aistudio.google.com/apikey), tap **Test Key**, and set your **Optional role / context** (e.g. `Java / Backend Developer`).
4. In **Docs**: upload your resume or reference notes (`PDF`, `DOCX`, `TXT`, `MD`).
5. On **Live**: toggle **HR Live Call Mode** before SIM speakerphone calls, or toggle **2nd Device / Laptop Mode** when taking the call on a laptop or second phone.

> **Why SSE Audio Streaming instead of Gemini Live WebSocket?** On Google's free tier, Gemini Live API is tightly rate-limited (5 RPM / 20 RPD), whereas `gemini-3.5-flash-lite` / `gemini-3.1-flash-lite` over `streamGenerateContent?alt=sse` offer far more free requests per day with ~1–2s streaming latency.

## Build & Test

```bash
./gradlew testDebugUnitTest assembleDebug
```
