package ru.b4lmor.customnpcs.npcsync.client;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import ru.b4lmor.customnpcs.npcsync.CustomNPCsSavedNPCsync;

@EventBusSubscriber(modid = CustomNPCsSavedNPCsync.MODID, value = Dist.CLIENT)
public final class ClientEvents {
    private static int pendingTab = -1;

    private ClientEvents() {}

    /** /clonebrowser [tab] opens the demo screen. */
    @SubscribeEvent
    public static void onCommands(RegisterClientCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("clonebrowser")
                .executes(c -> open(1))
                .then(Commands.argument("tab", IntegerArgumentType.integer(1, 9))
                        .executes(c -> open(IntegerArgumentType.getInteger(c, "tab")))));
    }

    private static int open(int tab) {
        // ChatScreen closes itself right after running a command, so open on the next tick.
        pendingTab = tab;
        return 1;
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post e) {
        if (pendingTab < 0) return;
        int tab = pendingTab;
        pendingTab = -1;
        Minecraft.getInstance().setScreen(new CloneBrowserScreen(tab));
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut e) {
        ClientCloneCache.clear();
    }
}
