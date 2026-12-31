# M0 feasibility report (T015)

**31 December 2026. Recommendation: go, for the Galaxy S24 FE only.** The owner decides; nothing after
T015 starts without that.

Why go: on the Galaxy the engine runs inside an ordinary app without Termux, draws all three sample films
correctly, uses the hardware encoder, joins segments cleanly, and rendered for 20 minutes with the screen
off without a failure.

Conditions:

1. **OnePlus Pad 3: untested, because it isn't available.** It has a Qualcomm GPU, and the Galaxy has
   Samsung's. Results on one say little about the other. Run the quick test there before promising support.
2. **Assistant apps: barely tested.** One hand-off was tried, with Claude, and it worked. ChatGPT and Gemini
   are untested, and the plan's bar of 8 out of 10 per app was not checked. The owner accepted the results as
   they are. Test all three before relying on the no-key route. The plan's fallback is the clipboard and
   smaller packets, which changes that route, not the engine.
3. **Reword SC-006.** It compares with a software render, which this engine doesn't have.

"Test system" below means Google's Android 16 system files running on an ARM server with software
graphics. It has no phone GPU, no hardware video encoder and no app sandbox.

| Test | Question | So far | Still needed |
|---|---|---|---|
| S1 | Does the timeline tool build and run from an ordinary app? | Yes on the Galaxy S24 FE: all three sample films draw. All three stills match their references | OnePlus Pad 3 |
| S2 | Which drawing uses the GPU, and is it correct and faster? | On the Galaxy, all films rendered completely at 1080p, 22 to 43 fps with the hardware encoder. All their drawing needs Vulkan: the engine's two other modes (`linear`, `ffmpeg`) refuse all three films, so there is no slower path to compare with | OnePlus Pad 3 |
| S3 | Can the engine live inside the app and finish a 20-minute render with the screen off? | Yes on the Galaxy: 170 films in 20.1 minutes, none failed | OnePlus Pad 3 |
| S4 | Do separately encoded segments join cleanly? | Yes on the Galaxy, H.264 and HEVC: 96 of 96 frames, no dip in quality at the join, sound and picture both 4.000 s | OnePlus Pad 3 |
| S5 | Do Claude, ChatGPT and Gemini accept our film packets? | Not settled. Claude: 1 of 1. The picture and the text arrived, and the reply was accepted and drawn with the title changed. It was shared into a project chat, not a new one. ChatGPT and Gemini: not tried | 10 tries per app, before the no-key route is built |

## Galaxy S24 FE, quick test

SM-S721B, Exynos s5e9945, Xclipse 940, Android 17, app `m0-55b833a`. Reported by the app, 96 frames
at 1920x1080 per film. Times include starting the engine.

| Film | ProRes | Hardware H.264 | Hardware H.264, inside the app |
|---|---|---|---|
| Type and shapes | 22.3 fps | 43.0 fps | 47.4 fps |
| Video with caption | 14.0 fps | 22.3 fps | 21.6 fps |
| Particles with music | 17.3 fps | 21.6 fps | 19.8 fps |

- A still took 1.0 to 1.2 s (target SC-004: 3 s).
- Target SC-005 is 10 s of film within 60 s, which needs 4 fps. These short films ran at 5 times that
  or more, and 3 times that in the 20-minute test below.
- Target SC-006, twice as fast as a software render, can't be measured as written, because the engine has
  no software drawing for these films. It needs a new wording at the T015 gate.

A second run with app `m0-cbd3f9c` passed every check. Stills against their references: 59.0, 51.6 and
72.4 dB (40 dB is the pass mark). Speeds: 21 to 34 fps with the hardware encoder, 21 to 46 fps inside the
app. ProRes was slower than the first time, 9 to 14 fps; the cause is not known.

In the first run the caption still was marked as failed. That was the check: SSIM overreacts to tiny
differences in flat colour. ARM and PC FFmpeg decode the same frame at most 2 steps of 255 apart, and that
alone scores 0.949. The app now uses PSNR.

## Galaxy S24 FE, 20-minute test

App `m0-cbd3f9c`, battery use reported as set to unrestricted, the particle film drawn inside the app over and
over with the hardware encoder. **Passed.**

| | |
|---|---|
| Films | 170 in 20.1 minutes, 0 failed |
| Screen off | for 95% of the films |
| Speed | 14.5 fps on average; 15.4 over the first five films, 14.1 over the last five |
| App memory | 152 to 172 MB, plus 266 MB for graphics, not growing |
| Battery temperature | 28.0 to 30.3 °C, no heat warning from Android |

- With the screen off it runs at about 12 fps most of the time, against 20 or more with the screen on. The
  likely cause is Android lowering clock speeds; not checked. It is still 3 times what SC-005 needs.
- This is many 4-second films, not one long film. SC-007 (a 60-second film) is not measured. At 12 to 14
  fps it would take about 1.7 to 2 minutes (an estimate).
- Whether it also passes without the battery setting is not known. The app should ask for it.

An earlier try with app `m0-55b833a` stopped early. The likely cause was a leak: every film drawn inside
the app left about 140 MB behind, 3.6 GB after 25 films on the test system. The engine keeps its graphics
device per thread, and the app used a new thread for each film. Since `cbd3f9c` it reuses one.

## Drawing on the test system

Frame 48 of each film, compared with the reference picture made on a Linux PC. 40 dB is the pass mark
we chose; higher is closer. A 24-frame ProRes export of each film also had all 24 frames. The sound
was not checked.

| Film | Match |
|---|---|
| Type and shapes | 71.2 dB |
| Video with caption | 51.6 dB |
| Particles with music | 87.2 dB |

## What is settled

- **No third-party compiler is needed.** The official Blood compiler and Google's NDK build
  everything on a Linux computer (`engine/build.sh`, `engine/toolchain/README.md`).
- **No GPL video code is needed to build.** Our FFmpeg is LGPL-only and lists Android's H.264 and
  HEVC hardware encoders. The build stops if GPL parts are switched on.
- **Library files use 16 KB pages**, which new Android devices need.

## Known gaps

- Hardware encoding (`patches/0004-mediacodec.patch`) has run on one phone. Android's emulators can't do it.
- FFmpeg has no software H.264 encoder without GPL parts, so ProRes stands in where hardware encoding
  isn't available.
- FFmpeg always runs as a separate program, also when the engine draws inside the app.
- If a device's Vulkan driver fails, there is no fallback. The engine's `linear` and `ffmpeg` modes refuse
  all three sample films.
- Cairo, FriBidi and libexif are LGPL and linked in statically. That must change before a release.
