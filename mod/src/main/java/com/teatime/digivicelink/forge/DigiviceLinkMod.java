package com.teatime.digivicelink.forge;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;

@Mod(DigiviceLinkMod.ID)
public final class DigiviceLinkMod {
    public static final String ID = "digivicelink";

    static final ForgeConfigSpec SERVER_SPEC;
    static final ForgeConfigSpec.BooleanValue ALLOW_EMULATED;
    static final ForgeConfigSpec.BooleanValue POWER_SETS_LEVEL;
    static final ForgeConfigSpec.IntValue COOLDOWN_SECONDS;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        ALLOW_EMULATED = b.comment("Accept scans from the pretend D-Com. For testing: it gives any player any Digimon.")
                .define("allowEmulatedScans", false);
        POWER_SETS_LEVEL = b.comment("Raise a partner to the level its V-Pet's power is worth. A scan never lowers a level.",
                        "When off, new partners start at level 1.")
                .define("powerSetsLevel", true);
        COOLDOWN_SECONDS = b.comment("Seconds a player must wait between scans.")
                .defineInRange("scanCooldownSeconds", 10, 0, 86400);
        SERVER_SPEC = b.build();
    }

    public DigiviceLinkMod() {
        ModLoadingContext.get().registerConfig(ModConfig.Type.SERVER, SERVER_SPEC);
        Network.register();
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> ClientScans::register);
    }
}
