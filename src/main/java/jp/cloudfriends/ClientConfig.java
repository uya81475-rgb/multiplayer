package jp.cloudfriends;

import net.minecraftforge.common.ForgeConfigSpec;

public final class ClientConfig {
    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    public static final ForgeConfigSpec.BooleanValue TUTORIAL_SEEN;
    public static final ForgeConfigSpec SPEC;

    static {
        BUILDER.push("tutorial");
        TUTORIAL_SEEN = BUILDER.comment("Whether the first-run tutorial has been completed.")
                .define("seen", false);
        BUILDER.pop();
        SPEC = BUILDER.build();
    }

    private ClientConfig() { }
}
