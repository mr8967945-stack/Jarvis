# Jarvis Android - Stage 3 foundation

This project continues the uploaded Stage 2 project. It retains the existing Gemini/Claude streaming client, Compose holographic UI, and voice input/output, and adds the Stage 3 foundations below.

## New code

### 1. Persistent memory (Room)
- `:memory` now contains Room entities and DAO for conversations, messages, and editable memory facts.
- `MemoryRepository` exposes Flow-based history and CRUD operations.
- `MemoryCrypto` encrypts each title/message/fact field with AES-256-GCM using an Android Keystore key before writing it to Room. Only ciphertext is stored in those content columns.
- Example setup:

```kotlin
val database = JarvisDatabase.get(applicationContext)
val memory = MemoryRepository(database.jarvisDao())
val conversationId = memory.saveConversation(title = "New conversation")
memory.saveMessage(conversationId, role = "user", text = "Hello Jarvis")
memory.saveMessage(conversationId, role = "assistant", text = "Hello. How can I help?")
memory.saveFact("The user prefers concise replies")
```

Observe history with `memory.conversations()`, `memory.messages(conversationId)`, and `memory.facts()`. Delete a conversation with `deleteConversation(id)`, a fact with `deleteFact(id)`, or all local memory with `eraseAllMemory()`.

### 2. User-visible background service
- `JarvisForegroundService` provides a foreground-service foundation with a persistent notification.
- Start it with `BackgroundServiceController.start(context)` and stop it with `BackgroundServiceController.stop(context)`.
- This is not an always-on wake-word listener. It does not silently keep the microphone open. A continuous voice feature must be explicitly started, visibly notified, and implemented with the required microphone foreground-service type and runtime permissions for the target Android version.

### 3. Screen lock command
- `DeviceLockController.activationIntent()` asks the user to explicitly enable Jarvis as a Device Administrator.
- After activation, `lockNow()` can lock the screen when the user issues a confirmed command.
- Do not activate this permission without the user's informed consent. The user can revoke it in Android settings.

### 4. Wi-Fi / mobile-data switching
- `NetworkSettingsController.openConnectivityPanel(context)` opens Android's Internet connectivity panel (where supported).
- `openInternetSettings(context)` opens Wi-Fi settings.
- Current Android versions restrict ordinary third-party apps from silently enabling/disabling mobile data or Wi-Fi. Therefore this code intentionally opens the system UI for the user to confirm the network switch; it does not pretend to toggle restricted radios directly.

## Important privacy distinction

The new AES-GCM code encrypts local memory fields at rest using a key protected by Android Keystore. **This is not end-to-end encryption for cloud AI conversations.** When you send a prompt to Gemini or Claude, the selected provider receives the plaintext prompt to generate a response. True end-to-end encryption would prevent that provider from reading the prompt and therefore cannot be used for normal cloud inference without a different trusted design. Do not advertise this build as E2EE. API keys continue to use the Stage 2 encrypted settings store.

## Build and test
1. Open the `JarvisAndroid` folder in Android Studio.
2. Use JDK 17 and Android SDK Platform 37.
3. Sync Gradle and run the `app` configuration on an Android 8.0+ device.
4. Test Room persistence by creating a `MemoryRepository`, saving a conversation/message, closing and reopening the app, and observing the Flow.
5. Start/stop the visible foreground service using `BackgroundServiceController` from a user action.
6. Launch the device-admin activation intent from a user action. Only after the user enables it, call `lockNow()` after a clear lock command/confirmation.
7. Test the network helper: it opens the system connectivity panel/settings; the user completes the switch.

## Verification status

The source archive was inspected and the new source files were added. This environment does not have the Android SDK/Gradle build environment available, so a successful Android Studio Gradle build and physical-device test are **not claimed**. Check Gradle Sync/build in Android Studio before installing.

## Stage 2 limitations retained
- Speech recognition availability and language packs depend on the device's recognition service.
- Voice interruption is tap-to-interrupt, not always-on acoustic barge-in.
- Provider model IDs may need to be changed to models available to your API account.
