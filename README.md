# AI SPACE V4 — Spatial AR Workstation & Spatial Memory™

AI SPACE V4 is a native Kotlin & Jetpack Compose spatial computing workstation designed for **Samsung Galaxy F34 5G** (Exynos 1280, 6GB / 8GB RAM, 120Hz display) with a 60 FPS AR target.

> **Reviewed copy:** see `REVIEW_NOTES.md` for build fixes, local-only mode and open issues.

## Key Capabilities

- **Genuine ARCore + Camera Fallback**: `ArCoreSessionManager` & `ArSurfaceRenderer` provide 6DoF tracking, horizontal & vertical plane detection, hit-testing, and Depth API occlusion when supported, with CameraX 3DoF + Sandbox mode fallback. ARCore owns the camera session and passes downscaled RGB frames to MediaPipe without competing camera sessions.
- **Spatial Memory™ (Room-Aware Persistent Windows)**: Register, scan, name, rename, recalibrate, switch, and delete physical rooms (`Bedroom`, `Living Room`, `Studio`). Windows belong strictly to their assigned `roomId` and automatically hide when localization enters `Uncertain` mode or when moving between rooms, persisting both locally in Room/DataStore and in **Cloud Firestore** under `/users/{userId}/...`.
- **10-Gesture MediaPipe Hand Tracking**: Dual-hand tracking with One Euro filtering, confidence hysteresis, hold timers, and debounce (`POINT`, `PINCH`, `PINCH_DRAG`, `OPEN_PALM_HOLD` dock, `FIST_HOLD` minimize, `TWO_HAND_SCALE`, `TWO_HAND_ROTATE`, `SWIPE` workspace, `PEACE_HOLD` context menu, `THUMBS_UP` custom action).
- **Multiple Spatial Workspaces & Themes**: `Study`, `Coding`, `Entertainment`, `Personal`, and custom workspaces per room with `Minimalist Studio`, `Futuristic Lab`, `Dark Workspace`, and `Space Environment` themes.
- **Universal Android App Launcher**: Discovers launchable installed applications via `PackageManager` with search, categories, favorites, recents, and a customizable spatial dock. Native apps launch via standard Android intents; suitable web apps render inside the multi-tab `WebView` browser.
- **Gemini AI Assistant & Voice Control**: Structured natural-language command execution via **Firebase AI Logic** (`Firebase.ai` + App Check), offline deterministic spatial command fallback, Android `SpeechRecognizer`, and `TextToSpeech`.
- **Google Sign-In & Zero-Trust Cloud Sync**: Interactive `CredentialManager` Google Sign-In (`GetSignInWithGoogleOption`), per-user Firestore rules, and `DeployRules`-verified schema (`firebase-blueprint.json` + `firestore.rules`).
- **Productivity & Hardware Panels**: Multi-tab browser (bookmarks & history), Quick Notes, Tasks, Clock, Timer, Stopwatch with laps, Calendar, Calculator, Photo Picker & SAF File Manager, Notification Mirroring (`NotificationListenerService`), Virtual Keyboard/Touchpad, `MediaProjection` Screen Recorder, and Exynos 1280 6GB/8GB Thermal/RAM Telemetry.

## Architecture & Build

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease
```

### Verification Scope & Honest Limitations
- Compiled debug/release APKs, Robolectric + JUnit suites, and `@firebase/rules-unit-testing` security rules tests run in the build environment.
- Real-world 6DoF ARCore tracking, physical multi-room relocalization across rooms, MediaPipe live hand landmarks, and interactive Google Sign-In UI flows require physical hardware validation on the Samsung Galaxy F34 5G.
- Third-party native Android applications cannot be embedded inside third-party AR surfaces due to Android sandboxing; they are launched natively via intents.
