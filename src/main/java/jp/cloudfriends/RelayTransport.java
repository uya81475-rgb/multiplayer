package jp.cloudfriends;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.Arrays;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Consumer;

/**
 * TCP-over-WebSocket bridge for one host and up to seven remote guests.
 * Each guest receives an isolated TCP connection to the integrated server.
 * Host-to-relay binary frames carry a 4-byte unsigned guest ID prefix.
 */
public final class RelayTransport {
    private static volatile WebSocket activeHostSocket;
    private static volatile WebSocket activeGuestSocket;
    private static volatile ServerSocket activeGuestServer;

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(12))
            .build();

    private RelayTransport() { }

    public static void hostWorld(String endpoint, int minecraftPort, Consumer<String> status) {
        final String base;
        try {
            base = normalizeEndpoint(endpoint);
        } catch (IllegalArgumentException ex) {
            status.accept(ex.getMessage());
            return;
        }

        HttpRequest request = HttpRequest.newBuilder(URI.create(base + "/api/rooms"))
                .timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{}"))
                .build();

        HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                .thenApply(response -> {
                    if (response.statusCode() != 201) {
                        throw new IllegalStateException("Cloudflareで部屋を作れませんでした: HTTP " + response.statusCode());
                    }
                    JsonObject json = JsonParser.parseString(response.body()).getAsJsonObject();
                    return new RoomInfo(json.get("roomCode").getAsString(),
                            json.get("hostToken").getAsString(),
                            json.get("connectUrl").getAsString());
                })
                .thenAccept(room -> {
                    URI wsUri = URI.create(room.connectUrl()
                            + "?role=host&token=" + room.hostToken());
                    HTTP.newWebSocketBuilder()
                            .connectTimeout(Duration.ofSeconds(15))
                            .buildAsync(wsUri, new HostListener(minecraftPort, status))
                            .whenComplete((socket, error) -> {
                                if (error != null) {
                                    status.accept("中継サーバーに接続できません: " + shortMessage(error));
                                } else {
                                    activeHostSocket = socket;
                                    status.accept("招待コード: " + room.code() + "（最大7人を招待できます。コードはクリップボードにもコピーしたよ）");
                                    Minecraft.getInstance().execute(() ->
                                            Minecraft.getInstance().keyboardHandler.setClipboard(room.code()));
                                }
                            });
                })
                .exceptionally(error -> {
                    status.accept("部屋の作成に失敗: " + shortMessage(error));
                    return null;
                });
    }

    public static void joinRoom(String endpoint, String roomCode, Screen parent, Consumer<String> status) {
        final String base;
        try {
            base = normalizeEndpoint(endpoint);
        } catch (IllegalArgumentException ex) {
            status.accept(ex.getMessage());
            return;
        }

        if (!roomCode.matches("[A-Za-z0-9_-]{12,24}")) {
            status.accept("招待コードが正しくありません");
            return;
        }

        try {
            ServerSocket localServer = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
            int localPort = localServer.getLocalPort();
            URI wsUri = URI.create(base.replaceFirst("^https:", "wss:")
                    .replaceFirst("^http:", "ws:")
                    + "/api/rooms/" + roomCode + "/connect?role=guest");

            HTTP.newWebSocketBuilder()
                    .connectTimeout(Duration.ofSeconds(15))
                    .buildAsync(wsUri, new GuestListener(localServer, status, localPort, parent))
                    .whenComplete((socket, error) -> {
                        if (error != null) {
                            closeQuietly(localServer);
                            status.accept("招待に接続できません: " + shortMessage(error));
                        } else {
                            activeGuestSocket = socket;
                            activeGuestServer = localServer;
                        }
                    });

        } catch (IOException | IllegalArgumentException ex) {
            status.accept("接続準備に失敗: " + shortMessage(ex));
        }
    }

    public static void stopAll() {
        WebSocket host = activeHostSocket;
        WebSocket guest = activeGuestSocket;
        ServerSocket guestServer = activeGuestServer;
        activeHostSocket = null;
        activeGuestSocket = null;
        activeGuestServer = null;
        if (host != null) host.sendClose(WebSocket.NORMAL_CLOSURE, "world_closed");
        if (guest != null) guest.sendClose(WebSocket.NORMAL_CLOSURE, "world_closed");
        closeQuietly(guestServer);
    }

    private static String normalizeEndpoint(String endpoint) {
        String value = endpoint == null ? "" : endpoint.trim().replaceAll("/+$", "");
        if (!(value.startsWith("https://") || value.startsWith("http://"))) {
            throw new IllegalArgumentException("Cloudflare WorkerのURL（https://...）を入力してください");
        }
        if (value.contains("YOUR-WORKER")) {
            throw new IllegalArgumentException("先にCloudflare Workerをデプロイして、そのURLを入力してください");
        }
        return value;
    }

    private static String shortMessage(Throwable error) {
        Throwable cause = error;
        while (cause.getCause() != null) cause = cause.getCause();
        String message = cause.getMessage();
        return message == null ? cause.getClass().getSimpleName() : message;
    }

    private static void closeQuietly(AutoCloseable closeable) {
        try { closeable.close(); } catch (Exception ignored) { }
    }

    private static ByteBuffer withGuestId(int guestId, byte[] payload, int length) {
        ByteBuffer frame = ByteBuffer.allocate(4 + length);
        frame.putInt(guestId);
        frame.put(payload, 0, length);
        frame.flip();
        return frame;
    }

    private record RoomInfo(String code, String hostToken, String connectUrl) { }

    private static final class HostListener implements WebSocket.Listener {
        private final int minecraftPort;
        private final Consumer<String> status;
        private final ConcurrentMap<Integer, Socket> gameSockets = new ConcurrentHashMap<>();

        private HostListener(int minecraftPort, Consumer<String> status) {
            this.minecraftPort = minecraftPort;
            this.status = status;
        }

        @Override
        public void onOpen(WebSocket webSocket) {
            status.accept("ワールド公開中。最大7人のフレンドが参加できます");
            webSocket.request(1);
        }

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            String message = data.toString();
            if (message.startsWith("CONNECT:")) {
                try {
                    int guestId = Integer.parseUnsignedInt(message.substring("CONNECT:".length()));
                    if (!gameSockets.containsKey(guestId)) {
                        Socket socket = new Socket();
                        socket.connect(new java.net.InetSocketAddress("127.0.0.1", minecraftPort), 5000);
                        socket.setTcpNoDelay(true);
                        Socket previous = gameSockets.putIfAbsent(guestId, socket);
                        if (previous != null) {
                            closeQuietly(socket);
                        } else {
                            status.accept("フレンドが参加しました（現在 " + gameSockets.size() + " 人）");
                            pumpSocketToWebSocket(socket, webSocket, guestId);
                        }
                    }
                } catch (Exception ex) {
                    status.accept("フレンドのワールド接続に失敗: " + ex.getMessage());
                    String id = message.substring("CONNECT:".length());
                    webSocket.sendText("HOST_CONNECT_FAILED:" + id, true);
                }
            } else if (message.startsWith("DISCONNECT:")) {
                try {
                    int guestId = Integer.parseUnsignedInt(message.substring("DISCONNECT:".length()));
                    Socket socket = gameSockets.remove(guestId);
                    closeQuietly(socket);
                    status.accept("フレンドが退出しました（参加中 " + gameSockets.size() + " 人）");
                } catch (NumberFormatException ignored) { }
            }
            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onBinary(WebSocket webSocket, ByteBuffer data, boolean last) {
            if (data.remaining() >= 4) {
                int guestId = data.getInt();
                Socket socket = gameSockets.get(guestId);
                if (socket != null && socket.isConnected()) {
                    try {
                        byte[] bytes = new byte[data.remaining()];
                        data.get(bytes);
                        OutputStream out = socket.getOutputStream();
                        out.write(bytes);
                        out.flush();
                    } catch (IOException ex) {
                        gameSockets.remove(guestId, socket);
                        closeQuietly(socket);
                        status.accept("フレンドとのゲーム通信が切断されました");
                    }
                }
            }
            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
            closeAllGuests();
            activeHostSocket = null;
            status.accept("CloudFriendsの中継接続が終了しました");
            return null;
        }

        @Override
        public void onError(WebSocket webSocket, Throwable error) {
            closeAllGuests();
            activeHostSocket = null;
            status.accept("中継エラー: " + shortMessage(error));
        }

        private void closeAllGuests() {
            for (Socket socket : gameSockets.values()) closeQuietly(socket);
            gameSockets.clear();
        }
    }

    private static final class GuestListener implements WebSocket.Listener {
        private final ServerSocket localServer;
        private final Consumer<String> status;
        private final int localPort;
        private final Screen parent;
        private volatile Socket gameSocket;

        private GuestListener(ServerSocket localServer, Consumer<String> status, int localPort, Screen parent) {
            this.localServer = localServer;
            this.status = status;
            this.localPort = localPort;
            this.parent = parent;
        }

        @Override
        public void onOpen(WebSocket webSocket) {
            webSocket.sendText("CONNECT", true);
            webSocket.request(1);
            Thread acceptThread = new Thread(() -> {
                try {
                    Socket socket = localServer.accept();
                    gameSocket = socket;
                    closeQuietly(localServer);
                    pumpSocketToWebSocket(socket, webSocket, null);
                } catch (IOException ex) {
                    status.accept("ローカル接続に失敗: " + ex.getMessage());
                    webSocket.abort();
                }
            }, "CloudFriends-guest-bridge");
            acceptThread.setDaemon(true);
            acceptThread.start();

            Minecraft minecraft = Minecraft.getInstance();
            int port = localPort;
            minecraft.execute(() -> {
                status.accept("ワールドに接続しています…");
                ServerAddress address = ServerAddress.parseString("127.0.0.1:" + port);
                ServerData data = new ServerData("CloudFriends", "127.0.0.1:" + port, false);
                ConnectScreen.startConnecting(parent, minecraft, address, data, false);
            });
        }

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            if ("HOST_CONNECT_FAILED".contentEquals(data)) {
                status.accept("ホスト側のワールドに接続できませんでした");
                webSocket.abort();
            }
            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onBinary(WebSocket webSocket, ByteBuffer data, boolean last) {
            Socket socket = gameSocket;
            if (socket != null && socket.isConnected()) {
                try {
                    byte[] bytes = new byte[data.remaining()];
                    data.get(bytes);
                    OutputStream out = socket.getOutputStream();
                    out.write(bytes);
                    out.flush();
                } catch (IOException ex) {
                    closeQuietly(socket);
                    gameSocket = null;
                    status.accept("ゲーム通信が切断されました");
                }
            }
            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
            closeQuietly(gameSocket);
            closeQuietly(localServer);
            activeGuestSocket = null;
            activeGuestServer = null;
            status.accept("招待への接続が終了しました");
            return null;
        }

        @Override
        public void onError(WebSocket webSocket, Throwable error) {
            closeQuietly(gameSocket);
            closeQuietly(localServer);
            activeGuestSocket = null;
            activeGuestServer = null;
            status.accept("中継エラー: " + shortMessage(error));
        }
    }

    private static void pumpSocketToWebSocket(Socket socket, WebSocket webSocket, Integer guestId) {
        Thread reader = new Thread(() -> {
            try (InputStream in = socket.getInputStream()) {
                byte[] buffer = new byte[16 * 1024];
                int count;
                while ((count = in.read(buffer)) >= 0) {
                    if (count == 0) continue;
                    byte[] payload = Arrays.copyOf(buffer, count);
                    ByteBuffer frame = guestId == null
                            ? ByteBuffer.wrap(payload)
                            : withGuestId(guestId, payload, count);
                    webSocket.sendBinary(frame, true).join();
                }
            } catch (Exception ignored) {
                // A peer closing its Minecraft connection is a normal end of the tunnel.
            } finally {
                closeQuietly(socket);
                if (guestId != null) {
                    // The guest WebSocket will also notify the host when its own side closes.
                }
            }
        }, "CloudFriends-tcp-reader");
        reader.setDaemon(true);
        reader.start();
    }
}
