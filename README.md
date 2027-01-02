# Call Copilot (Android)

A real-time Android live-call & meeting assistant built with **Kotlin + Jetpack Compose** that streams fast answers from **Gemini Flash** grounded in your uploaded **resume or reference documents (`PDF`, `DOCX`, `TXT`, `MD`)**.

## What's New in v1.4.2 (Full Detailed Answer Length & HUD Scroll)

- **Higher Token Limits (`gemini-3.5-flash-lite`):** Updated `maxOutputTokens` to `250` (Bullets), `400` (Paragraph), and `1200` (Detailed) so Detailed answers never get cut off.
- **Distinct Mode Instructions + Detailed Priority Override:** Separate instructions for Bullets (`3–4` crisp bullets), Paragraph (`4–6` sentences), and Detailed (`150–250+` words with opening summary, `5–7` detailed resume-backed bullets, and closing impact/lessons). Detailed mode now explicitly overrides any base "keep it short" / "10–15 seconds" rules.
- **Smoother Long-Answer UI:** Dynamically expands and scrolls the Floating HUD (`320dp` max capped at `44%` screen height with persistent scrollbar and auto-scroll-to-top per question), fixes HUD drag view target, and keeps `InstantAnswerCard` full-width/unclipped with `80`-line expanded history cards.

## What's New in v1.4.1 (Custom System Prompt Priority Fix)

- **Stricter Custom Prompt Priority:** Removed conflicting `ALWAYS` / `STRICT PERSONA RULES` / `Format strictly` defaults whenever a custom system prompt is enabled, added explicit `PRIORITY RULE` reinforcement in both text and audio requests, and switched background/question wrappers to neutral phrasing (`REFERENCE BACKGROUND` / `USER QUESTION:`).
- **Settings `Save Prompt` Fix:** Saving edits to an already-saved custom prompt no longer unexpectedly flips the toggle back ON if you turned it OFF, while still auto-enabling on your very first save. Also adds a clear reminder if toggled ON while the text field is empty.

## What's New in v1.4.0 (Custom System Prompt)

- **Custom System Prompt (`Settings` + `Live` Quick Toggle):** Add and save your own custom system instruction in **Settings → Custom System Prompt** (with ON/OFF toggle, multi-line editor, character counter, `Clear`, and `Save Prompt`). Toggle it on/off anytime directly from the **`Custom Prompt`** chip on the **Live** screen.
- **Highest-Priority Injection Across Every Turn:** When enabled, your prompt is placed at the very top of Gemini's `system_instruction` (`gemini-3.5-flash-lite` and all Flash models) with explicit override framing plus a lightweight per-turn reminder in both text and audio requests so tone, length, persona, and formatting rules persist across every turn of the session.
- **Includes all `v1.3.0` / `v1.2.0` features:** `2nd Device / Laptop Mode` with `FLAG_KEEP_SCREEN_ON`, collapsed top-right `Mic blocked` pill, single concise mic-blocked banner, armed HR Live Call Mode, 4-permission Setup Checklist, independent `NoiseSuppressor`, `1.5s` mic retry recovery, and `18,000`-char resume grounding.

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

1. Open **[Releases](../../releases)** and download the latest `CallCopilot-v1.4.2.apk`.
2. Open the downloaded file and tap **Install** (allow *Install unknown apps* if prompted).
3. In **Settings**: complete the 4-permission **Setup Checklist**, paste your free [Gemini API key](https://aistudio.google.com/apikey), tap **Test Key**, and set your **Optional role / context** (e.g. `Java / Backend Developer`).
4. In **Docs**: upload your resume or reference notes (`PDF`, `DOCX`, `TXT`, `MD`).
5. On **Live**: toggle **HR Live Call Mode** before SIM speakerphone calls, or toggle **2nd Device / Laptop Mode** when taking the call on a laptop or second phone.

> **Why SSE Audio Streaming instead of Gemini Live WebSocket?** On Google's free tier, Gemini Live API is tightly rate-limited (5 RPM / 20 RPD), whereas `gemini-3.5-flash-lite` / `gemini-3.1-flash-lite` over `streamGenerateContent?alt=sse` offer far more free requests per day with ~1–2s streaming latency.

## Build & Test

```bash
./gradlew testDebugUnitTest assembleDebug
```
