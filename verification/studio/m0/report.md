# M0 feasibility report (T015)

**Draft, 31 December 2026. No go or no-go yet:** nothing has run on the Galaxy S24 FE or the
OnePlus Pad 3, and three of the five tests can only be answered there.

"Test system" below means Google's Android 16 system files running on an ARM server with software
graphics. It has no phone GPU, no hardware video encoder and no app sandbox.

| Test | Question | So far | Still needed |
|---|---|---|---|
| S1 | Does the timeline tool build and run from an ordinary app? | Builds without Termux. On the test system it draws all three sample films ([run](https://github.com/bhavyakamboj/bloodshot-mobile/actions/runs/52932712337)). As an ordinary app in an Android 16 emulator it draws the first film correctly | Both devices |
| S2 | Which drawing uses the GPU, and is it correct and faster? | No result | Both devices |
| S3 | Can the engine live inside the app and finish a 20-minute render with the screen off? | On the test system all three films draw inside one process, with the same match to the references. As an app in an Android 16 emulator it also rendered the first film this way, all 96 frames. The 20-minute test has not run | Both devices |
| S4 | Do separately encoded segments join cleanly? | No result | Both devices: it needs their hardware encoders |
| S5 | Do Claude, ChatGPT and Gemini accept our film packets? | No result | 10 tries per app, by hand |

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

- In the emulator, the caption film's still scored 0.946 against its reference, where 0.98 is the pass
  mark. The cause is not known yet.
- The other two films had not finished in the emulator when this was written. It draws without a GPU.
- Hardware encoding (`patches/0004-mediacodec.patch`) is tested only as far as the FFmpeg command.
- FFmpeg has no software H.264 encoder without GPL parts, so ProRes stands in where hardware encoding
  isn't available.
- FFmpeg always runs as a separate program, also when the engine draws inside the app.
- If a device's GPU fails, the engine has no complete CPU-only fallback: its CPU mode refuses text
  and shapes. (Reported by the test app work; not checked again here.)
- Cairo, FriBidi and libexif are LGPL and linked in statically. That must change before a release.
