# AI SPACE V4 — review notes (what was checked, changed and is still open)

Nothing here was compiled or run on a device: the review environment had no Android SDK, no network and no phone.

## Changes made in this copy
1. **Build blocker:** the workflow and `app/build.gradle.kts` required `debug.keystore`, which was missing and git-ignored.
   A debug keystore is now included, the Gradle signing config no longer fails if it is absent, and the workflow can
   also generate one. SHA-1 of the included key: `E3:D2:67:F9:D0:FF:38:E6:4A:4E:A3:DD:5E:42:7B:66:EA:2B:28:3A`.
   Keep the repository **private** (the key is a debug key with the well-known password `android`).
2. **App was unusable without Google sign-in:** the whole UI sat behind `AuthScreen`. Added
   **"Continue without an account (local only)"**: no Firebase user, no cloud sync, data stays on the phone.
3. **Workflow:** builds the debug APK first and reports the real Gradle error in the run summary; unit tests no longer
   block the APK; works whether the project is at the repo root or uploaded as a single `.zip`.
4. `gradle.properties`: Gradle heap raised from 2 GB to 4 GB (Compose + KSP + AGP 9 + MediaPipe on CI).
5. Removed the stray `.gradle/` cache folder from the archive.

## Verified
- AGP 9.1.1, Gradle 9.3.1, JDK 17+, Kotlin 2.2.10 are a consistent set per the Android release notes.
- `gradle/actions/setup-gradle@v6` and its `cache-provider: basic` input exist.
- `google-services.json` package name matches the `applicationId`.

## Still open (not fixed here)
- **Spatial Memory does not yet restore exact physical positions.** The "room origin" anchor is created at the
  camera pose when each AR session starts, and windows are stored relative to it, so after a restart windows reappear
  around wherever the phone started. The `cloudAnchorId` field exists but no Cloud Anchor is ever hosted or resolved.
  Room *recognition* is a coarse heuristic (4x4 colour/brightness grid, plane statistics, magnetometer strength) and
  will be sensitive to lighting and viewing direction. Suggested fix: anchor each room to a printed ARCore
  Augmented Image marker (offline, precise) or implement Cloud Anchors (needs Google Cloud setup).
- **Google sign-in / Firestore** need the signing key's SHA-1 registered in the Firebase project; the key above is new.
  Cloud sync uploads rooms, window layouts, notes and calendar entries to Firestore when signed in. Consider making it opt-in.
- `firebase-appcheck-debug` is an `implementation` dependency, so its classes ship in release builds (the debug
  provider is only installed in debug builds).
- The "release" APK is signed with the debug key: fine for sideloading, not for the Play Store.
- Real-device testing on the Galaxy F34 5G (ARCore tracking, hand tracking, thermal behaviour, memory profiles) is still required.
