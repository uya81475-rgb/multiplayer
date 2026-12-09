package jp.cloudfriends;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.client.server.IntegratedServer;

import java.io.IOException;
import java.net.ServerSocket;

/** CloudFriends friend and remote-world screen. */
public class FriendsScreen extends Screen {
    private final Screen parent;
    private EditBox endpointBox;
    private EditBox roomCodeBox;
    private EditBox playerName;
    private String status = "Cloudflare WorkerのURLを設定してね";

    public FriendsScreen() {
        this(null);
    }

    public FriendsScreen(Screen parent) {
        super(Component.literal("CloudFriends - フレンド"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int center = this.width / 2;

        this.addRenderableWidget(Button.builder(Component.literal("ワールドを公開"), button -> publishWorld())
                .bounds(center - 152, 94, 145, 20).build());
        this.addRenderableWidget(Button.builder(Component.literal("コードで参加"), button -> joinWorld())
                .bounds(center + 7, 94, 145, 20).build());

        endpointBox = new EditBox(this.font, center - 150, 62, 300, 20,
                Component.literal("Cloudflare Worker URL"));
        endpointBox.setMaxLength(200);
        endpointBox.setValue("https://YOUR-WORKER.workers.dev");
        this.addRenderableWidget(endpointBox);

        roomCodeBox = new EditBox(this.font, center - 100, 136, 200, 20,
                Component.literal("招待コード"));
        roomCodeBox.setMaxLength(24);
        this.addRenderableWidget(roomCodeBox);

        playerName = new EditBox(this.font, center - 100, 204, 200, 20,
                Component.literal("同じワールド内のプレイヤー名"));
        playerName.setMaxLength(16);
        this.addRenderableWidget(playerName);

        this.addRenderableWidget(Button.builder(Component.literal("フレンド追加"), button -> {
            String name = playerName.getValue().trim();
            if (!isValidPlayerName(name)) {
                status = "正しいプレイヤー名を入力してください";
                return;
            }
            sendCommand("cfriends add " + name);
            status = name + " をフレンドに追加しました";
        }).bounds(center - 105, 234, 102, 20).build());

        this.addRenderableWidget(Button.builder(Component.literal("招待通知"), button -> {
            String name = playerName.getValue().trim();
            if (!isValidPlayerName(name)) {
                status = "正しいプレイヤー名を入力してください";
                return;
            }
            sendCommand("cfriends invite " + name);
            status = name + " に招待通知を送りました";
        }).bounds(center + 3, 234, 102, 20).build());

        this.addRenderableWidget(Button.builder(Component.literal("フレンド一覧"), button -> {
            sendCommand("cfriends list");
            status = "フレンド情報をチャットに表示しました";
        }).bounds(center - 50, 264, 100, 20).build());

        this.addRenderableWidget(Button.builder(Component.literal("閉じる"), button -> this.onClose())
                .bounds(center - 50, this.height - 32, 100, 20).build());
    }

    private void publishWorld() {
        Minecraft minecraft = Minecraft.getInstance();
        IntegratedServer server = minecraft.getSingleplayerServer();
        if (server == null) {
            status = "シングルプレイのワールドを開いてから使ってね";
            return;
        }
        if (!server.isPublished()) {
            int port;
            try (ServerSocket probe = new ServerSocket(0)) {
                port = probe.getLocalPort();
            } catch (IOException ex) {
                status = "LAN公開用ポートを確保できませんでした";
                return;
            }
            if (!server.publishServer(server.getDefaultGameType(), false, port)) {
                status = "ワールドをLAN公開できませんでした";
                return;
            }
        }
        if (server.getPort() <= 0) {
            status = "ワールドの公開ポートを取得できませんでした";
            return;
        }
        status = "ワールドを公開してCloudflareに部屋を作成しています…";
        RelayTransport.hostWorld(endpointBox.getValue(), server.getPort(), this::setStatus);
    }

    private void joinWorld() {
        String code = roomCodeBox.getValue().trim();
        status = "招待コードを確認しています…";
        RelayTransport.joinRoom(endpointBox.getValue(), code, this, this::setStatus);
    }

    private void setStatus(String message) {
        Minecraft minecraft = Minecraft.getInstance();
        minecraft.execute(() -> {
            if (minecraft.screen == this) status = message;
        });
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
        int center = this.width / 2;
        graphics.drawCenteredString(this.font, this.title, center, 24, 0xFFFFFF);
        graphics.drawCenteredString(this.font, "Cloudflare Worker URL", center, 48, 0xDDDDDD);
        graphics.drawCenteredString(this.font, "ワールドを公開すると招待コードを自動コピーします", center, 82, 0xAAAAAA);
        graphics.drawCenteredString(this.font, "招待コード", center, 122, 0xDDDDDD);
        graphics.drawCenteredString(this.font, "同じワールドにいるプレイヤーのフレンド管理", center, 184, 0xDDDDDD);
        graphics.drawCenteredString(this.font, status, center, 300, 0xFFD966);
        graphics.drawCenteredString(this.font, "遠隔接続はホストがワールドを開いている間だけ有効です（ホスト＋フレンド最大7人）", center, 320, 0xAAAAAA);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
