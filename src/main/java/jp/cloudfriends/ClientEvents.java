package jp.cloudfriends;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

@Mod.EventBusSubscriber(modid = CloudFriends.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ClientEvents {
    public static final KeyMapping OPEN_FRIENDS = new KeyMapping(
            "key.cloudfriends.open_friends",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_N,
            "key.categories.cloudfriends"
    );
    private static boolean tutorialQueued = false;

    private ClientEvents() { }

    @SubscribeEvent
    public static void registerKeys(RegisterKeyMappingsEvent event) {
        event.register(OPEN_FRIENDS);
    }

    @Mod.EventBusSubscriber(modid = CloudFriends.MOD_ID, value = Dist.CLIENT)
    public static final class ClientForgeEvents {
        private ClientForgeEvents() { }

        @SubscribeEvent
        public static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
            RelayTransport.stopAll();
        }

        @SubscribeEvent
        public static void onClientTick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END) return;
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.player == null || minecraft.level == null) {
                // ワールドを退出したら、次回参加時にチュートリアルを再判定する
                tutorialQueued = false;
                return;
            }
            if (minecraft.screen != null) return;

            if (!tutorialQueued && !ClientConfig.TUTORIAL_SEEN.get()) {
                tutorialQueued = true;
                minecraft.setScreen(new TutorialScreen());
                return;
            }

            while (OPEN_FRIENDS.consumeClick()) {
                if (minecraft.screen == null) minecraft.setScreen(new FriendsScreen());
            }
        }
    }
}
