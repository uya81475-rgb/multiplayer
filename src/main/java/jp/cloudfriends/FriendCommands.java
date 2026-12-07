package jp.cloudfriends;

import com.mojang.brigadier.Command;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = CloudFriends.MOD_ID)
public final class FriendCommands {
    private FriendCommands() { }
    @SubscribeEvent public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("cfriends")
            .then(Commands.literal("add").then(Commands.argument("player", net.minecraft.commands.arguments.EntityArgument.player())
                .executes(ctx -> {
                    ServerPlayer self = ctx.getSource().getPlayerOrException();
                    ServerPlayer other = net.minecraft.commands.arguments.EntityArgument.getPlayer(ctx, "player");
                    if (self.getUUID().equals(other.getUUID())) { ctx.getSource().sendFailure(Component.literal("自分自身は追加できません")); return 0; }
                    FriendData.get(ctx.getSource().getServer()).add(self.getUUID(), other.getUUID());
                    self.sendSystemMessage(Component.literal(other.getGameProfile().getName() + " をフレンドに追加しました"));
                    other.sendSystemMessage(Component.literal(self.getGameProfile().getName() + " とフレンドになりました"));
                    return Command.SINGLE_SUCCESS;
                })))
            .then(Commands.literal("remove").then(Commands.argument("player", net.minecraft.commands.arguments.EntityArgument.player())
                .executes(ctx -> {
                    ServerPlayer self = ctx.getSource().getPlayerOrException();
                    ServerPlayer other = net.minecraft.commands.arguments.EntityArgument.getPlayer(ctx, "player");
                    FriendData.get(ctx.getSource().getServer()).remove(self.getUUID(), other.getUUID());
                    ctx.getSource().sendSuccess(() -> Component.literal("フレンドを削除しました"), false); return Command.SINGLE_SUCCESS;
                })))
            .then(Commands.literal("list").executes(ctx -> {
                ServerPlayer self = ctx.getSource().getPlayerOrException();
                var ids = FriendData.get(ctx.getSource().getServer()).list(self.getUUID());
                ctx.getSource().sendSuccess(() -> Component.literal("登録フレンド数: " + ids.size() + "（詳細画面は今後実装）"), false);
                return Command.SINGLE_SUCCESS;
            }))
            .then(Commands.literal("invite").then(Commands.argument("player", net.minecraft.commands.arguments.EntityArgument.player())
                .executes(ctx -> {
                    ServerPlayer self = ctx.getSource().getPlayerOrException();
                    ServerPlayer other = net.minecraft.commands.arguments.EntityArgument.getPlayer(ctx, "player");
                    boolean isFriend = FriendData.get(ctx.getSource().getServer()).list(self.getUUID()).contains(other.getUUID());
                    if (!isFriend) { ctx.getSource().sendFailure(Component.literal("先に /cfriends add でフレンド登録してください")); return 0; }
                    other.sendSystemMessage(Component.literal(self.getGameProfile().getName() + " からワールド招待が届きました。接続先はホストに確認してください。"));
                    ctx.getSource().sendSuccess(() -> Component.literal("招待メッセージを送りました"), false); return Command.SINGLE_SUCCESS;
                }))));
    }
}
