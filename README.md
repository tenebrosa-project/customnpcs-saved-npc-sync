# CustomNPCs Saved NPC Sync

A small NeoForge addon for **CustomNPCs** that lets clients receive saved NPC clone data from the server.

It is made for menus and GUIs that need to show CustomNPCs clones: names, stats, drops, faction IDs, and a renderable NPC model.

## What it does

- Reads **saved clones** from CustomNPCs on the server.
- Sends clone data to the client over a small network protocol.
- Supports a **checksum sync**: if a clone tab did not change, the server sends only a tiny "unchanged" response.
- Supports **batch loading**: one request can return the whole tab, including data and render models.
- Provides a simple client-side Java API for other mods.

## What it syncs

For each saved clone, the addon can provide:

- clone ID (file name)
- name and title
- max health
- min/max XP
- loot mode
- faction ID
- drops (item + chance)
- NBT needed to render the NPC model on the client

## Requirements

- Minecraft `1.21.1`
- NeoForge `21.1.x`
- [CustomNPCs (Unofficial NeoForge port)](https://www.curseforge.com/minecraft/mc-mods/custom-npcs) installed with this mod

> This mod must be installed on **both the server and the client**.

## Installation

1. Install NeoForge 1.21.1.
2. Install CustomNPCs.
3. Put `customnpcssavednpcsync-1.0.0-1.21.1.jar` into the `mods` folder on the server.
4. Put the same jar into the `mods` folder on the client.

## In-game demo command

The mod includes a small demo browser screen:

```text
/clonebrowser
/clonebrowser 2
```

- Opens the clone browser for a CustomNPCs clone tab (`1`-`9`).
- The list shows clones from the selected tab and renders a small model preview.
- Selecting a clone shows HP, XP, faction, drops, and a larger model preview.

This command is mainly a reference/demo for the API.

## Server config

On first launch, the mod creates:

```text
serverconfig/customnpcssavednpcsync-server.toml
```

```toml
# Comma-separated clone tabs (1-9) that players may request, e.g. "1,2".
# Clones are admin content: only expose a tab you are fine with players seeing.
allowedTabs = "1"
```

Only tabs listed in `allowedTabs` can be requested by clients. Default is `1`.

## How it works (short version)

1. The client asks for a tab.
2. The server checks that the tab is allowed.
3. The server compares the client's checksum with the current tab checksum.
4. If nothing changed, the server answers with `SyncUnchanged`.
5. If something changed, the server sends the tab data (and models, for batch/sync requests).

This keeps repeated opens cheap while still making updates visible.

## For mod developers

Other mods can use the client API directly:

```java
ClientCloneCache.requestSync(1);                      // recommended: only downloads if changed
List<CloneSummary> list = ClientCloneCache.list(1);   // null until data arrives
LivingEntity entity = ClientCloneCache.entity(1, id); // renderable dummy entity
long checksum = ClientCloneCache.checksum(1);
```

See the full developer guide: [docs/API.md](docs/API.md)

## Limitations

- Syncs **saved CustomNPCs clones**, not NPCs currently spawned in the world.
- The server and client must both have the mod installed.
- Only tabs allowed by server config can be requested.
- A full tab batch is sent as one packet and must fit within the 1 MiB payload limit.
  Normal clone tabs are usually fine; very large tabs should be split.
- Drops added by CustomNPCs scripts are not included.
- `DropChance` is interpreted as CustomNPCs percent value (`0..100`, default `100`).

## Building from source

This project expects the CustomNPCs jar at:

```text
libs/CustomNPCs-Unofficial-NeoForge-1.21.1.20251230.jar
```

You can change the path with `customnpcs_jar` in `gradle.properties`.

```bash
./gradlew build
```

The built jar will be in:

```text
build/libs/customnpcssavednpcsync-1.0.0-1.21.1.jar
```

## License

MIT. See [LICENSE](LICENSE).
