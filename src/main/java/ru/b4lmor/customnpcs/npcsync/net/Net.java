package ru.b4lmor.customnpcs.npcsync.net;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import ru.b4lmor.customnpcs.npcsync.CustomNPCsSavedNPCsync;
import ru.b4lmor.customnpcs.npcsync.client.ClientHandlers;
import ru.b4lmor.customnpcs.npcsync.data.CloneSummary;
import ru.b4lmor.customnpcs.npcsync.server.CloneService;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;

/** All payloads in one place: list, batch and lazy model requests, with their answers. */
public final class Net {
    private Net() {}

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar r = event.registrar("1");
        r.playToServer(RequestList.TYPE, RequestList.CODEC, CloneService::onRequestList);
        r.playToServer(RequestBatch.TYPE, RequestBatch.CODEC, CloneService::onRequestBatch);
        r.playToServer(RequestSync.TYPE, RequestSync.CODEC, CloneService::onRequestSync);
        r.playToServer(RequestModel.TYPE, RequestModel.CODEC, CloneService::onRequestModel);
        r.playToClient(CloneList.TYPE, CloneList.CODEC, Net::onCloneList);
        r.playToClient(CloneBatch.TYPE, CloneBatch.CODEC, Net::onCloneBatch);
        r.playToClient(SyncUnchanged.TYPE, SyncUnchanged.CODEC, Net::onSyncUnchanged);
        r.playToClient(CloneModel.TYPE, CloneModel.CODEC, Net::onCloneModel);
    }

    private static void onCloneList(CloneList payload, IPayloadContext context) {
        if (FMLEnvironment.dist == Dist.CLIENT) ClientHandlers.onList(payload);
    }

    private static void onCloneBatch(CloneBatch payload, IPayloadContext context) {
        if (FMLEnvironment.dist == Dist.CLIENT) ClientHandlers.onBatch(payload);
    }

    private static void onSyncUnchanged(SyncUnchanged payload, IPayloadContext context) {
        if (FMLEnvironment.dist == Dist.CLIENT) ClientHandlers.onSyncUnchanged(payload);
    }

    private static void onCloneModel(CloneModel payload, IPayloadContext context) {
        if (FMLEnvironment.dist == Dist.CLIENT) ClientHandlers.onModel(payload);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(CustomNPCsSavedNPCsync.MODID, path);
    }

    private static <T> StreamCodec<RegistryFriendlyByteBuf, T> codec(
            BiConsumer<RegistryFriendlyByteBuf, T> enc, Function<RegistryFriendlyByteBuf, T> dec) {
        return new StreamCodec<>() {
            @Override
            public T decode(RegistryFriendlyByteBuf buf) {
                return dec.apply(buf);
            }

            @Override
            public void encode(RegistryFriendlyByteBuf buf, T value) {
                enc.accept(buf, value);
            }
        };
    }

    /** C2S: give me the summaries of every clone in this tab. */
    public record RequestList(int tab) implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<RequestList> TYPE = new CustomPacketPayload.Type<>(id("request_list"));
        public static final StreamCodec<RegistryFriendlyByteBuf, RequestList> CODEC =
                codec((b, p) -> b.writeVarInt(p.tab()), b -> new RequestList(b.readVarInt()));

        @Override
        public CustomPacketPayload.Type<RequestList> type() {
            return TYPE;
        }
    }

    /** C2S: give me summaries and render NBT for every clone in this tab in one round trip. */
    public record RequestBatch(int tab) implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<RequestBatch> TYPE = new CustomPacketPayload.Type<>(id("request_batch"));
        public static final StreamCodec<RegistryFriendlyByteBuf, RequestBatch> CODEC =
                codec((b, p) -> b.writeVarInt(p.tab()), b -> new RequestBatch(b.readVarInt()));

        @Override
        public CustomPacketPayload.Type<RequestBatch> type() {
            return TYPE;
        }
    }

    /**
     * C2S: conditional batch request. {@code checksum} is the checksum the client already has for
     * this tab, or {@code 0} when it has no usable cache. The server answers with
     * {@link SyncUnchanged} when the tab is still the same, or with a full {@link CloneBatch}
     * otherwise.
     */
    public record RequestSync(int tab, long checksum) implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<RequestSync> TYPE = new CustomPacketPayload.Type<>(id("request_sync"));
        public static final StreamCodec<RegistryFriendlyByteBuf, RequestSync> CODEC =
                codec((b, p) -> { b.writeVarInt(p.tab()); b.writeLong(p.checksum()); },
                      b -> new RequestSync(b.readVarInt(), b.readLong()));

        @Override
        public CustomPacketPayload.Type<RequestSync> type() {
            return TYPE;
        }
    }

    /** C2S: give me the render NBT of one clone. */
    public record RequestModel(int tab, String name) implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<RequestModel> TYPE = new CustomPacketPayload.Type<>(id("request_model"));
        public static final StreamCodec<RegistryFriendlyByteBuf, RequestModel> CODEC =
                codec((b, p) -> { b.writeVarInt(p.tab()); b.writeUtf(p.name()); },
                      b -> new RequestModel(b.readVarInt(), b.readUtf()));

        @Override
        public CustomPacketPayload.Type<RequestModel> type() {
            return TYPE;
        }
    }

    /** S2C: summaries of a tab. */
    public record CloneList(int tab, long checksum, List<CloneSummary> clones) implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<CloneList> TYPE = new CustomPacketPayload.Type<>(id("clone_list"));
        public static final StreamCodec<RegistryFriendlyByteBuf, CloneList> CODEC = codec(
                (b, p) -> {
                    b.writeVarInt(p.tab());
                    b.writeLong(p.checksum());
                    b.writeVarInt(p.clones().size());
                    for (CloneSummary s : p.clones()) CloneSummary.write(b, s);
                },
                b -> {
                    int tab = b.readVarInt();
                    long checksum = b.readLong();
                    int n = b.readVarInt();
                    List<CloneSummary> list = new ArrayList<>(n);
                    for (int i = 0; i < n; i++) list.add(CloneSummary.read(b));
                    return new CloneList(tab, checksum, list);
                });

        @Override
        public CustomPacketPayload.Type<CloneList> type() {
            return TYPE;
        }
    }

    /** One clone in a batch: its summary plus the NBT needed to build a render entity. */
    public record BatchEntry(CloneSummary summary, CompoundTag model) {
        static void write(RegistryFriendlyByteBuf b, BatchEntry e) {
            CloneSummary.write(b, e.summary());
            b.writeNbt(e.model());
        }

        static BatchEntry read(RegistryFriendlyByteBuf b) {
            CloneSummary summary = CloneSummary.read(b);
            CompoundTag model = b.readNbt();
            return new BatchEntry(summary, model == null ? new CompoundTag() : model);
        }
    }

    /**
     * S2C: summaries and render NBT for a whole tab in one response. Lets the client draw every
     * clone in a list immediately, without one RequestModel per clone.
     */
    public record CloneBatch(int tab, long checksum, List<BatchEntry> entries) implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<CloneBatch> TYPE = new CustomPacketPayload.Type<>(id("clone_batch"));
        public static final StreamCodec<RegistryFriendlyByteBuf, CloneBatch> CODEC = codec(
                (b, p) -> {
                    b.writeVarInt(p.tab());
                    b.writeLong(p.checksum());
                    b.writeVarInt(p.entries().size());
                    for (BatchEntry e : p.entries()) BatchEntry.write(b, e);
                },
                b -> {
                    int tab = b.readVarInt();
                    long checksum = b.readLong();
                    int n = b.readVarInt();
                    List<BatchEntry> entries = new ArrayList<>(n);
                    for (int i = 0; i < n; i++) entries.add(BatchEntry.read(b));
                    return new CloneBatch(tab, checksum, entries);
                });

        @Override
        public CustomPacketPayload.Type<CloneBatch> type() {
            return TYPE;
        }
    }

    /**
     * S2C: the client's checksum matched the server's, so its cache for this tab is still valid and
     * no data is sent.
     */
    public record SyncUnchanged(int tab, long checksum) implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<SyncUnchanged> TYPE = new CustomPacketPayload.Type<>(id("sync_unchanged"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SyncUnchanged> CODEC =
                codec((b, p) -> { b.writeVarInt(p.tab()); b.writeLong(p.checksum()); },
                      b -> new SyncUnchanged(b.readVarInt(), b.readLong()));

        @Override
        public CustomPacketPayload.Type<SyncUnchanged> type() {
            return TYPE;
        }
    }

    /** S2C: entity NBT that the client can feed to EntityType.create() to render the mob. */
    public record CloneModel(int tab, String name, CompoundTag model) implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<CloneModel> TYPE = new CustomPacketPayload.Type<>(id("clone_model"));
        public static final StreamCodec<RegistryFriendlyByteBuf, CloneModel> CODEC = codec(
                (b, p) -> { b.writeVarInt(p.tab()); b.writeUtf(p.name()); b.writeNbt(p.model()); },
                b -> {
                    int tab = b.readVarInt();
                    String name = b.readUtf();
                    CompoundTag model = b.readNbt();
                    return new CloneModel(tab, name, model == null ? new CompoundTag() : model);
                });

        @Override
        public CustomPacketPayload.Type<CloneModel> type() {
            return TYPE;
        }
    }
}
