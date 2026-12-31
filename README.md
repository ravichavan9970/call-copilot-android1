# Call Copilot (Android)

A real-time Android listening assistant built with **Kotlin + Jetpack Compose** that streams fast answers from **Gemini Flash** (free tier available) grounded in your uploaded **resume or reference documents (`PDF`, `DOCX`, `TXT`, `MD`)**.

## Features

- **Real-time listening & instant answers (~1–2s):** Streams responses token-by-token over HTTP/2 SSE (`streamGenerateContent?alt=sse`) using Android's speech recognizer with live partial transcripts and voice level bars.
- **Grounded in your resume / documents:** Upload multiple `PDF`, `DOCX`, `TXT`, or `MD` files directly from your phone. Active documents are parsed on-device and kept private in app storage. Short resumes are sent in full; longer files use keyword-based chunk retrieval to keep latency low.
- **Switchable Answer Formats:** Toggle anytime between:
  - **Bullets** — 3–5 scannable points for live calls
  - **Paragraph** — natural 2–4 sentence spoken reply
  - **Detailed** — summary + examples/metrics + follow-up tip
- **Multi-language support:** Speech input presets (`en-IN`, `en-US`, `en-GB`, `hi-IN`, device default) and answer language (`Match speaker`, `English`, `Hindi`, `Hinglish`).
- **On-device key encryption:** Your Gemini API key is encrypted with **Android Keystore (AES-256-GCM)** and never leaves your phone except in direct `x-goog-api-key` requests to Google's Gemini API.
- **Latest Gemini Flash models:** Supports `gemini-3.5-flash-lite` (default, fastest), `gemini-3.1-flash-lite`, `gemini-3.8-flash`, or a custom model ID.

## Important Android Audio & Privacy Notes

- **Call audio restriction:** Since Android 10+, third-party apps cannot directly capture internal audio from cellular calls or calling apps (WhatsApp, Zoom, Meet). Call Copilot listens through your **microphone**, so it works best on **speakerphone**, during **mock interviews/practice**, or when audio plays from a **laptop/second device**.
- **Consent & transparency:** Always follow applicable local laws and get consent before listening to or transcribing someone else's call.

## Install the APK on Android

1. Open the **[Releases](../../releases)** tab of this repository on your Android phone.
2. Download the latest `CallCopilot-v*.apk`.
3. Tap the downloaded `.apk` and press **Install** (enable *Install unknown apps* for your browser if prompted).
4. Open **Call Copilot** → **Settings** → paste your free Gemini API key from [Google AI Studio](https://aistudio.google.com/apikey) → tap **Test Key** → **Save Settings**.
5. Go to **Docs** → upload your resume or reference notes.
6. Go to **Live** → tap **Start Listening** (or type a question in the bottom box to test immediately).

## Build Locally

Requirements: JDK 17+, Android SDK (`platforms;android-35`, `build-tools;35.0.0`).

```bash
./gradlew testDebugUnitTest assembleDebug
```

The installable APK is written to:
`app/build/outputs/apk/debug/app-debug.apk`

## CI / Automated Releases

GitHub Actions (`.github/workflows/build-apk.yml`) runs unit tests and compiles an installable APK on every push to `main`. Pushing a version tag (e.g., `v1.0.0`) automatically publishes a GitHub Release with the `.apk` attached.
