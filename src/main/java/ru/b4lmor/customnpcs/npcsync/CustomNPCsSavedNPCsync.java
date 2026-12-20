package ru.b4lmor.customnpcs.npcsync;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import ru.b4lmor.customnpcs.npcsync.net.Net;

// The value here should match an entry in the META-INF/neoforge.mods.toml file
@Mod(CustomNPCsSavedNPCsync.MODID)
public class CustomNPCsSavedNPCsync {
    // Define mod id in a common place for everything to reference
    public static final String MODID = "customnpcssavednpcsync";

    // The constructor for the mod class is the first code that is run when your mod is loaded.
    // FML will recognize some parameter types like IEventBus or ModContainer and pass them in automatically.
    public CustomNPCsSavedNPCsync(IEventBus modEventBus, ModContainer modContainer) {
        modContainer.registerConfig(ModConfig.Type.SERVER, CloneConfig.SPEC);
        modEventBus.addListener(Net::register);
    }
}
