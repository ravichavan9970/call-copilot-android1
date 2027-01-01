# Call Copilot (Android)

A real-time Android live-call & meeting assistant built with **Kotlin + Jetpack Compose** that streams fast answers from **Gemini Flash** grounded in your uploaded **resume or reference documents (`PDF`, `DOCX`, `TXT`, `MD`)**.

## What's New in v1.1.0 (Real-Time Live Call Upgrade)

- **Continuous Background Microphone Pipeline (`CallCopilotService`):** Uses a `foregroundServiceType="microphone"` Foreground Service with persistent `Pause`/`Resume`/`Stop` notification controls so listening stays active when you switch to the Phone/Dialer app.
- **`AudioRecord` + Hardware AEC/NS + VAD (`AudioRecordEngine` & `VoiceActivityDetector`):** Captures 16 kHz mono PCM16 using `VOICE_COMMUNICATION` with hardware `AcousticEchoCanceler`, `NoiseSuppressor`, and `AutomaticGainControl`, adaptive noise floor tracking, 300ms pre-roll ring buffer, and zero SpeechRecognizer beeps. Encodes utterances to WAV and streams directly to Gemini Flash-Lite (`inlineData` `audio/wav` over HTTP/2 SSE) for single-hop **live transcript + instant answer**.
- **Echo & Noise Filtering:** Quick toggles on the Live screen and Settings for **Questions only** (Gemini returns `[SKIP]` on noise/small talk) and **Ignore my own voice (echo guard)**.
- **Live Call Detection (`CallStateMonitor`):** Uses `TelephonyCallback` (API 31+) with `PhoneStateListener` fallback (API 26–30) to detect calls, show live **Speakerphone ON/OFF** status, prompt you to confirm consent before listening, and auto-pause when the call ends.
- **Optional Floating Overlay HUD (`FloatingHudController`):** Compact, draggable, user-controlled `SYSTEM_ALERT_WINDOW` card floating over the Phone/Dialer app with live transcript, streaming answer, latency pill, speakerphone badge, mode cycler, minimize/expand, and consent button.
- **SpeechRecognizer Fallback & VoIP/WebRTC Blueprint:** Keep `Android SpeechRecognizer → Text` selectable in Settings if you prefer zero audio bytes uploaded, plus an expandable **In-App VoIP / WebRTC Routing** architecture guide explaining direct dual-track incoming/outgoing audio without speakerphone.

## Required Permissions

| Permission | Purpose |
| --- | --- |
| `INTERNET` | Direct HTTPS SSE streaming to Google's Gemini API |
| `RECORD_AUDIO` | Continuous microphone capture during speakerphone calls |
| `MODIFY_AUDIO_SETTINGS` | Check audio routing / speakerphone state |
| `FOREGROUND_SERVICE` & `FOREGROUND_SERVICE_MICROPHONE` | Keep listening active when switching to Phone/Dialer |
| `POST_NOTIFICATIONS` | Show visible ongoing listening notification (Android 13+) |
| `READ_PHONE_STATE` *(optional)* | Detect incoming/active/ended calls via `TelephonyCallback` |
| `SYSTEM_ALERT_WINDOW` *(optional)* | Show draggable Floating HUD overlay over the Phone app |

## Install on Android

1. Open **[Releases](../../releases)** and download the latest `CallCopilot-v1.1.0.apk`.
2. Open the downloaded file and tap **Install** (allow *Install unknown apps* if prompted).
3. In **Settings**: paste your free [Gemini API key](https://aistudio.google.com/apikey), tap **Test Key**, optionally grant **Phone State** & **Display over other apps** permissions, and tap **Save Settings**.
4. In **Docs**: upload your resume or reference notes (`PDF`, `DOCX`, `TXT`, `MD`).
5. In **Live**: tap **Start Live Listening**, turn on **Speakerphone** during your call, confirm consent, and switch to the Phone app while the Floating HUD streams answers.

> **Why SSE Audio Streaming instead of Gemini Live WebSocket?** On Google's free tier, Gemini Live API is tightly rate-limited (5 RPM / 20 RPD), whereas `gemini-3.5-flash-lite` / `gemini-3.1-flash-lite` over `streamGenerateContent?alt=sse` offer far more free requests per day with ~1–2s streaming latency.

## Build & Test

```bash
./gradlew testDebugUnitTest assembleDebug
```
