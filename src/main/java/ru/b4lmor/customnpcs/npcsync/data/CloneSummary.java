package ru.b4lmor.customnpcs.npcsync.data;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Light-weight view of one CustomNPCs clone. Built on the server from the clone NBT,
 * sent to clients, no model data (that is requested separately per clone).
 *
 * @param id        clone file name (without .json), used as the key for model requests
 * @param factionId CustomNPCs faction id ({@code FactionID} in the clone NBT), 0 if neutral
 * @param chance    in Drop: percent 0..100 (CustomNPCs semantics: DropChance, default 100)
 */
public record CloneSummary(String id, String name, String title, int maxHealth,
                           int minExp, int maxExp, int lootMode, int factionId, List<Drop> drops) {

    public record Drop(ItemStack stack, float chance) {}

    public static void write(RegistryFriendlyByteBuf b, CloneSummary s) {
        b.writeUtf(s.id);
        b.writeUtf(s.name);
        b.writeUtf(s.title);
        b.writeVarInt(s.maxHealth);
        b.writeVarInt(s.minExp);
        b.writeVarInt(s.maxExp);
        b.writeVarInt(s.lootMode);
        b.writeVarInt(s.factionId);
        b.writeVarInt(s.drops.size());
        for (Drop d : s.drops) {
            ItemStack.OPTIONAL_STREAM_CODEC.encode(b, d.stack);
            b.writeFloat(d.chance);
        }
    }

    public static CloneSummary read(RegistryFriendlyByteBuf b) {
        String id = b.readUtf();
        String name = b.readUtf();
        String title = b.readUtf();
        int hp = b.readVarInt();
        int minExp = b.readVarInt();
        int maxExp = b.readVarInt();
        int lootMode = b.readVarInt();
        int factionId = b.readVarInt();
        int n = b.readVarInt();
        List<Drop> drops = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            ItemStack stack = ItemStack.OPTIONAL_STREAM_CODEC.decode(b);
            drops.add(new Drop(stack, b.readFloat()));
        }
        return new CloneSummary(id, name, title, hp, minExp, maxExp, lootMode, factionId, drops);
    }
}
