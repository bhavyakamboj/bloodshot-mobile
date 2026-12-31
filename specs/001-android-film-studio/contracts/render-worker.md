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
