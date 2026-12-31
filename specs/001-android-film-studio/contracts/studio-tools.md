# Contract: Studio Tools

The only way any AI reads or changes a film. Used by the in-app agent, the Claude connector and local models; hand-off uses the same edit format in one file. Contract version: `studio.tools/1`.

| Tool | Input | Returns | Gate |
|---|---|---|---|
| `get_project` | `detail`: `summary` or `full` | Shots, timing, kit, locks, head revision | — |
| `get_guide` | `topic` or schema `section` | Short engine guide or schema part, filtered to what this device supports | — |
| `list_assets` | filter | Handles, kinds, roles, facts | — |
| `view_asset` | `handle`, optional time | Image or text extract | Asset cloud policy |
| `propose_plan` | Shots, look, sound, questions | Plan ID, then approved / edited / declined | Director approves |
| `apply_edits` | `base`, `requestId`, `summary`, `ops[]` | New revision, or errors | Schema, capability, locks |
| `validate` | optional revision | Problems with shot, time and fix hint | — |
| `render_still` | Up to 6 times, or a shot | Images | Correction limit |
| `render_draft` | Range | Job ID | — |
| `request_final` | Delivery spec | Job ID | Director confirms |
| `job_status` | Job ID | State, progress, time left | — |
| `undo` | Revision ID | New head | — |
| `request_clip` (M5) | Shot, model, references | Quote, then job | Director confirms price |
| `write_shot_code` (M4) | Shot ID, source | Build result, still | Code Kit installed |

**Reduced tier** (local models): `get_project`, `list_assets`, `apply_edits` limited to text, timing, colour, order, captions and template values, `render_still`, `undo`.

## `apply_edits`

```json
{
  "base": "0197f0c2-...",
  "requestId": "0197f0c3-...",
  "summary": "Slow shot 2 and make the title red",
  "ops": [
    {"op": "patch", "media": "title", "props": {"color": "#D62828"}}
  ]
}
```

`ops` are upstream project operations at the pinned engine version. All succeed or none do. Files are given as `asset:@handle`, never as paths.

## Errors

`{"ok": false, "code": "...", "message": "...", "at": "ops[0].props.color", "hint": "..."}`

| Code | Meaning |
|---|---|
| `stale_base` | The film changed; read it again |
| `invalid_op` | Schema failure |
| `unsupported` | This device's engine path can't do it |
| `locked` | The director locked it |
| `missing_asset` | Unknown or unavailable handle |
| `needs_confirmation` | Waiting for the director on the device |
| `declined` | The director said no; don't retry unchanged |
| `limit_reached` | Correction or spend limit |
| `studio_offline` | Connector only: Live Session is off |

## Rules

1. The gatekeeper runs on the device for every caller.
2. No tool accepts a path, URL, shell text or engine flag.
3. No tool can answer a confirmation, change locks or read keys.
4. Repeating a `requestId` returns the first result.
