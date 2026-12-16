# Omega

Omega is an on-device Android voice agent built with **Kotlin + Jetpack Compose**.

> This project is being built in phases. **Phase 0** was a minimal buildable
> skeleton (one *"Omega online"* screen + CI). **Phase 1** adds real voice:
> microphone button, live partial transcript, conversation log and spoken
> replies. Brain, tools, accessibility and the background service arrive in
> later phases.

## Tech stack

| Item | Version |
| --- | --- |
| Gradle (committed wrapper) | 8.7 |
| Android Gradle Plugin | 8.5.2 |
| Kotlin | 2.0.20 |
| JDK | 17 (Temurin on CI) |
| minSdk / targetSdk / compileSdk | 26 / 34 / 34 |
| Jetpack Compose | Material 3 (BOM 2024.09.02) |

Application id / package: `com.omega.assistant`.

Source layout under `app/src/main/java/com/omega/assistant/`:

```
ui/       Compose screens, theme, VoiceViewModel  (Phase 0+)
brain/    LLM client, parser, settings           (Phase 2+)
tools/    Tool interface and registry            (Phase 3+)
safety/   Action whitelist, confirmations        (Phase 3+)
service/  SpeechRecognizer/TTS wrapper            (Phase 1+)
           Foreground / accessibility service    (Phase 4-5+)
util/     Small shared helpers                   (Phase 0+)
```

## Phase status

| Phase | Status | What it adds |
| --- | --- | --- |
| 0 — Repo & CI | ✅ done | Skeleton screen, Gradle wrapper, CI workflow, APK artifact |
| 1 — Voice | ✅ done | Mic button, live partial transcript, conversation log, Clear, STT/TTS, `RECORD_AUDIO` permission |
| 2 — Brain | ⏳ next | `LlmClient`, Settings, encrypted API key, JSON parser |
| 3 — Tools & safety | planned | Tool registry, whitelist, confirmations |
| 4 — Accessibility | planned | Screen context, clicks, onboarding |
| 5 — Background | planned | Foreground service, wake word |
| 6 — Local model | optional | On-device LLM routing |

### Phase 1 — Voice (current)

- **Mic button** starts/stops `SpeechRecognizer`; **Clear** empties the log.
- **Conversation log** is a `LazyColumn`; the **live partial transcript** appears
  as its own italic bubble while you speak.
- **TTS is stopped before listening** so Omega doesn't hear itself.
- Replies are currently the Phase 1 test echo: **"Omega heard: &lt;text&gt;"**
  (the real LLM brain is Phase 2).
- Recognizer errors (no match, timeout, busy, network, permissions, …) are
  mapped to short readable messages shown inline — nothing crashes.
- `SpeechRecognizer` / `TextToSpeech` run on the main thread, keep only the
  **application** context, and are released in `ViewModel.onCleared()`.
- `RECORD_AUDIO` is requested at runtime. If it is **permanently denied**, a
  banner appears with a button that opens **App Settings**.
- Manifest declares `<queries>` for `RecognitionService` and `TTS_SERVICE`
  (required on Android 11+).

## Building on CI

**Do not build on your local machine.** All builds run on GitHub Actions. The
project does **not** depend on `local.properties`, `aapt2` overrides, or any
machine-specific SDK path; the Gradle wrapper (`gradlew` + the committed
`gradle-wrapper.jar`) is all that is needed.

[`.github/workflows/build.yml`](.github/workflows/build.yml) triggers on
**push to `main`** and on **manual `workflow_dispatch`**. It:

1. `actions/checkout`
2. `actions/setup-java` — Temurin JDK 17
3. `android-actions/setup-android` — Android SDK, platform 34, build-tools
4. Gradle caching (`gradle/actions/setup-gradle`)
5. `./gradlew testDebugUnitTest assembleDebug`
6. uploads `app/build/outputs/apk/debug/*.apk` as artifact **`omega-debug-apk`**

### Run the build manually (any branch)

On GitHub: **Actions → "Build Omega (Debug APK)" → Run workflow → choose the
branch → Run workflow**. This is how a phase is validated *before* it is merged
to `main`. Pushes to `main` trigger the same build automatically.

The workflow is green only if the app compiles **and** the JVM unit tests pass.

## Downloading and installing the APK

1. Open the successful workflow run on GitHub.
2. Scroll to **Artifacts** and download **`omega-debug-apk`** (a `.zip`).
3. Unzip it — you get `app-debug.apk`.
4. Copy it to your Android device (USB, Drive, email to yourself, `adb`, …).
5. On the phone, open the file and tap **Install**. If prompted, allow
   **"Install unknown apps"** for whichever file manager / browser you used.
6. Alternatively, from a computer with the Android SDK:
   `adb install -r app-debug.apk`

The artifact is a **debug** build signed with the auto-generated debug key; it
is not a Play Store release build. **Android 8.0 (API 26) or newer** is
required. Debug APKs are build outputs and are intentionally never committed
(see `.gitignore`).

## Entering the API key in the app

Omega **never ships with an API key**. There is no key in the source, in
`BuildConfig`, in logs, or in the APK. Keys are entered by you at runtime and
stored only in **EncryptedSharedPreferences** on the device.

> ⚠️ **Phases 0-1 have no networking and no key field yet** — the reply is a
> local echo. The Settings screen is delivered in **Phase 2 (Brain)**.

Once Phase 2 lands, the flow is:

1. Open **Omega**.
2. Tap the **Settings** (gear) icon.
3. Fill in **Base URL** (an OpenAI-compatible endpoint such as
   `https://api.openai.com/v1`), **Model** (e.g. `gpt-4o-mini`) and **API key**.
4. The key field is **masked**; it is never logged or echoed back.
5. Tap **Save**. Nothing is written to the repository.

Keep keys out of issues, PRs, screenshots and paste bins. If a key ever leaks,
rotating it is the only reliable fix.

## Optional local checks

You can run the same JVM unit tests locally without producing an APK:

```
./gradlew testDebugUnitTest
```

A JDK 17 is required. The authoritative build is still the CI run above.

## Security notes

- `.gitignore` excludes `local.properties`, `*.jks`, `*.keystore`, `.gradle/`,
  `build/` and `.idea/`.
- No secrets, tokens or API keys are ever committed, logged, or baked into the APK.
- The app uses only standard Android APIs (`Intents`, `AccessibilityService`,
  `SpeechRecognizer`, `TextToSpeech`). No root, no hidden APIs.
- Code is kept simple, commented, and catches errors to show a readable
  message instead of crashing.

## License

Private project.
