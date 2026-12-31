# Implementation Plan: Android Film Studio

**Branch**: `001-android-film-studio` | **Date**: 2026-12-31 | **Spec**: [spec.md](./spec.md)

**Input**: Feature specification from `specs/001-android-film-studio/spec.md`

**Status**: M0 (feasibility only, T001–T015) approved by the owner on 2026-12-31. Later milestones are not approved.

## Summary

A native Android app where a director prompts, watches, corrects and exports films drawn on the device by the Bloodshot engine. The film is an editable JSON project, not generated code, so every AI (API, installed app, linked Claude account, local model) drives it through the same small set of checked, undoable tools. Rendering splits the timeline across worker processes, uses the GPU where measurement shows a gain, and encodes with the phone's hardware encoder. Compiled Code Mode, 3D and paid cloud clips come later as options.

## Technical Context

**Language/Version**: Kotlin (current stable) for the app; C and Blood 0.0.26 for engine glue and patches; TypeScript for the relay

**Primary Dependencies**: Jetpack Compose, Media3, Room, WorkManager, Ktor, kotlinx.serialization, LiteRT-LM; Bloodshot at the pinned commit `d4907bc`, wgpu-native 29.0.1.1, FFmpeg (LGPL build), Cairo, HarfBuzz, FreeType, Fontconfig

**Storage**: One folder per project (JSON document, revision log, media, takes); Room as a rebuildable index; keys encrypted with a Keystore-held key

**Testing**: JUnit, Compose UI tests, contract tests against JSON Schemas, golden-frame comparison, Macrobenchmark and an in-app benchmark, fixed AI evaluation set

**Target Platform**: Android, minimum SDK 31, target SDK 36, arm64-v8a. Test devices: Galaxy S24 FE, OnePlus Pad 3

**Project Type**: Mobile app plus native engine, optional companion app, optional small relay

**Performance Goals**: SC-004 to SC-007 in the spec; confirmed or reset at M0

**Constraints**: Drawing on device only; usable in 8 GB RAM; offline except cloud AI; no GPL codecs; no code execution on the default path

**Scale/Scope**: Single user, films up to about 10 minutes, 8 main screens

## Constitution Check

*Checked before research and again after design.*

| Principle | Result | How the design meets it |
|---|---|---|
| I. Director decides | Pass | All edits go through one revision log; paid, export, delete and new-destination actions need an on-device confirmation |
| II. On-device pictures | Pass | No render server; the relay carries commands and small stills only during a Live Session |
| III. Data first | Pass | JSON project is the format; Code Mode is a separate opt-in app |
| IV. One contract | Pass | [Studio tools](./contracts/studio-tools.md) are shared by all routes |
| V. Measure | Pass, open | M0 must produce the numbers; targets are labelled as targets |
| VI. Look first | Pass | Plan → stills → draft → final, with validation before final |
| VII. Near upstream | Pass | Patches live in `patches/`; engine pinned |

## Architecture

```text
 Installed apps          Claude app            In-app AI
 (share sheet)       (connector, M3)     (cloud API / local model)
      |                     |                      |
      | film packet      relay (yours)             | tool loop
      v                     v                      v
 +--------------------------------------------------------------+
 |  STUDIO TOOLS: read project · propose plan · edit · look ·   |
 |  validate · render · undo      (one contract, one gatekeeper)|
 +--------------------------------------------------------------+
      |                                            |
      v                                            v
 Project document + revision log          Render manager
 (JSON, media, takes, kits)               calibrate · split · pace · resume
                                                   |
                         +-------------------------+-----------+
                         v                         v           v
                   worker process 1 ... N    hardware      FFmpeg
                   Bloodshot engine          encoder       probe/mux
                   CPU cores + Vulkan GPU
```

### How a prompt becomes a film

1. **Brief.** Prompt, tagged references and kit are assembled. The app shows anything about to leave the device.
2. **Plan.** The AI returns shots with intent, timing, framing, look and sound. The director edits or approves it.
3. **Build.** The AI sends small groups of edits. Each is checked against the schema, device capabilities and locks, then saved as a revision or refused with a reason.
4. **Look.** The app renders stills and a contact sheet. Models that can see get them back and correct up to the set limit (default 3 rounds).
5. **Draft.** Fast low-resolution movie for timing and sound.
6. **Revise.** By prompt, by tapping something on screen, or by hand.
7. **Final.** Pre-delivery check, segmented render, join, sound mix, gallery.

### Renderer strategy

| Job | Drawing | Workers | Encoding |
|---|---|---|---|
| Still | Warm preview process | 1 | none (PNG/JPEG) |
| Draft | Half size or less, no motion blur | calibrated | hardware |
| Final 2D | Full size, calibrated GPU/CPU mix | calibrated, 1–4 | hardware, about 2 s segments, joined without re-encoding |
| 3D (Code Mode) | CPU tracer unless the GPU wins calibration | 1, already uses all cores | hardware |

- **Calibration** renders a short standard reel in several configurations, checks pictures against references, and stores the winner in the Device Profile. It re-runs after an app or system update.
- **Modes**: Fast, Balanced (default), Cool. All of them slow down before Android forces throttling.
- **Crash safety**: a GPU crash kills one worker, not the app. The segment is retried on the CPU and the bad path is remembered.
- **Memory**: the local model is unloaded before a final render; workers are reduced under memory pressure.

### Security

- One gatekeeper checks every tool call, whichever AI sent it. Paid, export, delete and first-send actions show a confirmation that no AI can answer.
- File paths, shell commands and raw engine arguments are never exposed to a model; assets are referred to by ID.
- Text from imported files is marked as untrusted content in prompts. The gatekeeper limits the damage if a model is fooled.
- The connector uses standard sign-in, short-lived tokens and per-project access. The relay keeps no project content.

## The film desk: what a filmmaker needs, and when

| Department | Tools | Milestone |
|---|---|---|
| **Development** | Brief, references with roles, script import, shot list, storyboard cards | M1 basic, M2 script and storyboard |
| **Direction** | Prompt, dictate, tap-to-direct, locks, continuity notes, alternate versions | M1, versions M2 |
| **Camera** | Framing guides, push/pan/zoom moves, focal-length language, motion blur, safe areas; stabilise, track, pin | M1 moves, M2 rest |
| **Art and brand** | Brand kit, palettes, fonts, looks, character sheets | M2 |
| **Edit** | Timeline, trim/split/slip/slide/ripple, speed ramps, markers, transitions, takes | M1 view and simple edits, M2 full |
| **Titles and graphics** | Kinetic type, lower thirds, charts, paths, particles, templates | M1 |
| **Sound** | Music, effects, synthesised score, voice recording, ducking, beat markers, loudness | M1 music and mix, M2 rest |
| **Colour** | Looks, exposure/contrast/balance, shot matching, scopes | M1 looks, M2 rest; LUTs when the engine supports them |
| **Review** | Compare takes, contact sheets, timecoded notes, pre-delivery report | M2 |
| **Delivery** | 16:9, 9:16, 1:1, 4:5 with real re-layout, captions, poster frame, project package | M1 single format, M2 rest |
| **VFX and 3D** | Custom shots, simulation, path-traced 3D | M4 |
| **Photoreal** | Paid cloud clips from storyboard frames | M5 |

## Screens

1. **Projects**: films, templates, storage used.
2. **Studio**: player on top, chat and shot strip below. On the tablet: references left, player centre, chat right, timeline along the bottom.
3. **References**: files with names, roles and rights notes.
4. **Storyboard**: shot cards with stills, status and takes.
5. **Timeline**: tracks, trims, markers, sound levels.
6. **Render queue**: time left, temperature, processors in use, pause.
7. **AI connections**: keys, installed apps, Claude link, local models, spend limit.
8. **Settings and device report**: calibration, privacy, licences, diagnostics.

M1 ships screens 1–3, 6 and 7, with the shot strip standing in for 4 and 5.

## Milestones: each ends with a demo and your go/no-go

| Milestone | You can... | Stories |
|---|---|---|
| **M0 Feasibility** | See three sample films render inside a bare test app on both devices, with a CPU/GPU/heat report | Risk removal |
| **M1 First film (MVP)** | Prompt with a key or the Claude/ChatGPT/Gemini hand-off, use references, get stills and drafts, export 1080p | 1, 2, 3, 4 |
| **M2 Film desk** | Work from script to storyboard to timeline, compare takes, mix, grade, deliver several formats | 7 |
| **M3 Connected and offline** | Direct live from the Claude app; prompt a local model in airplane mode | 5, 6 |
| **M4 Code Mode and 3D** | Get custom animation, simulation and 3D shots | 8 |
| **M5 Cloud clips** | Buy photoreal shots into the cut | 9 |

M2 and M3 can swap. If the live Claude link matters more to you than the timeline, do M3 first.

## Project Structure

### Documentation (this feature)

```text
specs/001-android-film-studio/
├── spec.md              # What and why
├── research.md          # Evidence, decisions, spikes
├── plan.md              # This file
├── data-model.md        # Entities and rules
├── quickstart.md        # How each milestone is proven
├── contracts/           # Studio tools, hand-off packet, connector relay, render worker
├── checklists/          # Spec quality checklist
└── tasks.md             # Ordered work
```

### Source Code (repository root)

```text
studio/                      # Gradle project
├── app/                     # Compose screens, navigation, share targets, notifications
├── core/                    # Project document, revisions, assets, tools, gatekeeper, storage
├── ai/                      # Connections, agent loop, hand-off, local models, connector client
├── render/                  # Worker services, scheduler, calibration, JNI
└── codekit/                 # Companion app (M4)
engine/                      # NDK build of Bloodshot and libraries, JNI bridge, golden frames
relay/                       # Claude connector relay (M3)
evals/                       # Fixed film requests and revisions, scoring
patches/                     # Existing engine patches, plus ours
android/ docs/ scripts/ verification/   # Existing port, left working
```

**Structure Decision**: The app sits beside the port, in new top-level folders, so the original Termux workflow keeps working and upstream port updates still merge cleanly.

**iOS later**: `core` and the shared parts of `ai` stay plain Kotlin with no Android imports, so they can move to Kotlin Multiplatform. Android-only work (services, JNI, MediaCodec, share sheet) stays in `app` and `render`. See research R13.

## Top risks

| Risk | Likelihood | Effect | Response |
|---|---|---|---|
| JSON renderer doesn't build or run on Android | Medium | Changes the core design | First spike (S1); fallback is precompiled parametric films |
| GPU wrong, slow or crashing on Xclipse or Adreno 830 | High | Slower renders | Calibrate, verify pictures, fall back to CPU; parallel segments and hardware encoding don't depend on it |
| Upstream breaks things daily | High | Maintenance cost | Pin, golden frames, small patches |
| Hand-off feels clumsy | Medium | Weak no-key experience | Test in M0 (S5); connector is the better route |
| Assistant apps change behaviour | Medium | A route breaks | Several routes, same tools |
| Local model too weak on 8 GB | Medium | Offline limited | Templates and a reduced tool set; stated openly in the UI |
| Android kills long renders | Medium | Lost time | Resumable segments, foreground service, spike S3 |
| Expectation of photoreal AI video | Medium | Disappointment | Stated in the spec; M5 fills the gap |

## Complexity Tracking

| Violation | Why Needed | Simpler Alternative Rejected Because |
|---|---|---|
| Second app (Code Kit, M4) | Runs AI-written code without access to keys or network | A separate process in the same app shares its identity and permissions |
| Online relay (M3) | Claude calls connectors from Anthropic's servers, not from the phone | A phone has no stable public address, and hand-off alone isn't live |
