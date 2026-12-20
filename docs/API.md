# Using the API in other mods

The addon exposes saved CustomNPCs clones to the client: name, title, health, XP, drops and the
NBT needed to render the mob.

There are three loading modes:

- **Sync (recommended)** — a checksum pre-check. The client remembers the checksum of every tab and
  the server only sends the tab again when it changed.
- **Batch** — forces one request that returns the summaries **and all models** for a tab. Use this
  when a list has to draw every mob immediately and you want to bypass the checksum.
- **Lazy** — one request returns only the summaries, and each model is requested when it is first
  needed.

The public API consists of two classes:

- `ru.b4lmor.customnpcs.npcsync.client.ClientCloneCache` — client-side cache and requests;
- `ru.b4lmor.customnpcs.npcsync.data.CloneSummary` — the description of one clone.

Everything else (`Net`, `CloneService`, `ClientHandlers`, `CloneBrowserScreen`) is internal
implementation and may change.

## 1. Adding the dependency

The addon is not published to a Maven repository, so the simplest approach is to put its jar in
your mod's `libs/` directory.

```groovy
dependencies {
    // Compile-time only. At runtime the addon must be installed as a regular mod.
    compileOnly files("libs/customnpcssavednpcsync-1.0.0-1.21.1.jar")

    // If you want to run the addon in your dev environment too:
    // localRuntime files("libs/customnpcssavednpcsync-1.0.0-1.21.1.jar")
}
```

If you publish your mod to Maven, depend on the addon like on any other mod. In your mod's
`META-INF/neoforge.mods.toml` add:

```toml
[[dependencies.your_modid]]
    modId="customnpcssavednpcsync"
    type="required"
    versionRange="[1.0.0,)"
    ordering="AFTER"
    side="BOTH"
```

`side="BOTH"` is needed if your mod also runs on the server. If you only use the client-side
`ClientCloneCache`, you can use `side="CLIENT"`, but the addon itself still has to be installed on
both the server and the client — the server sends the data, the client renders it.

## 2. Quick example (checksum sync)

```java
package com.example.mymod.client;

import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import ru.b4lmor.customnpcs.npcsync.client.ClientCloneCache;
import ru.b4lmor.customnpcs.npcsync.data.CloneSummary;

public class MyCloneListScreen extends Screen {
    private static final int TAB = 1;

    private List<CloneSummary> clones;
    private boolean requested;

    public MyCloneListScreen() {
        super(Component.literal("NPC clones"));
    }

    @Override
    protected void init() {
        // Checksum pre-check: data is only sent again if the tab changed.
        if (!requested) {
            requested = true;
            ClientCloneCache.requestSync(TAB);
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);

        clones = ClientCloneCache.list(TAB);
        if (clones == null) {
            g.drawString(font, "Loading...", 10, 10, 0xAAAAAA);
            return;
        }

        int y = 10;
        for (CloneSummary clone : clones) {
            // After a batch, the model is already cached, so this does not send another request.
            LivingEntity entity = ClientCloneCache.entity(TAB, clone.id());
            if (entity != null) {
                int scale = Math.max(8, (int) (16f / Math.max(entity.getBbHeight(), 0.5f)));
                InventoryScreen.renderEntityInInventoryFollowsMouse(
                        g, 10, y, 30, y + 20, scale, 0.0625F, mouseX, mouseY, entity);
            }

            g.drawString(font, clone.name() + "  HP: " + clone.maxHealth(), 34, y + 6, 0xFFFFFF);
            y += 22;
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
```

`list(TAB)` returns `null` until the server response arrives. An empty list means either that the
tab has no clones or that the tab is not allowed by the server config.

## 3. Data model

`CloneSummary` is a record:

```java
public record CloneSummary(
        String id,
        String name,
        String title,
        int maxHealth,
        int minExp,
        int maxExp,
        int lootMode,
        int factionId,
        List<Drop> drops
) {
    public record Drop(ItemStack stack, float chance) {}
}
```

| Field | Description |
|---|---|
| `id` | Clone file name without `.json`. Used to request the model. |
| `name` | Displayed NPC name. |
| `title` | NPC title/subtitle, may be empty. |
| `maxHealth` | Maximum health. |
| `minExp`, `maxExp` | XP range. `maxExp == 0` usually means no XP is configured. |
| `lootMode` | CustomNPCs `LootMode`. |
| `factionId` | CustomNPCs `FactionID`; `0` means neutral/no faction. |
| `drops` | List of items and chances. |

`Drop.chance` is a percentage from `0` to `100` (CustomNPCs' `DropChance` value, defaulting to
`100` when no chance is configured for a slot). Drops added by NPC scripts are not included.

Items in `drops()` are already parsed on the client, so they can be passed to `g.renderItem(...)`,
`g.renderItemDecorations(...)` and `g.renderTooltip(...)`.

### Drop rendering example

```java
for (CloneSummary.Drop drop : clone.drops()) {
    ItemStack stack = drop.stack();
    if (stack.isEmpty()) continue;

    g.renderItem(stack, x, y);
    g.renderItemDecorations(font, stack, x, y);
    g.drawString(font, Math.round(drop.chance()) + "%", x + 20, y + 5, 0xCCCCCC);
}
```

## 4. Checksum sync (recommended)

```java
ClientCloneCache.requestSync(tab);
```

The client remembers the checksum of every tab it has loaded. `requestSync(tab)` sends that
checksum to the server as a separate pre-check request:

- if the checksums match, the server responds with `SyncUnchanged`, which contains only the tab
  number and the checksum — no clone data is sent;
- if they differ (or the client sends `0`, meaning "no cache"), the server responds with a full
  `CloneBatch` containing the summaries and every render model.

This is a single round trip either way: the checksum request and the conditional data are handled
by the same C2S packet, and the server decides which S2C response to send.

```java
long known = ClientCloneCache.checksum(tab); // 0 until the first successful load
```

The checksum covers the clone JSON files of the tab. The server caches it and only rehashes the
files when their names, sizes, modification times or the CustomNPCs load counter change. Every
`CloneList` and `CloneBatch` response updates the checksum remembered by the client.

After a checksum sync, the observable state is exactly the same as after a batch:

- `ClientCloneCache.list(tab)` returns all `CloneSummary` objects;
- `ClientCloneCache.entity(tab, id)` returns the entity immediately, without extra requests.

The demo screen `CloneBrowserScreen` uses this mode and draws a small model next to every name.

## 5. Batch loading (force a reload)

```java
ClientCloneCache.requestBatch(tab);
```

This is an unconditional C2S request. It ignores the checksum, reads every clone file in the tab
once, builds all summaries and render NBT, and sends back one `CloneBatch` response containing the
whole tab.

When the response arrives:

- `ClientCloneCache.list(tab)` returns all `CloneSummary` objects;
- every model is already in the cache, so `ClientCloneCache.entity(tab, id)` returns the entity
  immediately and does not send another request.

Use it for grids, scroll lists, NPC selection menus and anything else that has to show more than one
mob at once when you explicitly need fresh data, for example after a server-side edit that you know
happened. For normal screen openings, prefer `requestSync`.

## 6. Lazy loading (light-weight alternative)

If you only need text data and will show at most one model at a time:

```java
ClientCloneCache.requestList(tab);
```

This returns summaries only. The first `entity(tab, id)` call for a clone sends a separate
`RequestModel` packet and returns `null` until the answer arrives. This keeps the initial response
small, but showing an entire list of models this way would produce one request per visible clone.

Use `requestList` only when that trade-off is intentional. For a list where every row renders a
mob, use `requestSync` (or `requestBatch`). Note that `requestList` stores the tab checksum but not
a complete model cache, so a later `requestSync` deliberately sends `0` and downloads a full batch.

## 7. Rendering the 3D model

All loading modes end with the same call:

```java
LivingEntity entity = ClientCloneCache.entity(TAB, clone.id());
if (entity == null) {
    g.drawString(font, "Loading model...", x, y, 0xAAAAAA);
} else {
    int scale = (int) (80f / Math.max(entity.getBbHeight(), 0.5f));
    InventoryScreen.renderEntityInInventoryFollowsMouse(
            g,
            x, y,           // top-left corner of the area
            x + 80, y + 90, // bottom-right corner of the area
            scale,
            0.0625F,
            mouseX, mouseY,
            entity
    );
}
```

`ClientCloneCache.entity(...)` returns a **dummy** `LivingEntity` created from the NBT:

- it is never added to the world;
- it does not need to be ticked, spawned or saved;
- it can be kept and reused while the screen is open;
- if the entity cannot be created, the request is not retried for that clone until the list is
  refreshed.

## 8. Refreshing data

`requestSync(tab)` is the best choice for a "Refresh" button: it does nothing visible when the tab
has not changed, and refreshes the cache when it has. `requestBatch(tab)` and `requestList(tab)` can
also be called again and force a download. When a new list or batch arrives, the cache drops the old
models for that tab:

- after `requestSync` or `requestBatch`, the new models are cached immediately;
- after `requestList`, models are requested again on demand.

The cache and all remembered checksums are cleared automatically when the player disconnects from
the world/server.

Do not request data every frame: it creates unnecessary traffic. One call when the screen opens
and then an explicit player action is enough.

## 9. Threading and sides

`ClientCloneCache` is a **client-only** class. It uses `Minecraft` and must be called from the
client main thread, for example from a `Screen`, a client event or a client tick handler.

Do not call it from common code that may run on a dedicated server. Guard the client part with:

```java
if (FMLEnvironment.dist == Dist.CLIENT) {
    ClientCloneCache.requestSync(1);
}
```

or keep classes that call the API in a client-only package and register events with
`@EventBusSubscriber(value = Dist.CLIENT)`.

Example client command registration:

```java
@EventBusSubscriber(modid = "mymod", value = Dist.CLIENT)
public final class MyClientEvents {
    @SubscribeEvent
    public static void onCommands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("mynpcs")
                .executes(ctx -> {
                    Minecraft.getInstance().setScreen(new MyCloneListScreen());
                    return 1;
                }));
    }
}
```

## 10. What is available and what is not

The addon synchronizes **saved clones** from `ServerCloneController`, not every NPC currently
spawned in the world. This means:

- the list reflects CustomNPCs clone tabs (`1`–`9`);
- live NPCs created manually or spawned by scripts are not included;
- saved, edited and deleted clone files are detected by the checksum on the next sync;
- the light-weight `requestList` summaries are additionally cached on the server for up to 30
  seconds, but a changed checksum invalidates that cache;
- a tab is available only if its number is listed in
  `serverconfig/customnpcssavednpcsync-server.toml` → `allowedTabs`.

If your mod needs live NPCs, their current stats or server-side logic, use the CustomNPCs API
directly on the server. This addon is intended specifically for client-side display of saved
clones.

## 11. Protocol limitations

- `SyncUnchanged` carries no clone data and is negligible in size.
- The checksum is computed over the raw clone JSON files, so editing a script also invalidates the
  cache and causes one full resend. This is harmless; the client simply receives the same render
  data again.
- A batch is one S2C payload containing the whole tab. It must fit within the 1 MiB custom payload
  limit. A typical clone is a few kilobytes, so normal tabs fit; if a tab is enormous, split it
  into several tabs or use the lazy list + per-model mode.
- One lazy model per packet. A single clone NBT must also fit within the 1 MiB limit.
- The server validates the tab against `allowedTabs` and the clone name against
  `getClones(tab)`, so the client cannot request an arbitrary file.
- Scripts, `NpcInv` and `DropChance` are removed from the NBT before sending: the client does not
  need them for rendering, and drops are sent separately in `CloneSummary`.
