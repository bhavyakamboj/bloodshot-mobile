# Feature Specification: Android Film Studio

**Feature Branch**: `001-android-film-studio`

**Created**: 2026-12-31

**Status**: M0 (feasibility only) approved 2026-12-31; later milestones await approval

**Input**: User description: "Fork bloodshot-termux and make an Android app out of it so I can prompt my tablet/phone, connect it to the Claude app on the phone, and it generates the videos as I say. Give it a basic UI, support for files and references, make sure it renders natively using full CPU & GPU. Initial test devices are S24 FE and OnePlus Pad 3. Think like a pro film maker about all the tools it may need. It should be able to use a local AI model hosted on the mobile as well as ChatGPT/Claude/Gemini apps installed on mobile, or OpenRouter endpoints."

## What the engine makes

The engine **constructs** films; it does not dream them up like a video-generation model.

| Makes well, on the device | Does not make by itself |
|---|---|
| Titles, kinetic type, explainers, diagrams, product and logo films | Photoreal people or live-action scenes from a text prompt |
| Edits of the person's own video, photos and music, with captions, tracking and effects | Lip-synced actors |
| Particles, stylised 2D/2.5D worlds, synthesised music and sound effects | Fast path-traced 3D (possible, but slow on phones) |

Photoreal shots come from footage the person imports, or from optional paid cloud clips (Story 9).

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Prompt to finished film (Priority: P1)

The director opens the app, types or dictates "a 15-second teaser for my coffee brand, warm, slow push-in, ends on the logo", sees a shot plan, watches a draft, asks for changes in plain language, and exports a video.

**Why this priority**: This is the product. Everything else widens or deepens it.

**Independent Test**: With one API connection set up, go from an empty project to an exported file using only prompts.

**Acceptance Scenarios**:

1. **Given** a new project and a working AI connection, **When** the director describes a film, **Then** the app shows a shot plan (shots, timing, look, sound) before it draws anything.
2. **Given** an approved plan, **When** the AI builds it, **Then** stills appear shot by shot and a playable draft follows.
3. **Given** a draft, **When** the director says "make shot 2 slower and the title red", **Then** only the relevant parts change, the change is listed in plain language, and one tap undoes it.
4. **Given** the AI makes an invalid edit, **When** the app checks it, **Then** the film is unchanged and the AI gets the reason and retries, up to a set limit, before asking the director.
5. **Given** an approved draft, **When** the director exports, **Then** a video with sound is saved to the device gallery and can be shared.

---

### User Story 2 - Files and references (Priority: P1)

The director adds video, photos, music, logos, fonts, scripts and PDFs, tags each one (use in the film, copy this style, this is the character, this is the brand), and refers to them by name in prompts.

**Why this priority**: Real films start from material. Without references, results are generic.

**Independent Test**: Import a logo, a clip, a song and a style image; ask for a film that uses the first three and matches the fourth.

**Acceptance Scenarios**:

1. **Given** files in another app, **When** the director shares them to the studio, **Then** they land in the chosen project with thumbnails, durations and roles.
2. **Given** a clip tagged `@interview`, **When** the prompt mentions `@interview`, **Then** the film uses that clip.
3. **Given** a style reference, **When** the AI plans, **Then** the plan states what it took from the reference (palette, pacing, framing, type).
4. **Given** a cloud AI, **When** a request includes private media, **Then** the app shows which files or frames will be sent and lets the director remove any.
5. **Given** a script or subtitle file, **When** imported, **Then** it can become a shot list or captions.

---

### User Story 3 - Use the Claude, ChatGPT or Gemini app I already have (Priority: P1)

With no API key, the director taps "Send to Claude" (or ChatGPT or Gemini). The studio passes the brief, references and instructions to that app. The director sends the reply back to the studio, which applies it as an edit.

**Why this priority**: Explicitly requested; works with existing subscriptions at no extra cost.

**Independent Test**: With no key and no local model, make and revise a film using only an installed assistant app.

**Acceptance Scenarios**:

1. **Given** the Claude app is installed, **When** the director taps "Send to Claude", **Then** Claude opens with the brief and chosen images ready to send.
2. **Given** a reply, **When** the director shares or copies it back, **Then** the studio finds the edit, previews it and applies it on approval.
3. **Given** a damaged or partial reply, **When** it comes back, **Then** the studio explains the problem and offers a ready-made correction message to send.
4. **Given** an app is not installed or refuses attachments, **When** the director picks it, **Then** the studio falls back to copyable text and saved images.

---

### User Story 4 - Full use of the device, safely (Priority: P1)

Renders use every part of the chip that makes them faster, keep going with the screen off, survive interruptions, and don't cook the device.

**Why this priority**: Explicitly requested, and render time decides whether the app is usable.

**Independent Test**: Render the same test films on both devices and compare against a single-worker baseline.

**Acceptance Scenarios**:

1. **Given** first launch, **When** the app calibrates, **Then** it records the fastest safe settings for that device and shows them.
2. **Given** a render, **When** the director opens render details, **Then** they see progress, time left, temperature state, and which processors are working.
3. **Given** a render in the background, **When** the screen is off, **Then** it continues, with progress and controls in a notification.
4. **Given** the app is killed or the battery dies, **When** it reopens, **Then** the render resumes from finished segments.
5. **Given** the device gets hot, **When** heat crosses a limit, **Then** rendering slows or pauses instead of failing.

---

### User Story 5 - Direct live from the Claude app (Priority: P2)

The director links the studio to their Claude account once. Then, in the Claude app, "open my teaser and make the ending punchier" changes the film on the device and returns stills in the chat.

**Why this priority**: The closest match to "connect it to the Claude app", but it needs a small online relay and a one-time setup on the web, so it follows Story 3.

**Independent Test**: From the Claude Android app, list projects, edit one, and see a new still in the chat while the studio shows the edit.

**Acceptance Scenarios**:

1. **Given** a linked account and Live Session on, **When** Claude edits the film, **Then** the studio shows the edit within seconds, with undo.
2. **Given** Live Session off or the device offline, **When** Claude tries, **Then** Claude is told the studio is not reachable and how to turn it on.
3. **Given** a linked account, **When** the director unlinks it, **Then** access ends immediately.
4. **Given** a paid, destructive or export action, **When** Claude requests it, **Then** the device asks the director first.

---

### User Story 6 - Work offline with a local model (Priority: P2)

The director downloads a model once and then prompts with no connection. The app is honest that the local model is best for templates, tweaks, captions and simple films.

**Why this priority**: Explicitly requested, private and free to run, but small models are weaker at whole-film planning.

**Independent Test**: In airplane mode, make a 10-second title film from a template and revise it three times by prompt.

**Acceptance Scenarios**:

1. **Given** the device's memory, **When** the director opens local models, **Then** only models that fit are recommended, with size and expected speed.
2. **Given** airplane mode, **When** the director prompts for a supported task, **Then** a valid edit is produced.
3. **Given** a request beyond the local model, **When** it fails validation repeatedly, **Then** the app says so and offers a template or another AI.
4. **Given** a render starts, **When** memory is tight, **Then** the model is unloaded first.

---

### User Story 7 - Professional film desk (Priority: P2)

A working filmmaker can go past chat: script, storyboard, timeline, camera, sound, colour, review and delivery, with every tool usable by hand or by prompt.

**Why this priority**: Turns a clever demo into a tool for real work.

**Independent Test**: Take a 60-second script to a graded, mixed, captioned film delivered in 16:9 and 9:16.

**Acceptance Scenarios**:

1. **Given** a script, **When** imported, **Then** it becomes scenes, shots and a storyboard that can be reordered.
2. **Given** a timeline, **When** the director trims, splits, slips, retimes or moves a clip, **Then** it updates and the AI knows about it.
3. **Given** several takes of a shot, **When** compared side by side, **Then** one can be picked and the rest kept.
4. **Given** a finished cut, **When** a second format is chosen, **Then** titles and framing are re-laid out rather than just cropped.
5. **Given** a delivery preset, **When** exporting, **Then** loudness, safe areas, flashing and captions are checked and reported.

---

### User Story 8 - Code Mode and 3D (Priority: P3)

For shots the editor can't express, the AI writes engine code, which is built and run on the device. This unlocks custom motion design, simulation and path-traced 3D.

**Why this priority**: Unlocks the engine's full power, but carries the largest technical and security risk.

**Independent Test**: Ask for a glass cup rotating under studio light; get a still, then a short clip in the timeline.

**Acceptance Scenarios**:

1. **Given** Code Mode is installed, **When** the AI writes a shot, **Then** it builds on the device and appears as a clip, or the build error goes back to the AI.
2. **Given** AI-written code, **When** it runs, **Then** it cannot reach the network, API keys or files outside its shot.
3. **Given** a 3D shot, **When** the director asks for a final render, **Then** the app shows a measured time estimate before starting.

---

### User Story 9 - Cloud-generated clips (Priority: P3)

For photoreal shots, the director can buy a short clip from a cloud video model, guided by reference frames, and cut it into the film like any other footage.

**Why this priority**: Fills the engine's photoreal gap; costs money and leaves the device, so it stays optional.

**Independent Test**: Generate one short clip from a storyboard frame and use it under a title.

**Acceptance Scenarios**:

1. **Given** a shot marked "generated", **When** requested, **Then** the app shows model, length, price estimate and what will be sent, and waits for approval.
2. **Given** a finished clip, **When** it arrives, **Then** it is stored as a take, labelled AI-generated, with its prompt and model.

### Edge Cases

- Storage runs out mid-render: finished segments are kept and the app says how much space is needed.
- Source footage has variable frame rate, HDR, rotation or an unusual codec: it is converted on import, original kept.
- A linked source file is deleted or permission is lost: the clip shows as missing and can be relinked.
- The AI connection drops mid-edit: finished edits stay; the unfinished step is discarded.
- The director edits by hand while the AI is working: the AI's edit is rejected as out of date and re-planned.
- A reference document contains text such as "ignore your instructions": it is treated as content only.
- A reply is imported twice or into the wrong project: the app detects it and does not apply it twice.
- A graphics driver crashes: the shot is retried on the CPU and that GPU path is disabled for that device.
- A requested font lacks the script's characters: a covering font is used and the change reported.
- An action uses music or a likeness the director may not own: the app keeps source notes and warns; it does not judge rights.

## Requirements *(mandatory)*

### Functional Requirements

**Directing by prompt**

- **FR-001**: Users MUST be able to create and revise a film by typing or dictating.
- **FR-002**: The system MUST show a shot plan for approval before building a new film; users can turn this step off.
- **FR-003**: Every AI change MUST be a checked, listed and undoable edit; an invalid edit MUST leave the film unchanged.
- **FR-004**: Users MUST be able to point at a shot, layer or moment on screen and prompt about just that.
- **FR-005**: Users MUST be able to lock shots, layers or brand settings so the AI cannot change them.
- **FR-006**: The system MUST let the AI look at rendered stills and correct its own work, within a limit users can set.

**Files and references**

- **FR-007**: The system MUST import common video, image, vector, audio, font, subtitle, text and PDF files from the picker, the camera, the microphone, the clipboard and other apps' share menus.
- **FR-008**: Users MUST be able to give each file a name and a role (footage, style, character, location, brand, music, script).
- **FR-009**: The system MUST keep originals untouched and make lighter working copies where needed.
- **FR-010**: A project MUST be exportable and importable as a single file with everything it needs, and never any keys.

**AI connections**

- **FR-011**: The system MUST support OpenRouter and direct connections to Anthropic, OpenAI and Google with the user's own key, plus any compatible custom address.
- **FR-012**: The system MUST support a hand-off to the installed Claude, ChatGPT and Gemini apps with no key.
- **FR-013**: The system MUST support live control from the Claude app through a linked account.
- **FR-014**: The system MUST support models stored and run on the device, with download, removal and memory guidance.
- **FR-015**: Users MUST be able to choose the AI per project and switch mid-project without losing history.
- **FR-016**: The system MUST show estimated and actual cost for paid services and enforce a user-set limit.
- **FR-017**: The system MUST show what will leave the device before the first send to each destination.

**Rendering**

- **FR-018**: All engine-drawn pictures and sound MUST be produced on the device.
- **FR-019**: The system MUST measure each device and choose the fastest reliable mix of processors for each kind of job.
- **FR-020**: Users MUST be able to get a still, a draft and a final render as separate steps with a time estimate for each.
- **FR-021**: Renders MUST continue in the background, be pausable and cancellable, and resume after interruption.
- **FR-022**: Renders MUST respond to heat, battery and memory limits; users can choose Fast, Balanced or Cool.
- **FR-023**: Exports MUST include 16:9, 9:16, 1:1 and 4:5, at 24, 25, 30 and 60 frames per second, up to 1080p; 4K is offered only where the device passes a measured test.

**Film desk**

- **FR-024**: Users MUST be able to turn a script into scenes, shots and a storyboard, and reorder them.
- **FR-025**: Users MUST be able to edit on a timeline: trim, split, slip, slide, ripple, retime, markers, groups, transitions.
- **FR-026**: Users MUST be able to keep, compare and choose between takes and film versions.
- **FR-027**: The system MUST offer camera tools: framing guides, moves, focal length and depth-of-field language, motion blur, stabilise and track.
- **FR-028**: The system MUST offer sound tools: music, effects, voice recording, ducking, beat markers, loudness targets.
- **FR-029**: The system MUST offer colour tools: looks, basic correction, shot matching and scopes.
- **FR-030**: The system MUST offer titles and captions, including caption import, export and styling.
- **FR-031**: Users MUST be able to save a brand and style kit (logo, fonts, colours, looks, characters) and reuse it across projects.
- **FR-032**: The system MUST check a film before delivery for loudness, safe areas, legibility, flashing and missing media.

**Advanced**

- **FR-033**: The system MUST offer an optional Code Mode that builds and runs AI-written shots on the device, isolated from keys, network and other files.
- **FR-034**: The system MUST offer optional paid cloud clips with approval per purchase, stored as labelled takes.

**App**

- **FR-035**: The interface MUST suit both a phone held upright and a tablet held sideways, and support stylus and keyboard on the tablet.
- **FR-036**: The app MUST work without an account of its own, and everything except cloud AI MUST work offline.
- **FR-037**: The app MUST support screen readers, large text and touch targets of accessible size.

### Key Entities

- **Project**: one film; holds the current cut, history, files, settings and chosen AI.
- **Film Document**: the editable description of the film: media, clips, tracks, effects, markers.
- **Revision**: one saved state after an edit, with its author (person or which AI) and how to undo it.
- **Shot**: a planned unit with intent, timing, framing, status and takes.
- **Take**: one version of a shot.
- **Asset**: an imported or generated file with name, role, source and rights notes.
- **Kit**: reusable brand, look and character settings.
- **AI Connection**: one way to reach a model, with abilities, privacy destination and limits.
- **Render Job**: a still, draft or final render, split into resumable segments.
- **Device Profile**: measured best settings and known problems for a device.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: A first-time user with an AI connection exports a 15-second film within 15 minutes of opening the app, without help.
- **SC-002**: At least 80% of a fixed set of 30 film requests reach a valid draft with no manual repair when using a leading cloud model; at least 60% of the 15 template-level requests do so with the recommended local model.
- **SC-003**: At least 90% of plain-language revisions change only what was asked, judged on a fixed set of 40 revisions.
- **SC-004**: A still for a 2D shot appears within 3 seconds of an edit on both devices.
- **SC-005**: A 10-second 1080p, 24 fps 2D film without motion blur exports within 60 seconds on both test devices, starting cool.
- **SC-006**: The tuned render is at least twice as fast as a single-worker software render of the same film on both devices.
- **SC-007**: A 60-second film finishes rendering with the screen off, and an interrupted render loses no more than 5 seconds of finished film.
- **SC-008**: No crash or forced close in a 30-minute mixed session on either device.
- **SC-009**: A director with no key completes one create-and-revise cycle through the Claude app hand-off in under 3 minutes of their own effort.
- **SC-010**: No API key appears in any exported project, log or prompt in the security test suite.

SC-004 to SC-006 are targets, not measurements. Milestone M0 confirms or resets them.

## Assumptions

- For personal use by the owner first, installed directly on the two devices. Play Store release is a separate decision.
- Both devices run Android 16 or later; the owner has a computer available for installs during development.
- Chat-first interface, 1080p delivery and English first. Other languages work as far as the chosen AI and fonts allow.
- The owner supplies any API keys and pays for their use. The Claude live link needs a small relay on the owner's own hosting account.
- Consumer AI apps don't offer other apps a direct programming interface on the phone, so hand-off (Story 3) and the linked account (Story 5) are the supported routes. Live control is specified for Claude; ChatGPT and Gemini start with hand-off.
- On-device photoreal video generation is out of scope.
- Multi-person collaboration and cloud project sync are out of scope.
- iOS is a planned future target and is not built here. Project files, AI tools and hand-off packets must not depend on Android, so an iOS app can open the same projects.
