package jp.cloudfriends;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public class FriendsScreen extends Screen {
    public FriendsScreen() {
        super(Component.literal("CloudFriends - フレンド"));
    }

    @Override
    protected void init() {
        int center = this.width / 2;
        this.addRenderableWidget(Button.builder(Component.literal("閉じる"), button -> this.onClose())
                .bounds(center - 50, this.height - 42, 100, 20).build());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(graphics);
        graphics.drawCenteredString(this.font, this.title, this.width / 2, 35, 0xFFFFFF);
        graphics.drawCenteredString(this.font, "フレンド機能は開発中です", this.width / 2, 75, 0xFFD966);
        graphics.drawCenteredString(this.font, "現在はコマンドで操作できます", this.width / 2, 95, 0xDDDDDD);
        graphics.drawCenteredString(this.font, "/cfriends add <プレイヤー名>", this.width / 2, 125, 0xFFFFFF);
        graphics.drawCenteredString(this.font, "/cfriends list", this.width / 2, 145, 0xFFFFFF);
        graphics.drawCenteredString(this.font, "/cfriends invite <プレイヤー名>", this.width / 2, 165, 0xFFFFFF);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
