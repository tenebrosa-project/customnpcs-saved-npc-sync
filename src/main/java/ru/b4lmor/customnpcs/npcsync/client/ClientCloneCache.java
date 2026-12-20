package ru.b4lmor.customnpcs.npcsync.client;

import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;
import ru.b4lmor.customnpcs.npcsync.data.CloneSummary;
import ru.b4lmor.customnpcs.npcsync.net.Net;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Public client API of the addon. Use it from your own GUI:
 * <pre>
 *   ClientCloneCache.requestSync(1);                    // conditional: server sends data only if changed
 *   List&lt;CloneSummary&gt; list = ClientCloneCache.list(1); // null until the answer arrives
 *   LivingEntity e = ClientCloneCache.entity(1, id);    // ready immediately after a batch
 * </pre>
 * {@link #requestSync(int)} is the recommended call: the client remembers the checksum of every
 * tab and the server only answers with data when that checksum is stale. {@link #requestBatch(int)}
 * forces a full download, and {@link #requestList(int)} is a light-weight summaries-only mode where
 * {@link #entity(int, String)} requests each missing model on demand.
 * Everything is accessed from the client main thread only.
 */
public final class ClientCloneCache {
    private ClientCloneCache() {}

    private static final Map<Integer, List<CloneSummary>> LISTS = new HashMap<>();
    /** Last checksum received per tab; 0 means unknown. */
    private static final Map<Integer, Long> CHECKSUMS = new HashMap<>();
    /** Tabs whose batch (summaries + every model) has been received. */
    private static final Set<Integer> FULL = new HashSet<>();
    private static final Map<String, CompoundTag> MODELS = new HashMap<>();
    private static final Map<String, LivingEntity> ENTITIES = new HashMap<>();
    private static final Set<String> ASKED = new HashSet<>();
    private static final Set<String> FAILED = new HashSet<>();

    private static String key(int tab, String id) {
        return tab + "/" + id;
    }

    public static void requestList(int tab) {
        PacketDistributor.sendToServer(new Net.RequestList(tab));
    }

    /**
     * Sends the checksum the client already has for this tab and lets the server decide. If the
     * tab changed, the server answers with a full batch of summaries and render models; if not, it
     * answers with a tiny "unchanged" packet and the cache stays as is.
     *
     * <p>The first call for a tab, or a tab loaded earlier via {@link #requestList(int)}, always
     * downloads a full batch because not every model is cached yet.
     */
    public static void requestSync(int tab) {
        long known = FULL.contains(tab) ? CHECKSUMS.getOrDefault(tab, 0L) : 0L;
        PacketDistributor.sendToServer(new Net.RequestSync(tab, known));
    }

    /**
     * Unconditional fetch of summaries and render models for the whole tab in one round trip.
     * Prefer {@link #requestSync(int)} unless you explicitly need to force a reload.
     */
    public static void requestBatch(int tab) {
        PacketDistributor.sendToServer(new Net.RequestBatch(tab));
    }

    /** @return summaries of the tab, or null if not received yet */
    public static List<CloneSummary> list(int tab) {
        return LISTS.get(tab);
    }

    /** @return the last checksum received for this tab, or 0 if the tab has not been loaded yet */
    public static long checksum(int tab) {
        return CHECKSUMS.getOrDefault(tab, 0L);
    }

    /**
     * @return a dummy entity built from the clone NBT (never added to the world), or null while
     *         the model is still loading / could not be created. Triggers the model request once.
     */
    public static LivingEntity entity(int tab, String id) {
        String k = key(tab, id);
        LivingEntity cached = ENTITIES.get(k);
        if (cached != null) return cached;
        if (FAILED.contains(k)) return null;

        CompoundTag model = MODELS.get(k);
        if (model == null) {
            if (ASKED.add(k)) PacketDistributor.sendToServer(new Net.RequestModel(tab, id));
            return null;
        }
        Level level = Minecraft.getInstance().level;
        if (level == null) return null;
        Entity created = null;
        try {
            created = EntityType.create(model.copy(), level).orElse(null);
        } catch (Exception ignored) {
            // fall through to FAILED
        }
        if (created instanceof LivingEntity living) {
            ENTITIES.put(k, living);
            return living;
        }
        FAILED.add(k);
        return null;
    }

    private static void clearTab(int tab) {
        // clones may have been re-saved: drop everything derived for this tab
        String prefix = tab + "/";
        LISTS.remove(tab);
        CHECKSUMS.remove(tab);
        FULL.remove(tab);
        MODELS.keySet().removeIf(k -> k.startsWith(prefix));
        ENTITIES.keySet().removeIf(k -> k.startsWith(prefix));
        ASKED.removeIf(k -> k.startsWith(prefix));
        FAILED.removeIf(k -> k.startsWith(prefix));
    }

    static void putList(int tab, long checksum, List<CloneSummary> list) {
        clearTab(tab);
        CHECKSUMS.put(tab, checksum);
        LISTS.put(tab, list);
    }

    static void putBatch(int tab, long checksum, List<Net.BatchEntry> entries) {
        clearTab(tab);
        List<CloneSummary> list = new ArrayList<>(entries.size());
        for (Net.BatchEntry entry : entries) {
            list.add(entry.summary());
            MODELS.put(key(tab, entry.summary().id()), entry.model());
        }
        CHECKSUMS.put(tab, checksum);
        FULL.add(tab);
        // Set the list last so a screen never sees clones before their models are cached.
        LISTS.put(tab, list);
    }

    static void putUnchanged(int tab, long checksum) {
        // Nothing to add: the client already has this version. Keep the checksum in sync anyway.
        CHECKSUMS.put(tab, checksum);
    }

    static void putModel(int tab, String name, CompoundTag model) {
        String k = key(tab, name);
        MODELS.put(k, model);
        ENTITIES.remove(k);
        FAILED.remove(k);
    }

    public static void clear() {
        LISTS.clear();
        CHECKSUMS.clear();
        FULL.clear();
        MODELS.clear();
        ENTITIES.clear();
        ASKED.clear();
        FAILED.clear();
    }
}
