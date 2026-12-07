package jp.cloudfriends;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public class TutorialScreen extends Screen {
    public TutorialScreen() {
        super(Component.literal("CloudFriends はじめてガイド"));
    }

    @Override
    protected void init() {
        int center = this.width / 2;
        this.addRenderableWidget(Button.builder(Component.literal("今後表示しない"), button -> {
            ClientConfig.TUTORIAL_SEEN.set(true);
            ClientConfig.SPEC.save();
            this.onClose();
        }).bounds(center - 105, this.height - 55, 210, 20).build());
        this.addRenderableWidget(Button.builder(Component.literal("今回は閉じる"), button -> this.onClose())
                .bounds(center - 105, this.height - 30, 210, 20).build());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(graphics);
        graphics.drawCenteredString(this.font, this.title, this.width / 2, 35, 0xFFFFFF);
        graphics.drawCenteredString(this.font, "CloudFriendsへようこそ！", this.width / 2, 68, 0x55FFAA);
        graphics.drawCenteredString(this.font, "このMODでフレンドと一緒にマルチプレイを楽しめます。", this.width / 2, 100, 0xFFFFFF);
        graphics.drawCenteredString(this.font, "【フレンド画面】キーボードの N キーで開きます。", this.width / 2, 122, 0xFFFFFF);
        graphics.drawCenteredString(this.font, "フレンド登録や招待の機能は、現在開発中です。", this.width / 2, 144, 0xFFFFFF);
        graphics.drawCenteredString(this.font, "ワールドを開いているホストが退出すると、接続も終了します。", this.width / 2, 174, 0xCCCCCC);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
