# Contract: Render Worker

Between the render manager and a worker service process (`:render0` to `:render3`). Bound-service interface (AIDL); files pass as file descriptors.

| Call | Purpose |
|---|---|
| `prepare(projectDir, revision, config)` | Load the film; reply with capabilities and warnings |
| `still(frame, size)` | PNG or JPEG to the given descriptor |
| `segment(jobId, index, from, to, spec)` | Draw and encode `[from, to)`; first frame is a keyframe |
| `pause()`, `resume()`, `cancel()` | Take effect within one frame |
| `trim(level)` | Free memory |

**Events**: `progress(frame, fps)`, `done(index, sha256, frames)`, `failed(index, code, detail)`.
**Failure codes**: `gpu_lost`, `gpu_mismatch`, `encoder`, `out_of_memory`, `disk_full`, `missing_media`, `engine`.

**Rules**
- The same revision and spec give the same drawn frames whichever worker draws them. Encoded bytes may differ.
- Every segment of a job uses the same encoder and settings.
- A dead process counts as `gpu_lost` if the GPU was active; the manager retries on the CPU.
- Workers never use the network or read the key store.
- Finished files are written under a temporary name, then renamed.

**As built (T027)**
- The studio saves the revision as `revision-<id>.json` in the film's folder before `prepare`. Workers read only that copy, never the edit history.
- Stills go to the caller's descriptor. Segments are written to `renders/<jobId>/<index>.mp4` in the film's folder instead, because FFmpeg needs a real file. The engine renames each one when it is finished.
- One more failure code, `cancelled`, answers a cancelled request.
- `gpu_mismatch` is not raised yet; it needs the calibration in T061. The engine has no CPU drawing, so `path: cpu` is refused.
- An idle worker frees memory by ending its process, because the engine keeps its graphics memory until then.

**Speed (added after the first real films)**
- The engine draws each frame `shutter_samples` times. `MotionBlur` lowers that to what each part of the film needs, and the render is cut into pieces accordingly.
- Heavy mode uses up to three workers. `Crowd` adds one at a time and keeps it only if it brings a tenth more. It goes back to one when the phone is very hot, when memory is short or when a worker fails. Blur is limited to four samples.
