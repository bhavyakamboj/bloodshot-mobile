# Blood compiler for Android (T005)

**Result: we don't need a Blood compiler that runs on Android, or any third-party one, to build the app.**

The official Blood 0.0.26 release for Linux x86-64 can already produce `android-arm64` programs and
shared libraries. `engine/build.sh` runs it with the Android NDK as its C compiler
(`engine/cc-ndk`), and `engine/deps` and `engine/ffmpeg` supply the C libraries.

- Building the compiler itself for Android from source was therefore not attempted.
- The third-party Android compiler pinned in `engine/versions.lock` is used only by the first
  Termux probe (`engine/probe`). Nothing we ship should come from it.
- Blood can't make a static library for Android, only programs and shared libraries.
- Blood's build cache doesn't notice changed C headers or a changed `cc-ndk`. Delete
  `work/android/cache` after changing either.
