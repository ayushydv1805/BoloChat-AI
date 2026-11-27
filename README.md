# BoloChat AI

**Read in Hindi. Hear in Hindi.**

BoloChat AI is a native Android companion for translating newly appearing WhatsApp message text and reading it aloud.

## Phase 1

- Kotlin + Jetpack Compose Android application.
- Opt-in Android Accessibility integration.
- On-device language identification, translation, and Android text-to-speech.

## Phase 2 — reading controls

- Sequential translation/speech queue with a hard queue limit.
- Pause/resume and an immediate stop-and-clear action.
- Recent-message deduplication to avoid repeated speech.
- Initial chat snapshot is treated as history; scrolling older messages only refreshes the baseline and does not read the backscroll.
- Chat-screen guard: it looks for the WhatsApp message composer before considering text candidates.
- Best-effort incoming-only filter based on left-side bubble placement, with an option to include both sides.
- Hindi or English output language.
- Choose among installed Android voices for the selected language.
- Adjustable speech rate and pitch.
- Stops queued speech when WhatsApp leaves the foreground or the chat composer is no longer visible.
- Preferences are stored locally.

## Important WhatsApp limitation

WhatsApp does not expose a public API for reading personal chats. This app therefore uses Android Accessibility after the user explicitly enables it in Android Settings. It only inspects the visible accessibility tree while the package is WhatsApp. For other apps, it checks only the package identity so it can stop speech; it does not retrieve or inspect their window content.

Incoming/outgoing classification remains heuristic: incoming WhatsApp bubbles are commonly left-aligned, but this is not a verified sender signal. UI versions, chat types, accessibility labels, and device layouts can cause misses or false positives. The service is best-effort and must be tested on a real device before relying on it. It does not bypass end-to-end encryption, read hidden databases, or read messages while WhatsApp is not visible.

## Supported output languages

Hindi and English are enabled. Punjabi is not included in this phase because it is not in the supported-language list for the selected Google ML Kit on-device translation API. ML Kit models are downloaded on demand; translation runs on the device after download. The first model download needs internet access. See the Google ML Kit supported languages page: https://developers.google.com/ml-kit/language/translation/translation-language-support

## Build

1. Install Android Studio and Android SDK Platform 36.
2. Open this repository in Android Studio.
3. Use JDK 17 and Gradle 8.13.
4. Run gradlew assembleDebug (Windows: gradlew.bat assembleDebug).

A GitHub Actions workflow builds a debug APK on pushes and pull requests to main, and also supports manual runs. The APK is uploaded as the BoloChat-AI-debug workflow artifact.

## First run

1. Open BoloChat AI and try Translate & speak.
2. Enable BoloChat AI — WhatsApp reader in Android Accessibility settings after reviewing the permission disclosure.
3. Return to BoloChat and turn on Automatic reading.
4. Open a WhatsApp chat, then test with a new incoming text message.
5. Use Pause reading or Stop speech and clear queue whenever needed.

Disable Automatic reading or turn off the Accessibility Service in Android Settings to stop monitoring.

## Privacy

There is no BoloChat backend, account system, analytics, or message-upload endpoint. Message text is handled in process memory; local preferences contain only reading, language, voice, speed, and pitch selections. The service observes foreground package changes to stop speech outside WhatsApp; it does not inspect non-WhatsApp window text.
