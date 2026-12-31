# Termux / bionic patches

Minimal changes needed to build and run upstream Bloodshot natively on Termux
(android-arm64, bionic libc, API 28+). Nothing here changes film behaviour on upstream's
macOS/Linux targets.

| Patch | Target | What and why |
|---|---|---|
| `0001-termux-bionic-port.patch` | upstream `src/` | `src/package.blood`: move the Linux host `Link` block to `common`, because Blood only reads `common` for `android-arm64`. `src/linux/compute.c`, `src/linux/trace/gpu/dispatch.c`: opt-in diagnostics via `BLOODSHOT_GPU_INFO`, `BLOODSHOT_DUMP_WGSL`, `BLOODSHOT_WGSL_OVERRIDE`. `src/linux/trace/gpu/{film,closure}.wgsl.inc`: read the Sobol + GGX energy tables through one flat runtime array (`tables.words`) so Adreno's compiler does not drop the trailing member offsets (fixes a GPU tracer crash/wrong output on Adreno 730). |
| `0002-pkg-ui-android-link.patch` | `pkg/ui/package.blood` (from Blood `5e39bf1d`, staged by `install-toolchain.sh`) | The `ui` package's Linux host sources (Wayland/wgpu/text/a11y) are merged into the existing `common: Link` block and the separate `linux: Link` block is removed, so the `ui` package links them for `android-arm64` too. |
| `0003-android-app-host.patch` | upstream `src/cli/android_host.blood` (new file), `src/linux/project_type.h` | Exposes the timeline tool and the renderer as two C functions, so `engine/build.sh` can also build them as one shared library for an app's own process. `engine/jni/bridge.c` is the JNI side. Each run first drops the last film's own fonts, because the app draws many films on one thread. |
| `0004-mediacodec.patch` | upstream `src/` | Adds Android's hardware encoders: `h264_mediacodec` and `hevc_mediacodec` for the timeline tool and `--backend mediacodec` for films. Always sets a bitrate, because these encoders have no quality mode. |

Apply them to an upstream checkout with:

```sh
bash scripts/apply-patches.sh upstream
```

The script is idempotent and exits non-zero if a patch no longer applies (for example after
an upstream refactor). Everything else — `android/cc-wrap`, `android/android_compat.{c,h}`,
`android/vkwrap/libvkwrap.c`, the build scripts and the films — lives in this repository and
does not touch upstream files.
