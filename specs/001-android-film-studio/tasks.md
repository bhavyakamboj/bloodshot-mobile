# Tasks: Android Film Studio

**Input**: Design documents from `specs/001-android-film-studio/`

**Prerequisites**: plan.md, spec.md, research.md, data-model.md, contracts/, quickstart.md

**Tests**: Included where the constitution requires them (contracts, revisions, scheduling, isolation).

> **M0 approved 2026-12-31**: T001 to T015 only. Work stops at the T015 gate. Every later milestone needs its own go-ahead.

## Format

`- [ ] ID [P?] [Story?] Description with file path`. **[P]** means it can run in parallel with its neighbours. Short paths: `data-model.md` and `contracts/` are in this folder.

## Phase 1: Setup

**Milestone M0.** Project skeleton and reproducible native builds.

- [ ] T001 Create the Gradle project with modules `app`, `core`, `ai`, `render` in studio/settings.gradle.kts (min SDK 31, target SDK 36, arm64-v8a)
- [ ] T002 [P] Record pinned versions, SHA-256 hashes, origins and licences of every native input in engine/versions.lock
- [ ] T003 [P] Write the containerised NDK build for Cairo, HarfBuzz, FreeType, Fontconfig, FriBidi, PNG, EXIF and GLU with 16 KB alignment in engine/deps/build.sh
- [ ] T004 [P] Write the LGPL-only FFmpeg build with MediaCodec and no x264/x265 in engine/ffmpeg/build.sh, failing if GPL options are present
- [ ] T005 [P] Attempt a from-source Android build of the Blood 0.0.26 compiler and record the result in engine/toolchain/README.md; otherwise pin the third-party hash
- [ ] T006 Add CI for native builds, unit tests, licence check and the existing port checks in .github/workflows/studio.yml

## Phase 2: Foundational

**Milestone M0.** Feasibility spikes, then shared foundations. **Stop after T015 for the owner's go/no-go.**

- [ ] T007 Build the upstream `project` tool for android-arm64 with a JNI entry point in engine/build.sh and engine/jni/bridge.c, adding needed patches as patches/0003-android-app-host.patch (spike S1)
- [ ] T008 [P] Add a MediaCodec H.264/HEVC option to the project render codec list in patches/0004-mediacodec.patch
- [ ] T009 [P] Create three sample projects (type and shapes; video with captions; particles with music) and reference frames in engine/golden/
- [ ] T010 Build a bare spike screen that renders the samples in a worker process and reports frame differences in studio/app/src/main/kotlin/spike/SpikeActivity.kt (spike S1)
- [ ] T011 Add CPU/GPU path tracing and a benchmark matrix (draw path × 1–4 workers × encoder × heat) in studio/render/src/main/kotlin/calibration/Benchmark.kt (spike S2)
- [ ] T012 Test a 20-minute screen-off render in a foreground service in studio/render/src/main/kotlin/service/RenderService.kt (spike S3)
- [ ] T013 Test joining parallel MediaCodec segments, frame count and audio sync in studio/render/src/main/kotlin/join/SegmentJoiner.kt (spike S4)
- [ ] T014 [P] Test film packets by hand in the Claude, ChatGPT and Gemini apps and record limits and success rates in verification/studio/m0/handoff.md (spike S5)
- [ ] T015 **Gate**: write device results and a go/no-go recommendation in verification/studio/m0/report.md, update targets in specs/001-android-film-studio/spec.md, and wait for the owner
- [x] T016 [P] Write JSON Schemas for data-model.md entities and studio tools in studio/core/src/main/resources/schemas/
- [x] T017 Implement `Project`, covering data-model.md `Project.title`, `Project.rate`, `Project.canvas`, `Project.headRevision`, `Project.locks` and `Project.spendLimit`, in studio/core/src/main/kotlin/document/Project.kt
- [x] T018 [P] Implement `Shot`, covering data-model.md `Shot.order`, `Shot.intent`, `Shot.framing`, `Shot.movement`, `Shot.sound`, `Shot.continuity`, `Shot.duration`, `Shot.source`, `Shot.clipIds`, `Shot.selectedTakeId` and `Shot.status`, in studio/core/src/main/kotlin/document/Shot.kt
- [x] T019 [P] Implement `Take`, covering data-model.md `Take.origin` and `Take.provenance`, in studio/core/src/main/kotlin/document/Take.kt
- [x] T020 Write revision tests for stale base, repeated request, atomic failure and undo in studio/core/src/test/kotlin/document/RevisionLogTest.kt
- [x] T021 Implement the revision log, covering data-model.md `Revision.parentId`, `Revision.author`, `Revision.summary`, `Revision.ops`, `Revision.undoOps` and `Revision.requestId`, in studio/core/src/main/kotlin/document/RevisionLog.kt
- [x] T022 Implement project folders, atomic saves and the rebuildable Room index in studio/core/src/main/kotlin/storage/ProjectStore.kt
- [x] T023 [P] Implement the encrypted secret store with log redaction in studio/core/src/main/kotlin/security/SecretStore.kt
- [x] T024 Write contract tests for every tool, error code and rule in contracts/studio-tools.md in studio/core/src/test/kotlin/tools/StudioToolsContractTest.kt
- [x] T025 Implement the gatekeeper (schema, capability, locks, limits, confirmations) in studio/core/src/main/kotlin/tools/Gatekeeper.kt
- [x] T026 Implement the shared studio tools in studio/core/src/main/kotlin/tools/StudioTools.kt
- [x] T027 [P] Implement the AIDL interface from contracts/render-worker.md in studio/render/src/main/aidl/IRenderWorker.aidl and studio/render/src/main/kotlin/worker/RenderWorkerService.kt
- [x] T028 [P] Build the theme, navigation and adaptive phone/tablet scaffold in studio/app/src/main/kotlin/ui/StudioScaffold.kt (FR-035)

**Checkpoint**: Three samples render correctly on both devices, the owner has approved M0, and the shared tools pass their contract tests.

## Phase 3: User Story 1 - Prompt to finished film (P1) 🎯 MVP

**Milestone M1.** **Goal**: prompt → plan → stills → draft → revision → export with an API key.

**Independent Test**: quickstart M1 steps 1–4 without references.

- [ ] T029 [P] [US1] Write agent loop tests with a scripted fake model (invalid edits, retries, limits, cancellation) in studio/ai/src/test/kotlin/agent/AgentLoopTest.kt
- [ ] T030 [P] [US1] Implement `AIConnection`, covering data-model.md `AIConnection.kind`, `AIConnection.modelId`, `AIConnection.baseUrl`, `AIConnection.secretRef`, `AIConnection.abilities`, `AIConnection.toolTier` and `AIConnection.consentedAt`, in studio/ai/src/main/kotlin/connection/AIConnection.kt
- [ ] T031 [US1] Implement the OpenRouter and compatible-endpoint client with streaming, tools, images and cost in studio/ai/src/main/kotlin/provider/OpenAiCompatibleClient.kt (FR-011, FR-016)
- [ ] T032 [P] [US1] Implement the Anthropic client in studio/ai/src/main/kotlin/provider/AnthropicClient.kt (FR-011)
- [ ] T033 [P] [US1] Implement the Google client in studio/ai/src/main/kotlin/provider/GoogleClient.kt (FR-011)
- [ ] T034 [P] [US1] Write the crew instructions, engine guide sections and worked edit examples in studio/ai/src/main/assets/guide/
- [ ] T035 [US1] Implement the agent loop with plan approval, look-and-correct rounds and untrusted-content marking in studio/ai/src/main/kotlin/agent/AgentLoop.kt (FR-001, FR-002, FR-003, FR-006)
- [ ] T036 [P] [US1] Build the AI connections screen with key test, spend limit and per-project choice in studio/app/src/main/kotlin/ui/connections/ConnectionsScreen.kt (FR-015, FR-016)
- [ ] T037 [P] [US1] Build the first-send disclosure and confirmation sheets in studio/app/src/main/kotlin/ui/common/ConfirmSheets.kt (FR-017)
- [ ] T038 [P] [US1] Build the projects screen with 12 starter templates in studio/app/src/main/kotlin/ui/projects/ProjectsScreen.kt and studio/app/src/main/assets/templates/
- [ ] T039 [US1] Build the studio screen with chat, dictation, plan cards, change list and undo in studio/app/src/main/kotlin/ui/studio/StudioScreen.kt (FR-001, FR-002, FR-003)
- [ ] T040 [US1] Build the player with shot strip, scrubbing and tap-to-direct selection in studio/app/src/main/kotlin/ui/studio/PlayerPane.kt (FR-004)
- [ ] T041 [US1] Add shot, layer and brand locks to the shot strip in studio/app/src/main/kotlin/ui/studio/LockControls.kt (FR-005)
- [ ] T042 [US1] Implement stills, drafts and finals with separate estimates in studio/render/src/main/kotlin/jobs/RenderManager.kt (FR-018, FR-020)
- [ ] T043 [US1] Implement export to the gallery and sharing for one format per project in studio/app/src/main/kotlin/export/Exporter.kt (FR-023)
- [ ] T044 [P] [US1] Create the 30-request and 40-revision evaluation sets and scorer in evals/ (SC-002, SC-003)

**Checkpoint**: A film can be made, revised and exported from prompts alone.

## Phase 4: User Story 2 - Files and references (P1)

**Milestone M1.** **Goal**: bring in material, give it roles, and direct with it by name.

**Independent Test**: quickstart M1 step 1 with logo, clip, song and style image, plus step 7.

- [ ] T045 [P] [US2] Write import tests for rotated, HDR, variable-rate, corrupt and duplicate files in studio/core/src/test/kotlin/assets/ImporterTest.kt
- [ ] T046 [US2] Implement `Asset`, covering data-model.md `Asset.handle`, `Asset.kind`, `Asset.roles`, `Asset.storage`, `Asset.proxy`, `Asset.cloudPolicy` and `Asset.state`, in studio/core/src/main/kotlin/assets/Asset.kt (FR-008)
- [ ] T047 [US2] Implement import, probing, hashing, working copies and relinking in studio/core/src/main/kotlin/assets/Importer.kt (FR-007, FR-009)
- [ ] T048 [P] [US2] Implement text and page-image extraction from PDF, text and subtitle files, marked untrusted, in studio/core/src/main/kotlin/assets/DocumentReader.kt (FR-007)
- [ ] T049 [P] [US2] Add share targets, file picker, camera, microphone and clipboard import in studio/app/src/main/kotlin/importing/ImportActivity.kt (FR-007)
- [ ] T050 [US2] Build the references screen with roles, rights notes and cloud policy in studio/app/src/main/kotlin/ui/references/ReferencesScreen.kt (FR-008)
- [ ] T051 [US2] Add `@handle` completion and per-request media review to the composer in studio/app/src/main/kotlin/ui/studio/Composer.kt (FR-008, FR-017)
- [ ] T052 [US2] Add reference sampling (key frames, palette, pacing) to plan requests in studio/ai/src/main/kotlin/agent/ReferenceBrief.kt
- [ ] T053 [P] [US2] Implement single-file project export and import without secrets in studio/core/src/main/kotlin/storage/ProjectPackage.kt (FR-010)

**Checkpoint**: The film uses the right files, the plan says what it took from references, and hostile text does nothing.

## Phase 5: User Story 3 - Installed assistant apps (P1)

**Milestone M1.** **Goal**: create and revise with no API key.

**Independent Test**: quickstart M1 step 5.

- [ ] T054 [P] [US3] Write contract tests for contracts/film-packet.md, using real replies saved in spike S5, in studio/ai/src/test/kotlin/handoff/FilmPacketTest.kt
- [ ] T055 [US3] Implement the packet builder with per-app limits in studio/ai/src/main/kotlin/handoff/PacketBuilder.kt (FR-012)
- [ ] T056 [US3] Implement reply parsing, repeat and stale checks, and correction messages in studio/ai/src/main/kotlin/handoff/ReplyImporter.kt (FR-012)
- [ ] T057 [US3] Implement app detection, targeted share and copy fallback in studio/app/src/main/kotlin/handoff/HandoffLauncher.kt (FR-012)
- [ ] T058 [US3] Build the reply preview with change list and still in studio/app/src/main/kotlin/handoff/ReplyActivity.kt

**Checkpoint**: A film can be made and revised with only the Claude, ChatGPT or Gemini app.

## Phase 6: User Story 4 - Full, safe use of the device (P1)

**Milestone M1.** **Goal**: fastest reliable render per device, in the background, resumable.

**Independent Test**: quickstart M1 step 6 and the SC-004 to SC-007 measurements.

- [ ] T059 [P] [US4] Write scheduler tests for gaps, retries, resume, heat and memory in studio/render/src/androidTest/kotlin/jobs/SchedulerTest.kt
- [ ] T060 [US4] Implement `RenderJob`, covering data-model.md `RenderJob.revisionId`, `RenderJob.kind`, `RenderJob.spec`, `RenderJob.segments`, `RenderJob.mode` and `RenderJob.state`, in studio/render/src/main/kotlin/jobs/RenderJob.kt
- [ ] T061 [US4] Implement calibration and `DeviceProfile`, covering data-model.md `DeviceProfile.bestConfig`, `DeviceProfile.disabledPaths` and `DeviceProfile.measuredAt`, in studio/render/src/main/kotlin/calibration/Calibrator.kt (FR-019)
- [ ] T062 [US4] Implement the segment scheduler with worker count, retry and CPU fallback in studio/render/src/main/kotlin/jobs/SegmentScheduler.kt (FR-019, FR-021)
- [ ] T063 [P] [US4] Implement heat, battery and memory pacing with Fast, Balanced and Cool in studio/render/src/main/kotlin/pacing/Pacer.kt (FR-022)
- [ ] T064 [US4] Finish background rendering, notification controls and resume after restart in studio/render/src/main/kotlin/service/RenderService.kt (FR-021)
- [ ] T065 [US4] Build the render queue with processor, heat and time details in studio/app/src/main/kotlin/ui/render/RenderQueueScreen.kt
- [ ] T066 [P] [US4] Add the 4K qualification test in studio/render/src/main/kotlin/calibration/FourKTest.kt (FR-023)
- [ ] T067 [US4] Measure SC-001 to SC-010 on both devices (SC-002 cloud part only; the local-model part is measured in M3) and record results in verification/studio/m1/

**Checkpoint**: **M1 demo.** Stop for the owner's go/no-go.

## Phase 7: User Story 5 - Direct live from the Claude app (P2)

**Milestone M3.** **Goal**: Claude edits the film on the device through the relay.

**Independent Test**: quickstart M3 steps 1–2.

- [ ] T068 [P] [US5] Write relay contract tests for sign-in, limits, offline, revoke and cancel in relay/test/relay.test.ts
- [ ] T069 [US5] Implement the MCP endpoint, sign-in and device channel from contracts/connector-relay.md in relay/src/index.ts (FR-013)
- [ ] T070 [US5] Implement the phone client with signed connection and reconnects in studio/ai/src/main/kotlin/connector/RelayClient.kt (FR-013)
- [ ] T071 [US5] Implement Live Session with notification, idle shut-off and project access in studio/app/src/main/kotlin/connector/LiveSessionService.kt
- [ ] T072 [P] [US5] Build linking, code approval and unlinking in studio/app/src/main/kotlin/ui/connections/ClaudeLinkScreen.kt
- [ ] T073 [P] [US5] Write the owner's relay setup guide in docs/studio/CONNECTOR.md
- [ ] T074 [US5] Test the connector in the Claude app on both devices, test whether ChatGPT's app accepts it, and record both in verification/studio/m3/connector.md

**Checkpoint**: Claude can edit an open project and is told clearly when it can't.

## Phase 8: User Story 6 - Offline local model (P2)

**Milestone M3.** **Goal**: useful prompting in airplane mode.

**Independent Test**: quickstart M3 step 3.

- [ ] T075 [P] [US6] Benchmark speed, memory and valid-edit rate of candidate models on both devices in verification/studio/m3/local-models.md
- [ ] T076 [US6] Implement the LiteRT-LM connection with constrained output in studio/ai/src/main/kotlin/local/LocalModelClient.kt (FR-014)
- [ ] T077 [US6] Implement model download with licence display, hash check, resume, removal and memory advice in studio/ai/src/main/kotlin/local/ModelStore.kt (FR-014)
- [ ] T078 [US6] Implement the reduced tool tier and template-first prompting in studio/ai/src/main/kotlin/local/ReducedCrew.kt
- [ ] T079 [US6] Unload the model before renders and on memory pressure in studio/ai/src/main/kotlin/local/ModelLifecycle.kt
- [ ] T080 [P] [US6] Build the local models screen in studio/app/src/main/kotlin/ui/connections/LocalModelsScreen.kt
- [ ] T081 [US6] Run the 15 template requests offline and record SC-002 in verification/studio/m3/offline.md (FR-036)

**Checkpoint**: **M3 demo.** Stop for the owner's go/no-go.

## Phase 9: User Story 7 - Professional film desk (P2)

**Milestone M2** (can swap with M3). **Goal**: script to delivery, by hand or by prompt.

**Independent Test**: quickstart M2.

- [ ] T082 [P] [US7] Implement script and subtitle parsing into scenes and shots in studio/core/src/main/kotlin/story/ScriptImporter.kt (FR-024)
- [ ] T083 [US7] Build the storyboard with reordering and status in studio/app/src/main/kotlin/ui/storyboard/StoryboardScreen.kt (FR-024)
- [ ] T084 [US7] Write timeline edit tests mapping each gesture to an engine operation in studio/core/src/test/kotlin/timeline/TimelineOpsTest.kt
- [ ] T085 [US7] Implement timeline operations in studio/core/src/main/kotlin/timeline/TimelineOps.kt (FR-025)
- [ ] T086 [US7] Build the timeline with touch, stylus and keyboard editing in studio/app/src/main/kotlin/ui/timeline/TimelineScreen.kt (FR-025, FR-035)
- [ ] T087 [P] [US7] Build take and version comparison in studio/app/src/main/kotlin/ui/review/CompareScreen.kt (FR-026)
- [ ] T088 [P] [US7] Add framing guides, camera move presets, and stabilise and track controls in studio/app/src/main/kotlin/ui/camera/CameraPanel.kt (FR-027)
- [ ] T089 [P] [US7] Build the sound desk with voice recording, ducking, beat markers and loudness in studio/app/src/main/kotlin/ui/sound/SoundPanel.kt (FR-028)
- [ ] T090 [P] [US7] Build the colour desk with looks, correction, shot matching and scopes, limited to verified capabilities, in studio/app/src/main/kotlin/ui/color/ColorPanel.kt (FR-029)
- [ ] T091 [P] [US7] Build captions and titles with import and export in studio/app/src/main/kotlin/ui/titles/TitlesPanel.kt (FR-030)
- [ ] T092 [P] [US7] Implement `Kit`, covering data-model.md `Kit.colors`, `Kit.fonts`, `Kit.looks` and `Kit.characters`, in studio/core/src/main/kotlin/kit/Kit.kt with its editor in studio/app/src/main/kotlin/ui/kit/KitScreen.kt (FR-031)
- [ ] T093 [US7] Implement re-layout for other formats in studio/core/src/main/kotlin/delivery/Reframe.kt (FR-023)
- [ ] T094 [US7] Implement the pre-delivery check and report in studio/core/src/main/kotlin/delivery/Preflight.kt (FR-032)
- [ ] T095 [US7] Extend the studio tools so prompts can use every desk feature in studio/core/src/main/kotlin/tools/DeskTools.kt
- [ ] T096 [US7] Run quickstart M2 on both devices and record it in verification/studio/m2/

**Checkpoint**: **M2 demo.** Stop for the owner's go/no-go.

## Phase 10: User Story 8 - Code Mode and 3D (P3)

**Milestone M4.** **Goal**: build and run AI-written shots on the device in isolation.

**Independent Test**: quickstart M4.

- [ ] T097 [US8] Test compiler and linker size, build time and graphics access from a companion app on both devices, and record go/no-go in verification/studio/m4/spike.md (spike S6)
- [ ] T098 [P] [US8] Write hostile-code tests (network, keys, other files, endless loop, memory) in studio/codekit/src/androidTest/kotlin/IsolationTest.kt
- [ ] T099 [US8] Create the Code Kit app without network permission, with signature-checked calls and time and memory limits, in studio/codekit/src/main/ (FR-033)
- [ ] T100 [US8] Package the compiler, linker, prebuilt engine objects and film skeletons in studio/codekit/src/main/assets/ (FR-033)
- [ ] T101 [US8] Implement `write_shot_code` with build-error feedback and searchable engine guides in studio/ai/src/main/kotlin/code/CodeCrew.kt (FR-033)
- [ ] T102 [US8] Import code shots as takes with a source view and measured 3D estimates in studio/app/src/main/kotlin/ui/code/CodeShotScreen.kt

**Checkpoint**: **M4 demo.** Stop for the owner's go/no-go.

## Phase 11: User Story 9 - Cloud clips (P3)

**Milestone M5.** **Goal**: buy a photoreal shot and cut it in.

**Independent Test**: quickstart M5.

- [ ] T103 [P] [US9] Confirm the current OpenRouter video request format and write tests against recorded replies in studio/ai/src/test/kotlin/video/VideoClientTest.kt
- [ ] T104 [US9] Implement live model and price lookup, submission, polling and download in studio/ai/src/main/kotlin/video/VideoClient.kt (FR-034)
- [ ] T105 [US9] Build the quote, media review and approval sheet in studio/app/src/main/kotlin/ui/generate/GenerateClipSheet.kt (FR-016, FR-034)
- [ ] T106 [US9] Store clips as labelled takes with provenance in studio/core/src/main/kotlin/assets/GeneratedTake.kt (FR-034)

**Checkpoint**: **M5 demo.**

## Phase 12: Polish and cross-cutting

Runs at the end of **every** milestone, for what that milestone added.

- [ ] T107 [P] Check screen reader labels, 200% text, contrast and 48 dp targets in studio/app/src/androidTest/kotlin/AccessibilityTest.kt (FR-037)
- [ ] T108 [P] Run the secret-leak and prompt-injection suite in studio/app/src/androidTest/kotlin/SecurityTest.kt (SC-010)
- [ ] T109 [P] Show third-party notices and source offers in studio/app/src/main/kotlin/ui/settings/LicencesScreen.kt
- [ ] T110 Build the device report and local diagnostics export in studio/app/src/main/kotlin/ui/settings/DeviceReportScreen.kt
- [ ] T111 Run 30-minute mixed sessions on both devices and record SC-008 in verification/studio/
- [ ] T112 [P] Write the user guide in docs/studio/README.md and update README.md
- [ ] T113 Review upstream changes and decide whether to move the engine pin in engine/versions.lock

## Dependencies & Execution Order

```text
Setup → spikes → GATE → foundations → US1 → US2, US3, US4 → M1 demo
                                                             ├→ US7 (M2)
                                                             ├→ US5, US6 (M3)
                                                             ├→ US8 (M4)
                                                             └→ US9 (M5)
```

- US2, US3 and US4 each need US1's studio screen and render manager, then are independent of each other.
- US5 to US9 need only M1. M2 and M3 can swap.
- Within a story: tests, then data and logic, then screens, then device checks.

## Parallel Examples

- **Setup**: native libraries, FFmpeg and compiler builds.
- **US1**: Anthropic client, Google client, connections screen, projects screen.
- **US2**: document reader, share targets, project package.
- **US3**: hand-off tests alongside US2 and US4.
- **US4**: pacing and 4K test.
- **US5 / US6**: relay and local model work, side by side.
- **US7**: camera, sound, colour, titles and compare panels.
- **US8**: isolation tests alongside packaging.
- **US9**: recorded-reply tests alongside the approval sheet design.

## Implementation Strategy

1. **Prove it**: Setup and the spikes, then stop at the gate. This is the cheapest point to change direction.
2. **MVP**: US1 to US4 make M1, the first version worth using daily.
3. **Widen**: M2 or M3 next, by owner preference.
4. **Extend**: M4 and M5 only if M1 to M3 earn it.

## Summary

| Phase | Tasks | Count |
|---|---|---|
| 1: Setup | T001–T006 | 6 |
| 2: Foundational | T007–T028 | 22 |
| 3: User Story 1 - Prompt to finished film | T029–T044 | 16 |
| 4: User Story 2 - Files and references | T045–T053 | 9 |
| 5: User Story 3 - Installed assistant apps | T054–T058 | 5 |
| 6: User Story 4 - Full, safe use of the device | T059–T067 | 9 |
| 7: User Story 5 - Direct live from the Claude app | T068–T074 | 7 |
| 8: User Story 6 - Offline local model | T075–T081 | 7 |
| 9: User Story 7 - Professional film desk | T082–T096 | 15 |
| 10: User Story 8 - Code Mode and 3D | T097–T102 | 6 |
| 11: User Story 9 - Cloud clips | T103–T106 | 4 |
| 12: Polish and cross-cutting | T107–T113 | 7 |
| **Total** | | **113** |
