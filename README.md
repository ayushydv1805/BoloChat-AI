# BoloChat AI

**Read in Hindi. Hear in Hindi.**

BoloChat AI is a native Android companion for translating newly appearing WhatsApp message text and reading it aloud.

## Phase 1

- Kotlin + Jetpack Compose Android application.
- Opt-in Android Accessibility integration.
- On-device language identification, translation, and Android text-to-speech.

## Phase 2

- Sequential translation/speech queue with a hard queue limit.
- Pause/resume and immediate stop-and-clear.
- Duplicate protection for recently read messages.
- Initial chat snapshot and scroll events update the baseline instead of reading history.
- Chat composer check before considering message candidates.
- Best-effort incoming-only filter or both-side reading.
- Hindi and English output.
- Installed Android voice selection, adjustable speech rate and pitch.

## Phase 3 — contact-aware reader

- Optional allow-list for specific WhatsApp contact/group chats.
- Contact names can be entered one per line or separated by commas.
- Exact, case-insensitive chat-title matching; unknown titles are rejected while allow-list mode is active.
- Chat title is read only from recognized WhatsApp accessibility resource IDs. If WhatsApp changes these IDs, contact-filter mode fails closed until the parser is updated.
- Improved chat-screen guard, message candidate filtering, and session reset when chat title changes.
- Shorter duplicate window with chat-title scoping, so repeated short messages are less likely to be suppressed across different chats.
- Unit tests for contact allow-list matching and fail-closed behavior.

## Important WhatsApp limitation

WhatsApp does not expose a public API for reading personal chats. BoloChat uses Android Accessibility only after the user manually enables it in Android Settings. It inspects only text exposed in the currently visible WhatsApp accessibility tree.

Incoming/outgoing classification still uses left/right bubble placement as a heuristic, not verified sender identity. Contact-title lookup relies on WhatsApp's current accessibility resource IDs and may stop matching after an app UI update. These features require testing on an actual device and may miss or misclassify text. The app does not bypass end-to-end encryption, access hidden databases, or read messages while WhatsApp is not visible.

## Supported output languages

Hindi and English are enabled using Google ML Kit on-device translation. Punjabi is not enabled in this version. Translation models download on demand and run locally after download. The first model download requires internet access.

## Build

1. Install Android Studio and Android SDK Platform 36.
2. Open this repository in Android Studio.
3. Use JDK 17 and Gradle 8.13.
4. Run gradlew.bat testDebugUnitTest assembleDebug on Windows, or ./gradlew testDebugUnitTest assembleDebug on macOS/Linux.

GitHub Actions runs unit tests and builds a debug APK on pushes and pull requests to main, and supports manual runs. The APK is uploaded as the BoloChat-AI-debug workflow artifact.

## Install and configure

1. Install the debug APK on an Android phone.
2. Open BoloChat AI and test Translate & speak.
3. Enable BoloChat AI — WhatsApp reader in Android Accessibility settings after reviewing the system disclosure.
4. Return to BoloChat and enable Automatic reading.
5. Optionally turn on Only read selected chats and enter names exactly as they appear in WhatsApp's chat header.
6. Open a WhatsApp chat and test with a new incoming text message.
7. Pause or stop reading whenever needed.

Disable Automatic reading or turn off the Accessibility Service in Android Settings to stop monitoring.

## Deployment targets

This is an Android application, not a website or hosted API. GitHub is the source-code and APK-artifact distribution target. Vercel and Render are intentionally not configured because there is no web frontend, server process, database, or API to host. Publishing to Google Play requires the owner's Play Console account, signing key, store listing, and required policy declarations; those cannot be created on the user's behalf without account access and explicit release approval.

## Privacy

There is no BoloChat backend, account system, analytics, or message-upload endpoint. Message text is handled in process memory. Preferences store only reading, allow-list names, language, voice, speed, and pitch locally. The Accessibility Service observes foreground package identity to stop speech outside WhatsApp; it does not inspect non-WhatsApp window text.
