# Changelog

All notable changes to this project will be documented in this file.

## [1.0.0] - 2026-12-20

Initial release.

### Added

- NeoForge 1.21.1 addon for CustomNPCs (Unofficial NeoForge port).
- Server-to-client sync for **saved CustomNPCs clones** (clone tabs 1-9).
- Clone data sent to clients:
  - clone ID, name, and title
  - max health
  - min/max XP
  - loot mode
  - faction ID
  - drops with drop chance
  - render NBT for client-side NPC model preview
- Checksum-based sync: clients can send the last known tab checksum, and the server returns only an "unchanged" response when the tab has not changed.
- Batch loading: one request can return a whole tab with both clone info and render models.
- Lazy loading mode: request clone summaries first, then request individual models on demand.
- Server config `serverconfig/customnpcssavednpcsync-server.toml` with `allowedTabs` to control which clone tabs clients may access.
- Demo client command `/clonebrowser [tab]` for browsing clones and previewing models/drops.
- Client API for other mods: `ClientCloneCache` and `CloneSummary`.
- Server-side validation for allowed tabs and existing clone names.
- MIT license and project documentation.
