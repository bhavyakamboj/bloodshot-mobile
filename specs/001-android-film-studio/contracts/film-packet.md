# Contract: Film Packet (app hand-off)

Lets an assistant app with no connection to the studio work on a film. Version `studio.packet/1`.

## Out: studio → assistant app

Sent with Android's share sheet to the chosen app; copy-and-save fallback if it refuses.

1. **Text**: role and task; the director's prompt; a compact film summary with `base` and `packetId`; allowed operations with examples; asset handles and roles; the reply format.
2. **Up to 5 images**: contact sheet first, then chosen references. Never an asset marked `never`.

Target size: under 12,000 characters. A longer guide goes as an attached text file where the app accepts one. Actual limits per app come from spike S5.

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
