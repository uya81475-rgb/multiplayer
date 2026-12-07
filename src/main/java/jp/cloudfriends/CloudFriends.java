package jp.cloudfriends;

import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;

@Mod(CloudFriends.MOD_ID)
public final class CloudFriends {
    public static final String MOD_ID = "cloudfriends";

    public CloudFriends() {
        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, ClientConfig.SPEC);
    }
}
