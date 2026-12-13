# TODO

Open work is ordered by priority, then estimated effort. Each item describes an observable outcome for completion.

## P1 — Image handling

- [ ] **[P1 · M] Fix client image pasting with Ctrl+V.** Make image clipboard contents paste correctly in the client while preserving existing text-paste behavior. Handle unsupported or unavailable clipboard image data gracefully and add regression coverage for image and text clipboard cases.
- [ ] **[P1 · M] Relay Minecraft-shared images through the Discord media proxy.** Upload the image to Discord first, wait for the upload to complete, and then send the Discord media-proxy URL through chat. Do not send the original image directly in chat; handle upload failures without relaying a broken link.

## P2 — Chat presentation

- [ ] **[P2 · L] Add colored user nametags compatibly.** Investigate whether player names and their colors can be read from the tab list. Implement colored nametags without a major client-server communication change and preserve the ability for vanilla clients to join and play.
- [ ] **[P2 · S] Match vanilla advancement message text color in recaps.** Render advancement recap text in the same gray as vanilla advancement messages.
- [ ] **[P2 · S] Make advancement names in recaps hoverable.** Give recap advancement names the same hover behavior and information as their vanilla chat-message counterparts.
- [ ] **[P2 · S] Make player names in event messages hoverable.** Add chat-equivalent hover behavior for names in join, leave, death, and advancement messages.
- [ ] **[P2 · S] Distinguish event messages with a darker background.** On the client, apply a subtly darker background to messages that start with the colored pipe used by event messages; leave other messages unchanged.

## P3 — Project maintenance

- [ ] **[P3 · L] Remove dangling code across modules.** Review every module for unused, unreachable, or obsolete code, remove confirmed dangling pieces, and retain behavior still used by supported paths.
- [ ] **[P3 · L] Audit modules against `AGENTS.md`.** Review each module against the repository guidance and address applicable gaps, including module README coverage and primary README links, interface-method Javadocs, and required unit-test traits.
- [ ] **[P3 · M] Review all project documentation.** Check documentation across the repository for accuracy, consistency, working references, and alignment with current behavior; fix confirmed issues and keep module documentation discoverable from the primary README.