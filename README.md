# Call Copilot (Android)

A real-time Android live-call & meeting assistant built with **Kotlin + Jetpack Compose** that streams fast answers from **Gemini Flash** grounded in your uploaded **resume or reference documents (`PDF`, `DOCX`, `TXT`, `MD`)**.

## What's New in v1.2.0 (HR Live Call Mode)

- **Real HR Live Call Mode Toggle (`Live` & `Settings`):** Arms the `foregroundServiceType="microphone"` service cleanly from the foreground (Android 14+ compliant) so live `AudioRecord` + VAD listening and the draggable Floating HUD launch automatically as soon as an HR call connects via `TelephonyCallback` / `PhoneStateListener`.
- **One-Tap 4-Permission Setup Checklist:** Settings shows live status and one-tap **Grant** buttons for `RECORD_AUDIO`, `READ_PHONE_STATE`, `POST_NOTIFICATIONS`, and `SYSTEM_ALERT_WINDOW`, plus **App Info (Set Battery → Unrestricted)**.
- **Speakerphone Optimization & Resilient Mic Recovery:** Uses `VOICE_RECOGNITION` (fallback `MIC`) with independent hardware `NoiseSuppressor` (default ON), `AutomaticGainControl`, optional `AcousticEchoCanceler` (default OFF for speakerphone), and a **1.5-second retry loop** when the Phone app holds the mic or audio focus changes—showing exact statuses (`Waiting for mic...`, `Listening to HR...`, `Hearing HR...`, `Answering...`, `Mic muted by Android OS`).
- **Speakerphone Reminder Banner in Floating HUD:** Subtle overlay reminder to tap **Speakerphone** during active calls, alongside quick **Mute / Pause**, **Mode cycler**, **Minimize**, and **Close HUD** controls.
- **First-Person Polished Candidate Answers (`v1.1.3`+):** Strictly speaks in first person (`"I"`, `"my"`) grounded in your uploaded resume without repeating your name or robotic labels.
- **Clean Settings with Collapsed VoIP/WebRTC Info Dialog:** Moved the static dual-track WebRTC architecture blueprint into an info dialog at the bottom of Settings.

## Required Permissions

| Permission | Purpose |
| --- | --- |
| `INTERNET` | Direct HTTPS SSE streaming to Google's Gemini API |
| `RECORD_AUDIO` | Continuous microphone capture during speakerphone calls |
| `MODIFY_AUDIO_SETTINGS` | Check audio routing / speakerphone state |
| `FOREGROUND_SERVICE` & `FOREGROUND_SERVICE_MICROPHONE` | Keep HR Live Call Mode armed & active when switching to Phone/Dialer |
| `POST_NOTIFICATIONS` | Show visible ongoing listening status & blocked-call prompt (Android 13+) |
| `READ_PHONE_STATE` | Detect incoming/active/ended calls via `TelephonyCallback` |
| `SYSTEM_ALERT_WINDOW` | Show draggable Floating HUD overlay over the Phone app |

## Install on Android

1. Open **[Releases](../../releases)** and download the latest `CallCopilot-v1.2.0.apk`.
2. Open the downloaded file and tap **Install** (allow *Install unknown apps* if prompted).
3. In **Settings**: complete the 4-permission **Setup Checklist**, paste your free [Gemini API key](https://aistudio.google.com/apikey), tap **Test Key**, and toggle **HR Live Call Mode** ON.
4. In **Docs**: upload your resume or reference notes (`PDF`, `DOCX`, `TXT`, `MD`).
5. Before an HR call, keep **HR Live Call Mode** ON. When the call connects, tap **Speakerphone** and read live streaming answers directly in the Floating HUD.

> **Why SSE Audio Streaming instead of Gemini Live WebSocket?** On Google's free tier, Gemini Live API is tightly rate-limited (5 RPM / 20 RPD), whereas `gemini-3.5-flash-lite` / `gemini-3.1-flash-lite` over `streamGenerateContent?alt=sse` offer far more free requests per day with ~1–2s streaming latency.

## Build & Test

```bash
./gradlew testDebugUnitTest assembleDebug
```
