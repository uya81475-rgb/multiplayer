package jp.cloudfriends;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Friend management screen.
 *
 * The current prototype can manage players who are online in the same
 * multiplayer world/server. Cross-world friend codes and internet invites
 * require a separate account/signalling service and are not implemented yet.
 */
public class FriendsScreen extends Screen {
    private EditBox playerName;
    private String status = "同じワールドにいるプレイヤー名を入力してください";

    public FriendsScreen() {
        super(Component.literal("CloudFriends - フレンド"));
    }

    @Override
    protected void init() {
        int center = this.width / 2;

        playerName = new EditBox(this.font, center - 100, 88, 200, 20,
                Component.literal("プレイヤー名"));
        playerName.setMaxLength(16);
        this.addRenderableWidget(playerName);

        this.addRenderableWidget(Button.builder(Component.literal("フレンド追加"), button -> {
            String name = playerName.getValue().trim();
            if (!isValidPlayerName(name)) {
                status = "正しいプレイヤー名を入力してください";
                return;
            }
            sendCommand("cfriends add " + name);
            status = name + " にフレンド申請を送りました";
        }).bounds(center - 105, 120, 102, 20).build());

        this.addRenderableWidget(Button.builder(Component.literal("招待を送る"), button -> {
            String name = playerName.getValue().trim();
            if (!isValidPlayerName(name)) {
                status = "正しいプレイヤー名を入力してください";
                return;
            }
            sendCommand("cfriends invite " + name);
            status = name + " に招待メッセージを送りました";
        }).bounds(center + 3, 120, 102, 20).build());

        this.addRenderableWidget(Button.builder(Component.literal("フレンド一覧"), button -> {
            sendCommand("cfriends list");
            status = "フレンド情報をチャットに表示しました";
        }).bounds(center - 50, 150, 100, 20).build());

        this.addRenderableWidget(Button.builder(Component.literal("閉じる"), button -> this.onClose())
                .bounds(center - 50, this.height - 35, 100, 20).build());
    }

    private static boolean isValidPlayerName(String name) {
        return name.matches("[A-Za-z0-9_]{1,16}");
    }

    private void sendCommand(String command) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null && minecraft.player.connection != null) {
            minecraft.player.connection.sendCommand(command);
        } else {
            status = "ワールドに入ってから使用してください";
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(graphics);
        graphics.drawCenteredString(this.font, this.title, this.width / 2, 35, 0xFFFFFF);
        graphics.drawCenteredString(this.font, "プレイヤー名", this.width / 2, 74, 0xDDDDDD);
        graphics.drawCenteredString(this.font, status, this.width / 2, 184, 0xFFD966);
        graphics.drawCenteredString(this.font, "※現在は同じワールドにいるプレイヤーが対象です", this.width / 2, 205, 0xAAAAAA);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
