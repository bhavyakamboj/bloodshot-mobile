# M0 feasibility report (T015)

**Draft, 31 December 2026. No go or no-go yet.** The quick test has run on the Galaxy S24 FE. Still
missing: the 20-minute test, and the assistant apps (S5). The OnePlus Pad 3 isn't available, so nothing
here covers it.

"Test system" below means Google's Android 16 system files running on an ARM server with software
graphics. It has no phone GPU, no hardware video encoder and no app sandbox.

| Test | Question | So far | Still needed |
|---|---|---|---|
| S1 | Does the timeline tool build and run from an ordinary app? | Yes on the Galaxy S24 FE: all three sample films draw. Two stills pass the app's check; the third differs only by rounding, see below | OnePlus Pad 3 |
| S2 | Which drawing uses the GPU, and is it correct and faster? | On the Galaxy, all films rendered completely at 1080p, 22 to 43 fps with the hardware encoder. Not yet compared with drawing without the GPU | OnePlus Pad 3, and the comparison |
| S3 | Can the engine live inside the app and finish a 20-minute render with the screen off? | On the Galaxy, all three films render inside the app, 20 to 47 fps | The 20-minute test on both devices |
| S4 | Do separately encoded segments join cleanly? | Yes on the Galaxy, H.264 and HEVC: 96 of 96 frames, no dip in quality at the join, sound and picture both 4.000 s | OnePlus Pad 3 |
| S5 | Do Claude, ChatGPT and Gemini accept our film packets? | No result | 10 tries per app, by hand |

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
  or more. Longer films and a warm phone are not measured yet.
- Target SC-006, twice as fast as drawing without the GPU, is not measured.

**The caption film's still is marked as failed, but the check is at fault.** The app asks for 0.98 SSIM
and got 0.949. Our FFmpeg on ARM and FFmpeg on a PC turn the same video frame into colours that differ
by at most 2 steps of 255. That alone, with no drawing at all, gives 0.949 on this test pattern, because
SSIM overreacts to tiny differences in flat colour. The app should ask for 40 dB PSNR, as the test
system does; there this still has 51.6 dB. The phone's own picture was not inspected.

## Galaxy S24 FE, 20-minute test

The first try, with app `m0-55b833a`, stopped after 11 to 20 films. The likely cause is a leak: every film
drawn inside the app left about 140 MB behind, 3.6 GB after 25 films on the test system. The engine
keeps its graphics device per thread, and the app used a new thread for each film. Since `cbd3f9c` it
reuses one, and the test system holds 288 MB after both 5 and 25 films. The phone test has to be repeated.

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

- The app's still check uses SSIM and must change to PSNR (see the Galaxy section).
- Hardware encoding (`patches/0004-mediacodec.patch`) has run on one phone. Android's emulators can't do it.
- FFmpeg has no software H.264 encoder without GPL parts, so ProRes stands in where hardware encoding
  isn't available.
- FFmpeg always runs as a separate program, also when the engine draws inside the app.
- If a device's GPU fails, the engine has no complete CPU-only fallback: its CPU mode refuses text
  and shapes. (Reported by the test app work; not checked again here.)
- Cairo, FriBidi and libexif are LGPL and linked in statically. That must change before a release.
