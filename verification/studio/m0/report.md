# M0 feasibility report (T015)

**Draft, 31 December 2026. No go or no-go yet:** nothing has run on the Galaxy S24 FE or the
OnePlus Pad 3, and three of the five tests can only be answered there.

"Test system" below means Google's Android 16 system files running on an ARM server with software
graphics. It has no phone GPU, no hardware video encoder and no app sandbox.

| Test | Question | So far | Still needed |
|---|---|---|---|
| S1 | Does the timeline tool build and run from an ordinary app? | Builds without Termux. Loads and checks all three samples on the test system; drawing them there is not tested yet | Both devices |
| S2 | Which drawing uses the GPU, and is it correct and faster? | No result | Both devices |
| S3 | Can the engine live inside the app and finish a 20-minute render with the screen off? | Builds as a library with a JNI entry point, and repeated calls in one process work on the test system. Not yet called from Java | An app that loads the library, then both devices |
| S4 | Do separately encoded segments join cleanly? | No result | Both devices: it needs their hardware encoders |
| S5 | Do Claude, ChatGPT and Gemini accept our film packets? | No result | 10 tries per app, by hand |

## What is settled

- **No third-party compiler is needed.** The official Blood compiler and Google's NDK build
  everything on a Linux computer (`engine/build.sh`, `engine/toolchain/README.md`).
- **No GPL video code is needed to build.** Our FFmpeg is LGPL-only and lists Android's H.264 and
  HEVC hardware encoders. The build stops if GPL parts are switched on.
- **Library files use 16 KB pages**, which new Android devices need.

## Known gaps

- Hardware encoding (`patches/0004-mediacodec.patch`) is tested only as far as the FFmpeg command.
- The current test app uses Termux's GPL FFmpeg and runs the engine as separate programs. It is for
  testing only. Moving it to this build is still to do.
- If a device's GPU fails, the engine has no complete CPU-only fallback: its CPU mode refuses text
  and shapes. (Reported by the test app work; not checked again here.)
- Cairo, FriBidi and libexif are LGPL and linked in statically. That must change before a release.
