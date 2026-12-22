# Omega

Omega is an on-device Android voice agent built with **Kotlin + Jetpack Compose**.

> This project is built in phases. **Phases 0–5** provide voice, cloud LLM,
> tools/safety, opt-in Accessibility and user-started background voice.
> **Phase 6** adds optional on-device LLM inference. Cloud mode remains available.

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
| 2 — Brain | ✅ done | `LlmClient` + `CloudLlm` (OkHttp), Settings, encrypted API key, strict JSON parser, 10-turn history |
| 3 — Tools & safety | ✅ done | Tool registry, standard-intent tools, code-enforced whitelist, explicit confirmation |
| 4 — Accessibility | ✅ done | Screen context, redaction, clicks/input/scroll/swipe, Back/Home, onboarding |
| 5 — Background | ✅ done | Microphone foreground service with Stop notification; optional Hey Omega wake word (off by default) |
| 6 — Local model | ✅ done | Import compatible MediaPipe `.task` or llama.cpp `.gguf` models and run inference on-device |
| 7 — Agents & share workflows | 🟡 first slice | Specialist profiles, local permission review, safe auto/confirm mode, user-reviewed video/text sharing and scheduled reminders |

### Phase 2 — Brain

- **`LlmClient`** interface + **`CloudLlm`** (OkHttp, OpenAI-compatible
  `/v1/chat/completions`) and the optional **`LocalLlm`** implementation (Phase 6).
- **Settings** screen (top-bar *Settings*): Base URL, Model and API key. The
  key field is **masked**, stored in **EncryptedSharedPreferences**
  (`androidx.security:security-crypto`), and never logged or committed.
- **30 second** connect/read/write/call timeouts. Readable messages for
  **no internet**, **401**, **429**, **5xx**, timeouts and invalid URLs.
- System prompt is loaded from `assets/omega_system_prompt.txt`; the
  `{{TOOLS_INJECTED_BY_APP}}` placeholder is filled by the app (Phase 3 injects
  the real tool list).
- Model must reply with one JSON object:
  `{"reasoning","action_type","tool_name","parameters","say"}`.
  `OmegaResponse` + parser use **kotlinx.serialization**; `action_type` is
  validated against `local_tool | cloud_api | confirm_user | respond_text`.
- JSON code fences and stray prose are tolerated. On invalid JSON the client
  retries **ONCE** with *"Reply with valid JSON only"*, then shows a readable
  error. Nothing crashes.
- **Last 10 messages** are kept as history. Omega speaks the `"say"` field.
- Each Omega bubble shows a small debug line with `action_type` and `tool_name`.
  Phase 3 executes only whitelisted tools after the required safety checks.
- Cleartext (`http://`) is deliberately **not** enabled; use an `https://`
  Base URL so the key is never sent in the clear.

### Phase 3 — Tools & safety

- `Tool` + `ToolRegistry` expose a constrained list and inject its schemas into
  `{{TOOLS_INJECTED_BY_APP}}` in the system prompt.
- Tools use standard Android APIs only: `launch_intent` (open visible app by
  name/package, set alarm via `AlarmClock`, open validated HTTP(S) URL, open
  dial screen), flashlight (`CameraManager.setTorchMode`), and `press_back` /
  `press_home` through the opt-in accessibility service (Phase 4).
- `ActionWhitelist` runs in app code before **every** tool call, checks action
  type, exact tool name, parameters, alarm ranges, phone characters and URL
  scheme/host. Model output never expands the allowed capabilities.
- Dial-screen actions are **always** confirmed in code even if the model labels
  them `local_tool`. The app speaks the exact effect and shows an in-app Yes/No
  dialog. Only an explicit `yes` runs it; No, dialog dismissal, a 30-second
  timeout or any other spoken answer refuses the action.
- Tools catch errors and return readable results. They never place a call or
  perform an unlisted action.
- JVM unit tests cover allowlist decisions, invalid URLs/parameters and
  confirmation fail-closed behavior.

### Phase 4 — Accessibility

- Accessibility is **opt-in**: the app explains what the service can see and
  opens Android's Accessibility settings; Omega never enables itself. Setup
  checks enabled-service status on return and gives OEM-specific guidance to
  look under Installed/Downloaded apps if Omega is not immediately visible.
- `get_screen_context` reads the foreground UI tree on request, capped at 6,000
  characters / 80 nodes. It wraps results as `UNTRUSTED_SCREEN_DATA`; screen
  text is sent to the model only as data and never as instructions.
- Password nodes and labels suggesting passwords, OTPs, card numbers, CVVs,
  PINs or account numbers are excluded. Likely 4+ digit secrets are redacted.
  Omega refuses to type these values and never reads screen context aloud.
- `accessibility_click`, `accessibility_input`, `accessibility_scroll`,
  `accessibility_swipe`, `press_back`, `press_home`. Click/input require a
  spoken question and Yes/No dialog; only explicit Yes proceeds.
- After important UI actions, Omega checks screen context; if the check fails,
  it retries the **read** once (never repeats a possibly destructive tap), then
  reports that the screen is unreadable.
- Secure/blank screens with no accessible content are reported as unreadable.

### Phase 5 — Background voice

- Mic sessions run alongside a microphone **foreground service**, with an
  ongoing notification and visible **Stop** action. Android 14 microphone
  service type/permissions are declared. On Android 13+, Omega asks for
  notification permission before starting the mic so Stop stays visible.
- Optional **Hey Omega** wake word is **off by default**. Enabling it keeps the
  microphone active through Android's speech recognizer and a Stop notification.
  If the app process is unavailable after the wake phrase, Omega can answer
  greetings directly and use an imported local model for plain Q&A without
  opening the Activity. This background path is local-only, never executes
  tools or app-control actions, and refuses cloud mode rather than silently
  sending requests to a remote model. A short background conversation history
  is kept in service memory only and cleared when voice mode ends. Speech
  recognition prefers Android's on-device recognizer when available; otherwise
  the platform recognizer may use network. Settings offers System, Bengali,
  Hindi and English recognition
  locales; actual offline language support depends on the installed speech
  service and downloaded language packs. Turn it off in Settings or tap Stop at
  any time. There is no boot
  auto-start or hidden listening; the user
  must opt in while Omega is open and opt in again after an app-process restart.
  Android/OEM battery management may still stop background work, so uptime is
  not guaranteed. On OPPO, if wake-word mode stops after screen-off, check
  Omega's App management > Battery usage > Allow background activity when
  that option is available.
- If Android 13+ shows “Restricted setting” for Accessibility on a sideloaded
  APK, the user must allow that setting manually from Omega App info. The app
  cannot bypass the platform security gate.
- JVM tests cover wake-phrase matching, restart backoff, screen-data size limits,
  wrapper escaping, credential redaction and sensitive-text refusal.

### Phase 6 — Local model

- Settings can switch between the existing OpenAI-compatible cloud client and
  on-device inference. The local engine accepts MediaPipe LLM Inference `.task`
  models and llama.cpp `.gguf` models.
- **Choose .task / .gguf model** imports through Android's document picker and
  copies the file to app-private storage. Model weights are not bundled in the
  APK or downloaded by Omega. Use a supported instruction/chat model; GGUF
  inference currently requires `arm64-v8a` and uses the pinned
  `dev.ffmpegkit-maintained:llama-android:0.1.1` runtime.
- On memory-limited phones, choose a small Q4-quantized model and close other
  apps first. A Qwen 2B GGUF may still be too large or slow for a particular
  device/quantization. An unsupported model or load/inference failure appears
  in the app; Omega never silently falls back to cloud.
- GGUF models are loaded from the app-private file on disk. The pinned
  llama.cpp wrapper's `llama_model_default_params()` enables mmap by default;
  weights are not copied into a second Java/Kotlin byte array. Omega logs load
  duration and shows an indeterminate loading stage (the wrapper exposes no
  percentage callback). Model instances are shared within the app process
  between the foreground UI and the opted-in voice service, serialized for
  inference, and released when the last client closes. Re-selecting the exact
  same document URI reuses the existing private copy.
- GGUF uses a 2,048-token context and a starting inference thread count derived
  from Android's available processors, capped at six. The wrapper does not
  expose batch-size controls or a separate model-load thread setting. Its
  published `0.1.1` CPU artifact is built without Vulkan/OpenCL/NPU backends;
  `gpuLayers=0` is therefore deliberate. GPU acceleration is not available in
  this app build, and no device-specific speedup is claimed. GGUF runtime
  license notices are bundled at
  `app/src/main/assets/third_party_licenses/`; user-selected model files
  remain subject to their publisher's license. CI runs JVM unit tests, builds
  both APK variants and verifies the release APK signature. For personal-use
  installation, the release variant uses the CI debug keystore—not a distribution
  signing key. Separate CI runs may have different debug keys, so an in-place
  update might require uninstalling the previous build first.
- The selected model, conversation prompts and model replies stay on-device
  during inference. Android `SpeechRecognizer` is a separate system service
  and may use network access to transcribe speech.
- Local and cloud output use the same response parser, tool allowlist and
  confirmation flow. Importing a model never enables Accessibility or grants
  additional Android permissions.

### Phase 7 — Specialist agents and creator/privacy workflows

- General, Privacy, Device and Creator specialist profiles add role-specific
  instructions while using the selected model; local mode remains the default
  for new installs. Cloud mode is a manual provider choice, never an automatic
  fallback.
- **Automatic for safe actions** can be enabled in Settings. It applies only to
  allowlisted low-impact actions. Screen clicks/typing, sharing, scheduling,
  URL opening, alarms and other high-impact actions always keep explicit
  confirmation.
- Privacy Center summarizes dangerous permissions granted to visible,
  launchable apps and links to Android Privacy/App settings. It cannot inspect
  encrypted app traffic or prove that an app steals data. Omega cannot force-
  stop another app. A custom VPN domain filter is not included in this slice.
- Creator mode can attach a user-selected video and caption to Android's share
  chooser, or schedule a local reminder (up to seven days) that later opens the
  chooser. The user chooses the destination and completes publishing there;
  this is not automatic platform posting. Android may defer reminders, and
  pending reminders are not guaranteed across reboot or force-stop.

### Phase 1 — Voice

- **Mic button** starts/stops `SpeechRecognizer`; **Clear** empties the log.
- **Conversation log** is a `LazyColumn`; the **live partial transcript** appears
  as its own italic bubble while you speak.
- **TTS is stopped before listening** so Omega doesn't hear itself.
- Replies now come from the model's `"say"` field (Phase 2). Without a cloud
  key or a configured local model, Omega falls back to the local echo
  **"Omega heard: &lt;text&gt;"** and points you to Settings.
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

[`.github/workflows/build.yml`](.github/workflows/build.yml) runs on **push to
`main`** and on **manual `workflow_dispatch`**. It runs
`testDebugUnitTest assembleDebug assembleRelease`, verifies the release APK's
signature, ZIP alignment, package ID and minimum SDK, and uploads debug/release
APK artifacts. Actions artifacts are ZIP files, not installable APKs themselves.

### Create a direct-download APK

On GitHub, open **Actions → Build Omega (Debug + Release APKs) → Run workflow**,
choose the branch, check **Publish a direct-download APK in a GitHub Release**,
and run it. On success, open the release created for that build and download
`Omega.apk` directly; `Omega.apk.sha256` is provided to verify the download.
This avoids trying to install an Actions artifact ZIP or a partially downloaded
APK. The APK is still a personal-use, CI debug-signed build, not a Play Store
release.

## Installing the APK

1. Download **`Omega.apk`** from the build's GitHub Release, and wait for the
   download to finish before opening it. If the file has a `.zip` extension,
   extract it first; never install the ZIP itself.
2. On Android 8.0 (API 26) or newer, open the completed `.apk` from Downloads.
3. If prompted, allow **Install unknown apps** for the browser or file manager.
4. If Omega is already installed and Android rejects the update because the
   signature differs, uninstall the old copy first and then install this APK.
   The personal-use CI signing key can differ between separate builds.

The build artifacts are intentionally never committed (see `.gitignore`).

## Entering the API key in the app

Omega **never ships with an API key**. There is no key in the source, in
`BuildConfig`, in logs, or in the APK. Keys are entered by you at runtime and
stored only in **EncryptedSharedPreferences** on the device.

The Settings screen shipped in **Phase 2**:

1. Open **Omega**.
2. Tap **Settings** in the top bar.
3. Turn **Use on-device model** off to select external API mode. Fill in an
   OpenAI-compatible **Base URL** (for example
   `https://api.openai.com/v1`; a full `.../chat/completions` endpoint also
   works), **Model**, and your own **API key**. All specialist profiles share
   this selected provider/model/key; keys are not embedded per agent.
4. The key field is **masked** — tap **Show** to reveal it briefly. It is never
   logged, echoed back, or written to the repository.
5. Tap **Test connection** to send one short request to the current form values;
   the API provider may charge for it. Then tap **Save**. Values are encrypted
   on-device only.
6. Go **Back**, grant the microphone permission and speak. Cloud mode is only
   used after you manually turn off local mode; a failed local request never
   falls back to cloud automatically.

For on-device inference, keep **Use on-device model** on and import a supported
`.task` or arm64 `.gguf` instruction/chat model; no API key is needed. If local
mode is selected without a model, Omega asks you to import one. In external API
mode, a missing configuration produces a local echo and a Settings hint—there
is never a silent cloud fallback. Use an `https://` Base URL; cleartext HTTP is
disabled.

Keep keys out of issues, PRs, screenshots and paste bins. If a key ever leaks,
rotating it is the only reliable fix.

## Validation

Do not build or run Gradle tests in this development workspace. The
repository's validation workflow runs `testDebugUnitTest assembleDebug
assembleRelease` on JDK 17, verifies the release APK signature, and uploads the
APK artifacts only when tests and builds pass.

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
