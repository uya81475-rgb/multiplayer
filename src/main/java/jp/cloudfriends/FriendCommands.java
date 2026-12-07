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

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("cfriends")
            .then(Commands.literal("add")
                .then(Commands.argument("player", net.minecraft.commands.arguments.EntityArgument.player())
                    .executes(ctx -> {
                        ServerPlayer self = ctx.getSource().getPlayerOrException();
                        ServerPlayer other = net.minecraft.commands.arguments.EntityArgument.getPlayer(ctx, "player");
                        if (self.getUUID().equals(other.getUUID())) {
                            ctx.getSource().sendFailure(Component.literal("自分自身は追加できません"));
                            return 0;
                        }
                        FriendData.get(ctx.getSource().getServer()).add(self.getUUID(), other.getUUID());
                        self.sendSystemMessage(Component.literal(other.getGameProfile().getName() + " をフレンドに追加しました"));
                        other.sendSystemMessage(Component.literal(self.getGameProfile().getName() + " とフレンドになりました"));
                        return Command.SINGLE_SUCCESS;
                    })))
            .then(Commands.literal("remove")
                .then(Commands.argument("player", net.minecraft.commands.arguments.EntityArgument.player())
                    .executes(ctx -> {
                        ServerPlayer self = ctx.getSource().getPlayerOrException();
                        ServerPlayer other = net.minecraft.commands.arguments.EntityArgument.getPlayer(ctx, "player");
                        FriendData.get(ctx.getSource().getServer()).remove(self.getUUID(), other.getUUID());
                        ctx.getSource().sendSuccess(() -> Component.literal("フレンドを削除しました"), false);
                        return Command.SINGLE_SUCCESS;
                    })))
            .then(Commands.literal("list").executes(ctx -> {
                ServerPlayer self = ctx.getSource().getPlayerOrException();
                var ids = FriendData.get(ctx.getSource().getServer()).list(self.getUUID());
                if (ids.isEmpty()) {
                    ctx.getSource().sendSuccess(() -> Component.literal("フレンドはまだ登録されていません"), false);
                } else {
                    ctx.getSource().sendSuccess(() -> Component.literal("フレンド一覧 (" + ids.size() + "人):"), false);
                    for (var id : ids) {
                        ServerPlayer online = ctx.getSource().getServer().getPlayerList().getPlayer(id);
                        String displayName = online != null ? online.getGameProfile().getName() : id.toString();
                        String state = online != null ? "オンライン" : "オフライン";
                        ctx.getSource().sendSuccess(() -> Component.literal("- " + displayName + " (" + state + ")"), false);
                    }
                }
                return Command.SINGLE_SUCCESS;
            }))
            .then(Commands.literal("invite")
                .then(Commands.argument("player", net.minecraft.commands.arguments.EntityArgument.player())
                    .executes(ctx -> {
                        ServerPlayer self = ctx.getSource().getPlayerOrException();
                        ServerPlayer other = net.minecraft.commands.arguments.EntityArgument.getPlayer(ctx, "player");
                        boolean isFriend = FriendData.get(ctx.getSource().getServer()).list(self.getUUID()).contains(other.getUUID());
                        if (!isFriend) {
                            ctx.getSource().sendFailure(Component.literal("先にフレンド登録してください"));
                            return 0;
                        }
                        other.sendSystemMessage(Component.literal(self.getGameProfile().getName()
                                + " からワールド招待が届きました。現在は招待通知のみで、自動参加には対応していません。"));
                        ctx.getSource().sendSuccess(() -> Component.literal(other.getGameProfile().getName()
                                + " に招待通知を送りました"), false);
                        return Command.SINGLE_SUCCESS;
                    }))));
    }
}
