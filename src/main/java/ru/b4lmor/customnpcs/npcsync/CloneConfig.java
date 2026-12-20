package ru.b4lmor.customnpcs.npcsync;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Server config: which clone tabs (1-9) clients are allowed to browse. */
public final class CloneConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.ConfigValue<String> ALLOWED_TABS;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        ALLOWED_TABS = b.comment("Comma-separated clone tabs (1-9) that players may request, e.g. \"1,2\".",
                "Clones are admin content: only expose a tab you are fine with players seeing.")
                .define("allowedTabs", "1,2,3");
        SPEC = b.build();
    }

    private CloneConfig() {}

    public static boolean allowed(int tab) {
        for (String s : ALLOWED_TABS.get().split(",")) {
            if (s.trim().equals(Integer.toString(tab))) return true;
        }
        return false;
    }
}
