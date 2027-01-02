# J.A.R.V.I.S. Mark II — project handover

Initial handover: 22 December 2026. Based on prior project conversations and a read-only review of relevant files on the default branch. This captures context rather than a full code audit. Reinspect the checkout and verify current behaviour before changing anything.

## Goal and product direction

Create an original JARVIS-style Android personal assistant, initially on a tablet or phone, eventually portable with wireless earbuds and potentially a wearable form factor. Core AI and ordinary conversations should work locally without a recurring AI subscription. Network-dependent information should be optional and work when Wi-Fi or mobile data is available.

Experience: calm, professional, brief, natural conversation; occasional "Sir"; subtle British humour; an original dark navy/cyan HUD-like visual identity. The user wants an assistant, not simply a renamed model gallery. Keep the useful open-source inference components and provide a distinct user-facing workflow.

## Repository and development environment

- Repository: https://github.com/fsedgwick/JARVIS-Mark-II
- Default branch: `main`.
- Fork of Google AI Edge Gallery; retain the original open-source license notices and required third-party/model attributions.
- Android app Gradle root: `Android/src`; app module: `:app`.
- Kotlin, Jetpack Compose/Material 3, Hilt, coroutines/StateFlow; existing LiteRT-LM inference, ASR/TTS service providers, and model manager. Do not assume all upstream models/tools are active for JARVIS.
- Current namespace: `com.google.ai.edge.gallery`. Application ID: `com.jarvis.markii`. Version in inspected build file: 1.0.25 (60).
- Current compile SDK 37.1, target SDK 37, minimum SDK 31 (Android 12). Java 21 for CI, Gradle 9.3.1, AGP 9.1.1, Kotlin 2.2.21 in catalog. Verify these rather than arbitrarily downgrading to address tooling warnings.
- Build: `cd Android/src && ./gradlew :app:assembleDebug`.
- JVM tests: `cd Android/src && ./gradlew :app:testDebugUnitTest`.
- Build workflow: https://github.com/fsedgwick/JARVIS-Mark-II/actions/workflows/build_android.yaml (manual dispatch; artifact JARVIS-Mark-II).
- Test workflow: https://github.com/fsedgwick/JARVIS-Mark-II/actions/workflows/android_unit_tests.yaml (Android code changes on main/PR and manual dispatch; test report artifact).
- CI installs `platforms;android-37.1` using the Android SDK command-line tools. A past build failed because plain sdkmanager was not on PATH; using its explicit path fixed that issue.
- The project was previously edited manually in GitHub. Moving to Codex Cloud to inspect the repository, edit files, run tests/builds, review diffs and produce APKs. Start by configuring the environment and establishing a baseline; do not assume CI is green for the latest commit until checked.

## Device and model context

- Prototype tested on an Android Galaxy Tab S10 Lite with Samsung Galaxy Buds Live. No specific Bluetooth routing or performance guarantee has been verified across devices.
- Preferred chat model currently named `Gemma-4-E2B-it` (shown as about 2.6 GB on the prototype). Underlying model remains Gemma, while JARVIS is the assistant identity.
- The offline chat model has worked in earlier hands-on testing. Live internet services still need network access. The chosen local ASR/TTS engines and voice can depend on device settings and installed assets; inspect before changing them. Do not conflate text-to-speech with speech-to-text, or claim a specific speech model is selected without checking.
- A future portable phone needs Android 12+ for the current APK, sufficient physical RAM/storage and suitable inference performance. Target 8 GB RAM where practical; 6 GB is a candidate to test, not a guarantee. A Bluetooth earbud alone cannot run the full local model.
- The user would prefer first-run provisioning of the needed models, followed by reuse without repeat downloads. Preserve the existing model files, required license acceptance, download integrity, preferences, and app signing/identity when updating. Bundling multiple GB in an APK is not decided; consider a one-time managed download with clear progress and durable storage.

## Source map

Paths below are relative to `Android/src/app/src/main/java/com/google/ai/edge/gallery/`.

| File or directory | Purpose / current finding |
|---|---|
| `ui/home/HomeScreen.kt` | Custom JARVIS home, animated cyan core, Start Conversation, Vision, Audio, Models, Notifications, Settings. |
| `ui/navigation/GalleryNavGraph.kt` | For LLM chat, selects downloaded Gemma-4-E2B-it and navigates directly into its chat; otherwise falls back to the model-selection route. |
| `ui/llmchat/LlmChatModelHelper.kt` | Fallback JARVIS system instruction in conversation configuration. Applies under the existing no-tools/no-constrained-decoding/no-response-format condition when explicit system instruction is absent. |
| `ui/llmchat/LlmChatViewModel.kt` | Sends chat request; injects device date/time and online tool context from JarvisOnlineTools. |
| `ui/llmchat/JarvisOnlineTools.kt` | Weather intent matching, city extraction, Open-Meteo geocoding/forecast and offline/error fallback. |
| `ui/common/chat/ChatPanel.kt` | JARVIS-specific welcome, message styling and name; integrates hands-free controls and dispatches questions; disables manual dictation start while hands-free owns the microphone. |
| `ui/common/chat/ChatView.kt` | Shared chat screen; inspect alongside ChatPanel before making UI changes. |
| `ui/common/asr/JarvisHandsFree.kt` | Foreground hands-free wake phrase, follow-up capture, silence/time limits and diagnostic UI. |
| `ui/common/asr/ChatAsrDictationViewModel.kt` | Dictation start/finish/cancel, service lifecycle, error diagnostics and explicit recognizer reset. |
| `ui/common/asr/ChatAsrDictationCoordinator.kt` | Microphone permission, manual dictation callbacks, transcript merging and disposal. |
| `services/asr/` | ASR engine selection, provider, recording and engine implementations. |
| `ui/common/tts/TtsSpeakerButton.kt` | Chat streaming/auto-play effects and manual speaker control. |
| `ui/common/tts/TtsPlaybackController.kt` | TTS playback, streaming, controls, audio focus and rate. |
| `services/tts/`, `ui/modelmanager/` | Speech engines/settings and model management; inspect for provisioning and voice settings. |

Android manifest already declares INTERNET, CAMERA and RECORD_AUDIO. Having a declared permission does not guarantee runtime consent or background access. Check current resource, splash, settings, onboarding and model UI files before implementing those features.

## Current conversation and voice behaviour

### Personality

The inspected fallback system prompt says J.A.R.V.I.S. Mark II, calm/confident/professional, subtle British humour, "Sir" where appropriate. One short sentence for simple questions, normally up to three sentences, detailed explanations only when necessary. Direct answers, no repetitive introduction, no waffling, no invented information. Verify any other execution paths that supply explicit system instructions.

### Hands-free (implemented, needs regression and latency testing)

- User enables HANDS-FREE in the chat via the existing permission-aware control. It begins disabled; it is not an always-on background wake-word service.
- Wake phrase is "Hey Jarvis", matched case-insensitively at the start of the recognised utterance. `resolveJarvisQuestion` extracts the question or accepts a follow-up while activated.
- Current source is designed to stay activated after a submitted question and accept a follow-up without repeating the wake phrase; quiet follow-up falls back to requiring it again. Verify on hardware; do not assume it is flawless.
- It avoids overlapping ASR with assistant generation or TTS (including paused playback). TTS playback-start events also cancel dictation in the ViewModel. Backgrounding disables hands-free and cancels recording.
- Earlier defect: the first question was answered, but subsequent wake phrases were ignored, sometimes with microphone indicator/Recording=true and an empty live transcript. A later intermediate attempt caused repeated microphone restarting/errors even on first activation. Manual microphone dictation worked with hands-free off.
- Existing workaround: after submitting a question, set `resetRecognizer = true`. Once not busy, call `resetHandsFreeRecognizer()` to cancel dictation, cancel ASR services and release the active engine before restarting. Preserve this behaviour until an equivalent reliable lifecycle fix is proven.
- Current source has a 1000 ms initial/busy cooldown, 400 ms recognizer-reset cooldown, 1500 ms delay after submitting, 100 ms capture polling, 0.12 audio activity threshold, 1600 ms silence with question text and 3200 ms when no question text yet, 7 s follow-up window, 20 s fresh listening limit, up to 6 s final transcript wait and retries on error. These are observed implementation values, not ideal performance targets. Avoid blindly removing sleeps or reset calls. Instrument state transitions and measure before tuning, and preserve time for ASR to flush.
- Debug UI currently reports recording, live transcript, last heard and microphone error. Useful during development; move behind an optional diagnostic view for a polished UI and do not persist sensitive audio/transcripts by default.
- Most recent user feedback following recognizer reset was that the conversation felt a bit clunky and slow. Repeated turns and latency remain active validation items.

### Speech output

- In chat Audio settings, select Kokoro 82M (TTS) and tap **Use British male voice**. The shortcut appears when the engine lists a British male voice. It sets English (UK) and prefers George (`bm_george`), falling back to the first available British male in the list. Existing choices stay unchanged until tapped. Use the normal voice picker to preview alternatives. Verify sound and persistence after reopening on the tablet.

- Earlier issue: autoplay audio was cut up/lagging while manual replay was smooth; responses were also long and slow.
- Inspected `TtsPlaybackController` uses default speed 1.25x and returns early from LLM chat autoplay until the response is complete. `TtsChatEffects` still forwards streaming updates and final completion.
- An experimental change buffering a full sentence was reverted during debugging. Do not reintroduce speculative buffering without reproducing the issue.
- Later user feedback: voice no longer stuttered or lagged, but the microphone initially failed to resume for subsequent turns. Do not trade reliability for speed without tests.
- User prefers a configurable male British-style assistant voice (a similar available voice was selected when a suitable British male option was unavailable). Do not depend on a specific speaker identity or promise exact movie voice.
- Future interruption/barge-in requires deliberate audio-focus, generation cancellation, autoplay suppression and echo-handling design. The present half-duplex implementation does not listen while speaking. Manual stop/read-aloud controls and true voice interruption are distinct.

## Internet and tool behaviour

- Local chat works without internet for general questions. Online tools are explicit network capabilities, not inherent model knowledge.
- Current `JarvisOnlineTools.getContext` always provides device date/time. For a recognised weather request, it extracts an explicit city, queries Open-Meteo geocoding and weather APIs, and injects current conditions and two-day forecast into the model request. It asks for a city when absent and reports failures rather than inventing facts. This is implemented in source, not independently end-to-end verified against a live service in this handover.
- The user previously reported weather refusals and unrelated responses. Test intent detection, city extraction, tool failure paths, and faithful use of the retrieved weather data; consider deterministic rendering for simple facts.
- General internet search and service integrations are not verified features. Keep online requests scoped, asynchronous, time-bounded and honest about offline availability. Use explicit consent for location and other sensitive data.

## UI and model provisioning state

- J.A.R.V.I.S. Mark II uses an original segmented J and twin bars for its launcher, splash, dialogs, notifications and shared learning cards. The default Material palette is navy and cyan. Explicit Light and Auto choices are retained. The app terms and Gemma dialog keep their legal, model and privacy links. Keep the internal namespace, legacy deep links, provider names and attribution intact.
- Check the launcher with standard and themed icons, then check first-run terms, Settings, Models, chat, voice previews, notification icons and exported cards on the tablet.

- On first launch, accepting the app terms automatically queues missing Gemma-4-E2B-it and Kokoro 82M downloads after model discovery. No separate setup tap is required. Home checks for validated unmetered Wi-Fi while Home is resumed, and uses the existing memory, access and notification checks. Keep Wi-Fi connected during transfers. The initial wait survives reopening Home and can be cancelled. Later launches, upgrades and intentional deletions do not trigger a new setup. Use **Download missing models** for manual retries. The existing downloaders control ongoing transfers, retries and partial file support.
- A setup download of Kokoro enables automatic speech and prefers George or another British male when available unless an explicit engine selection exists. Already installed models keep their settings. Setup does not install ASR, replace an existing model, or accept agreements on the user's behalf.
- Tablet validation pending. Check fresh setup, offline wait and cancellation, an interrupted download, one model already installed, reopening with both present, spoken replies and preserving an explicitly chosen engine.

- The original custom home screen and dark chat styling were observed on the tablet before the broader branding pass.
- Downloaded preferred Gemma can be selected automatically when entering chat (existing navigation shortcut). This shortcut is independent of the setup card. Verify persistence on compatible upgrades.
- Keep technical model information visible in model/settings areas without presenting the assistant as "Gemma" by default. Do not hide required licenses or misrepresent the underlying model.
- Implement a branded first-run model/setup screen, useful progress and actionable errors; retain legitimate original licenses and consent. No forced redownload on normal closure or compatible APK upgrade.
- Existing model supports bounded multimodal inputs; earlier UI showed up to 10 images and one 30 s audio clip per chat. Do not remove these limits just by hiding UI text; validate backend/model constraints.

## Suggested roadmap (not yet approved for implementation in one batch)

1. Establish reproducible Codex Cloud Android build and local/CI unit-test baseline. Inspect recent history and existing tests.
2. Fix/verify repeat hands-free turns and follow-up behaviour; reduce measured wake-to-request and generation-to-speech latency while preserving smooth audio and manual dictation.
3. Make cancellation/interruptions deterministic; test with speaker and earbuds, prevent the assistant from transcribing itself.
4. Improve one-time model installation, persistence, first-launch setup, splash/loading presentation, app icon, model/chat navigation and consistent original UI.
5. Verify local date/time and live weather, then add carefully scoped internet tools with network/offline handling.
6. Design opt-in background wake-word detection within Android microphone foreground-service, notification, power and lifecycle rules; support a visible off switch. Investigate on-device lightweight keyword detection rather than continuous large-model dictation.
7. Verify Bluetooth microphone/audio routing and camera/image analysis on real hardware. Explore explicit camera commands and opt-in visual assistance; no covert or unrestricted recording or face recognition. Any identity-memory feature requires consent and privacy review.
8. Add opt-in persistent assistant memory with clear view/edit/delete controls. Consider authorised Spotify integration with official authentication/API support, and messaging only via supported, appropriately approved interfaces. Do not circumvent platform or family permissions.
9. Evaluate a portable phone and earbuds as the near-term wearable solution, and standalone compute only after compatibility, battery, thermal and offline performance are measured. Do not promise fully offline smart glasses or an earbud-only assistant without adequate hardware.

## Device acceptance checklist

- Fresh install: clear permissions/model license flow; first-time download progresses and handles interruption.
- Reopen app and install same-signature update: model data retained and chat selectable without repeat download.
- Offline airplane-mode test: ordinary chat and selected local speech functions work where supported; weather reports offline unavailability.
- At least five consecutive hands-free question/answer cycles: wake phrase, immediate question, follow-up with no phrase, timeout to standby, no duplicate submissions; repeat with Bluetooth earbuds.
- Manual dictation with hands-free off; turn hands-free off mid-capture; background/return with correct lifecycle and microphone indicator.
- TTS auto-play and replay: no stutter or speaking twice; correct speech rate; no recognition of JARVIS's own output. Test interruption only after implementing it.
- Weather: explicit city, missing city, unknown city, network error, and accurate use of successful live results.
- Vision: request permission and capture/analyse only when initiated/authorised, handle denial and cancellation.
- Build and tests: record exact commit, Gradle results and APK artifact link. Device behaviour must be reported separately.

## Next Codex task

Read this file and AGENTS.md, inspect git status and the current checkout, configure the Android SDK/toolchain and run the existing unit tests and debug APK build. Establish the baseline before implementing a specific requested feature. Report real results and blockers, then propose the smallest next change. The initial handover did not run tests or change app code.

### Hands-free voice interruption

With hands-free enabled in foreground chat, the existing recognizer listens during playback for “Jarvis stop”. Live recognition stops playback and keeps the microphone session open for a follow-up without “Hey Jarvis”. Only text following the command is eligible for submission. A command in the current spoken sentence is treated as possible speaker echo. Manual dictation retains its previous playback behaviour.

Device verification pending. Test a long reply on the tablet, interrupt mid-sentence with and without a pause before the next question, and verify natural playback, speaker echo rejection and microphone shutdown on backgrounding. Latency depends on recognition updates and audio routing.

### Automatic web search in JARVIS chat

Say or type “Search the web for the James Webb Space Telescope” for a single lookup. Search is automatic without a switch. Selected factual questions (including transcribed voice) are sent to Bing RSS and, if empty or unavailable, English Wikipedia. The filter is heuristic. Avoid sensitive queries. General web searches exclude attachment turns and chat history. Ordinary weather uses the existing Open-Meteo path.

JarvisWeb supplies up to three search snippets to the local model and appends result links or an unavailable notice. Snippets can be wrong, stale, or misleading. Results are leads, not verified citations. No API key or new dependency. Sample-response tests cover routing and parsing. Live provider availability, relevance, tablet link rendering and speech still need device testing because the development network blocked both services.

### Hands-free microphone recovery

Tablet report after adding voice interruption and web lookup: repeated microphone restart messages followed by an error. The user confirmed Android SpeechRecognizer error 11 (service disconnected) at initial activation. On disconnect hands-free retries with the same offline service without segmented session or extended minimum length extras until hands-free is toggled off. A transient playback-listener failure now waits for playback to end before resetting the recognizer without consuming normal listening retries. Ordinary failures recreate the engine before each bounded retry, including when preparation cleared the active engine type. Permission, missing model and unsupported hardware errors show guidance immediately. Verify first activation, interruption and several consecutive spoken turns on the tablet.

### Automatic spoken replies

JARVIS chat now sends completed assistant text directly from the active generation to the visible chat for speech. This avoids missing short answers when Compose never displays a partial token. The event is not replayed on reopening history. Appended web links remain visible but are excluded from automatic speech. Completed manual playback no longer blocks the next automatic reply. Keep the user's Auto-play preference and active manual playback controls. Verify short and long replies, manual replay followed by a new question, and hands-free interruption on the tablet. Tablet report with hands-free enabled: automatic speech silent and manual replay cut off within the first word. Concurrent recognition may take audio focus. Hands-free never stops playback merely to start recording. “Jarvis stop” is automatic while hands-free is active. During speech the system recognizer uses app-recorded PCM on Android 13+ to avoid opening the recognizer microphone over playback. If this capture path is unavailable, including older Android versions using system recognition, use Stop & Listen. Verify on hardware.

### Web search troubleshooting

Conversational requests such as “Can you tell me who invented radar?” and “Look up Mars” now trigger search. Gemma receives an explanation of app-assisted search. Web results indicate retrieved excerpts, no matching results indicates a valid empty response, and unavailable indicates both sources failed. A response without a search footer may have skipped routing. Live search is still unverified from this development environment.

### Free accuracy and listening improvements

No paid model or subscription. Direct offline answers for simple men's FIFA World Cup winner questions use a historical table covering 1930–2022. Other searches rank matching words and require requested years in excerpts or titles. This heuristic cannot verify claims. Follow-up listening still waits seven seconds for a question but allows up to 30 seconds total once words arrive, with 2.2 seconds of silence to finish. Check timing and live web results on the tablet.

### Search context and pauses

Eligible queries now go to Bing and English Wikipedia in parallel. Include up to three results, preferring different domains and using article introductions where available. Only the current query is sent, with short year corrections resolved locally after a recognised World Cup question. Search results remain unverified leads. Hands-free waits 4.2 seconds on likely incomplete phrases and 2.2 seconds otherwise. Check recognition, latency and source quality on the tablet.

The tablet reportedly responded to a 1998 question with a search command for 1982. The system prompt now avoids sample search commands. Regression cases exercise the exact reported question, spoken decades, split years and a spoken correction. A recognizer that actually transcribes a different valid year still needs user clarification.

### Optional background voice

After unlocking, open a fully loaded chat. The first setup offers automatic listening, enabling hands-free and auto-play on acceptance. Later ready chats automatically start the service if consent and permissions remain. Explicit Stop disables automatic start. Grant notifications and optionally Allow conversation bubble (display over other apps). Keep the chat in Recents. A non-sticky foreground service with microphone and playback types keeps the existing chat loop active while locked or using another app. The notification Stop action ends hands-free. With overlay access, the bottom-right bubble shows live words after activation and the latest question and answer. Tap the preview to scroll through the active chat’s text, tap Collapse to return, or × to dismiss without stopping voice. Returning to the app or locking the screen hides it. Locked and screen-off use is audio only. Existing floating logo permission also allows this text preview. No separate transcript is saved.

This uses continuous recognition with a partial wake lock during opt-in sessions, which can drain battery. Anyone nearby can activate it and hear answers, including chat context. It never unlocks the device or starts on boot. Closing the task, losing the chat composition or Android killing the process ends the session. Verify on tablet with screen locked and another app open, including follow-ups, interruption, Stop during generation, and microphone release. Real-device behaviour remains unverified.

### Hands-free timing update

First questions and follow-ups have no app duration cap once speech starts. Request final transcription after 1.5 seconds without detected speech or transcript changes. A standalone Hey Jarvis activates listening without sending an empty question. The 7-second idle follow-up window and 20-second idle wake listener refresh still apply before speech. Hands-free system recognition resets the segment restart counter after recognised speech. Android may still end recognition and final transcription can delay sending. Test long speech on the tablet.

### Guided startup after PR 14

After terms and model setup, the resumed home screen opens Gemma chat once when both Gemma and Kokoro are installed. Back returns to Home. Failed, missing or deliberately removed models leave setup visible. Explicit voice choices and prior background opt-out remain respected. Grant microphone and notification access when enabling automatic listening. Optional overlay and battery settings are available through Setup while background voice is active.

The foreground service must still be running for locked-screen wake detection. After a reboot or process termination, unlock and reopen JARVIS. Test setup on a fresh installation and a compatible update, including Back, skipping optional settings, notification Stop and locked-screen voice after idle.

### Visible transcript stuck without submission

Reported on tablet with the full question remaining on Live. A quiet system RMS reading of 0 dB normalizes to 0.167, above the old 0.12 threshold. After words arrive the 1.5-second timer now follows transcript changes, ignoring repeated text, trailing punctuation and microphone levels. Recover the live question if final recognition returns blank or the active finish stalls. Check steady background noise and long questions on the tablet, especially recognizers that emit partial text slowly.

### Faster spoken replies and voice shutdown

The first-run terms screen offers automatic Hey Jarvis or setup without background listening. Model terms, downloads and Android permissions still apply. Leave the ready chat in Recents after the background voice notification appears. Existing choices survive an update. “Jarvis, turn off” or “Hey Jarvis, turn off” disables hands-free and automatic startup until Background Voice is enabled again. “Jarvis, stop” still interrupts for another question. Voice commands require active recognition, including a supported playback monitor during speech.

Chat now sends cumulative speech updates at sentence boundaries, with a final event for unfinished text and short answers before visual sources are added. The shorter system prompt asks for the answer first. Check time to first word, pauses, interruption and repeated speech on a tablet. Web latency and model throughput still vary.

### Personal memory

In an unlocked JARVIS text chat, say or type “Remember my birthday is 15 March”, “Remember I prefer short answers”, “Remember Project Mercury uses Kotlin”, or “Remember this conversation”. The last command saves an extract of the last four text messages (130 characters each), not an automatic archive. Ask “What do you remember about me?”, “What do you remember about Mercury?” or “When is my birthday?”. “Correction: my birthday is 16 April” replaces the same named property. “Forget my birthday” removes one unambiguous match. Use MEMORY, then Edit, to inspect, change or delete an entry. Limit 100 notes of 600 characters each.

Explicit memory commands bypass chat persistence, web lookup and model generation. Ordinary chat history is separate and deleting a note does not erase prior chats. The app reads matching notes locally and maps short or detailed reply preferences to fixed style hints. No arbitrary saved note is injected into a prompt. Notes are stored in app-private noBackupFilesDir as JSON, with no account sync or additional encryption. Clearing data or uninstalling removes them. Anyone with access to the unlocked tablet can use memory. Avoid secrets. Locked memory requests are blocked and screen-off dismisses memory speech. Check on a tablet with a fresh chat, relaunch, hands-free, screen lock and speech playback.

### JARVIS Workshop and quiet follow-ups

WORKSHOP and MEMORY share the top of JARVIS chat. The unlocked Workshop uses an orthographic 3D camera, shaded polygons and frontmost polygon hit testing. Drag to orbit, pinch to zoom and tap a component or its name. Scroll the tools to change colour, dimensions and position. The robotic arm is a selectable eight-part example, not an articulated simulation. Projects hold up to 32 parts. Enter a name and Save before leaving. Projects reopens saved scenes with their view and selection. Replacing an existing project or discarding changed geometry requires confirmation. The app stores projects in private workshop.json outside backup. Uninstalling or clearing app data removes them. Unsaved changes can be lost on activity recreation.

With hands-free active, try “Hey Jarvis, create a model of a robotic arm”, “Hey Jarvis, make the base twice as wide”, “Hey Jarvis, rotate it 90 degrees”, “Hey Jarvis, save this as Project Atlas” and “Hey Jarvis, open Project Atlas”. Voice edits are fixed commands with visual feedback. There is no arbitrary text-to-mesh generation or CAD import. Verify gestures, sizes, permissions, speech and reopening after relaunch on a tablet.

A quiet microphone after a response now returns to wake-word mode 1.5 seconds after the follow-up recognizer is ready. Silence is cancelled without sending a message or replacing Last heard. Active speech and speech engines with delayed transcripts retain normal endpoint handling. The initial standalone “Hey Jarvis” and explicit interruption keep their longer window.

### Voice-first Workshop

With hands-free and spoken replies enabled, start each command with “Hey Jarvis” outside the follow-up window. Try “add a cylinder”, “add a triangle on top of the cylinder, make sure it's put on evenly”, “now add a ring to the bottom of the cylinder”, “make the cylinder aluminium”, “what is the overall weight and how can I balance it?”, “save it as Project Dagger”, “where can I buy these materials and how much will they cost?”. Voice can confirm or cancel a pending overwrite. Saving is acknowledged after the local file write succeeds. “Build a steel cylinder then make it 80 mm in diameter then add a cone on top of it” uses a bounded sequence of supported edits. Unsupported requests can continue into normal chat. Voice control uses recognised text and the existing speech engine. No arbitrary CAD generation.

Drag a part on the screen plane, drag empty space to orbit, pinch to zoom. Drop a selected part in the upper-right bin to remove it. Undo restores the previous edit. Scroll the part palette for the triangular prism, washer ring, cone, pyramid, tower, table, rocket and bridge. Use the position and dimension sliders or say “move it right 10 mm”. Materials are separate from colour.

One previous unit is 50 mm. Existing files default to PLA. Mass uses approximate uniform solid densities and sums each shape without subtracting overlapping volumes or accounting for infill, waste or fixings. Ring inner diameters are 60% of the outer dimensions. The gold marker is the mass-weighted centroid. Balance shifts the lowest support group under the upper mass, with a bounding-box contact check. It cannot verify mechanical contact, strength or stability. Check physical assemblies independently.

Buy materials sends only predefined material searches to Bing and links to Amazon plus Google Shopping. Amazon Australia and AUD are the defaults with Bunnings and Google Shopping Australia links. UK and US are also selectable. Search excerpts are unverified estimates per listing. If unavailable, enter local rates per kg for the material estimate. No paid service or purchases. A cloud proxy returned 403 for the live RSS check. Test supplier availability, prices, touch, microphone and voice timing on hardware.

### Workshop motion and project files

Open a saved project first. Voice edits now apply independently of TTS completion. Try “Hey Jarvis, add a motor to this project”, “turn the motor 90 degrees”, “raise the arm”, “move the arm left 30 degrees”, “close the claw”, “rotate the cube 45 degrees”, “flip it”, “twist it 30 degrees”, “resize it to 150 percent” and “rotate the view 90 degrees”. Save changes before leaving. Use the wake phrase again after the follow-up window. Commands use a fixed local vocabulary. An active project name can be included in an edit.

Add part searches 22 entries with aliases and approximate spelling. Select a component to edit its local X, Y and Z rotations and size. Motion moves the selected assembly or the only matching assembly in the project. Arm lift pivots at the elbow, swing at the base, and the fingers follow the wrist. Motor, servo, stepper and fan controls animate finite turns. These are simulated kinematic poses, without electrical, collision or physical motor control. Legacy parts default to zero rotation. The original named robotic arm is recognised in saved projects. Overall size uses rotated bounding boxes. Verify touch responsiveness and speech on the tablet.

In Projects, use the three-line menu to rename, confirm deletion or export the saved snapshot via Android CreateDocument. The .jarvis.json file contains a single named Workshop scene. Save edits first. The file is not a printable mesh. There is no import workflow yet. Verify the Android file picker and export destination on hardware.

### Guided Workshop drafts and joints

With the tablet unlocked and JARVIS in the foreground, say “Can you build this in workspace with all the things we just discussed?” “Open Workshop and design that model” also starts a draft. The active on-device model receives up to 40 recent user and assistant text messages from this chat in a temporary conversation. A shared 6,000-character limit includes speaker labels. Each turn gets up to 600 characters, preserving the beginning and end of long messages and favouring recent corrections when space remains. Only a limited set of modelling commands can run on the blank draft. Unsupported steps may be skipped. A fallback can match catalogue parts from user messages. Review the result before saving. This feature does not write chat history to project files or add memories.

With hands-free on, each edit prompts for adjustments. Silence waits quietly. Try “Make the cylinder thinner by 0.5 mm”, “Move the centre of gravity towards the tip”, then “That's finished”. Finish leaves the model open and unsaved. Save explicitly. Backgrounding, closing the bench or turning hands-free off ends the guided voice session. Guided edit reopens it on an existing project.

Select a part, open Joints, choose a parent and axis, set travel and speed, Apply, then Test joints. Try “Connect the cube to the cylinder with a hinge”, “Attach a motor to the cube”, “Start the motors at 50 percent speed”, “Reverse the motors” and “Stop simulation”. Each child has one incoming joint. A new joint replaces it. Parent translation moves descendants. Hinge previews rotate around the parent centre, pivots and motors around the child centre. Preview uses a kinematic hierarchy without collisions, torque or load simulation. Tap the canvas to stop. Joint settings and virtual mass are optional fields in saved projects. The preview clock and listening state are never saved. Tip refers to a unique triangular, conical or pyramidal part. Virtual mass is added at the part centroid, included in model weight and excluded from material quantities. Use Undo to reverse the latest edit.

### Workshop interaction and calculation fixes

While Workshop is open, user turns stay in Workshop. Known edits use the command parser. Common individual part measurements use the scene directly. Other questions use a temporary on-device conversation with a snapshot of the project, selected part, dimensions, materials, poses, joints and previous advice exchange. The answer is displayed in the bench and spoken for voice requests. Advice cannot execute edits. Close Workshop to return to ordinary chat. Guided edit still controls wake-word-free follow-ups.

The parts panel chooses its layout by width so a keyboard height change keeps the same search field. Search remains above the scrolling results. The four grips scale proportionally about the part centre and the circular grip turns around Z. Use Edit for independent dimensions and other axes. Chat and Workshop handle complete, two-number arithmetic expressions locally. More complex maths still relies on the model.

Tablet checks include searching for a motor in portrait and landscape with the keyboard open, trying several voice edits, asking about the selected part, dragging each grip and undoing, and asking what 157 multiplied by 23 is (3611).

### Workshop snapping

Drag a part with Snap on (the default). Faint guides mark the bench centre. Cyan guides through the moving part turn green within 10 dp of the bench centre or a stationary part’s projected centre on each axis. Near a top, bottom, left or right placement, the whole part snaps to the matching 3D bounding envelope and depth, using the same rules as voice placement. This is alignment assistance, without collision detection or permanent joints. Linked descendants move with their parent and are excluded as targets. Tap Snap or say “Turn off snapping” for free movement. Undo restores the pre-drag scene. Check on a tablet at different zoom levels and camera angles.

Workshop Foam uses an estimated EVA density of 50 kg/m³. Real grades vary. Select Foam in Edit, or say “Add a foam cube” or “Make it out of EVA foam”. Material searches target EVA foam sheets.

### Single hardware components and simulation

New mechanical hardware uses one selectable part per component, with internal geometry and an optional output position. Existing saved kits keep their individual pieces. Arm, table, tower, rocket and bridge remain editable multi-part templates. The ten additional catalogue entries are Gear, Sprocket, Pulley, Flywheel, Piston, Spool, Nut, Pipe, Flange and Battery.

Add a motor and a wheel. Say “Connect the wheel to the motor” or select the wheel and choose Joints → Mount on Motor. Run simulation previews linked motion, rotating shafts, servo sweeps, stepped rotation, fans, claw movement, pistons and arm lifts. Passive parts require a drive or moving joint. Motor shafts use local Y, so rotate the housing to orient them. Stop restores the editing pose. This preview does not solve collisions, automatic gear meshing, electrical circuits or load capacity.

Weight sets optional minimum and maximum grams saved per project. “Set target weight between 100 and 200 grams” and “Run simulation” work by voice. Weight warnings compare estimated mass including virtual weight with that range. Hardware uses approximate fill fractions and the selected material density, not manufacturer specifications. Verify actual masses and motor ratings independently.

### Paint, carving and supplies

Tools → Cursor restores standard selection. Paint applies a named colour or a mixed 24-bit RGB colour to a tapped part. Hardware retains contrasting details. Crater offers dents and through holes on Cube, Cylinder, Ring, Sphere, Cone, Pyramid and Triangle. Rotate the view to choose the nearest local axis for through holes. The first cut converts the solid into an approximate 32 × 32 × 32 cell representation. Narrow features can disappear. Up to 32 cuts per part are stored as relative coordinates and scale with the part. Undo reverses the last edit. Clear selected cuts restores the uncut shape. The weight estimate uses the fraction of occupied cells remaining and updates the centre of mass. Hardware is protected from cutting.

Buy parts lists material-specific raw stock cutting and hole-making suggestions with Amazon and Australian Bunnings search links. Links are searches, not endorsements or confirmed stock. Cost estimates use finished material mass and exclude waste and tooling. Rubber defaults to 1.1 g/cm³. Other material densities are also estimates.

### Simulation checks and drawn grooves

Power configures example or user-entered ratings per device. A single battery supplies Auto devices in parallel. With multiple batteries choose a source per drive. Without batteries Auto assumes rated voltage. Run simulation estimates peak gravity torque and half-second spin-up inertia for linked loads, approximating inertia by boxes. The simplified DC model uses linear speed/torque and current curves for powered motors, fans, steppers and servos. Preview speed responds to load and voltage. Stalls, overvoltage, disabled devices and battery overcurrent can stop outputs. Runtime assumes constant demand and ideal capacity. Playback pauses at the first predicted battery depletion. These estimates exclude friction, winding dynamics, driver control, thermal behaviour and voltage sag. They cannot validate electrical safety or real hardware ratings.

Rotated bounding boxes are checked at startup and approximately every 50 ms during playback. New potential collisions pause the preview. Touching faces are allowed and parts within one legacy kit are excluded. Fast motion may be missed and openings or hollow parts may trigger false positives. There is no impact response or automatic gear meshing.

Drag Crater across one surface to draw a curved groove in Dent mode or a continuous slot in Through hole mode. One gesture consumes one cut and one Undo step. Hardware housings now use the same approximate grid. Moving internals keep their geometry. The grid approximates remaining mass and visual details. No physical fabrication or modification of powered components is implied.

### Workshop adjustment routing

Direct requests change the active project before advice is considered. Named parts, the selection, and groups such as “all the wheels” support common adjustments. Relative size requests without an amount use a 10% step. Explicit how-to questions still request advice. For unfamiliar edit wording, the local model may suggest a single supported command. Workshop checks the change and requires confirmation against the same project before applying it. Generated commands cannot delete or save projects.

The preview reuses stationary faces during simulation and runs contact checks and carving work off the UI thread. Check speech recognition, confirmation, and responsiveness with a complex project on the tablet. Try “make it 0.5 millimetres thinner”, inspect dimensions, undo, and compare with “how would I make it thinner?”

### Local balance and throw estimates

Workshop now recognises centre-of-mass goals near the top or bottom of a named part, plus requests for level flight. The balance target sits 15% of the part height in from the named end in local coordinates. Up to three passes compare virtual weight placements off the UI thread. They preserve the mesh and materials, respect the project maximum weight and commit improvements as one undoable edit. The optional ballastY field stores the virtual load’s local height fraction. Old projects retain their original centroids. Virtual mass is excluded from raw stock. The simulation allows up to five times structural mass in virtual weight for balance and 25% for flight, capped at 100 kg. These are numerical limits, not claims of physical feasibility.

The flight objective is peak absolute pitch over 0.3 seconds from an 8 m/s level release along +X. This planar estimate assumes a rigid assembly, constant frontal box areas, unit drag coefficient, approximate box inertia and gravity. It omits lift, wind, spin at release, occlusion and ground contact. It cannot promise a horizontal trajectory or real-world stability. Verify speech, latency, the gold centre marker and undo on the tablet.

### Workshop voice sessions and construction

Opening Workshop by voice starts guided follow-ups while hands-free is enabled and the bench is visible and unlocked. Say “that's finished” or tap Finish to return to wake-word mode. The Command button and last-request line allow transcript correction. Running a correction issues a new command, so undo an unwanted edit first.

Common builds such as “build a black steel cylinder with a red triangle on top” run directly. Local model proposals now allow up to ten supported actions. They are checked together before confirmation and reapplied only against the original project. Generated save, delete and shopping commands remain excluded. A failed conversation draft can reuse a complete multi-part user description before resorting to shape names. Physical tablet testing is still needed for recognition, model quality and follow-up timing.

### Tablet updates and Workshop electronics (versionCode 61)

Build 49 was signed using a temporary Actions debug key with no keystore artifact. Android requires the same signing identity to preserve installed data. Version 61 establishes a pinned certificate for subsequent APKs. Signing material lives outside Git on the original cloud computer. The owner should back up the private signing directory securely before replacing this workspace. For independent Actions builds the owner can configure JARVIS_UPDATE_STORE (base64 of updates.p12) and JARVIS_UPDATE_PASSWORD (the corresponding password) in repository Actions secrets. Without both secrets the workflow checks assembly only. Neither an application ID change nor automatic removal of old app data is performed.

LED represents a current-limited module with example ratings. Power can select a battery and change ratings. Explicit supply connections draw a cable pair. A standalone Wire is a separate model part, so proximity alone does not energise anything. Crater retains the original exterior mesh, shading and hardware colours away from cuts. Cavity walls and volume remain approximate on the 32-cell grid. Check curved surfaces, switch state and the battery runtime on a tablet.

### Version 62 model catalogue recovery

Version 61 derived an upstream catalogue URL from JARVIS 1.0.26. The upstream 1_0_26.json returned 404, leaving fresh installs without a model list. Version 62 packages the working upstream 1_0_25 catalogue as jarvis_catalogue.json (trailing commas removed). The explicit test override stays first, followed by the packaged catalogue, pinned upstream URL and disk fallback. Review catalogue changes independently of app version bumps. The APK contains metadata only. Gemma and Kokoro still download through existing terms, memory, access and Wi-Fi checks. A user who cancelled setup can tap Download missing models. Keep version 61 installed and use Android Update.

### Version 63 • Workshop studio

The owner confirmed the v62 model downloads work. Preserve the catalogue, model paths and pinned signing certificate. Workshop now remembers the original target for follow-up edits across camera, zoom and selection changes. Only validated user commands can replay directly. Generated edits still need confirmation, and real design changes invalidate them. View controls and exact part additions use local commands.

Studio adds a wide-screen assembly rail, searchable lazy thumbnail grid, view presets, wireframe and a temporary exploded inspection view. Tap a separated part to return to editing. Projection caching reuses unchanged parts between edits. The 32 extra catalogue items have composite geometry, nominal material and estimated fill. They are static models, without new electrical or mechanical simulation. The existing 32-part project limit remains. Check keyboard focus, voice timing, readability and frame rate on tablet.

### Version 64 • Holographic display and voice inspection

Home, chat and full-screen Workshop share the cyan ring renderer. The microphone history graph uses normalized recognition levels without a second recorder. Playback changes the animation, without measuring speaker amplitude. SystemStrip reports device-wide available RAM, charge, local time and Android version. The Workshop opens in wireframe with a Solid toggle. Full screen hides the editing panels and Controls brings them back. Separation interpolates only the displayed pose.

“Bring up my robotic arm” prefers the named saved project, then an active arm, then the template. “Separate all the components”, “show me the elbow mechanism”, “replace that motor with a servo” and “reassemble everything and run a simulation” use local actions. A swap requires a separate Motor, Stepper or Servo. It keeps position, orientation, battery reference and link endpoints, resets sizing and ratings to defaults, rejects cuts and ballast and supports Undo. A template elbow is a joint shape, not a separate drive. This is a tablet display effect. No camera or AR permission is used. Verify gesture performance, text scaling and microphone timing on hardware.

### Version 65 • App launcher and voice screen

Home lists Chatbot and Workshop from launcherApps. Settings at top right contains model setup, management, voice and microphone settings, audio analysis, notifications and additional tools. First-use setup still runs after consent. The automatic chat route now hosts Home to retain the active recognizer, background wake service and existing TTS session. Workshop opens directly, with a manual fallback before Gemma is installed.

Chatbot shows the pulsing circle only. Tap the circle to access the full transcript, memory manager, hands-free and background voice controls. Back restores the circle, then the launcher. Background conversation text is unchanged. Verify on a tablet with installed models, including switching apps, locking the tablet and stopping voice from the notification.

### Version 66 • Powered assemblies and Expand mode

“Build a robotic arm” generates a 20-part linked assembly with base stepper, three servos, jaws, battery, indicator and controller. “Add a robotic arm” keeps the lightweight template. “Build a rover” adds four wheel drives. “Power this model” attaches the current project to a six-part rotary stage and retains its internal joints. These builds use the existing project schema, power model and Undo. The battery feeds drives and LED directly. The controller is illustrative. The motor ratings are examples, collisions inside a kit are excluded, and a moving preview does not validate a physical build.

Draft and edit planners support these same local commands. Model-generated edits require confirmation, with up to 32 validated steps and 32 total parts. Unknown designs still depend on model interpretation. Expand uses display-only camera-space separation, a spacing slider and part selection for any project with at least two parts. At full spacing even parts with the same center have distinct projected positions. Test animation performance and power settings on hardware.

### Version 67 • Linked designs across the parts catalogue

Workshop and conversation drafts can use one PART row per component with an earlier parent row, motion and mounting face. The planner inserts motors, servos, rails or hinges at individual joints and adds shared power for electrical loads. Simple combinations such as “Build a sliding shelf” and “Build a storage box with a hinged lid” run locally without inference. More unusual designs depend on model output. Malformed component plans fail as a unit. Expand, Undo and project storage use the existing scene format.

One child per parent face, 32 parts including generated supports and power. Placement uses bounding boxes. This is a concept preview with illustrative controller and electronics, passive slide and hinge animations and no wiring, clearance or manufacturing validation. Only drives and LEDs participate in simulated battery draw. Verify speech, generated plans and tablet performance on device.

### Version 68 • Workshop request routing

Requests like “Help me generate a 3D model of a robotic arm inside the workshop” now use the same local builder as direct commands. Capability questions get local examples. How-to questions remain read-only. When the chat model refuses a new build, retry through the draft planner within the original timeout and validate its proposed commands before confirmation. The retry shares the same on-device model, so it can still fail. Test microphone transcription and real model output on the tablet.

Part lookup now shares creation aliases and supports colour/material descriptions, spoken numbers and ordinals. Exact saved names retain priority. An ambiguous description returns candidate names instead of selecting an arbitrary match.

### Version 69 • Workshop response during speech

Keep microphone level and partial transcript reads in VoiceIndicators, skip CircleChat behind Workshop and isolate the model canvas in its own graphics layer. EditFaces reuses hardware meshes during orbit. PreviewRenderer computes simulation geometry and contacts serially on Dispatchers.Default and publishes one frame at a time for draw-only invalidation. During speech the preview skips frames less than 32 ms apart, using actual elapsed time for motion. Speech audio and interruption logic are unchanged. Compare button response and orbit on the Galaxy tablet while speaking, with simulation stopped and running. Geometry parity tests cannot measure tablet latency.

Standalone Workshop build commands now save a separate named project. Prefixes and suffixes such as “in a new project” are parsed before generation. “Build it in a new project” copies the current design when one is open. Direct additions and adjustments stay on the bench. A single library write preserves dirty nonempty work as a separate entry and allocates unique names without replacing old versions. Custom proposals validate on a blank scene and still require confirmation. Later edits need Save.

“Close project Rover” checks the open name, confirms before discarding unsaved changes, clears the bench and returns to the JARVIS launcher. Saved projects remain on disk. “Do that yourself” can apply one concrete reversible recommendation to the original selection if the design hasn't changed. Try “How could we make this lighter?” followed by “Do that yourself” and Undo. Material substitutions are conceptual estimates only. Ambiguous advice may still need a proposed edit or clarification.

“Design a miniature automatic garage door with a motor, a supporting frame and a sensor” builds a local vertical lift kit saved as Garage door. Its panel and handle travel 100 mm in preview, tied to the motor power factor. The sensor is illustrative, with no obstacle detection or real controller logic. This is a concept animation and does not validate physical lift capacity.

### Version 70 • Launch Workshop before routing design requests

Direct build and design commands from Home or Chatbot open the editor before model matching. This includes unfamiliar designs and references to recent discussion. The Workshop dialog is independent of the hidden chat layout. Ordinary how-to questions stay in chat. Locked devices require unlocking and repeating the request. Test with Workshop closed between requests, including an unfamiliar design, to check real speech transcription.

### Version 71 • Voice recognition and rendering during playback

Hands-free recognition requests up to four alternatives and supplies public Workshop vocabulary on API 33+ where supported. Only known term confusions with a matching alternative and unchanged surrounding text can be substituted. Project commands, manual dictation and the playback interruption listener bypass alternative selection. Engines may ignore hints or return a single result.

Workshop speech skips invisible word highlighting and the interruption listener skips mic meter updates during playback. While speaking and moving, the model uses fewer decorative drawing passes. Static detail returns after motion. Reuse rim samples and base vertices across projections. Verify lag, real transcripts and “Jarvis stop” on hardware.

### Deferred tablet controls and voice documents

Version 71 is the active baseline. Leave versions 72 and 73 deferred until the user explicitly asks to retry. A download warning about access was reported. Confirm the exact warning before retrying and keep Android protections enabled. Future releases should use version codes above 73.

Recover tablet commands and optional Accessibility navigation from 4dce0a76, then Word drafts and text file creation from 434831dd. Review permissions separately. Creating new documents in Downloads via MediaStore can be offered independently of Accessibility. Preserve the current signing key and model storage.

### Version 74 • Online Measuring Tool

Applications → Online Measuring Tool → Projects reads saved Workshop designs locally, even without Gemma. No extra permissions or network connection. Top, Front and Side show orthographic projections of the rendered mesh. One scene unit is 50 mm. Overall spans follow the dashed bounds. Drag to measure horizontal length, vertical width and straight-line distance in that plane. Endpoints snap within 8 dp of the outer bounds. Clear restores overall readings. M, CM and MM convert existing selections. Mesh approximations and finger placement affect precision. This measures digital geometry only.

Versions 72–73 remain deferred. Version 74 builds on version 71.

### Version 75 • Measuring board navigation

Choose Move to drag a whole project with one finger. Two fingers pan and pinch in either mode. Fit resets the view. Measurements stay in model coordinates and move with the displayed design. Measure shows dimension badges along the two axes with evenly divided guide ticks. The view is temporary and never changes saved Workshop geometry.

### Version 76 • Named measurements

The launcher scrolls in two columns. In Measure mode, tap parts to toggle yellow selection and projected bounds, or drag multiple lines. Save beside Home names the current plane’s draft as a group. Each view retains its draft until leaving the board or changing projects. Saved group buttons show or hide their measurements and switch views. Clear affects only unsaved marks in that view.

Groups live in the project JSON with an empty default for older designs. Each line stores world coordinates in its part’s centre plane or the assembly centre plane for freehand marks. Saved Lines in Workshop projects these snapshots through the camera for the assembled model. Measurements do not automatically follow later geometry edits or animated parts. The board checks the stored project before appending measurements.

### Version 77 • Line editing and part snapping

On the measuring board, Edit Lines lists every saved line in the open project and switches to its view. The square cursor selects saved and draft lines. Drag the middle to move, drag either end ring to resize, use the colour, bold and side metric controls, or delete. Save edits commits saved-line changes together. Discard edits restores the previous groups. Draft lines still need a named Save. Deleting a group's last line removes the group on save.

Endpoint snapping uses projected bounds of each part and straight-axis alignment within 9 dp. Continuing past that range releases the snap. This is a projected extent guide, not contour tracing. Appearance and per-line unit overrides persist in the existing project JSON with defaults for older lines and render in Workshop. Check touch targets and multi-finger switching on the Galaxy tablet.

### Version 78 • Measuring board snap feedback

Snap on is the default. Drag near a projected part boundary or up to 72 dp alongside the part. The tool acquires an edge within 24 dp. Green guides and Locked show the matched axes. When drawing or resizing, a captured edge holds through 36 dp of overshoot while it remains the nearest side of that part. Drag farther to release. Moving a whole line with the cursor aligns its closest endpoints without changing its size. Snap off allows free positioning. These guides use projected part bounds.

### Version 79 • Rotate

Includes version 78 snapping. Choose Rotate on the measuring board to inspect the whole project from any angle. Drag one finger to orbit, use two to pan and pinch, and tap Fit to reset. Visible saved groups and the active view’s draft rotate with the model. Back to board restores the original flat view for measuring. This temporary camera does not modify Workshop geometry or stored dimensions.

### Version 80 • Voice measurements

Workshop no longer shows Saved Lines or duplicate part dimensions. The editing sliders still show their values. Existing groups remain in project storage and are visible on the measuring board and its Rotate preview.

With the hands-free session running on an unlocked tablet, say “Open Online Measurements” or “Open Online Measuring Tool”. Choose Projects and draw lines or select parts. “Save this as Dagger Lines” and the recognition variant “Save this a Dagger Lines” name the active view’s draft. The manual and voice paths share validation and storage. Voice confirmation follows a successful write. A duplicate name never replaces an existing group. “Close Online Measurements” returns to the underlying screen after saving or clearing outstanding work. Voice saving is scoped to the open board to preserve existing Workshop project commands.

### Version 81 • Optional Workshop lines

The permanent model size and estimated weight summary is removed. Keep Weight and the part editing sliders available on demand. Projects with saved measurements have Show Lines beside Full screen. Hide Lines switches the overlay off without editing saved data. Enabling it returns to the assembled, stationary view. Opening a project or closing Workshop resets visibility.

### Version 82 • Workshop advice follow-up

The question “What about ways to make this fly horizontally in the air?” now offers the existing virtual pitch estimate without editing. “Do that yourself” routes the offer through the design check and local action. Direct edit requests recognise “travels” and “flies”. The simulation is unchanged and cannot establish real flight performance.

### Version 83 • Scale

Applications → Scale → Projects reads the local Workshop library. Grams are the default. Kilograms and tonnes convert the same calculated mass. Estimates use Workshop geometry, material density, carving and virtual ballast. These are digital estimates, not sensor readings or verified hardware specifications. Drag to rotate, Move to reposition, pinch to zoom, Fit to reset. Cursor taps toggle parts, showing individual estimates and the combined selection. Whole project clears selection.

Save Weight records the current reading and selected names in the project. Edit Weights can rename, convert units, replace with the current reading or delete after confirmation. Previous readings remain snapshots after design changes. Workshop Show Weight displays a scrollable strip of the current estimate and saved readings. Older projects default to no saved readings.

Use “Open virtual weight”, “Save this weight as Dagger Weight” and “Close virtual weight” with hands-free enabled and the tablet unlocked. Choose the project on screen. No new permissions. Test voice recognition and gestures on hardware.

### Version 84 • Augmented Reality

Applications → Augmented Reality → Projects loads a saved Workshop snapshot. Virtual is the default. Camera uses the existing permission flow and rear CameraX preview. Move enables tap placement and dragging. The 100 mm reference uses two taps on the same plane and estimates screen scale only. Recalibrate after moving the camera or zooming. No ARCore, real surface tracking, scene collisions, camera recording or automatic true size. Inspection separates parts and tapping one enlarges it. Workshop returns to the saved design through the normal unsaved-change prompt.

Gravity, structural bending, balance, thermal expansion and water are static estimates with adjustable assumptions. Set a nonzero tip load for bending. Motors, electrical, mechanical and collision use the Workshop preview, ratings and box approximations. Collision samples the first two seconds at 0.2 second intervals. These tests cannot verify real-world safety. History keeps the last 50 saved text reports in private local storage, independent of project edits. No new permissions or model changes.

With hands-free on and tablet unlocked, try “Open augmented reality”, “Load my robotic arm”, “Place it on my desk”, “Run a motor simulation”, “Pause the simulation”, “Save these test results”, “Send this project back to Workshop” and “Close augmented reality”. Test the camera, touch, voice and performance on device.

### Version 85 • AR Workshop and pinch pickup

Augmented Reality starts with an unsaved powered arm demo. The full-screen stage has solid colours, X-ray, Focus, a retractable test panel, Parts controls and voice actions such as “Raise the arm” and “Close the claw”. Operating parts affects only the lab copy. Reset restores the loaded project. Workshop opens its original saved version.

AR • 1:1 uses optional Google ARCore 1.48.0 and Google Play Services for AR on compatible devices. Grant camera permission, scan a textured desk and tap a detected horizontal surface. Workshop units convert at 50 mm each. Walk around, drag to rotate or use Move and tap another spot. Height and the floor grid are design references. The selected Z angle describes the part's design rotation. Anchors last for the current AR session and can drift. Tracking cannot guarantee metrology accuracy or physical collision detection. Manual Camera uses a screen overlay without world tracking.

Hands downloads Google's MediaPipe hand_landmarker float16 v1 from storage.googleapis.com on first activation and caches it privately. Camera images are processed on device. Pinch over a visible component and open your fingers to let go. Tracked AR uses a fixed initial viewing depth during a grab, then makes a new session anchor. Losing sight of the hand cancels the grab. Manual camera supports screen-space dragging only. Hardware checks still needed for ARCore compatibility, camera lifecycle, hand model retrieval, gesture responsiveness, thermal load and alignment.

### Version 86 • Placement feedback and camera selection

AR • 1:1 uses the rear camera. Tap an empty spot for placement or tap a component to select. Move allows replacement anywhere. Before tracking is ready a cyan outline is only a screen preview. ARCore tries a horizontal plane first, then Instant Placement with an initial 1 m distance estimate. Move slowly to refine scale and position. Failed hits give feedback and preserve an existing anchor. Rear and Front are manual screen overlays with selectable camera previews. Hands near Projects draws finger joints and turns yellow for a pinch. The front preview is mirrored. Only one camera is active. Check real-world placement, pinch and camera switching on hardware.

### Version 87 • Direct part interaction

Includes version 86 camera and placement changes. Place the design first, then turn on Interact. Touch a component or enable Hands and pinch directly over it. Drag and release to manipulate the lab copy. Turn Interact off to move the whole model again. Buttons depress and return, switches and LEDs toggle visually, arm and claw parts use Workshop joint actions, hinges and sliders use their specified axis and limits, rotating parts turn, pistons extend and other parts can be pulled with attached descendants. Reset reloads the original. Interactions are simulated previews, without automatic circuit wiring, force sensing or full rigid-body constraints. Test both camera directions, tracking loss, release and gestures on hardware.

### Version 88 • AR Workshop presentation

All five views use the same off-main-thread depth-buffered solid renderer with material highlights, a soft contact shadow and a visible-part ID buffer. X-ray is opt-in under Tools. Tapping before ARCore has a pose shows a shaded, rotatable screen preview using an orthographic projection, with the same interactions as a tracked model. Only an anchored pose is intended for life-size placement. A printed page can provide features on glossy tables. ARCore failure messages distinguish lighting, motion and feature loss.

The view selector beside Home switches between Virtual, AR, Rear, Front and Inspection. Tools contains secondary controls and project details. A separate articulated demo has metal hubs, a bolted base, dark inserts, orange conduits and textured jaws. Existing saved geometry, Workshop generation, model storage and signing stay unchanged. Device tests should check placement transition, orientation, visual quality, interaction and sustained rendering speed.

### Version 89 • Gesture control and hologram view
Front or Rear → Hands → Tools → Hologram → Focus. With Interact off, pinch over the model to drag, pinch beside it to orbit, then open to release. Enable Interact for individual parts. Front mirrors the camera. These are screen overlays. Use AR 1:1 for tracked placement.
Continuous MediaPipe video tracking, smaller frames, adaptive filtering, GPU preview and cached drag rendering aim to reduce delay. Check latency, framing and gestures on the tablet in good light.

### Version 90 • Project body placement
Workshop → Body placement → choose target → save project. Opening a tagged project in AR uses Rear unless a manual camera is already selected. Front uses a mirrored view. Try on follows one visible hand (Hand/Wrist) or a visible body area via MediaPipe Pose Landmarker Lite. Google model files download once on demand. Images are processed on device. Disable Try on for normal placement. Hands, X-ray and Interact leave fitting mode.
This is a screen overlay with estimated size and in-plane rotation. Pinch the screen to adjust scale and drag to orbit. No depth occlusion or exact physical sizing. Test camera alignment, model downloads and latency on tablet.
