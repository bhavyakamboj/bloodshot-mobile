# Data Model: Android Film Studio

IDs are UUIDv7 strings. Times are whole frames at the project's rate, as in the engine's schema. A project folder is the source of truth; the Room database is only an index and can be rebuilt.

```text
projects/<id>/
├── project.json        # Film Document (engine format, unmodified)
├── studio.json         # Shots, assets, locks, settings
├── revisions.jsonl     # Append-only log
├── media/  proxies/    # Originals (or links) and working copies
├── takes/  renders/    # Takes; job segments and outputs
```

## Project
| Field | Rule |
|---|---|
| `id`, `title` | title 1–120 characters |
| `rate` | 24, 25, 30 or 60 |
| `canvas` | 1920×1080, 1080×1920, 1080×1080 or 1080×1350; 4K variants only if DeviceProfile allows |
| `headRevision` | Must exist in the log |
| `connectionId` | Optional; AI used by default |
| `kitId` | Optional |
| `locks` | IDs of shots, layers or `kit` that AI edits may not touch |
| `spendLimit` | Amount and currency; default 0, meaning paid actions are off |

## FilmDocument
Upstream project JSON, `version` 1. Studio data never goes inside it. It must pass engine validation and the device capability check before becoming a revision.

## Revision
| Field | Rule |
|---|---|
| `id`, `parentId` | Parent must be the head at commit time, otherwise the edit is rejected as stale |
| `author` | `user`, `ai:<connectionId>` or `import` |
| `summary` | Plain language, 1–200 characters |
| `ops`, `undoOps` | Engine edit operations; `undoOps` comes from the engine |
| `requestId` | Unique per project; repeats are ignored |
| `createdAt` | UTC |

## Shot
| Field | Rule |
|---|---|
| `id`, `order`, `title` | Order unique in project |
| `intent`, `framing`, `movement`, `sound`, `continuity` | Free text, each ≤ 1,000 characters |
| `start`, `duration` | Frames; duration ≥ 1 |
| `source` | `timeline`, `code` or `generated` |
| `clipIds`, `selectedTakeId` | Must exist |
| `status` | `planned → building → review → approved`; any edit moves `approved` back to `review` |

## Take
`id`, `shotId`, `revisionId` or `file`, `label`, `origin` (`timeline`, `code`, `cloud`, `import`), `provenance` (prompt, model, cost, date for AI media), `notes`. Deleted only by the user.

## Asset
| Field | Rule |
|---|---|
| `id`, `handle` | Handle matches `^[a-z0-9_-]{1,32}$`, unique in project, shown as `@handle` |
| `kind` | `video`, `image`, `vector`, `audio`, `font`, `subtitle`, `document` |
| `roles` | Any of `footage`, `style`, `character`, `location`, `brand`, `music`, `script` |
| `storage` | `copied` or `linked`; linked keeps the system permission |
| `sha256`, `probe` | Size, duration, rate, rotation, colour, channels |
| `proxy` | Made for variable-rate, HDR, over-size or unsupported media |
| `rights` | Optional source and licence note |
| `cloudPolicy` | `ask` (default), `never` or `allowed` |
| `state` | `importing → ready`, or `failed`, or `missing` |

## Kit
`id`, `name`, `colors` (≤ 12), `fonts`, `logoAssetIds`, `looks`, `characters`, `voiceNotes`. Copied into a project when used, so later edits don't change old films.

## AIConnection
| Field | Rule |
|---|---|
| `id`, `kind` | `openrouter`, `anthropic`, `openai`, `google`, `compatible`, `handoff`, `connector`, `local` |
| `modelId`, `baseUrl` | URL must be HTTPS, except on the local network with a warning |
| `secretRef` | Points to the encrypted store; never the secret |
| `abilities` | `vision`, `tools`, `structuredOutput`, `contextTokens` |
| `toolTier` | `full` or `reduced` |
| `consentedAt` | Required before the first send |

## RenderJob
| Field | Rule |
|---|---|
| `id`, `projectId`, `revisionId` | Fixed to one revision |
| `kind` | `still`, `draft`, `final` |
| `spec` | Range, size, rate, codec (`h264` or `hevc`), quality, motion blur |
| `segments` | Range, state, attempts (≤ 3), path used, file, hash; ranges cover the job with no gap or overlap |
| `mode` | `fast`, `balanced`, `cool` |
| `state` | `queued → running ⇄ paused → joining → checking → done`; or `failed` or `cancelled` |
| `metrics` | Frames per second, thermal state, processors, peak memory |

A job resumes only if engine version, revision and spec all match its finished segments.

## DeviceProfile
`deviceModel`, `osBuild`, `engineVersion`, `capabilities`, `bestConfig` per job kind (draw path, workers, encoder), `disabledPaths` with reasons, `measuredAt`. Out of date when OS build or engine version changes.
