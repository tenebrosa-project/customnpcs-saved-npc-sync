package ru.b4lmor.customnpcs.npcsync.client;

import ru.b4lmor.customnpcs.npcsync.net.Net;

/** Client-only packet handlers (kept separate so the dedicated server never loads them). */
public final class ClientHandlers {
    private ClientHandlers() {}

    public static void onList(Net.CloneList p) {
        ClientCloneCache.putList(p.tab(), p.checksum(), p.clones());
    }

    public static void onBatch(Net.CloneBatch p) {
        ClientCloneCache.putBatch(p.tab(), p.checksum(), p.entries());
    }

    public static void onSyncUnchanged(Net.SyncUnchanged p) {
        ClientCloneCache.putUnchanged(p.tab(), p.checksum());
    }

    public static void onModel(Net.CloneModel p) {
        ClientCloneCache.putModel(p.tab(), p.name(), p.model());
    }
}
