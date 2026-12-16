# Omega

Omega is an on-device Android voice agent built with **Kotlin + Jetpack Compose**.

> This project is being built in phases. **Phase 0** is a minimal, buildable
> skeleton: one screen that says *"Omega online"*, plus CI that compiles, runs
> unit tests, and publishes a debug APK. Voice, brain, tools, accessibility and
> the background service arrive in later phases.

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
ui/       Compose screens and theme          (Phase 0+)
brain/    LLM client, parser, settings       (Phase 2+)
tools/    Tool interface and registry        (Phase 3+)
safety/   Action whitelist, confirmations    (Phase 3+)
service/  Foreground / accessibility service (Phase 4-5+)
util/     Small shared helpers               (Phase 0+)
```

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

> ⚠️ **Phase 0 has no networking and no key field yet** — the app is only a
> status screen. The Settings screen is delivered in **Phase 2 (Brain)**.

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
