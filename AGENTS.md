# J.A.R.V.I.S. Mark II — development instructions

## Start here

- Read `JARVIS_PROJECT.md` for project goals, current architecture, prior fixes, device-test history and the roadmap.
- The checked-out source and current workflow configuration are authoritative; the handover is a dated snapshot, not a substitute for inspecting code.
- Read applicable nested AGENTS.md files and retain upstream license notices, attributions and model license/consent requirements.

## Working agreement

- Implement requested changes directly in the repository. Do not require the user to copy and paste Kotlin or edit line numbers manually.
- Prefer small, coherent, reviewable changes. Check git status, inspect relevant code and tests, and preserve unrelated edits.
- For every repository change, including documentation and configuration, use a dedicated branch, run relevant checks, commit, push to GitHub, and open a pull request against `main`. For follow-up work on an open pull request, update its branch. Verify the pull request and share the branch and pull request links with the user. If publishing fails, report the blocker and what remains local.
- Never push directly to `main` or merge without explicit user approval. Never force-push, reset unrelated work, or rewrite history.
- Do not silently change application ID, signing, model storage paths, database schemas, minimum Android version or dependencies. Explain any necessary migration and preserve installed model data/preferences across compatible updates.
- Keep the application offline-first. Use online services only when the requested feature needs them and connectivity is available. Report unavailable live data honestly; never invent weather or internet results.
- Keep the original JARVIS visual identity (dark navy, cyan, circular assistant core) while making controls clear and accessible. Reuse the working underlying Gallery inference stack rather than replacing it without cause.
- Keep replies short and spoken-friendly by default. Prefer a configurable calm male British-style voice when available, not an impersonation of a particular person.
- Make microphone/camera use transparent and permission-based. Preserve the off switch and lifecycle cleanup. Respect Android permission controls and user/guardian approval requirements; never bypass device restrictions.
- Do not commit personal transcripts, contacts, tokens, API keys, signing keys, downloaded model weights, local.properties, or private device identifiers. Do not introduce paid services or subscriptions without explicit approval.

## Build and test

As of the initial handover, the Android Gradle root is `Android/src`. The application module is `:app`. The checked-in build uses Java 21 in CI, Gradle wrapper 9.3.1, Android Gradle Plugin 9.1.1 and compile SDK 37.1 (sdkmanager package `platforms;android-37.1`), with minSdk 31 and targetSdk 37. Recheck these against the source before setup.

In a configured Android environment, run:

```sh
cd Android/src
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```

- Add focused regression tests for changed behaviour, especially wake phrase parsing, speech lifecycle, auto-send, tool routing and timeouts. Prefer deterministic pure logic or mocked services for JVM tests.
- Run the relevant unit tests and APK compilation before reporting a code change complete. If dependencies, Android SDK, emulators or hardware are unavailable, report exactly what could not run rather than claiming success. Do not hide failures by disabling tests.
- Preserve GitHub Actions workflows: `.github/workflows/android_unit_tests.yaml` and `.github/workflows/build_android.yaml`. Check workflow/job logs and verify the intended commit was tested.
- APK build output: `Android/src/app/build/outputs/apk/debug/*.apk`; CI artifact: `JARVIS-Mark-II`.
- Real microphone capture, Bluetooth routing, TTS quality, thermal performance, background behaviour and model inference require an actual supported Android device. Emulator or unit-test success is not proof of hardware behaviour.

## Reporting

For every implementation, summarize what changed, tests/builds actually run and their outcome, remaining limitations, how to validate on-device, and the relevant commit/PR/build link. Update `JARVIS_PROJECT.md` for material architectural changes or newly verified behaviour. Keep known issues and requested features distinct from confirmed functionality.

## Tablet update continuity from versionCode 61

- Preserve com.jarvis.markii, the pinned certificate in scripts/verify-update.sh and existing model paths. Increase versionCode for every new tablet build. Never offer the default Gradle debug APK as a tablet update.
- After tests and assembly, source /workspace/jarvis-android-env.sh and run scripts/sign-update.sh with a fresh absolute output filename under /workspace/JARVIS-builds. Verify the result with scripts/verify-update.sh and link the signed file. Never regenerate the key, expose signing material, or put it in Git.
- The private signing directory is /workspace/.jarvis-signing on this computer. If missing, restore the original from the owner's secure backup or use configured Actions secrets. The build workflow skips artifact distribution when credentials are absent.
