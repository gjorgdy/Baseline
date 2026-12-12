# TODO

Open work is ordered by priority, then estimated effort. Each item describes an observable outcome for completion.

## P1 — Compatibility and chat notifications

- [x] **[P1 · M] Verify vanilla-client joinability on modded servers.** Test vanilla clients joining both Fabric and NeoForge servers with Baseline installed. Fix only reproduced incompatibilities, and verify optional Baseline features fail gracefully when a joining player does not have the client mod.

## P2 — Protocol maintainability

- [ ] **[P2 · M] Split protocol codecs without changing the wire format.** Refactor the shared envelope and message codecs in `BaselineProtocol` into focused components while preserving existing frame formats and behavior.
- [ ] **[P2 · M] Consolidate snapshot chunk handling.** Share chunk validation and assembly between `SYNC` and `WHITELIST_SYNC`, preserving their distinct payload meanings; consider a unified typed snapshot frame only as a separately versioned protocol change.
- [ ] **[P2 · M] Reuse genuinely shared profile shapes.** Use a documented shared profile representation and validation for overlapping fields across protocol messages, while keeping login decisions and whitelist-specific data distinct.
- [ ] **[P2 · S] Share image metadata validation and size limits.** Keep Minecraft custom-payload chunks and `BIMG` WebSocket uploads binary and explicit while removing duplicated validation rules.
- [ ] **[P2 · S] Preserve distinct request/result and snapshot/delta semantics.** Document and test why related message directions and state transitions remain separate during protocol cleanup.

## P3 — Versioned protocol cleanup

- [ ] **[P3 · L] Remove obsolete compatibility-only protocol fields in a major version.** Confirm supported clients no longer need `SYNC.mention_users` or legacy camelCase `STATUS` spellings, then remove them with a protocol version bump and updated documentation and tests.
- [ ] **[P3 · S] Evaluate the informational protocol timestamp.** Confirm whether supported consumers rely on it for diagnostics; remove it in a planned major version if unused, or document the reason for retaining it.