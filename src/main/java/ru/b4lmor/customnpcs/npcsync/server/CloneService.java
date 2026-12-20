package ru.b4lmor.customnpcs.npcsync.server;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import noppes.npcs.controllers.ServerCloneController;
import ru.b4lmor.customnpcs.npcsync.CloneConfig;
import ru.b4lmor.customnpcs.npcsync.data.CloneSummary;
import ru.b4lmor.customnpcs.npcsync.net.Net;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Server side: reads clones from CustomNPCs' ServerCloneController and answers client requests. */
public final class CloneService {
    private CloneService() {}

    private record Cached(long loaded, long at, List<CloneSummary> list) {}

    /** Fingerprint of the tab files (cheap) and the content checksum derived from them. */
    private record ChecksumEntry(long fingerprint, long checksum) {}

    private static final Map<Integer, Cached> CACHE = new HashMap<>();
    private static final Map<Integer, ChecksumEntry> CHECKSUMS = new HashMap<>();
    private static final long TTL_MS = 30_000;
    private static final long FNV_OFFSET = 0xcbf29ce484222325L;
    private static final long FNV_PRIME = 0x100000001b3L;

    public static void onRequestList(Net.RequestList p, IPayloadContext ctx) {
        if (!(ctx.player() instanceof ServerPlayer player)) return;
        ServerCloneController ctrl = ServerCloneController.Instance;
        if (ctrl == null || !CloneConfig.allowed(p.tab())) return;
        long checksum = checksum(ctrl, p.tab());
        List<CloneSummary> list = summaries(ctrl, p.tab(), player.level().registryAccess());
        PacketDistributor.sendToPlayer(player, new Net.CloneList(p.tab(), checksum, list));
    }

    public static void onRequestBatch(Net.RequestBatch p, IPayloadContext ctx) {
        if (!(ctx.player() instanceof ServerPlayer player)) return;
        ServerCloneController ctrl = ServerCloneController.Instance;
        if (ctrl == null || !CloneConfig.allowed(p.tab())) return;
        sendBatch(player, ctrl, p.tab(), checksum(ctrl, p.tab()));
    }

    /**
     * Answers a checksum pre-check. If the client already has the current version of this tab,
     * only a tiny {@link Net.SyncUnchanged} packet is sent; otherwise the whole tab is sent as a
     * {@link Net.CloneBatch}.
     */
    public static void onRequestSync(Net.RequestSync p, IPayloadContext ctx) {
        if (!(ctx.player() instanceof ServerPlayer player)) return;
        ServerCloneController ctrl = ServerCloneController.Instance;
        if (ctrl == null || !CloneConfig.allowed(p.tab())) return;

        long checksum = checksum(ctrl, p.tab());
        if (checksum != 0 && p.checksum() != 0 && p.checksum() == checksum) {
            PacketDistributor.sendToPlayer(player, new Net.SyncUnchanged(p.tab(), checksum));
            return;
        }
        sendBatch(player, ctrl, p.tab(), checksum);
    }

    private static void sendBatch(ServerPlayer player, ServerCloneController ctrl, int tab, long checksum) {
        HolderLookup.Provider reg = player.level().registryAccess();
        List<Net.BatchEntry> entries = new ArrayList<>();
        for (String id : ctrl.getClones(tab)) {
            CompoundTag tag = ctrl.getCloneData(null, id, tab);
            if (tag == null) continue;
            // Read each clone file once: the same tag is used for the summary and the model.
            entries.add(new Net.BatchEntry(summarize(id, tag, reg), forRender(tag)));
        }
        entries.sort(Comparator.comparing(e -> e.summary().name(), String.CASE_INSENSITIVE_ORDER));
        PacketDistributor.sendToPlayer(player, new Net.CloneBatch(tab, checksum, entries));
    }

    public static void onRequestModel(Net.RequestModel p, IPayloadContext ctx) {
        if (!(ctx.player() instanceof ServerPlayer player)) return;
        ServerCloneController ctrl = ServerCloneController.Instance;
        if (ctrl == null || !CloneConfig.allowed(p.tab())) return;
        // Whitelist: the name comes from the client and ends up in a file path inside CustomNPCs.
        if (!ctrl.getClones(p.tab()).contains(p.name())) return;
        CompoundTag tag = ctrl.getCloneData(null, p.name(), p.tab());
        if (tag == null) return;
        PacketDistributor.sendToPlayer(player, new Net.CloneModel(p.tab(), p.name(), forRender(tag)));
    }

    /**
     * Checksum of a tab's clone files. The result is cached per tab; a cheap fingerprint (names,
     * sizes, mtimes, controller load counter) decides whether the actual content has to be rehashed.
     * Returns {@code 0} when the files cannot be read, which tells the client to request a full batch.
     */
    static long checksum(ServerCloneController ctrl, int tab) {
        File dir = new File(ctrl.getDir(), Integer.toString(tab));
        File[] files;
        if (!dir.exists()) {
            files = new File[0]; // tab has no clones yet
        } else {
            files = dir.listFiles(f -> f.isFile() && f.getName().endsWith(".json"));
            if (files == null) {
                CHECKSUMS.remove(tab);
                return 0; // unreadable directory: force a full response
            }
        }
        Arrays.sort(files, Comparator.comparing(File::getName));

        long fingerprint = dir.getAbsolutePath().hashCode();
        fingerprint = fingerprint * 31 + ctrl.lastLoaded;
        fingerprint = fingerprint * 31 + files.length;
        for (File f : files) {
            fingerprint = fingerprint * 31 + f.getName().hashCode();
            fingerprint = fingerprint * 31 + f.length();
            fingerprint = fingerprint * 31 + f.lastModified();
        }

        ChecksumEntry cached = CHECKSUMS.get(tab);
        if (cached != null && cached.fingerprint() == fingerprint) return cached.checksum();

        long sum = FNV_OFFSET;
        for (File f : files) {
            try {
                sum = fnv(sum, f.getName().getBytes(StandardCharsets.UTF_8));
                sum = fnv(sum, Files.readAllBytes(f.toPath()));
            } catch (IOException e) {
                CHECKSUMS.remove(tab);
                return 0;
            }
        }
        if (sum == 0) sum = 1; // 0 is reserved for "unknown"

        if (cached != null && cached.checksum() != sum) CACHE.remove(tab);
        CHECKSUMS.put(tab, new ChecksumEntry(fingerprint, sum));
        return sum;
    }

    private static long fnv(long hash, byte[] data) {
        for (byte b : data) {
            hash ^= b & 0xFF;
            hash *= FNV_PRIME;
        }
        return hash;
    }

    private static List<CloneSummary> summaries(ServerCloneController ctrl, int tab, HolderLookup.Provider reg) {
        long now = System.currentTimeMillis();
        Cached c = CACHE.get(tab);
        if (c != null && c.loaded() == ctrl.lastLoaded && now - c.at() < TTL_MS) return c.list();

        List<CloneSummary> out = new ArrayList<>();
        for (String id : ctrl.getClones(tab)) {
            CompoundTag tag = ctrl.getCloneData(null, id, tab);
            if (tag != null) out.add(summarize(id, tag, reg));
        }
        out.sort(Comparator.comparing(CloneSummary::name, String.CASE_INSENSITIVE_ORDER));
        CACHE.put(tab, new Cached(ctrl.lastLoaded, now, out));
        return out;
    }

    /**
     * The clone NBT is flat (DataDisplay/DataStats/DataInventory save straight into the root):
     * Name, Title, MaxHealth, MinExp, MaxExp, LootMode, FactionID,
     * NpcInv = [{Slot, id, count, components...}], DropChance = [{Slot, Integer(float percent)}].
     */
    static CloneSummary summarize(String id, CompoundTag t, HolderLookup.Provider reg) {
        Map<Integer, Float> chances = new HashMap<>();
        for (Tag e : t.getList("DropChance", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) e;
            chances.put(c.getInt("Slot"), c.getFloat("Integer"));
        }
        List<CloneSummary.Drop> drops = new ArrayList<>();
        for (Tag e : t.getList("NpcInv", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) e;
            ItemStack stack = ItemStack.parseOptional(reg, c);
            if (stack.isEmpty()) continue;
            int slot = c.contains("Slot", Tag.TAG_BYTE) ? (c.getByte("Slot") & 0xFF) : c.getInt("Slot");
            float chance = Math.max(0f, Math.min(100f, chances.getOrDefault(slot, 100f)));
            drops.add(new CloneSummary.Drop(stack, chance));
        }
        String name = t.contains("Name", Tag.TAG_STRING) ? t.getString("Name") : id;
        return new CloneSummary(id, name, t.getString("Title"), t.getInt("MaxHealth"),
                t.getInt("MinExp"), t.getInt("MaxExp"), t.getInt("LootMode"), t.getInt("FactionID"), drops);
    }

    /** Whole clone NBT minus scripts and loot (the client does not need them to render). */
    static CompoundTag forRender(CompoundTag tag) {
        CompoundTag m = tag.copy();
        for (String k : new ArrayList<>(m.getAllKeys())) {
            if (k.contains("Script")) m.remove(k);
        }
        m.remove("NpcInv");
        m.remove("DropChance");
        return m;
    }
}
