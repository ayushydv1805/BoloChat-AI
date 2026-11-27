# BoloChat AI

**Read in Hindi. Hear in Hindi.**

BoloChat AI is a native Android companion for translating newly appearing WhatsApp message text into Hindi and speaking it aloud.

## Phase 1 includes

- Kotlin + Jetpack Compose Android application with a dark, mobile-first dashboard.
- Connection status and clear setup flow for Android Accessibility permission.
- Optional Accessibility Service scoped to WhatsApp's package, requiring manual user opt-in.
- On-device language identification and Hindi translation with Google ML Kit.
- Hindi text-to-speech via the Android TTS engine.
- Translation-and-speech test, replay button, and adjustable speech speed.
- Local preferences only; no BoloChat backend or message upload.

## Important limitation

WhatsApp does not expose a public API for reading personal chats. The integration therefore uses Android Accessibility only after the user enables it in Android Settings. It can inspect only text exposed in the currently visible WhatsApp accessibility tree.

The first view after opening a chat is treated as history; later visible, left-aligned text candidates are treated as possible incoming messages. **Bubble alignment is a heuristic, not reliable sender identity.** WhatsApp versions, group chats, device layouts, and accessibility-tree changes can cause missed or misclassified text. This requires real-device testing before relying on it. It does not bypass encryption, access hidden databases, or read messages while WhatsApp is not visible.

## Build

1. Install Android Studio and Android SDK Platform 36.
2. Open the repository in Android Studio.
3. Use JDK 17 and Gradle 8.13, then sync the project.
4. Run the app on Android 6.0+.

The first translation may download a language model. After download, translation runs on-device. Hindi speech requires a Hindi voice installed in Android Text-to-Speech settings.

## First run

1. Open BoloChat AI and press **Translate & speak** to test the pipeline.
2. Open Android Accessibility settings and enable **BoloChat AI — WhatsApp reader** after reviewing the system disclosure.
3. Return to BoloChat and enable **WhatsApp reading**.
4. Open a WhatsApp chat and test with a new incoming message.

Turn off the in-app reading switch or disable the Accessibility Service in Android Settings to stop monitoring.

## Privacy

BoloChat has no accounts, analytics, message-upload server, or cloud storage. Message text is handled in memory for translation and speech. Only local auto-read and speech-rate preferences are stored. Initial ML Kit model downloads require internet access; chat text is not sent to a BoloChat server.

## Status

Phase 1 is a foundation/device-test milestone, not a finished WhatsApp release. Reliable bubble parsing and sender classification, queue controls, contact-specific rules, multilingual output settings, and device compatibility testing remain future work.
