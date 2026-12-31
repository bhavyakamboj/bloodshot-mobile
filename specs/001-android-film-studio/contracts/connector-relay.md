# Contract: Claude Connector Relay (M3)

```text
Claude app → Anthropic servers → relay (owner's account) ⇄ outbound WebSocket ⇄ studio on the phone
```

## Relay

- MCP over streamable HTTPS, exposing [Studio Tools](./studio-tools.md) plus `list_projects` and `open_project`.
- Sign-in: OAuth 2.1 with PKCE. Approval happens **on the phone** by matching a code shown in the browser.
- One owner per relay. Tokens are short-lived and revocable from the phone.
- Stores account link and device key only. Tool calls and stills pass through memory and are not logged.
- Limits: 60 calls a minute, 5 MB per message, 60 s per call. Longer work returns a job ID.

## Phone

- Connects only while Live Session is on, with a visible notification. Default auto-off: 60 minutes idle.
- Signs the connection with a Keystore-held key registered at linking.
- Director chooses which projects Claude may open.

## Messages

`{"v":1,"type":"call","id":"...","tool":"apply_edits","args":{}}` → `{"v":1,"type":"result","id":"...","ok":true,"data":{}}`

Other types: `hello`, `ping`, `cancel`, `revoked`. Lost connection: pending calls return `studio_offline`; the phone reconnects with increasing waits.

## Setup for the owner

1. Deploy the relay to their hosting account using the guide.
2. Scan its QR code in the studio.
3. Add the relay address as a custom connector on Claude's website; approve on the phone.
4. Use it in the Claude mobile app.
