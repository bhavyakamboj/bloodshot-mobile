# Contract: Film Packet (app hand-off)

Lets an assistant app with no connection to the studio work on a film. Version `studio.packet/1`.

## Out: studio → assistant app

Sent with Android's share sheet to the chosen app; copy-and-save fallback if it refuses.

1. **Text**: role and task; the director's prompt; a compact film summary with `base` and `packetId`; allowed operations with examples; asset handles and roles; the reply format.
2. **Up to 5 images**: contact sheet first, then chosen references. Never an asset marked `never`.

Target size: under 20,000 characters, of which the guide is most. A longer guide goes as an attached text file where the app accepts one. Actual limits per app come from spike S5.

## Back: assistant app → studio

By share, clipboard button or paste. The reply may have any text around exactly one block:

````text
```bloodshot-edit
{"packet":"studio.packet/1","packetId":"...","base":"...","summary":"...","ops":[...]}
```
````

## Import rules

- Find the block; accept a plain JSON block if the tag was dropped.
- `packetId` must belong to this device. A repeat is reported, not applied again.
- If `base` is old, try the edit on the current film; if it conflicts, offer a refreshed packet.
- Show the change list and a still, then apply through `apply_edits` with `requestId = packetId`.
- On errors, build a correction message with the exact problems for the director to send back.
- Clipboard is read only when the director taps the button.

**As built (T054 to T058)**
- One picture goes out: a contact sheet of up to six frames. Chosen references follow with file import (US2).
- `requestId` is `packetId` plus a short hash of the operations. The same edit is reported as already applied. A different edit with the same `packetId` counts as the next step of the same chat and is tried on the film as it is now.
- A reply that lost its `packetId` belongs to the last message sent.

## Sound
Assistant apps can't return files, so a reply describes sounds: `{"op":"sound","id":"air","sound":{"type":"wind","seconds":8}}`. The studio makes the WAV file on the device (`core/sound/Synth.kt`) and gives the engine a `media` operation with its path. Packets show such media as `{"sound":{...}}` again, never as a path. Exports mix the sounds in the studio and add them to the finished video as AAC.

## Black gaps
If an edit leaves frames between its first and last full picture where nothing but black shows, and the film didn't have them before, the check before Apply names the times and offers a correction to copy into the chat. The edit can still be applied.
