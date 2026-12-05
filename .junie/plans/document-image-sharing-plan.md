---
sessionId: session-261205-001738-1bkb
---

# Requirements

### Goal
Implement image sharing from Minecraft to the configured Discord channel, following the agreed bounded binary upload design.

### Confirmed behavior
- After Minecraft saves a screenshot, expose a share action for that newly captured image.
- Put a preview of the saved screenshot in the sender's chat notification, with a non-underlined share action; activating it opens a confirmation screen styled like the existing image viewer, with share-specific buttons.
- Allow pasting an image from the system clipboard while the Minecraft chat screen is open; preserve normal text-paste behavior when the clipboard does not contain an image.
- Route image and optional accompanying chat text from the Minecraft client to its connected server, then through Baseline to the mapped Discord channel.
- After successful Discord delivery, show the shared image and its caption/status through the normal Minecraft chat path on the sender's in-game client.
- Send images as Discord file attachments. Do not introduce external image hosting or persistent image storage.

### Scope
- Cover both Fabric and NeoForge client/server paths.
- Treat inbound Discord image sharing, persistent media URLs, and in-game image rendering for other players as out of scope unless separately requested; the local screenshot preview is only for the originating client.

# Technical Design

### Existing implementation
- The Gradle project includes `core`, `client`, `central`, `discord`, `minecraft:fabric`, and `minecraft:neoforge`; shared wire contracts live in `core`, and Minecraft loader code remains duplicated across the Fabric and NeoForge modules.
- `minecraft/fabric/.../mixin/client/ChatScreenMixin.java` and `minecraft/neoforge/.../mixin/client/ChatScreenMixin.java` currently handle chat-screen media preview interactions. Screenshot-share and clipboard-paste entry points belong on the client side of these loader integrations.
- Both `BaselineFabricMod` and `BaselineNeoForgeMod` use `client/.../BaselineConnection.java` to relay server-originated messages. Its current outbound queue carries JSON text frames.
- `core/.../BaselineProtocol.java` and `PROTOCOL.md` define a JSON-text protocol with a 16,384-character frame limit; images must not be base64-embedded into ordinary `MESSAGE` frames.
- `central/.../BaselineServer.java` handles WebSocket text frames and routes chat to `discord/.../DiscordWebhookSender.java`, whose `publishChat` currently sends text through a JDA webhook. Existing inbound previews (`ChatImageCache` and `ChatMediaPreviewHitboxes`) are URL-based and are not an upload path.

### Decisions and proposed flow
- Keep capture/paste UI and Minecraft custom-payload registration loader-specific; share image metadata validation and relay behavior where the existing `core`/`client` boundaries support it.
- Add a bounded binary upload path from the connected Minecraft server to Baseline, separate from the existing 16 KiB JSON text frames. The Minecraft server should assemble/validate chunks from the player payload before forwarding image bytes.
- Bind the upload to the connected Minecraft server and server-validated player identity; include a safe filename, MIME type, byte length, channel, and optional caption as metadata. Validate channel ownership, allowed image types, byte limits, and incomplete/oversized payloads before forwarding.
- Extend `BaselineServer` to receive and dispatch the binary upload to a Discord image-publish path. Extend `DiscordWebhookSender`/its caller to publish the optional caption and image together as a file attachment using the existing channel webhook mapping and no-mentions behavior.
- Do not persist the image or return a media URL to Minecraft; the delivery target is Discord.
- Render screenshot previews only on the originating client from its local screenshot file, associated with the capture notification and successful share confirmation; do not extend the relay with image bytes or URLs for chat display.

### Architecture
```mermaid
graph LR
  A[Screenshot or clipboard] --> B[Fabric or NeoForge client]
  B --> C[Clickable screenshot chat notification]
  C --> D[Share confirmation viewer]
  D --> E[Minecraft server payload handler]
  E --> F[BaselineConnection binary relay]
  F --> G[BaselineServer upload dispatch]
  G --> H[DiscordWebhookSender attachment]
  H --> I[Mapped Discord channel]
  G --> J[Normal chat relay back to Minecraft]
```

### Risks
- `PROTOCOL.md` documents no application-level authentication. Enforce strict byte/type/channel limits and bind the upload to the already-connected server context; do not treat client-supplied server identity or channel as authoritative.
- Respect Minecraft custom-payload limits and Discord attachment limits; use bounded chunk assembly, timeouts, cleanup of incomplete uploads, and visible failure reporting without blocking the game tick or WebSocket worker.

# Testing

### Validation scenarios
- Screenshot share action uses the file just saved and reports cancellation or upload failure without breaking screenshot capture.
- Pasting a clipboard image creates an image message; pasting text continues to use the current text-chat path; image-only and image-plus-caption cases are handled.
- Fabric and NeoForge payload paths reject invalid MIME types, oversized files, malformed chunks, and incomplete uploads.
- Baseline rejects mismatched server/channel metadata and dispatches a valid bounded upload to the mapped Discord webhook as an attachment with the caption and safe filename.
- Discord publishing failures are reported through the existing warning/logging path, and ordinary text chat behavior remains unchanged.

### Test convention
Every new unit test must use a JUnit `@Tag("TestID=VCS-UT-IMG-###")` identifier, incrementing `IMG` IDs for each new test.

# Delivery Steps

### ✓ Step 1: Define shared image upload contracts and validation
The shared protocol layer provides a bounded binary upload envelope and validation primitives without changing ordinary JSON chat frames.

- Inspect module boundaries and current protocol/connection APIs before selecting the minimal wire representation.
- Define metadata and enforce safe filename, MIME type, declared length, caption, and configured size limits; do not trust a client-supplied server or channel identity.
- Add focused tests for valid and invalid metadata, limits, and malformed/incomplete binary input using incrementing `VCS-UT-IMG-###` tags.
- Document the binary-vs-16 KiB-text distinction in `PROTOCOL.md`.

### ✓ Step 2: Add Discord image attachment publishing
Discord publishing accepts a validated image and optional caption and sends them together as a file attachment through the existing channel webhook mapping.

- Extend `DiscordWebhookSender` and its caller without changing ordinary text publishing or mention-suppression behavior.
- Use a safe filename and supported image MIME types; do not persist image bytes or create public media URLs.
- Add focused tests for attachment metadata and failure handling where the existing module/test setup permits.

### ✓ Step 3: Implement Baseline binary upload routing
`BaselineConnection` and `BaselineServer` relay binary uploads separately from JSON text frames and dispatch validated uploads to Discord.

- Preserve text-frame queueing and existing chat semantics while adding bounded binary-frame delivery and receive handling.
- Bind uploads to the connected Minecraft server/player context and mapped channel; reject mismatches, oversized data, unsupported types, and invalid framing.
- Keep network and webhook work off Minecraft/game ticks and clean up timed-out or incomplete upload state.
- Report relay and Discord failures through existing logging/warning paths.

### ✓ Step 4: Add Fabric and NeoForge client/server entry points
Both loaders support sharing a newly saved screenshot and pasting a clipboard image from the chat screen, while retaining text-paste behavior.

- Register loader-specific custom payloads and server handlers; chunk image data within Minecraft payload limits and validate/reassemble it server-side.
- Add a post-capture share action that refers to the screenshot just saved; capture clipboard images in chat and allow an optional caption.
- Preserve text clipboard fallback and ordinary chat delivery; report cancellation and upload failures without breaking screenshot capture.
- Verify both Fabric and NeoForge paths reject invalid MIME types, malformed chunks, oversized uploads, and incomplete uploads.

### ✓ Step 5: Validate end-to-end behavior
Tests and protocol documentation cover the complete capture/paste-to-Discord flow and unchanged text chat.

- Validate server/player/channel binding and attachment dispatch to the mapped webhook, including caption and safe filename.
- Confirm Discord failures are observable and no persistent media or inbound image feature was introduced.
- Run targeted module tests and the narrowest relevant builds for shared, Discord, central, Fabric, and NeoForge changes.

### ✓ Step 6: Add screenshot-notification share action and confirmation viewer
The saved-screenshot notification contains a share action that opens a preview/confirmation screen consistent with the existing image viewer.

- Make the action target the exact file referenced by Minecraft's screenshot-saved notification, for Fabric and NeoForge.
- Use a viewer-style confirmation screen with clear share and cancel/back buttons; only start upload after confirmation.
- Keep the default screenshot notification and capture behavior intact if the image is unavailable or the player cancels.

### ✓ Step 7: Relay successful image-share confirmation to Minecraft chat
Once Baseline accepts and dispatches the image, the result is relayed to the originating Minecraft server and shown in its normal chat.

- Reuse the existing server-to-client message path and formatting conventions rather than adding a second chat mechanism.
- Include sender identity and caption or a concise image-shared status, without echoing before successful dispatch.
- Ensure ordinary chat and clipboard text behavior remain unchanged.

### ✓ Step 8: Validate the added UI and chat echo behavior
Tests/builds cover screenshot notification interaction, confirmation/cancel behavior, and the successful upload feedback path.

- Verify both loaders associate the action with the newly saved screenshot and display the viewer-like confirmation screen.
- Verify cancellation does not upload and a successful publish produces one normal in-game chat message.
- Run focused tests and both loader compile tasks, then check the diff for formatting issues.

### ✓ Step 9: Show local screenshot previews in chat
The screenshot capture notification and successful share confirmation display the associated image locally in the sender's Minecraft chat, without adding image hosting or relay payloads.

- Render the exact captured screenshot in the capture notification for Fabric and NeoForge.
- Remove underlining from the notification's share action while preserving its click and hover behavior.
- After successful Discord attachment delivery, show the image and caption/status in the sender's normal Minecraft chat; do not show a success preview before delivery succeeds.
- Keep preview rendering local to the originating client and leave other players' chat and ordinary chat behavior unchanged.
- Add focused tests for any shared preview-association logic using incrementing `VCS-UT-IMG-###` tags, and run both loader compile tasks plus relevant tests.