# Research: Android Film Studio

**Date**: 2026-12-31. **Evidence labels**: **[code]** read in source at the pinned commit · **[port]** measured by the port's author on a Snapdragon 8 Gen 1 phone · **[web]** published source, not re-tested · **[spike]** unproven, must be tested in M0. Nothing here has been run on the two target devices.

## R1. What we are building on

- `bloodshot-termux` is a thin layer (2 patches, build scripts, a Vulkan shim, a demo film) over [Bloodshot](https://github.com/anomalyco/bloodshot), a film engine in the Blood language. MIT licensed. [code]
- Films normally compile to a native program per film. Upstream **also** ships a `project` tool that renders an editable JSON timeline with no compile step: text, shapes, gradients, particles, paths, video, stills, audio, transitions, effects, tracking, captions, undoable edit operations and a self-describing schema. [code: `src/cli/project.blood`, `src/project/`]
- The port's README does not mention this tool, and the port's scripts have not been shown to build it for Android. [spike S1]
- Upstream moves very fast: the default branch was 317 commits ahead of the port's pin when checked. The Android build of the Blood compiler comes from a third party and exists for 0.0.26, the pinned version. [code]

**Decision**: Make the `project` JSON document the film format and prebuild its renderer into the app. Offer per-film compiled code later as Code Mode.
**Rationale**: No compiler on the default path, instant edits, built-in undo, safe to accept from an AI, and small models can produce it.
**Alternatives**: *Compile every prompt to Blood*: about 1–3 min per build [port], runs untrusted code, and models know little Blood. *Wrap Termux*: poor install experience. *New renderer in Kotlin/Vulkan*: throws away the engine.

## R2. Known engine gaps on the Linux/Android path

Upstream's setup guide lists nested compositions, mesh surface tracks, adjustment and matte layers, LUTs, pinned project fonts and some glows as missing on this backend. Some effects and grades run on the CPU. Interactive preview clips are macOS-only. [code: `docs/setup.md`, `src/linux/unsupported.c`]

**Decision**: Generate a capability list from tests on each device. Hide unsupported features from both the UI and the AI. Build v1 colour from supported grades; LUT import waits for engine support.

## R3. "Full CPU and GPU": what the evidence says

- The engine already spreads rows of work across all CPU cores (up to 32 threads). [code: `src/linux/rows.c`]
- 2D drawing dispatches Vulkan compute work. This conflicts with the port's README, which calls 2D CPU-only. [code vs port; spike S2]
- 3D on the GPU was **slower**: 117 s versus 17 s on the CPU for one 1080p still on Adreno 730, and it needed a shader workaround. [port]
- Video encoding used software x264. [port]
- Driver risk is real on both devices: [Adreno 830 compute and GPU hang reports](https://github.com/bevyengine/bevy/issues/26691), and [Xclipse 940 (S24 FE) driver problems](https://github.com/tiann/iDroid/issues/683). [web]

**Decision**: Four levers, chosen per device by a calibration run:
1. **Parallel segments.** Frames are independent, so split the timeline into ranges (`--from/--to` exists) across 1–4 workers.
2. **Hardware video encoding** through MediaCodec, which frees the CPU. Needs a small engine patch: the codec list has no MediaCodec entry. [code]
3. **GPU drawing** where it is correct and faster; CPU otherwise.
4. **Heat-aware pacing** with Android's thermal headroom API.

**Rationale**: Highest finished frames per minute, not highest utilisation, is the goal. **Alternative rejected**: forcing GPU everywhere, because measured evidence says it can be 7× slower.

## R4. Running native programs inside an Android app

- Apps targeting Android 10+ [cannot execute files from their writable folder](https://developer.android.com/about/versions/10/behavior-changes-10). Programs packaged in the APK's native library folder can run. [web]
- Targeting Android 17 also requires [native libraries loaded with `System.load` to be read-only](https://developer.android.com/blog/posts/android-17-is-here). [web]
- Android may kill child processes of background apps, which threatens long renders run as separate programs. [platform knowledge; spike S3]

**Decision**: Package the renderer in the APK as a shared library, hosted in the app's own worker service processes. Package FFmpeg as an executable in the native library folder. Main app targets SDK 36, minimum SDK 31.
**Fallback**: run the renderer as a packaged executable if it can't be built as a library.

## R5. Code Mode isolation

**Decision**: A separate companion app ("Code Kit") holds the compiler, linker and engine objects. It has its own Android identity, **no network permission**, and receives only one shot's files. It may target SDK 28 so that it can run what it builds. Direct install only.
**Rationale**: Code sharing the main app's identity could reach its keys and network. A separate identity is enforced by the OS. It also keeps the main app small.
**Unknowns [spike S6, at M4]**: compiler and linker size, build time, whether graphics works from the companion.
**Alternatives**: *Same app, separate process*: same identity, so not isolation. *Android isolated process*: no graphics access expected. *Build on a PC or CI*: possible fallback, but not on-device.

## R6. Connecting to AI

| Route | How it works | Verdict |
|---|---|---|
| **API key** (OpenRouter, Anthropic, OpenAI, Google) | App runs the full tool loop: edit, look at stills, correct | Best quality. M1 |
| **App hand-off** (Claude, ChatGPT, Gemini) | Android share sheet out; share or copy the reply back | Works with existing subscriptions; needs a few taps per round. M1 |
| **Claude connector** | Claude calls the studio's tools through an online relay | Closest to "connect it to the Claude app". M3 |
| **On-device model** | LiteRT-LM running Gemma 4 | Private, offline, simpler edits. M3 |
| **Gemini AppFunctions** | Android's on-device tools for assistants | [Limited preview for third parties](https://developer.android.com/blog/posts/the-intelligent-os-making-ai-agents-more-helpful-for-android-apps); watch only |
| Reusing a Claude or ChatGPT login inside the app | — | **Rejected**: [Anthropic doesn't allow it for third-party apps](https://winbuzzer.com/2026/02/19/anthropic-bans-claude-subscription-oauth-in-third-party-apps-xcxwbn/) |
| Automating the assistant apps' screens | — | **Rejected**: fragile and intrusive |

**Claude connector facts [web]**: Claude reaches connectors [from Anthropic's servers, not the phone](https://claude.com/docs/connectors/faq), so the studio needs a public relay. Connectors [are added on web or desktop, then work on mobile](https://support.claude.com/en/articles/11175166-custom). The app must be open or in a Live Session for edits to land.
**ChatGPT connector**: sources conflict on whether custom connectors work in its Android app, so it is a test item, not a promise. Images attached in a chat don't automatically reach a connector; references are imported in the studio.
**Relay decision**: a small relay on the owner's own Cloudflare account. The phone connects outward; the relay forwards tool calls and stores no project content. **Alternatives**: *tunnel from the phone* (unreliable in the background); *relay run by us* (privacy, cost and support burden).

## R7. On-device model

- Google's guidance quoted by secondary sources: 8 GB RAM for Gemma 4 E2B, 12 GB for E4B. E2B is about 2.6 GB to download. [web]
- Reported E2B speed on Snapdragon 8 Elite is [about 24 tokens/s on CPU/GPU and 42 on NPU](https://dev.to/jdshah/what-i-learned-by-dissecting-gemma-4-e2b-itqualcommsm8750litertlm-o85). No figure was found for Exynos 2400e. [web]

**Decision**: LiteRT-LM. Offer E2B on the S24 FE (8 GB) and E4B on the Pad 3 (12 GB or more). Give local models a reduced tool set: templates, text, timing, colour, reorder, captions. Force valid output where the runtime allows it. Never keep the model loaded during a final render.
**Alternative**: llama.cpp, kept behind the same interface for wider model choice if LiteRT-LM disappoints on Exynos.

## R8. Cloud clips

OpenRouter has an [asynchronous video endpoint](https://openrouter.ai/blog/tutorials/video-generation-api/) covering several models, with first/last-frame guidance on some. Prices are per second and change often. [web]
**Decision**: One provider adapter for OpenRouter video; read models and prices live, never hard-code them. Confirm the request format against the API reference at M5.

## R9. App technology

**Decision**: Kotlin, Jetpack Compose, Media3 (playback), Room (index), WorkManager plus foreground services, Ktor (network), kotlinx.serialization.
**Rationale**: Native access to thermal, codec, share and service features. **Alternatives**: *Flutter/React Native* add a bridge around code that is mostly native; *web view* can't deliver the performance.
**Background limits**: Android caps media-processing foreground services at about 6 hours a day, so long renders must be resumable. [platform knowledge; verify in M2]

## R10. Building the native parts

**Decision**: Cross-build in CI for arm64 with the Android NDK. Package the engine's dependencies (Cairo, HarfBuzz, FreeType, Fontconfig, FriBidi, PNG, EXIF, GLU, wgpu) in the app instead of borrowing Termux's. Build FFmpeg LGPL-only with MediaCodec. Align for 16 KB memory pages. Pin everything by hash.
**Rationale**: The port links to files inside Termux, which a normal app can't see. x264 would bring GPL terms.
**Trust note**: The Android Blood compiler is a third-party build. Try building it from source in M0; if that fails, pin its hash and record the risk. The **main app does not ship the compiler**, only what it produced.

## R11. Installing on your devices

Google is phasing in [developer verification for apps installed outside the Play Store](https://www.androidauthority.com/google-android-advanced-flow-sideloading-rollout-begins-3700073/): live in four countries since September 2026, with a [wider rollout planned from 2027](https://www.heise.de/en/news/Starting-January-2027-Google-expands-Android-developer-verification-worldwide-11534186.html). Installs over USB with ADB are reported exempt. [web]
**Decision**: Use ADB installs during development; revisit before sharing the app.

## R12. Test devices

| | Galaxy S24 FE | OnePlus Pad 3 |
|---|---|---|
| Chip / GPU | Exynos 2400e / Xclipse 940 (AMD-based) | Snapdragon 8 Elite / Adreno 830 |
| Memory | 8 GB | 12 GB listed (check yours) |
| Role | The tight case: memory, heat, unproven driver | The fast case: tablet layout, stylus, larger local model |

Specs: [PhoneArena comparison](https://www.phonearena.com/phones/compare/Samsung-Galaxy-S24-FE,OnePlus-Pad-3/phones/12417,12751). Neither GPU has been tested with this engine.

## R13. Keeping iOS possible

**Decision**: No iOS work now. Keep the project format, studio tools, film packet and `core` module free of Android dependencies.
**In our favour**: upstream has a mature Metal host for macOS, which is a likely starting point. [code: `src/mac/`]
**Open for a future iOS spec**: whether the engine builds for iOS at all; the macOS host uses desktop-only frameworks such as AppKit. The renderer must run in-process, because iOS apps can't launch helper programs, so FFmpeg would need linking or replacing. Code Mode as designed (compiling on the device) should be assumed impossible there. [platform knowledge, untested]
**Effect on M0**: prefer the in-process library form of the renderer (spike S3), which both platforms can use.

## M0 feasibility spikes: go/no-go

| ID | Question | Pass | If it fails |
|---|---|---|---|
| S1 | Does the `project` tool build and run on both devices from an ordinary app? | Three sample projects match reference frames | Precompiled parametric films instead of free timelines; re-plan |
| S2 | Which drawing work truly uses the GPU, and is it correct and faster? | A trace plus a CPU/GPU table per device | CPU drawing, with hardware encoding |
| S3 | Can the renderer live as a library in worker services and finish with the screen off? | 20-minute render, screen off, both devices | Packaged executables, foreground-only long renders |
| S4 | Does MediaCodec output from parallel segments join cleanly? | Frame-exact join, no visible seam, sound in sync | One encoder fed by parallel drawing |
| S5 | Do Claude, ChatGPT and Gemini accept our shared text and images, and return usable edits? | 8 of 10 attempts per app | Clipboard route; smaller packets |
